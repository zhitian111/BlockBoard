export type Point = { x: number; y: number; z: number };
export type Scene = Point & {
  dim: string;
  name?: string;
  target?: Point;
  block?: string;
  pose?: string;
  yaw: number;
  pitch: number;
};
export type Label = {
  id: string;
  name: string;
  color: string;
  pinned: boolean;
};
export type Task = {
  reward?: string;
  id: number;
  title: string;
  description: string;
  labels: string[];
  creator: string;
  assignee: string | null;
  pinned: boolean;
  created: number;
  updated: number;
  version: number;
  done: number | null;
  context: Scene | null;
  screenshot: string | null;
};
export type Credit = Pick<
  Task,
  | "id"
  | "title"
  | "creator"
  | "labels"
  | "context"
  | "created"
  | "reward"
  | "screenshot"
  | "pinned"
> & {
  after?: string;
  reactions: { user: string; kind: string }[];
  user: string;
  time: number;
  round: number;
};
export type Badge = {
  id: string;
  name: string;
  description?: string;
  goal: number;
  metric: string;
  label?: string;
  dim?: string;
  title?: string;
  seconds?: number;
  value: number;
  unlocked: number | null;
  hidden: boolean;
};
type Level = { name: string; min: number };
export type Player = {
  avatar: string;
  signature: string;
  worn: string | null;
  title: string | null;
  user: string;
  level: Level;
  next: Level | null;
  total: number;
  badges: Badge[];
};
export type Board = {
  milestones: { id: number; title: string; time: number; user: string }[];
  awards: { name: string; utcOffset: number; players: Player[] };
  name: string;
  user: string;
  manager: boolean;
  labels: Label[];
  tasks: Task[];
  members: { name: string; manager: number; admin: number }[];
  revision: number;
  credits: Credit[];
};
export const tabs = [
  "全部待办",
  "待认领",
  "进行中",
  "我的任务",
  "我提出的",
  "已完成",
];
export function matches(t: Task, i: number, user: string) {
  if (t.done) return i === 5;
  return [
    true,
    !t.assignee,
    !!t.assignee,
    t.assignee === user,
    t.creator === user,
    false,
  ][i];
}
export function target(c: Scene) {
  return c.target
    ? { x: c.target.x + 0.5, y: c.target.y + 0.5, z: c.target.z + 0.5 }
    : c;
}
export function distance(t: Task, ref: Point & { dim: string }) {
  const c = t.context;
  if (!c || c.dim !== ref.dim) return Infinity;
  const p = target(c);
  return Math.hypot(p.x - ref.x, p.y - ref.y, p.z - ref.z);
}
export const blankPrefs = () => ({
  tab: 0,
  group: "标签",
  order: "最新发布",
  labels: [] as string[],
  by: "",
  owner: "",
  dim: "",
  near: false,
  ref: { dim: "0", x: 0, y: 64, z: 0 },
  hidden: [] as string[],
});
export function sections(
  board: Board,
  p: ReturnType<typeof blankPrefs>,
  query: string,
) {
  const labels = [...board.labels].sort((a, b) => +b.pinned - +a.pinned);
  const groups = new Map<
    string,
    { id: string; title: string; tasks: Task[] }
  >();
  const rows = board.tasks.filter(
    (t) =>
      matches(t, p.tab, board.user) &&
      (!p.by || p.by === t.creator) &&
      (!p.owner || p.owner === t.assignee) &&
      (!p.dim || p.dim === t.context?.dim) &&
      (!p.near || distance(t, p.ref) <= 128) &&
      (!p.labels.length || t.labels.some((l) => p.labels.includes(l))) &&
      [t.title, t.description, t.creator, t.assignee]
        .join(" ")
        .toLowerCase()
        .includes(query.toLowerCase()),
  );
  const rank = (t: Task) => {
    const i = labels.findIndex((l) => t.labels.includes(l.id));
    return i < 0 ? Infinity : i;
  };
  const tier = (t: Task) =>
    t.done ? 2 : t.pinned ? 0 : labels[rank(t)]?.pinned ? 1 : 2;
  const primary = (t: Task) =>
    labels.findIndex(
      (l) =>
        t.labels.includes(l.id) &&
        (!p.labels.length || p.labels.includes(l.id)),
    );
  const category = (t: Task) =>
    ({
      标签: labels[primary(t)]?.name || "未分类",
      发布者: t.creator,
      认领人: t.assignee || "无人认领",
      维度: t.context?.dim || "无位置",
      状态: t.done ? "已完成" : t.assignee ? "进行中" : "待认领",
    })[p.group] || "";
  const order = (t: Task) =>
    ({
      最早发布: t.created,
      最近更新: -t.updated,
      标签优先: rank(t),
      距离最近: distance(t, p.ref),
    })[p.order] ?? -(t.done || t.created);
  const compareGroup = (a: Task, b: Task) =>
    p.group === "标签"
      ? (primary(a) < 0 ? 999 : primary(a)) -
        (primary(b) < 0 ? 999 : primary(b))
      : category(a).localeCompare(category(b), "zh");
  rows.sort(
    (a, b) =>
      tier(a) - tier(b) ||
      compareGroup(a, b) ||
      order(a) - order(b) ||
      b.id - a.id,
  );
  for (const t of rows) {
    const title =
      [["单独置顶", "标签置顶", ""][tier(t)], category(t)]
        .filter(Boolean)
        .join(" / ") || tabs[p.tab];
    const id = p.group + ":" + tier(t) + ":" + category(t);
    if (!groups.has(id)) groups.set(id, { id, title, tasks: [] });
    groups.get(id)!.tasks.push(t);
  }
  return [...groups.values()];
}
