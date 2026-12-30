use super::*;
fn check_context(g: &V) -> Result<()> {
    if g.is_null() {
        return Ok(());
    }
    require(!field(g, "dim").is_empty() && field(g, "dim").len() < 128)?;
    for k in ["x", "y", "z", "yaw", "pitch"] {
        require(g[k].as_f64().is_some_and(|n| n.abs() <= 100_000_000.))?
    }
    if !g["target"].is_null() {
        for k in ["x", "y", "z"] {
            require(
                g["target"][k]
                    .as_i64()
                    .is_some_and(|n| n.unsigned_abs() <= 100_000_000),
            )?
        }
    }
    for k in ["pose", "name", "block", "mc"] {
        require(g[k].is_null() || g[k].is_string())?
    }
    Ok(())
}
fn update_task(c: &Connection, w: &str, u: &str, m: bool, v: &V, labels: &V) -> Result<V> {
    let op = field(v, "op");
    let id = v["id"].as_i64().unwrap_or(0);
    let mut t = if op == "new" {
        json!({"creator":u,"assignee":if v["claim"]==true{json!(u)}else{V::Null},"created":now(),"done":null,"round":1,"version":0,"labels":[],"pinned":false,"description":"","context":null,"screenshot":null})
    } else {
        let body = c
            .query_row(
                "SELECT body FROM tasks WHERE w=? AND id=? AND deleted=0",
                (w, id),
                |r| r.get::<_, String>(0),
            )
            .optional()?
            .ok_or(Error(404, "任务不存在"))?;
        let row: V = serde_json::from_str(&body).unwrap();
        if row["version"] != v["version"] {
            return Err(Error(409, "任务已变更，请刷新后重试"));
        }
        row
    };
    let active = t["done"].is_null();
    let free = t["assignee"].is_null();
    let mine = t["assignee"] == u;
    match op {
        "new" | "edit" => {
            if let Some(reward) = v.get("reward") {
                let reward = reward.as_str().ok_or(Error(422, "悬赏应为文本"))?.trim();
                if reward != field(&t, "reward") {
                    permit(t["creator"] == u && (op == "new" || active && free))?;
                    require(reward.chars().count() <= 80)?;
                    t["reward"] = json!(reward);
                }
            }
            for k in [
                "title",
                "description",
                "labels",
                "pinned",
                "context",
                "screenshot",
            ] {
                if let Some(value) = v.get(k) {
                    t[k] = value.clone()
                }
            }
            let title = field(&t, "title").to_string();
            require((1..=120).contains(&title.chars().count()))?;
            t["title"] = json!(title);
            require(
                t["description"]
                    .as_str()
                    .is_some_and(|s| s.chars().count() <= 4000)
                    && t["pinned"].is_boolean(),
            )?;
            check_context(&t["context"])?;
            let ids = t["labels"]
                .as_array_mut()
                .ok_or(Error(422, "标签格式错误"))?;
            require(ids.len() <= 64)?;
            let mut seen = std::collections::HashSet::new();
            for l in ids {
                require(
                    labels
                        .as_array()
                        .unwrap()
                        .iter()
                        .any(|item| item["id"] == *l)
                        && seen.insert(l.clone()),
                )?
            }
            if !t["screenshot"].is_null() {
                let img = field(&t, "screenshot");
                permit(c.query_row("SELECT EXISTS(SELECT 1 FROM pictures WHERE w=? AND id=? AND (u=? OR EXISTS(SELECT 1 FROM tasks WHERE id=? AND w=? AND json_extract(body,'$.screenshot')=?)))",params![w,img,u,id,w,img],|r|r.get(0))?)?;
            }
        }
        "claim" => {
            permit(active && free)?;
            t["assignee"] = json!(u)
        }
        "unclaim" | "release" => {
            permit(active && !free && (mine || op == "release" && m))?;
            t["assignee"] = V::Null
        }
        "complete" => {
            permit(active && (free || mine))?;
            t["done"] = json!(now());
            t["assignee"] = json!(u);
            c.execute(
                "INSERT INTO credits VALUES(?,?,?,?)",
                params![id, t["round"].as_i64(), u, t["done"].as_i64()],
            )?;
            c.execute(
                "INSERT INTO work_log SELECT * FROM missing_log WHERE task=? AND round=?",
                params![id, t["round"].as_i64()],
            )?;
            if !v["after"].is_null() {
                let after = field(v, "after");
                permit(c.query_row(
                    "SELECT EXISTS(SELECT 1 FROM pictures WHERE w=? AND id=? AND u=?)",
                    (w, after, u),
                    |r| r.get(0),
                )?)?;
                c.execute("UPDATE work_log SET facts=json_set(facts,'$.after',?) WHERE task=? AND round=?",params![after,id,t["round"].as_i64()])?;
            }
        }
        "reopen" => {
            permit(!active)?;
            t["assignee"] = V::Null;
            t["done"] = V::Null;
            t["round"] = json!(t["round"].as_i64().unwrap() + 1)
        }
        "delete" => {
            permit(m || t["creator"] == u)?;
        }
        _ => return Err(Error(422, "未知操作")),
    }
    t["updated"] = json!(now());
    t["version"] = json!(t["version"].as_i64().unwrap() + 1);
    let id = if op == "new" {
        c.execute("INSERT INTO tasks(w,body) VALUES(?,'{}')", [w])?;
        c.last_insert_rowid()
    } else {
        id
    };
    t["id"] = json!(id);
    c.execute(
        "UPDATE tasks SET body=?,deleted=? WHERE id=? AND w=?",
        params![t.to_string(), op == "delete", id, w],
    )?;
    activity::record(c, w, u, labels, op, &t)?;
    Ok(json!({"id":id,"version":t["version"]}))
}
fn save_labels(c: &Connection, w: &str, v: &V) -> Result<()> {
    let labels = v["labels"].as_array().ok_or(Error(422, "标签无效"))?;
    require(labels.len() <= 64)?;
    let mut ids = std::collections::HashSet::new();
    let mut names = std::collections::HashSet::new();
    for l in labels {
        let color = field(l, "color");
        let id = field(l, "id");
        let name = field(l, "name");
        require(
            !id.is_empty()
                && id.len() <= 64
                && id.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'-')
                && ids.insert(id)
                && l["id"] == id,
        )?;
        require(
            !name.is_empty()
                && name.chars().count() <= 24
                && names.insert(name.to_lowercase())
                && l["pinned"].is_boolean(),
        )?;
        require(
            l["color"] == color
                && color.len() == 7
                && color.starts_with('#')
                && color[1..].bytes().all(|b| b.is_ascii_hexdigit()),
        )?;
    }
    c.execute(
        "UPDATE spaces SET labels=? WHERE slug=?",
        (v["labels"].to_string(), w),
    )?;
    for mut t in list(c, "SELECT body FROM tasks WHERE w=? AND deleted=0", [w])? {
        let a = t["labels"].as_array_mut().unwrap();
        let n = a.len();
        a.retain(|i| ids.contains(i.as_str().unwrap_or("")));
        if a.len() != n {
            t["version"] = json!(t["version"].as_i64().unwrap() + 1);
            c.execute(
                "UPDATE tasks SET body=? WHERE id=?",
                (t.to_string(), t["id"].as_i64()),
            )?;
        }
    }
    Ok(())
}
pub fn run(c: &Connection, a: &Identity, w: &str, manager: bool, v: &V) -> Result<V> {
    let op = field(v, "op");
    let u = &a.u;
    let (name, raw, rev) = c
        .query_row(
            "SELECT name,labels,revision FROM spaces WHERE slug=?",
            [w],
            |r| {
                Ok((
                    r.get::<_, String>(0)?,
                    r.get::<_, String>(1)?,
                    r.get::<_, i64>(2)?,
                ))
            },
        )
        .optional()?
        .ok_or(Error(404, "工作区不存在"))?;
    let labels: V = serde_json::from_str(&raw).unwrap();
    if matches!(op, "pack" | "previewPack" | "savePack") {
        permit(manager && a.scope.is_none())?;
        if op != "savePack" {
            return awards::admin(c, w, &labels, v, false);
        }
    }
    if matches!(op, "gameJoin" | "gameLeave") {
        return activity::visit(c, a, w, v);
    }
    if op == "history" {
        return activity::history(c, w, v);
    }
    if op == "read" {
        if v["revision"] == rev {
            return Ok(json!({"unchanged":true}));
        }
        let tasks = list(
            c,
            "SELECT body FROM tasks WHERE w=? AND deleted=0 ORDER BY id DESC",
            [w],
        )?;
        let credits = list(
            c,
            "SELECT json_set(facts,'$.user',u,'$.time',stamp,'$.id',task,'$.round',round,
          '$.reactions',(SELECT json_group_array(json_object('user',r.u,'kind',r.kind))
          FROM reactions r WHERE r.task=credits.task AND r.round=credits.round))
          FROM credits JOIN work_log USING(task,round) JOIN tasks ON tasks.id=credits.task
          WHERE tasks.w=? AND deleted=0 ORDER BY stamp DESC, task DESC, round DESC",
            [w],
        )?;
        let mut members=list(c,"SELECT json_object('name',u,'manager',manager,'admin',admin) FROM members JOIN users ON name=u WHERE w=? ORDER BY u",[w])?;
        if !members.iter().any(|m| m["name"] == *u) {
            members.push(json!({"name":u,"manager":1,"admin":1}));
        }
        let milestones=list(c,"SELECT json_object('id',id,'title',title,'time',stamp,'user',u) FROM milestones WHERE w=? ORDER BY stamp DESC,id DESC",[w])?;
        let awards = awards::summary(c, w, &labels, &members, &credits)?;
        return Ok(
            json!({"milestones":milestones,"awards":awards,"name":name,"user":u,"manager":manager,"revision":rev,"labels":labels,"tasks":tasks,"members":members,"credits":credits}),
        );
    }
    let key = field(v, "key");
    require((8..=80).contains(&key.len()))?;
    let hash = digest(&v.to_string());
    if let Some((old, reply)) = c
        .query_row(
            "SELECT hash,reply FROM requests WHERE w=? AND u=? AND key=?",
            params![w, u, key],
            |r| Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?)),
        )
        .optional()?
    {
        require(old == hash)?;
        return Ok(serde_json::from_str(&reply).unwrap());
    }
    let mut result = json!({"ok":true});
    match op {
        "milestone" => {
            let title = field(v, "title");
            let time = v["time"].as_i64().unwrap_or(0);
            require(
                (1..=100).contains(&title.chars().count()) && (1..=now() + 86400).contains(&time),
            )?;
            c.execute(
                "INSERT INTO milestones(w,u,stamp,title) VALUES(?,?,?,?)",
                (w, u, time, title),
            )?;
        }
        "removeMilestone" => {
            permit(
                c.execute(
                    "DELETE FROM milestones WHERE w=? AND id=? AND (u=? OR ?)",
                    params![w, v["id"].as_i64(), u, manager],
                )? == 1,
            )?;
        }
        "react" => {
            let id = v["id"].as_i64();
            let round = v["round"].as_i64();
            let kind = field(v, "kind");
            require(matches!(kind, "感谢" | "救命了" | "漂亮" | ""))?;
            permit(c.query_row("SELECT EXISTS(SELECT 1 FROM credits JOIN tasks ON id=task WHERE w=? AND deleted=0 AND task=? AND round=? AND u!=?)",params![w,id,round,u],|r|r.get(0))?)?;
            if kind.is_empty() {
                c.execute(
                    "DELETE FROM reactions WHERE task=? AND round=? AND u=?",
                    params![id, round, u],
                )?;
            } else {
                c.execute("INSERT INTO reactions VALUES(?,?,?,?) ON CONFLICT(task,round,u) DO UPDATE SET kind=excluded.kind",params![id,round,u,kind])?;
            }
        }
        "profile" => {
            let avatar = field(v, "avatar");
            let signature = field(v, "signature");
            require(avatar.chars().count() <= 2 && signature.chars().count() <= 80)?;
            c.execute("INSERT INTO profiles(w,u,avatar,signature) VALUES(?,?,?,?) ON CONFLICT(w,u) DO UPDATE SET avatar=excluded.avatar,signature=excluded.signature",(w,u,avatar,signature))?;
        }
        "equip" => awards::equip(c, w, u, &labels, field(v, "badge"))?,
        "savePack" => {
            if v["revision"] != rev {
                return Err(Error(409, "工作区已变更，请重新预览"));
            }
            result = awards::admin(c, w, &labels, v, true)?;
        }
        "labels" => {
            if v["revision"] != rev {
                return Err(Error(409, "工作区已变更，请重新编辑标签"));
            }
            save_labels(c, w, v)?;
        }
        "invite" | "remove" | "add" | "role" | "rename" | "destroy" => {
            permit(manager && a.scope.is_none())?;
            let other = field(v, "user");
            match op {
                "invite" => {
                    let code = token();
                    c.execute(
                        "INSERT INTO invites VALUES(?,?,unixepoch()+86400)",
                        (digest(&code), w),
                    )?;
                    result = json!({"code":code});
                }
                "rename" => {
                    let name = field(v, "name");
                    require(!name.is_empty() && name.len() <= 120)?;
                    c.execute("UPDATE spaces SET name=? WHERE slug=?", (name, w))?;
                }
                "destroy" => {
                    permit(a.admin && field(v, "confirm") == w)?;
                    c.execute("DELETE FROM spaces WHERE slug=?", [w])?;
                    return Ok(result);
                }
                "add" => {
                    c.execute("INSERT INTO members(w,u) VALUES(?,?)", (w, other))?;
                }
                _ => {
                    permit(
                        other != u
                            && !c.query_row(
                                "SELECT EXISTS(SELECT 1 FROM users WHERE name=? AND admin=1)",
                                [other],
                                |r| r.get::<_, bool>(0),
                            )?,
                    )?;
                    if op == "role" {
                        c.execute(
                            "UPDATE members SET manager=? WHERE w=? AND u=?",
                            params![v["manager"] == true, w, other],
                        )?;
                    } else {
                        c.execute("DELETE FROM members WHERE w=? AND u=?", (w, other))?;
                        c.execute("DELETE FROM sessions WHERE w=? AND u=?", (w, other))?;
                        c.execute("DELETE FROM pairs WHERE w=? AND u=?", (w, other))?;
                        c.execute("DELETE FROM game_visits WHERE w=? AND u=?", (w, other))?;
                        for task in list(c, "SELECT body FROM tasks WHERE w=? AND deleted=0 AND json_extract(body,'$.assignee')=? AND json_extract(body,'$.done') IS NULL",(w,other))?{
                          activity::record(c,w,u,&labels,"release",&task)?;
                        }
                        c.execute("UPDATE tasks SET body=json_set(body,'$.assignee',NULL,'$.updated',unixepoch(),'$.version',json_extract(body,'$.version')+1) WHERE w=? AND deleted=0 AND json_extract(body,'$.assignee')=? AND json_extract(body,'$.done') IS NULL",(w,other))?;
                    }
                }
            }
        }
        _ => result = update_task(c, w, u, manager, v, &labels)?,
    }
    c.execute("UPDATE spaces SET revision=revision+1 WHERE slug=?", [w])?;
    c.execute("DELETE FROM requests WHERE stamp<unixepoch()-86400", [])?;
    c.execute(
        "INSERT INTO requests VALUES(?,?,?,?,?,unixepoch())",
        params![w, u, key, hash, result.to_string()],
    )?;
    Ok(result)
}
