<script setup lang="ts">
import Compare from "./Compare.vue";
import Hub from "./Hub.vue";
import { notice } from "./contributions";
import PackEditor from "./PackEditor.vue";
import { computed, ref, watch, onMounted } from "vue";
import {
  type Task,
  type Label,
  type Board,
  blankPrefs,
  matches,
  tabs,
  sections,
  target,
  distance,
} from "./board";
const location = window.location;
const crypto = window.crypto;
function removeMember(user: string) {
  if (confirm("移除 " + user + "？")) settings("remove", { user });
}
function destroy() {
  if (prompt("永久删除所有任务和图片。请输入工作区标识 " + slug) === slug)
    settings("destroy", { confirm: slug });
}
const slug = location.pathname.split("/")[2] || "";
const params = new URLSearchParams(location.search);
const code = ref(location.hash.slice(1)),
  pair = ref(params.get("pair") || "");
const username = ref(""),
  password = ref(""),
  register = ref(!!code.value);
const me = ref<{
  user: string;
  admin: boolean;
  spaces: { slug: string; name: string }[];
}>();
const data = ref<Board>();
const p = ref(blankPrefs()),
  q = ref(""),
  error = ref(""),
  note = ref(""),
  offline = ref(false),
  loading = ref(true),
  pending = ref(false);
const fromHub = ref(false);
const dialog = ref(""),
  sel = ref(0),
  draft = ref<Partial<Task> & { claim?: boolean }>({}),
  file = ref<File>(),
  preview = ref("");
const labels = ref<Label[]>([]),
  revision = ref(0),
  invite = ref(""),
  name = ref(""),
  addr = ref(""),
  filter = ref(false),
  person = ref("");
const task = computed(() => data.value?.tasks.find((t) => t.id === sel.value));
const groups = computed(() =>
  data.value ? sections(data.value, p.value, q.value) : [],
);
const key = () => me.value?.user + "@" + slug;
const fmt = (n: number) =>
  new Date(n * 1000).toLocaleString("zh-CN", {
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
const img = (id: string, size = "full") =>
  "/image/" + slug + "/" + id + "/" + size;
function show(s: string) {
  note.value = s;
  setTimeout(() => {
    if (note.value === s) note.value = "";
  }, 3200);
}
function reset() {
  fromHub.value = false;
  dialog.value = "";
  error.value = "";
  if (preview.value) URL.revokeObjectURL(preview.value);
  preview.value = "";
  file.value = undefined;
}
function edit(t?: Task, tag?: string) {
  reset();
  draft.value = t
    ? JSON.parse(JSON.stringify(t))
    : {
        title: "",
        description: "",
        labels: tag ? [tag] : [],
        pinned: false,
        screenshot: null,
        context: null,
      };
  dialog.value = "编辑";
}
function details(t: Task) {
  const back = dialog.value === "贡献";
  reset();
  fromHub.value = back;
  sel.value = t.id;
  dialog.value = "详情";
}
function manage() {
  labels.value = JSON.parse(JSON.stringify(data.value!.labels));
  revision.value = data.value!.revision;
  dialog.value = "标签";
}
function swap(i: number, j: number) {
  labels.value.splice(j, 0, labels.value.splice(i, 1)[0]);
}
function toggle(a: string[], s: string) {
  if (a.includes(s)) a.splice(a.indexOf(s), 1);
  else a.push(s);
}
async function request(path: string, body: object | File = {}) {
  const res = await fetch(body instanceof File ? path : "/api/v1/" + path, {
    method: "POST",
    headers: { "X-BlockBoard": "1" },
    body: body instanceof File ? body : JSON.stringify(body),
    signal: AbortSignal.timeout(15000),
  });
  if (!res.ok) {
    if (res.status === 401) {
      me.value = undefined;
      data.value = undefined;
      reset();
    }
    if (
      res.status === 403 &&
      path.startsWith("w/") &&
      (body as any).op === "read"
    ) {
      data.value = undefined;
      reset();
    }
    throw new Error(
      (await res.json().catch(() => ({}))).error || "请求失败 " + res.status,
    );
  }
  return res.json();
}
async function run(fn: () => Promise<unknown>) {
  if (pending.value) return;
  pending.value = true;
  error.value = "";
  try {
    await fn();
  } catch (e) {
    error.value = (e as Error).message;
  } finally {
    pending.value = false;
  }
}
async function refresh() {
  if (!slug || !me.value) return;
  const user = me.value;
  const r = await request("w/" + slug, {
    op: "read",
    revision: data.value?.revision,
  });
  if (me.value !== user) return;
  if (!r.unchanged && r.revision >= (data.value?.revision || 0)) {
    if (data.value) {
      const text = notice(data.value, r);
      if (text) show(text);
    }
    data.value = r;
    p.value.labels = p.value.labels.filter((id) =>
      data.value!.labels.some((l) => l.id === id),
    );
  }
  offline.value = false;
}
async function init() {
  me.value = await request("me");
  p.value = {
    ...blankPrefs(),
    ...JSON.parse(localStorage.getItem(key()) || "{}"),
  };
  if (code.value) {
    dialog.value = "邀请";
    return;
  }
  await refresh();
  if (pair.value) dialog.value = "授权";
  else if (params.get("view") === "credits" && data.value)
    dialog.value = "贡献";
}
function auth() {
  run(async () => {
    await request(register.value ? "register" : "login", {
      user: username.value,
      password: password.value,
      code: code.value,
    });
    password.value = "";
    if (register.value) {
      code.value = "";
      history.replaceState({}, "", location.pathname);
    }
    await init();
  });
}
function create() {
  run(async () => {
    await request("create", { name: name.value, slug: addr.value });
    location.href = "/w/" + addr.value;
  });
}
function approve(ok: boolean) {
  run(async () => {
    await request(ok ? "approve" : "deny", { slug, code: pair.value });
    pair.value = "";
    history.replaceState({}, "", location.pathname);
    reset();
    show(ok ? "已授权，请返回游戏" : "已拒绝");
  });
}
async function send(op: string, body: object = {}) {
  return request("w/" + slug, { ...body, op, key: crypto.randomUUID() });
}
function action(op: string, t: Task, extra: object = {}) {
  if (op === "delete" && !confirm("删除此任务和对应贡献记录？")) return;
  run(async () => {
    await send(op, { id: t.id, version: t.version, ...extra });
    reset();
    await refresh();
  });
}
function settings(op: string, extra: object = {}) {
  run(async () => {
    const r = await send(op, extra);
    if (op === "destroy") {
      location.href = "/";
      return;
    }
    if (op === "invite")
      invite.value = location.origin + "/w/" + slug + "#" + r.code;
    if (op === "labels") reset();
    await refresh();
    show("已更新");
  });
}
function finish(t: Task) {
  const shot = file.value;
  if (!shot) {
    action("complete", t);
    return;
  }
  run(async () => {
    const after = (await request("/image/" + slug, shot)).id;
    await send("complete", { id: t.id, version: t.version, after });
    reset();
    await refresh();
  });
}
function save() {
  run(async () => {
    const d = draft.value;
    if (file.value)
      d.screenshot = (await request("/image/" + slug, file.value)).id;
    await send(d.id ? "edit" : "new", d);
    reset();
    await refresh();
    show("任务已保存");
  });
}
function attach(e: Event) {
  const f = (e.target as HTMLInputElement).files?.[0];
  file.value = undefined;
  if (preview.value) URL.revokeObjectURL(preview.value);
  preview.value = "";
  if (!f) return;
  if (f.size > 5242880) {
    error.value = "图片不能超过 5 MiB";
    return;
  }
  file.value = f;
  preview.value = URL.createObjectURL(f);
}
function copy(text: string) {
  navigator.clipboard.writeText(text).then(
    () => show("已复制"),
    () => prompt("复制内容", text),
  );
}
function groupLabel(t: Task) {
  return p.value.group === "标签"
    ? [...data.value!.labels]
        .sort((a, b) => +b.pinned - +a.pinned)
        .find(
          (l) =>
            t.labels.includes(l.id) &&
            (!p.value.labels.length || p.value.labels.includes(l.id)),
        )?.id
    : undefined;
}
watch(
  p,
  () => {
    if (me.value) localStorage.setItem(key(), JSON.stringify(p.value));
  },
  { deep: true },
);
onMounted(async () => {
  try {
    await init();
  } catch (e) {
    if (me.value) error.value = (e as Error).message;
  } finally {
    loading.value = false;
  }
  setInterval(() => {
    if (!document.hidden && data.value && !pending.value)
      refresh().catch(() => (offline.value = true));
  }, 5000);
  window.addEventListener("keydown", (e) => {
    if (e.key === "Escape" && !pending.value) reset();
  });
});
</script>
<template>
  <div class="toast" v-if="error || note" @click="error = note = ''">
    {{ error || note }}　×
  </div>
  <main v-if="loading" class="center">正在打开工作区…</main>
  <main v-else-if="!me" class="center">
    <form @submit.prevent="auth" class="card auth">
      <div class="brand"><i></i>BlockBoard</div>
      <h1>{{ register ? "接受邀请" : "登录工作区" }}</h1>
      <p>{{ slug || "多人协作任务池" }} {{ pair ? " · 游戏设备授权" : "" }}</p>
      <label
        >用户名<input
          required
          v-model.trim="username"
          autocomplete="username"
          maxlength="32"
      /></label>
      <label
        >密码<input
          required
          v-model="password"
          type="password"
          :autocomplete="register ? 'new-password' : 'current-password'"
          placeholder="至少 10 个字符"
          minlength="10"
      /></label>
      <button class="primary" :disabled="pending">
        {{ register ? "注册并加入" : "登录" }}
      </button>
      <button type="button" v-if="code" @click="register = !register">
        {{ register ? "使用已有账号" : "创建账号" }}
      </button>
    </form>
  </main>
  <template v-else>
    <header>
      <a href="/" class="brand"><i></i>BlockBoard</a
      ><a href="/" class="space">{{ data?.name || "工作区" }}</a
      ><span class="grow"></span
      ><small v-if="offline">连接中断 · 数据可能已过期</small
      ><small>{{ me.user }}</small
      ><button
        @click="
          run(async () => {
            await request('logout');
            location.href = '/';
          })
        "
      >
        退出
      </button>
    </header>
    <main v-if="!data" class="home">
      <h1>工作区</h1>
      <p v-if="slug && !code">请检查工作区地址，或联系管理员获取邀请链接。</p>
      <a
        class="card row"
        v-for="w in me.spaces"
        :href="'/w/' + w.slug"
        :key="w.slug"
        ><strong>{{ w.name }}</strong
        ><span class="grow"></span>/w/{{ w.slug }}　→</a
      >
      <form v-if="me.admin" @submit.prevent="create" class="card">
        <h2>新建工作区</h2>
        <label
          >名称<input required v-model.trim="name" placeholder="GTNH 生存服"
        /></label>
        <label
          >地址标识<input
            required
            pattern="[a-zA-Z0-9_-]{1,48}"
            v-model.trim="addr"
            placeholder="gtnh"
        /></label>
        <button class="primary">创建工作区</button>
      </form>
      <button
        @click="
          run(async () => {
            await request('revoke');
            show('设备授权已撤销');
          })
        "
      >
        撤销我的全部游戏设备授权
      </button>
    </main>
    <main v-else class="layout">
      <aside>
        <div class="nav">
          <button
            v-for="(tab, i) in tabs"
            :class="{ active: p.tab === i }"
            @click="p.tab = i"
            :key="tab"
          >
            {{ tab
            }}<small>{{
              data.tasks.filter((t) => matches(t, i, me!.user)).length
            }}</small>
          </button>
        </div>
        <h4>标签 <button @click="manage">管理</button></h4>
        <div class="nav">
          <button
            v-for="l in data.labels"
            :key="l.id"
            :class="{ active: p.labels.includes(l.id) }"
            @click="toggle(p.labels, l.id)"
          >
            <b :style="{ background: l.color }"></b>{{ l.name }}
            {{ l.pinned ? "↑" : "" }}
          </button>
        </div>
        <hr />
        <button @click="dialog = '贡献'">贡献</button
        ><button
          @click="
            dialog = '设置';
            name = data.name;
          "
        >
          工作区设置
        </button>
      </aside>
      <section class="pool">
        <div class="row">
          <h1>{{ tabs[p.tab] }}</h1>
          <span class="grow"></span
          ><button class="primary" @click="edit(undefined, p.labels[0])">
            ＋ 新建任务
          </button>
        </div>
        <div class="tools">
          <input
            class="grow"
            v-model="q"
            placeholder="搜索任务或玩家…"
            type="search"
          />
          <select v-model="p.group" aria-label="分组">
            <option
              v-for="g in [
                '不分组',
                '标签',
                '发布者',
                '认领人',
                '维度',
                '状态',
              ]"
              :value="g"
            >
              {{ g === "不分组" ? g : "按" + g + "分组" }}
            </option>
          </select>
          <select v-model="p.order" aria-label="排序">
            <option
              v-for="o in [
                '最新发布',
                '最早发布',
                '最近更新',
                '标签优先',
                '距离最近',
              ]"
            >
              {{ o }}
            </option>
          </select>
          <button @click="filter = !filter">筛选</button
          ><button
            @click="
              p = blankPrefs();
              q = '';
            "
          >
            重置
          </button>
        </div>
        <div v-if="filter" class="tools">
          <select v-model="p.by">
            <option value="">全部发布者</option>
            <option v-for="m in data.members">{{ m.name }}</option>
          </select>
          <select v-model="p.owner">
            <option value="">全部认领人</option>
            <option v-for="m in data.members">{{ m.name }}</option>
          </select>
          <input v-model="p.dim" placeholder="维度 ID" /><label
            ><input type="checkbox" v-model="p.near" />附近 128 格</label
          >
        </div>
        <div class="tools" v-if="p.near || p.order === '距离最近'">
          参照位置<input v-model="p.ref.dim" placeholder="维度" /><input
            type="number"
            v-for="k in ['x', 'y', 'z'] as const"
            v-model.number="p.ref[k]"
            :placeholder="k"
          />
        </div>
        <div class="empty" v-if="!groups.length">
          <strong>这里还没有任务</strong>
          <p>随手记下遇到的问题，队友上线就能看到。</p>
          <button @click="edit(undefined, p.labels[0])">写下第一条</button>
        </div>
        <section class="group" v-for="g in groups" :key="g.id">
          <div class="row">
            <button class="heading" @click="toggle(p.hidden, g.id)">
              {{ p.hidden.includes(g.id) ? "▸" : "▾" }}　{{
                g.title
              }}　<small>{{ g.tasks.length }}</small></button
            ><span class="grow"></span
            ><button @click="edit(undefined, groupLabel(g.tasks[0]))">
              ＋
            </button>
          </div>
          <div class="tasks" v-if="!p.hidden.includes(g.id)">
            <article v-for="t in g.tasks" :key="t.id" @click="details(t)">
              <button
                class="check"
                :title="t.done ? '重开' : '完成'"
                :disabled="!t.done && !!t.assignee && t.assignee !== me.user"
                @click.stop="action(t.done ? 'reopen' : 'complete', t)"
              >
                {{ t.done ? "✓" : "" }}
              </button>
              <div class="grow">
                <strong :class="{ done: t.done }"
                  >{{ t.pinned ? "★ " : "" }}{{ t.title }}</strong
                >
                <div class="meta">
                  <span v-if="t.reward">赏 · {{ t.reward }}　</span>#{{
                    t.id
                  }}
                  · {{ t.creator }} · {{ fmt(t.done || t.created) }}
                  <span v-if="t.context">DIM {{ t.context.dim }}</span
                  ><span
                    v-if="
                      p.order === '距离最近' && isFinite(distance(t, p.ref))
                    "
                    >{{ Math.round(distance(t, p.ref)) }} m</span
                  >
                </div>
                <span
                  v-for="l in data.labels.filter((l) =>
                    t.labels.includes(l.id),
                  )"
                  :style="{ '--tag': l.color }"
                  class="tag"
                  >{{ l.name }}</span
                >
              </div>
              <img
                v-if="t.screenshot"
                class="thumb"
                :src="img(t.screenshot, 'thumb')"
                loading="lazy"
                alt="现场"
              />
              <button v-if="!t.assignee" @click.stop="action('claim', t)">
                认领
              </button>
              <small v-else
                >{{ t.assignee }} · {{ t.done ? "已完成" : "进行中" }}</small
              >
            </article>
          </div>
        </section>
      </section>
    </main>
    <div v-if="dialog" class="overlay" @click.self="!pending && reset()">
      <div class="card modal" role="dialog">
        <div class="row">
          <h2>
            {{
              dialog === "编辑" ? (draft.id ? "编辑任务" : "新建任务") : dialog
            }}
          </h2>
          <span class="grow"></span><button @click="reset">关闭</button>
        </div>
        <template v-if="dialog === '邀请'">
          <p>使用 {{ me.user }} 加入 {{ slug }}？</p>
          <button
            class="primary"
            @click="
              run(async () => {
                await request('join', { code });
                location.href = location.pathname;
              })
            "
          >
            接受邀请
          </button></template
        >
        <template v-if="dialog === '授权'">
          <h3>{{ data?.name }} · {{ pair }}</h3>
          <p>请核对游戏内显示的授权码。仅确认你本人发起的绑定。</p>
          <button class="primary" @click="approve(true)">授权此设备</button
          ><button @click="approve(false)">拒绝</button></template
        >
        <template v-if="data">
          <template v-if="dialog === '详情' && task">
            <button
              v-if="fromHub"
              @click="
                reset();
                dialog = '贡献';
              "
            >
              ← 返回贡献页
            </button>
            <h2>{{ task.title }}</h2>
            <p>{{ task.description }}</p>
            <strong v-if="task.reward"
              >悬赏 · {{ task.reward }}（由发布者兑现）</strong
            >
            <p>
              {{ task.creator }} 发布于 {{ fmt(task.created) }} ·
              {{ task.assignee || "待认领" }} {{ task.done ? "已完成" : "" }}
            </p>
            <a
              v-if="task.screenshot"
              :href="img(task.screenshot)"
              target="_blank"
              ><img :src="img(task.screenshot)" class="photo"
            /></a>
            <template
              v-for="c in data.credits.filter(
                (c) => c.id === task?.id && c.after,
              )"
            >
              <p>第 {{ c.round }} 轮 · {{ c.user }}</p>
              <Compare
                :before="c.screenshot ? img(c.screenshot) : null"
                :after="img(c.after!)"
              />
            </template>
            <label
              v-if="!task.done && (!task.assignee || task.assignee === me.user)"
              >附上完工照（可选）<input
                type="file"
                accept="image/png,image/jpeg"
                @change="attach" /><img
                v-if="preview"
                class="photo"
                :src="preview"
            /></label>
            <div class="location" v-if="task.context">
              <strong
                >DIM {{ task.context.dim }}　{{ task.context.block }}</strong
              >
              <p>
                位置 {{ task.context.x.toFixed(2) }} /
                {{ task.context.y.toFixed(2) }} /
                {{ task.context.z.toFixed(2) }}　{{ task.context.pose
                }}<br />视角 {{ task.context.yaw.toFixed(1) }}° /
                {{ task.context.pitch.toFixed(1) }}°
              </p>
              <button
                @click="
                  copy(
                    ['x', 'y', 'z']
                      .map((k) =>
                        Math.floor(
                          target(task!.context!)[k as 'x' | 'y' | 'z'],
                        ),
                      )
                      .join(' '),
                  )
                "
              >
                复制目标坐标
              </button>
            </div>
            <div class="tools">
              <button v-if="task.done" @click="action('reopen', task)">
                重新打开
              </button>
              <template v-else>
                <button v-if="!task.assignee" @click="action('claim', task)">
                  认领
                </button>
                <button
                  v-else-if="task.assignee === me.user"
                  @click="action('unclaim', task)"
                >
                  放弃
                </button>
                <button
                  v-else-if="data.manager"
                  @click="action('release', task)"
                >
                  解除认领
                </button>
                <button
                  class="primary"
                  v-if="!task.assignee || task.assignee === me.user"
                  @click="finish(task)"
                >
                  完成
                </button></template
              >
              <button @click="edit(task)">编辑</button
              ><button @click="action('edit', task, { pinned: !task.pinned })">
                {{ task.pinned ? "取消置顶" : "置顶" }}
              </button>
              <button
                class="danger"
                v-if="data.manager || task.creator === me.user"
                @click="action('delete', task)"
              >
                删除
              </button>
            </div>
          </template>
          <form v-if="dialog === '编辑'" @submit.prevent="save">
            <label
              >任务标题<input
                required
                autofocus
                maxlength="120"
                v-model.trim="draft.title"
                placeholder="有什么要做的？"
            /></label>
            <label
              v-if="
                !draft.id ||
                (draft.creator === data.user && !draft.assignee && !draft.done)
              "
              >悬赏（可选，发布者自行兑现）<input
                maxlength="80"
                v-model.trim="draft.reward"
                placeholder="例如 一组铱锭"
            /></label>
            <label
              >描述<textarea
                v-model="draft.description"
                maxlength="4000"
                rows="3"
              ></textarea>
            </label>
            <div class="tools">
              <label v-for="l in data.labels"
                ><input
                  type="checkbox"
                  :value="l.id"
                  v-model="draft.labels"
                />{{ l.name }}</label
              >
            </div>
            <label
              ><input type="checkbox" v-model="draft.pinned" />置顶任务</label
            >
            <label v-if="!draft.id"
              ><input type="checkbox" v-model="draft.claim" />自己认领</label
            >
            <input type="file" accept="image/png,image/jpeg" @change="attach" />
            <template v-if="preview || draft.screenshot"
              ><img
                class="photo"
                :src="preview || img(draft.screenshot!)"
              /><button
                type="button"
                @click="
                  file = undefined;
                  preview = '';
                  draft.screenshot = null;
                "
              >
                移除图片
              </button></template
            >
            <button
              type="button"
              @click="
                draft.context = draft.context
                  ? null
                  : { dim: '0', x: 0, y: 64, z: 0, yaw: 0, pitch: 0 }
              "
            >
              {{ draft.context ? "移除位置" : "+ 现场位置" }}
            </button>
            <div v-if="draft.context">
              <div class="tools">
                <label
                  >维度<input required v-model="draft.context.dim"
                /></label>
                <label v-for="k in ['x', 'y', 'z', 'yaw', 'pitch'] as const"
                  >{{ k
                  }}<input
                    type="number"
                    step="any"
                    required
                    v-model.number="draft.context[k]"
                /></label>
              </div>
              <div class="tools" v-if="draft.context.target">
                目标方块<label v-for="k in ['x', 'y', 'z'] as const"
                  >{{ k
                  }}<input
                    type="number"
                    required
                    v-model.number="draft.context.target[k]"
                /></label>
              </div>
            </div>
            <button class="primary" :disabled="pending">保存任务</button>
          </form>
          <template v-if="dialog === '标签'">
            <div class="tools" v-for="(l, i) in labels" :key="l.id">
              <input type="color" v-model="l.color" /><input
                maxlength="24"
                placeholder="标签名称"
                v-model.trim="l.name"
              />
              <button :disabled="!i" @click="swap(i, i - 1)">↑</button
              ><button
                :disabled="i === labels.length - 1"
                @click="swap(i, i + 1)"
              >
                ↓</button
              ><button
                :class="{ active: l.pinned }"
                @click="l.pinned = !l.pinned"
              >
                置顶</button
              ><button @click="labels.splice(i, 1)">×</button>
            </div>
            <button
              @click="
                labels.push({
                  id: crypto.randomUUID(),
                  color: '#098675',
                  pinned: false,
                  name: '',
                })
              "
            >
              添加标签
            </button>
            <button
              class="primary"
              @click="settings('labels', { labels, revision })"
            >
              保存分类
            </button>
          </template>
          <PackEditor
            v-if="dialog === '成就包管理' && data.manager"
            :data="data"
            :send="send"
            :refresh="refresh"
          />
          <template v-if="dialog === '设置'">
            <p>
              游戏内执行以下客户端指令。自签名部署需在末尾附加管理员提供的证书指纹。
            </p>
            <button @click="copy('/bb bind ' + location.origin + '/w/' + slug)">
              复制绑定指令
            </button>
            <button
              @click="
                pair = '';
                dialog = '输入授权码';
              "
            >
              输入授权码
            </button>
            <template v-if="data.manager"
              ><div class="tools">
                <input v-model="name" /><button
                  @click="settings('rename', { name })"
                >
                  更新名称
                </button>
              </div>
              <button @click="dialog = '成就包管理'">成就包管理</button>
              <button @click="settings('invite')">生成单次邀请链接</button
              ><input
                v-if="invite"
                readonly
                :value="invite"
                @click="copy(invite)"
              />
              <div class="tools">
                <input v-model="person" placeholder="已有账号" /><button
                  @click="settings('add', { user: person })"
                >
                  添加成员
                </button>
              </div></template
            >
            <div class="row" v-for="m in data.members">
              {{ m.name }} · {{ m.manager ? "管理员" : "成员"
              }}<span class="grow"></span>
              <template v-if="data.manager && !m.admin && m.name !== me.user"
                ><button
                  @click="
                    settings('role', { user: m.name, manager: !m.manager })
                  "
                >
                  变更角色</button
                ><button @click="removeMember(m.name)">移除</button></template
              >
            </div>
            <button class="danger" v-if="me.admin" @click="destroy()">
              删除工作区
            </button>
          </template>
          <template v-if="dialog === '输入授权码'"
            ><input v-model.trim="pair" placeholder="游戏内的授权码" /><button
              @click="dialog = '授权'"
            >
              核对
            </button></template
          >
          <Hub
            v-if="dialog === '贡献' || fromHub"
            v-show="dialog === '贡献'"
            :data="data"
            :img="img"
            :send="send"
            @save="settings"
            @open="details"
          />
        </template>
      </div></div
  ></template>
</template>
