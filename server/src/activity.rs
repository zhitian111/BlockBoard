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
