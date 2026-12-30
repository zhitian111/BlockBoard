use super::*;

// Called inside the same transaction as the task write, after idempotency checks.
pub fn record(c: &Connection, w: &str, user: &str, labels: &V, op: &str, t: &V) -> Result<()> {
    let kind = if op == "new" && t["assignee"].is_string() {
        "newClaim"
    } else {
        op
    };
    let id = t["id"].as_i64();
    let title = if op == "delete" {
        // Keep the sequence intact without resurrecting deleted task titles in reports.
        c.execute("UPDATE activity SET title='' WHERE task=? AND w=?", (id, w))?;
        ""
    } else {
        field(t, "title")
    };
    let honor = awards::worn_title(c, w, user, labels)?;
    c.execute("INSERT INTO activity(w,stamp,kind,actor,honor,task,title,creator) VALUES(?,unixepoch(),?,?,?,?,?,?)",
 params![w,kind,user,honor,id,title,field(t,"creator")])?;
    Ok(())
}

fn latest(c: &Connection, w: &str) -> Result<i64> {
    Ok(c.query_row(
        "SELECT coalesce(max(seq),0) FROM activity WHERE w=?",
        [w],
        |r| r.get(0),
    )?)
}

fn events(
    c: &Connection,
    w: &str,
    lo: i64,
    hi: i64,
    limit: i64,
    offset: i64,
    oldest_first: bool,
) -> Result<Vec<V>> {
    let order = if oldest_first { "ASC" } else { "DESC" };
    list(
        c,
        &format!(
            "SELECT json_object('seq',seq,'time',stamp,'kind',kind,'actor',actor,
 'honor',honor,'id',task,'title',title,'creator',creator) FROM activity
 WHERE w=? AND seq>? AND seq<=? ORDER BY seq {order} LIMIT ? OFFSET ?"
        ),
        params![w, lo, hi, limit, offset],
    )
}

pub fn history(c: &Connection, w: &str, v: &V) -> Result<V> {
    let end = latest(c, w)?;
    let lo = v["start"].as_i64().unwrap_or(0);
    let hi = v["end"].as_i64().unwrap_or(end);
    let page = v["page"].as_i64().unwrap_or(1);
    require(lo >= 0 && hi >= lo && hi <= end && (1..=10000000).contains(&page))?;
    let rows = events(c, w, lo, hi, 9, (page - 1) * 8, false)?;
    Ok(
        json!({"start":lo,"end":hi,"page":page,"more":rows.len()>8,"events":rows.iter().take(8).collect::<Vec<_>>()}),
    )
}

fn report(c: &Connection, w: &str, user: &str, lo: i64, hi: i64, from: i64) -> Result<V> {
    let counts = list(
        c,
        "SELECT json_object('kind',kind,'count',count(*)) FROM activity
 WHERE w=? AND seq>? AND seq<=? GROUP BY kind",
        (w, lo, hi),
    )?;
    let (total, mine, players): (i64, i64, i64) = c.query_row(
        "SELECT count(*),
 count(*) FILTER(WHERE kind='complete' AND creator=? AND actor<>?),count(DISTINCT actor)
 FROM activity WHERE w=? AND seq>? AND seq<=?",
        params![user, user, w, lo, hi],
        |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?)),
    )?;
    let recent = events(c, w, lo, hi, 3, 0, false)?;
    Ok(
        json!({"start":lo,"end":hi,"from":from,"to":now(),"total":total,"counts":counts,"mine":mine,"players":players,"events":recent}),
    )
}

pub fn visit(c: &Connection, a: &Identity, w: &str, v: &V) -> Result<V> {
    permit(a.scope.as_deref() == Some(w))?;
    let user = &a.u;
    let hi = latest(c, w)?;
    if field(v, "op") == "gameJoin" {
        // No history dump on first use. Subsequent joins do not acknowledge delivery.
        c.execute(
            "INSERT OR IGNORE INTO game_visits VALUES(?,?,?,unixepoch())",
            (w, user, hi),
        )?;
        let (lo, from) = c.query_row(
            "SELECT seen,stamp FROM game_visits WHERE w=? AND u=?",
            (w, user),
            |r| Ok((r.get(0)?, r.get(1)?)),
        )?;
        return report(c, w, user, lo, hi, from);
    }
    let seen = cursor(v, hi)?;
    acknowledge(c, w, user, seen)?;
    Ok(json!({"ok":true}))
}

fn cursor(v: &V, hi: i64) -> Result<i64> {
    let seen = v["after"].as_i64().ok_or(Error(422, "缺少动态序号"))?;
    require((0..=hi).contains(&seen))?;
    Ok(seen)
}

fn acknowledge(c: &Connection, w: &str, user: &str, seen: i64) -> Result<()> {
    // Independent clients may lag behind one another. Never rewind a member's report.
    c.execute(
        "UPDATE game_visits SET seen=?,stamp=unixepoch() WHERE w=? AND u=? AND seen<=?",
        params![seen, w, user, seen],
    )?;
    Ok(())
}

// This is only a wake-up signal. The ordered, durable source is always SQLite.
pub static CHANGED: tokio::sync::Notify = tokio::sync::Notify::const_new();

pub async fn watch(db: Db, h: HeaderMap, w: String, v: V) -> Result<Response> {
    use tokio::time::{timeout_at, Duration, Instant};
    let deadline = Instant::now() + Duration::from_secs(8);
    let mut first = true;
    loop {
        // Subscribe before looking at the cursor, so a concurrent commit cannot be missed.
        let notified = CHANGED.notified();
        let state = db.clone();
        let headers = h.clone();
        let space = w.clone();
        let input = v.clone();
        let result = tokio::task::spawn_blocking(move || -> Result<V> {
            let c = state.lock().map_err(|_| Error(500, "数据库不可用"))?;
            let a = identity(&c, &headers)?;
            role(&c, &a, &space)?;
            permit(a.scope.as_deref() == Some(space.as_str()))?;
            let hi = latest(&c, &space)?;
            let lo = cursor(&input, hi)?;
            if first {
                acknowledge(&c, &space, &a.u, lo)?;
            }
            let rows = events(&c, &space, lo, hi, 7, 0, true)?;
            if rows.len() > 6 {
                return report(&c, &space, &a.u, lo, hi, rows[0]["time"].as_i64().unwrap());
            }
            Ok(json!({"start":lo,"end":hi,"events":rows}))
        })
        .await
        .map_err(|_| Error(500, "动态请求失败"))??;
        if result["start"] != result["end"] || v["wait"] == false || Instant::now() >= deadline {
            return Ok(Json(result).into_response());
        }
        first = false;
        // Release the DB lock while idle. On timeout recheck both auth and activity once.
        let _ = timeout_at(deadline, notified).await;
    }
}
