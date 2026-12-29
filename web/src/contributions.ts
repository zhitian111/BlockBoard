import type { Badge, Board, Credit } from "./board";
export const dateKey = (seconds: number, offset: number) =>
  new Date((seconds + offset * 3600) * 1000).toISOString().slice(0, 10);
export function countBy<T>(rows: T[], key: (row: T) => string) {
  const m = new Map<string, number>();
  for (const c of rows) {
    const k = key(c);
    if (k) m.set(k, (m.get(k) || 0) + 1);
  }
  return [...m].sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0], "zh"));
}
export const areas = (data: Board, rows: Credit[]) =>
  countBy(
    rows.flatMap((c) => c.labels),
    (id) => data.labels.find((l) => l.id === id)?.name || "",
  );
export function ruleText(b: Badge) {
  const names: Record<string, string> = {
    total: "完成任务",
    help: "替队友完成",
    days: "活跃天数",
    fast: "首轮用时 ≤ " + b.seconds + " 秒",
    old: "发布已满 " + b.seconds + " 秒",
    night: "凌晨 0–5 点完工",
    repeat: "重开后完工",
    dimensions: "涉及维度数",
    pinned: "完成置顶任务",
    photo: "带现场图",
    daily: "单日最高",
    labels: "涉及标签数",
  };
  return [b.label, b.dim && "DIM " + b.dim, names[b.metric]]
    .filter(Boolean)
    .join(" · ");
}
export function notice(prev: Board, now: Board) {
  const mine = (d: Board) => d.awards.players.find((p) => p.user === d.user);
  const a = mine(prev),
    b = mine(now);
  if (!a || !b || a.total >= b.total) return "";
  const old = new Set(a.badges.filter((v) => v.unlocked).map((v) => v.id));
  const news = b.badges.filter((v) => v.unlocked && !old.has(v.id));
  return [
    a.level.name !== b.level.name && "晋升 " + b.level.name,
    news.length && "解锁 " + news.map((v) => v.name).join("、"),
  ]
    .filter(Boolean)
    .join(" · ");
}
