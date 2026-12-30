use argon2::{password_hash::SaltString, Argon2, PasswordHash, PasswordHasher, PasswordVerifier};
use axum::{
    body::Bytes,
    extract::{DefaultBodyLimit, Path, State},
    http::{HeaderMap, StatusCode},
    response::{IntoResponse, Response},
    routing::{get, post},
    Json, Router,
};
use rand::{rngs::OsRng, RngCore};
use rusqlite::{params, Connection, OptionalExtension};
use serde_json::{json, Value as V};
use sha2::{Digest, Sha256};
use std::{
    env,
    sync::{Arc, Mutex},
    time::{SystemTime, UNIX_EPOCH},
};
mod activity;
mod awards;
mod board;
type Db = Arc<Mutex<Connection>>;
type Result<T> = std::result::Result<T, Error>;
#[derive(Debug)]
struct Error(u16, &'static str);
impl From<rusqlite::Error> for Error {
    fn from(e: rusqlite::Error) -> Self {
        if e.sqlite_error_code() == Some(rusqlite::ErrorCode::ConstraintViolation) {
            return Error(409, "名称或记录已存在");
        }
        eprintln!("sqlite: {e}");
        Error(500, "数据库操作失败")
    }
}
impl IntoResponse for Error {
    fn into_response(self) -> Response {
        (
            StatusCode::from_u16(self.0).unwrap(),
            Json(json!({"error":self.1})),
        )
            .into_response()
    }
}
fn now() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs() as i64
}
fn token() -> String {
    let mut bytes = [0; 32];
    OsRng.fill_bytes(&mut bytes);
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}
fn digest(s: &str) -> String {
    format!("{:x}", Sha256::digest(s))
}
fn field<'a>(v: &'a V, k: &str) -> &'a str {
    v[k].as_str().unwrap_or("").trim()
}
fn require(ok: bool) -> Result<()> {
    if ok {
        Ok(())
    } else {
        Err(Error(422, "请检查输入内容"))
    }
}
fn permit(ok: bool) -> Result<()> {
    if ok {
        Ok(())
    } else {
        Err(Error(403, "没有操作权限"))
    }
}
fn validate_user(u: &str, p: &str) -> Result<()> {
    require(
        (1..=32).contains(&u.chars().count())
            && u.chars().all(|c| c.is_alphanumeric() || "_-".contains(c))
            && (10..=128).contains(&p.len()),
    )
}
fn hash_password(p: &str) -> String {
    Argon2::default()
        .hash_password(p.as_bytes(), &SaltString::generate(&mut OsRng))
        .unwrap()
        .to_string()
}
fn list(c: &Connection, sql: &str, p: impl rusqlite::Params) -> Result<Vec<V>> {
    let mut q = c.prepare(sql)?;
    let rows = q.query_map(p, |r| {
        Ok(serde_json::from_str(&r.get::<_, String>(0)?).unwrap_or_default())
    })?;
    Ok(rows.collect::<rusqlite::Result<_>>()?)
}
fn header<'a>(h: &'a HeaderMap, k: &str) -> &'a str {
    h.get(k).and_then(|v| v.to_str().ok()).unwrap_or("")
}
struct Identity {
    u: String,
    scope: Option<String>,
    admin: bool,
    key: String,
}
fn identity(c: &Connection, h: &HeaderMap) -> Result<Identity> {
    let key = digest(
        header(h, "authorization")
            .strip_prefix("Bearer ")
            .or_else(|| {
                header(h, "cookie")
                    .split(';')
                    .find_map(|s| s.trim().strip_prefix("bb="))
            })
            .unwrap_or(""),
    );
    c.query_row("SELECT s.u,s.w,a.admin FROM sessions s JOIN users a ON a.name=s.u WHERE s.key=? AND s.until>unixepoch()",[&key],|r|Ok(Identity{u:r.get(0)?,scope:r.get(1)?,admin:r.get(2)?,key:key.clone()})).optional()?.ok_or(Error(401,"请登录或重新绑定"))
}
fn session(c: &Connection, u: &str, w: Option<&str>) -> Result<Response> {
    let raw = token();
    c.execute(
        "INSERT INTO sessions VALUES(?,?,?,unixepoch()+2592000)",
        params![digest(&raw), u, w],
    )?;
    if w.is_some() {
        return Ok(Json(json!({"token":raw,"user":u})).into_response());
    }
    let cookie = format!(
        "bb={raw}; Path=/; HttpOnly; SameSite=Lax; Max-Age=2592000{}",
        if env::var_os("BB_CERT").is_some() {
            "; Secure"
        } else {
            ""
        }
    );
    Ok(([("set-cookie", cookie)], Json(json!({"user":u}))).into_response())
}
fn role(c: &Connection, a: &Identity, w: &str) -> Result<bool> {
    permit(a.scope.as_deref().is_none_or(|s| s == w))?;
    let m = c
        .query_row(
            "SELECT manager FROM members WHERE w=? AND u=?",
            (w, &a.u),
            |r| r.get::<_, bool>(0),
        )
        .optional()?;
    permit(a.admin || m.is_some())?;
    Ok(a.admin || m == Some(true))
}
fn account(c: &Connection, path: &str, h: &HeaderMap, v: &V) -> Result<Response> {
    let u = field(v, "user");
    let p = v["password"].as_str().unwrap_or("");
    let w = field(v, "slug");
    let code = field(v, "code");
    c.execute_batch("DELETE FROM pairs WHERE until<=unixepoch(); DELETE FROM sessions WHERE until<=unixepoch(); DELETE FROM invites WHERE until<=unixepoch();")?;
    match path {
        "login" => {
            let hash = c
                .query_row("SELECT hash FROM users WHERE name=?", [u], |r| {
                    r.get::<_, String>(0)
                })
                .optional()?;
            if !hash.is_some_and(|x| {
                PasswordHash::new(&x)
                    .is_ok_and(|h| Argon2::default().verify_password(p.as_bytes(), &h).is_ok())
            }) {
                return Err(Error(401, "用户名或密码错误"));
            }
            return session(c, u, None);
        }
        "pair" => {
            require(c.query_row(
                "SELECT EXISTS(SELECT 1 FROM spaces WHERE slug=?)",
                [w],
                |r| r.get(0),
            )?)?;
            let t = token();
            let user_code = token()[..10].to_ascii_uppercase();
            c.execute(
                "INSERT INTO pairs VALUES(?,?,?,NULL,unixepoch()+300)",
                params![digest(&t), user_code, w],
            )?;
            return Ok(
                Json(json!({"code":user_code,"device":t,"expires":300,"interval":5}))
                    .into_response(),
            );
        }
        "redeem" => {
            let key = digest(field(v, "device"));
            let (slug, user) = c
                .query_row("SELECT w,u FROM pairs WHERE key=?", [&key], |r| {
                    Ok((r.get::<_, String>(0)?, r.get::<_, Option<String>>(1)?))
                })
                .optional()?
                .ok_or(Error(410, "授权已失效"))?;
            if let Some(name) = user {
                c.execute("DELETE FROM pairs WHERE key=?", [key])?;
                return session(c, &name, Some(&slug));
            }
            return Ok(Json(json!({"pending":true})).into_response());
        }
        "register" => {
            validate_user(u, p)?;
            let slug = c
                .query_row("SELECT w FROM invites WHERE code=?", [digest(code)], |r| {
                    r.get::<_, String>(0)
                })
                .optional()?
                .ok_or(Error(403, "邀请无效"))?;
            c.execute(
                "INSERT INTO users(name,hash) VALUES(?,?)",
                (u, hash_password(p)),
            )?;
            c.execute("INSERT INTO members(w,u) VALUES(?,?)", (&slug, u))?;
            c.execute("DELETE FROM invites WHERE code=?", [digest(code)])?;
            c.execute(
                "UPDATE spaces SET revision=revision+1 WHERE slug=?",
                [&slug],
            )?;
            return session(c, u, None);
        }
        _ => {}
    }
    let a = identity(c, h)?;
    if path == "logout" {
        c.execute("DELETE FROM sessions WHERE key=?", [a.key])?;
        return Ok(Json(json!({})).into_response());
    }
    permit(a.scope.is_none())?;
    match path {
        "me" => {
            let spaces=list(c,"SELECT json_object('slug',slug,'name',name) FROM spaces WHERE ? OR slug IN (SELECT w FROM members WHERE u=?) ORDER BY name",(a.admin,&a.u))?;
            return Ok(Json(json!({"user":a.u,"admin":a.admin,"spaces":spaces})).into_response());
        }
        "create" => {
            permit(a.admin)?;
            let name = field(v, "name");
            require(
                !name.is_empty()
                    && name.len() <= 120
                    && !w.is_empty()
                    && w.len() <= 48
                    && w.bytes()
                        .all(|b| b.is_ascii_alphanumeric() || b"_-".contains(&b)),
            )?;
            c.execute("INSERT INTO spaces(slug,name) VALUES(?,?)", (w, name))?;
            c.execute("INSERT INTO members VALUES(?,?,1)", (w, &a.u))?;
        }
        "join" => {
            let key = digest(code);
            let n = c.execute(
                "INSERT INTO members(w,u) SELECT w,? FROM invites WHERE code=?",
                (&a.u, &key),
            )?;
            permit(n == 1)?;
            c.execute("UPDATE spaces SET revision=revision+1 WHERE slug IN(SELECT w FROM invites WHERE code=?)",[&key])?;
            c.execute("DELETE FROM invites WHERE code=?", [key])?;
        }
        "approve" => {
            role(c, &a, w)?;
            permit(
                c.execute(
                    "UPDATE pairs SET u=? WHERE code=? AND w=? AND u IS NULL",
                    params![a.u, code.to_ascii_uppercase(), w],
                )? == 1,
            )?;
        }
        "deny" => {
            c.execute(
                "DELETE FROM pairs WHERE code=? AND w=? AND u IS NULL",
                (code, w),
            )?;
        }
        "revoke" => {
            c.execute("DELETE FROM sessions WHERE u=? AND w IS NOT NULL", [&a.u])?;
            c.execute("DELETE FROM pairs WHERE u=?", [&a.u])?;
        }
        _ => return Err(Error(404, "操作不存在")),
    }
    Ok(Json(json!({"ok":true})).into_response())
}

async fn api(
    State(db): State<Db>,
    Path(path): Path<String>,
    h: HeaderMap,
    data: Bytes,
) -> Result<Response> {
    // Require a non-simple request header for cookie-authenticated operations.
    permit(header(&h, "x-blockboard") == "1")?;
    require(data.len() <= 524288)?;
    // Bound expensive unauthenticated operations on small private deployments.
    if matches!(path.as_str(), "login" | "register" | "pair") {
        static LIMIT: Mutex<(i64, u32)> = Mutex::new((0, 0));
        let mut rate = LIMIT.lock().unwrap();
        if now() - rate.0 >= 60 {
            *rate = (now(), 0);
        }
        if rate.1 >= 40 {
            return Err(Error(429, "请求频繁，请稍后再试"));
        }
        rate.1 += 1;
    }
    let v: V = serde_json::from_slice(&data).map_err(|_| Error(400, "无效 JSON"))?;
    require(
        data.len() < 65536
            || (path.starts_with("w/") && matches!(field(&v, "op"), "previewPack" | "savePack")),
    )?;
    if let Some(w) = path.strip_prefix("w/") {
        if field(&v, "op") == "watch" {
            return activity::watch(db, h, w.to_owned(), v).await;
        }
    }
    tokio::task::spawn_blocking(move || {
        let mut c = db.lock().map_err(|_| Error(500, "数据库不可用"))?;
        let tx = c.transaction()?;
        let res = if let Some(w) = path.strip_prefix("w/") {
            let a = identity(&tx, &h)?;
            let manager = role(&tx, &a, w)?;
            Json(board::run(&tx, &a, w, manager, &v)?).into_response()
        } else {
            account(&tx, &path, &h, &v)?
        };
        tx.commit()?;
        if path.starts_with("w/")
            && matches!(
                field(&v, "op"),
                "new"
                    | "edit"
                    | "claim"
                    | "unclaim"
                    | "release"
                    | "complete"
                    | "reopen"
                    | "delete"
                    | "remove"
            )
        {
            activity::CHANGED.notify_waiters();
        }
        Ok(res)
    })
    .await
    .map_err(|_| Error(500, "请求失败"))?
}

async fn image_get(
    State(db): State<Db>,
    Path((w, id, size)): Path<(String, String, String)>,
    h: HeaderMap,
) -> Result<Response> {
    tokio::task::spawn_blocking(move||{
 let c=db.lock().map_err(|_|Error(500,"数据库不可用"))?;
 role(&c,&identity(&c,&h)?,&w)?;
 let bytes:Vec<u8>=c.query_row("SELECT CASE WHEN ?='thumb' THEN thumb ELSE full END FROM pictures WHERE id=? AND w=?",(&size,&id,&w),|r|r.get(0)).optional()?.ok_or(Error(404,"图片不存在"))?;
 Ok(([("content-type","image/jpeg"),("cache-control","private,no-store")],bytes).into_response())
 }).await.map_err(|_|Error(500,"图片读取失败"))?
}
async fn upload(
    State(db): State<Db>,
    Path(w): Path<String>,
    h: HeaderMap,
    data: Bytes,
) -> Result<Json<V>> {
    permit(header(&h, "x-blockboard") == "1")?;
    static SLOTS: tokio::sync::Semaphore = tokio::sync::Semaphore::const_new(2);
    let slot = SLOTS.try_acquire().map_err(|_| Error(429, "请稍后上传"))?;
    tokio::task::spawn_blocking(move||{
 let _slot=slot;
 {let c=db.lock().unwrap();role(&c,&identity(&c,&h)?,&w)?;}
 let bad=||Error(422,"请选择不超过 1600 万像素的 JPEG 或 PNG");
 let fmt=image::guess_format(&data).map_err(|_|bad())?;
 require(matches!(fmt,image::ImageFormat::Png|image::ImageFormat::Jpeg))?;
 let (x,y)=image::ImageReader::with_format(std::io::Cursor::new(&data),fmt).into_dimensions().map_err(|_|bad())?;
 if x as u64*y as u64>16_000_000||x.max(y)>16384{return Err(bad())}
 let img=image::load_from_memory_with_format(&data,fmt).map_err(|_|bad())?;
 let encode=|limit|->Result<Vec<u8>>{let mut b=Vec::new();let rgb=img.thumbnail(limit,limit).into_rgb8();image::codecs::jpeg::JpegEncoder::new_with_quality(&mut b,86).encode_image(&rgb).map_err(|_|bad())?;Ok(b)};
 let full=encode(1600)?;let thumb=encode(320)?;
 let c=db.lock().unwrap();let a=identity(&c,&h)?;role(&c,&a,&w)?;
 let id=token();
 c.execute("DELETE FROM pictures WHERE stamp<unixepoch()-86400 AND NOT EXISTS(SELECT 1 FROM tasks WHERE deleted=0 AND json_extract(body,'$.screenshot')=pictures.id) AND NOT EXISTS(SELECT 1 FROM work_log JOIN tasks ON tasks.id=work_log.task WHERE deleted=0 AND pictures.id IN(json_extract(facts,'$.screenshot'),json_extract(facts,'$.after')))",[])?;
 c.execute("INSERT INTO pictures VALUES(?,?,?,unixepoch(),?,?)",params![id,w,a.u,full,thumb])?;
 Ok(Json(json!({"id":id})))
 }).await.map_err(|_|Error(500,"上传失败"))?
}
#[tokio::main]
async fn main() {
    let c = Connection::open(env::var("BB_DB").unwrap_or_else(|_| "board.sqlite".into())).unwrap();
    c.execute_batch(include_str!("schema.sql")).unwrap();
    if let Some(name) = env::args().nth(1) {
        let mut p = String::new();
        std::io::stdin().read_line(&mut p).unwrap();
        let p = p.trim_end();
        validate_user(&name, p).expect("username / password invalid");
        c.execute("INSERT INTO users VALUES(?,?,1)", (&name, hash_password(p)))
            .expect("cannot initialize admin");
        return;
    }
    let app=Router::new().route("/api/v1/{*path}",post(api)).route("/image/{w}",post(upload)).route("/image/{w}/{id}/{size}",get(image_get))
 .route("/app.js",get(||async{([("content-type","text/javascript")],include_bytes!("../../web/dist/app.js").as_slice())}))
 .route("/app.css",get(||async{([("content-type","text/css")],include_bytes!("../../web/dist/app.css").as_slice())}))
 .fallback(get(||async{axum::response::Html(include_str!("../../web/dist/index.html"))}))
 .layer(DefaultBodyLimit::max(5*1024*1024))
 .layer(axum::middleware::map_response(|mut r:Response|async move{
 for (k,v) in [("x-content-type-options","nosniff"),("referrer-policy","no-referrer"),("content-security-policy","default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' blob: data:; frame-ancestors 'none'; base-uri 'none'; form-action 'self'")]{r.headers_mut().insert(k,v.parse().unwrap());}r
 })).with_state(Arc::new(Mutex::new(c)));
    let addr: std::net::SocketAddr = env::var("BB_ADDR")
        .unwrap_or_else(|_| "127.0.0.1:10086".into())
        .parse()
        .unwrap();
    if let Ok(cert) = env::var("BB_CERT") {
        rustls::crypto::ring::default_provider()
            .install_default()
            .unwrap();
        let cfg =
            axum_server::tls_rustls::RustlsConfig::from_pem_file(cert, env::var("BB_KEY").unwrap())
                .await
                .unwrap();
        axum_server::bind_rustls(addr, cfg)
            .serve(app.into_make_service())
            .await
            .unwrap()
    } else {
        assert!(addr.ip().is_loopback());
        axum::serve(tokio::net::TcpListener::bind(addr).await.unwrap(), app)
            .await
            .unwrap()
    }
}
