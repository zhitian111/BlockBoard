use super::*;
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};

#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields, rename_all = "camelCase")]
struct Pack {
    version: u8,
    name: String,
    utc_offset: i32,
    levels: Vec<Level>,
    achievements: Vec<Rule>,
}
#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields)]
struct Level {
    name: String,
    min: u32,
}
#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields, rename_all = "camelCase")]
struct Rule {
    id: String,
    name: String,
    metric: Metric,
    goal: u32,
    #[serde(default, skip_serializing_if = "String::is_empty")]
    title: String,
    #[serde(default, skip_serializing_if = "String::is_empty")]
    description: String,
    #[serde(default)]
    hidden: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    label: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    label_id: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    dim: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    seconds: Option<i64>,
}
#[derive(Deserialize, Serialize, Copy, Clone)]
#[serde(rename_all = "lowercase")]
enum Metric {
    Total,
    Help,
    Days,
    Fast,
    Old,
    Night,
    Repeat,
    Dimensions,
    Pinned,
    Photo,
    Daily,
    Labels,
}

fn load(c: &Connection, w: &str, labels: &V) -> Result<Pack> {
    let s = c
        .query_row("SELECT body FROM rulepacks WHERE w=?", [w], |r| {
            r.get::<_, String>(0)
        })
        .optional()?;
    let mut p: Pack = serde_json::from_str(
        s.as_deref()
            .unwrap_or(include_str!("../../packs/default.json")),
    )
    .map_err(|_| Error(500, "无法读取成就包"))?;
    for rule in &mut p.achievements {
        if let Some(id) = &rule.label_id {
            if let Some(l) = labels.as_array().unwrap().iter().find(|l| l["id"] == *id) {
                rule.label = Some(field(l, "name").to_owned())
            }
        }
    }
    Ok(p)
}
fn validate(raw: &str, labels: &V, prior: &Pack) -> std::result::Result<Pack, String> {
    let mut p: Pack = serde_json::from_str(raw).map_err(|e| e.to_string())?;
    let valid = |s: &str, n| !s.trim().is_empty() && s.trim() == s && s.chars().count() <= n;
    if p.version != 1
        || !valid(&p.name, 40)
        || !(-12..=14).contains(&p.utc_offset)
        || !(1..=64).contains(&p.levels.len())
        || p.achievements.len() > 300
    {
        return Err(
            "需要 version 1、1–40 字包名、UTC 偏移 -12 至 14、1–64 个等级和最多 300 项成就".into(),
        );
    }
    let mut names = HashSet::new();
    for (i, l) in p.levels.iter().enumerate() {
        if !valid(&l.name, 24)
            || !names.insert(&l.name)
            || if i == 0 {
                l.min != 0
            } else {
                p.levels[i - 1].min >= l.min
            }
        {
            return Err(format!(
                "等级 {} 名称无效或重复，门槛必须从 0 严格递增",
                i + 1
            ));
        }
    }
    let mut ids = HashSet::new();
    for (i, r) in p.achievements.iter_mut().enumerate() {
        let err = |e: &str| format!("第 {} 项 · {} · {}", i + 1, r.name, e);
        if !valid(&r.id, 48)
            || !r
                .id
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || b"-_".contains(&b))
            || !ids.insert(&r.id)
        {
            return Err(err("id 只能用英文、数字、- 和 _，长度 1–48 且不可重复"));
        }
        if !valid(&r.name, 40)
            || r.title.chars().count() > 24
            || r.description.chars().count() > 160
            || r.goal == 0
            || r.dim.as_deref().is_some_and(|s| !valid(s, 128))
        {
            return Err(err("检查名称、称号、说明、维度或正整数目标"));
        }
        if matches!(r.metric, Metric::Fast | Metric::Old) != r.seconds.is_some()
            || r.seconds.is_some_and(|n| n < 1)
        {
            return Err(err("只有 fast 和 old 需要填写正整数 seconds"));
        }
        r.label_id = if let Some(label) = &r.label {
            let binding = labels
                .as_array()
                .unwrap()
                .iter()
                .find(|l| field(l, "name") == label)
                .map(|l| field(l, "id").to_owned())
                .or_else(|| {
                    prior
                        .achievements
                        .iter()
                        .find(|old| old.label == r.label && old.id == r.id)
                        .and_then(|old| old.label_id.clone())
                });
            Some(
                binding
                    .ok_or_else(|| err(&format!("没有标签「{label}」，先创建标签或修改文件")))?,
            )
        } else {
            None
        };
    }
    Ok(p)
}

pub fn admin(c: &Connection, w: &str, labels: &V, v: &V, save: bool) -> Result<V> {
    let old = load(c, w, labels)?;
    if field(v, "op") == "pack" {
        return Ok(json!({"pack":old}));
    }
    let pack = match validate(field(v, "source"), labels, &old) {
        Ok(p) => p,
        Err(message) if !save => return Ok(json!({"problem":message})),
        Err(_) => return Err(Error(422, "请先校验成就包")),
    };
    if save {
        c.execute(
            "INSERT INTO rulepacks VALUES(?,?) ON CONFLICT(w) DO UPDATE SET body=excluded.body",
            (w, json!(pack).to_string()),
        )?;
    }
    Ok(
        json!({"ok":true,"name":pack.name,"count":pack.achievements.len(),"levels":pack.levels.len()}),
    )
}

// Credits are newest first. Record when the goal was first reached, even on retroactive import.
fn progress(rule: &Rule, rows: &[&V], offset: i32) -> V {
    use Metric::*;
    let mut seen = HashSet::new();
    let mut days = HashMap::new();
    let mut n = 0;
    let mut at = None;
    for c in rows.iter().rev() {
        let tags = c["labels"].as_array().unwrap();
        let dim = field(&c["context"], "dim");
        if rule
            .label_id
            .as_ref()
            .is_some_and(|id| !tags.iter().any(|t| t == id))
            || rule.dim.as_ref().is_some_and(|d| d != dim)
        {
            continue;
        }
        let time = c["time"].as_i64().unwrap();
        let age = time - c["created"].as_i64().unwrap();
        let local = time + i64::from(offset) * 3600;
        let day = local.div_euclid(86400);
        let matched = match rule.metric {
            Total => true,
            Help => c["creator"] != c["user"],
            Fast => c["round"] == 1 && age <= rule.seconds.unwrap(),
            Old => age >= rule.seconds.unwrap(),
            Night => local.rem_euclid(86400) < 5 * 3600,
            Repeat => c["round"] != 1,
            Pinned => c["pinned"] == true,
            Photo => c["screenshot"].is_string(),
            Days => seen.insert(json!(day)),
            Dimensions => !dim.is_empty() && seen.insert(json!(dim)),
            Labels => {
                seen.extend(tags.iter().cloned());
                n = seen.len() as u32;
                false
            }
            Daily => {
                let count = days.entry(day).or_insert(0);
                *count += 1;
                n = n.max(*count);
                false
            }
        };
        if matched {
            n += 1
        }
        if n >= rule.goal && at.is_none() {
            at = Some(time)
        }
    }
    if rule.hidden && at.is_none() {
        return json!({"hidden":true});
    }
    let mut a = json!(rule);
    a["value"] = json!(n);
    a["unlocked"] = json!(at);
    a
}

pub fn summary(c: &Connection, w: &str, labels: &V, members: &[V], credits: &[V]) -> Result<V> {
    let pack = load(c, w, labels)?;
    let mut players = Vec::new();
    for member in members {
        let user = field(member, "name");
        let rows: Vec<_> = credits.iter().filter(|x| x["user"] == user).collect();
        let index = pack
            .levels
            .partition_point(|level| level.min <= rows.len() as u32);
        let badges: Vec<_> = pack
            .achievements
            .iter()
            .map(|r| progress(r, &rows, pack.utc_offset))
            .collect();
        let (avatar, signature, badge) = c
            .query_row(
                "SELECT avatar,signature,badge FROM profiles WHERE w=? AND u=?",
                (w, user),
                |r| {
                    Ok((
                        r.get::<_, String>(0)?,
                        r.get::<_, String>(1)?,
                        r.get::<_, String>(2)?,
                    ))
                },
            )
            .optional()?
            .unwrap_or_default();
        let worn = badges
            .iter()
            .find(|b| b["id"] == badge && b["unlocked"].is_number() && b["title"].is_string());
        players.push(json!({"avatar":avatar,"signature":signature,"worn":worn.map(|b|&b["id"]),"title":worn.map(|b|&b["title"]),"user":user,"badges":badges,"total":rows.len(),"level":pack.levels[index-1],"next":pack.levels.get(index)}));
    }
    Ok(json!({"name":pack.name,"utcOffset":pack.utc_offset,"players":players}))
}

fn earned_title(
    c: &Connection,
    w: &str,
    user: &str,
    labels: &V,
    badge: &str,
) -> Result<Option<String>> {
    if badge.is_empty() {
        return Ok(None);
    }
    let pack = load(c, w, labels)?;
    let Some(rule) = pack
        .achievements
        .iter()
        .find(|r| r.id == badge && !r.title.is_empty())
    else {
        return Ok(None);
    };
    let credits=list(c,"SELECT json_set(facts,'$.user',u,'$.time',stamp,'$.round',round) FROM credits JOIN work_log USING(task,round) JOIN tasks ON tasks.id=credits.task WHERE tasks.w=? AND deleted=0 AND u=? ORDER BY stamp DESC,task DESC,round DESC",(w,user))?;
    Ok(
        progress(rule, &credits.iter().collect::<Vec<_>>(), pack.utc_offset)["unlocked"]
            .is_number()
            .then(|| rule.title.clone()),
    )
}
pub fn worn_title(c: &Connection, w: &str, user: &str, labels: &V) -> Result<String> {
    let badge: String = c
        .query_row(
            "SELECT badge FROM profiles WHERE w=? AND u=?",
            (w, user),
            |r| r.get(0),
        )
        .optional()?
        .unwrap_or_default();
    Ok(earned_title(c, w, user, labels, &badge)?.unwrap_or_default())
}
pub fn equip(c: &Connection, w: &str, user: &str, labels: &V, badge: &str) -> Result<()> {
    if !badge.is_empty() {
        permit(earned_title(c, w, user, labels, badge)?.is_some())?;
    }
    c.execute("INSERT INTO profiles(w,u,badge) VALUES(?,?,?) ON CONFLICT(w,u) DO UPDATE SET badge=excluded.badge",(w,user,badge))?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn gtnh_pack_and_filters() {
        let tags = json!([
            "进度推进",
            "产能提升",
            "电力扩建",
            "原料需求",
            "基地美化",
            "故障修复",
            "性能优化"
        ]);
        let labels = V::Array(
            tags.as_array()
                .unwrap()
                .iter()
                .enumerate()
                .map(|(i, t)| json!({"name":t,"id":i.to_string()}))
                .collect(),
        );
        let base: Pack = serde_json::from_str(include_str!("../../packs/default.json")).unwrap();
        let p = validate(include_str!("../../packs/gtnh.json"), &labels, &base).unwrap();
        assert_eq!(p.achievements.len(), 37);
        let row = |time, round| json!({"round":round,"labels":["2","3"],"time":time,"created":57500,"creator":"A","user":"B","context":{"dim":"0"}});
        let data = [row(58000, 2), row(57600, 1), row(57599, 1)];
        let rows: Vec<_> = data.iter().collect();
        let check = |id: &str| {
            progress(
                p.achievements.iter().find(|r| r.id == id).unwrap(),
                &rows,
                p.utc_offset,
            )
        };
        assert_eq!(check("days")["value"], 2);
        assert_eq!(check("day5")["value"], 2);
        assert_eq!(check("again")["unlocked"], 58000);
        assert_eq!(check("fast")["value"], 2);
        assert_eq!(check("night"), json!({"hidden":true}));
        assert_eq!(check("help")["unlocked"], 57599);
        assert_eq!(check("gt-2-0")["value"], 3);
        assert_eq!(check("gt-1-0")["value"], 0);
        assert_eq!(check("all")["value"], 2);
    }
    #[test]
    fn legacy_database_backfills_once() {
        let db = Connection::open_in_memory().unwrap();
        let schema = include_str!("schema.sql");
        db.execute_batch(schema.split("-- Capture").next().unwrap())
            .unwrap();
        db.execute_batch("INSERT INTO users VALUES('u','',0);
 INSERT INTO spaces(slug,name) VALUES('s','Space');
 INSERT INTO tasks(w,body) VALUES('s','{\"title\":\"old\",\"creator\":\"u\",\"labels\":[\"x\"],\"created\":25}');
 INSERT INTO credits VALUES(1,1,'u',50);").unwrap();
        db.execute_batch(schema).unwrap();
        db.execute_batch("UPDATE tasks SET body=json_set(body,'$.title','new')")
            .unwrap();
        db.execute_batch(schema).unwrap();
        let rows = list(&db, "SELECT facts FROM work_log", []).unwrap();
        assert_eq!(rows.len(), 1);
        assert_eq!(rows[0]["title"], "old");
        assert_eq!(rows[0]["labels"], json!(["x"]));
    }
}
