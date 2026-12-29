<script setup lang="ts">
import { ref, onMounted, watch } from "vue";
import { ruleText } from "./contributions";
import type { Board, Badge } from "./board";
import standard from "../../packs/default.json";
import gtnh from "../../packs/gtnh.json";
const props = defineProps<{
  data: Board;
  send: (op: string, body?: object) => Promise<any>;
  refresh: () => Promise<void>;
}>();
const sample = ref<{
  levels: { min: number; name: string }[];
  achievements: Badge[];
}>();
async function copyPrompt() {
  const text = [
    "为 Minecraft 多人协作任务池 BlockBoard 设计一套中文成就。只输出 UTF-8 JSON，不要 Markdown。保留现有规则的 id，新增至少 20 项有趣的成就，按各标签取不同称号。只使用下列字段，不编造游戏内物品数量或事件。",
    "根对象含 version:1、name(1–40字)、utcOffset(-12..14整数)、levels(1–64个{name,min}，名称唯一不超过24字，min从0开始严格递增整数)、achievements(最多300项)。",
    "每项必须有 id(1–48位 ASCII 字母数字或 - _，全包唯一)、name(1–40字)、metric 和 goal(正整数)。可选 title(≤24字)、description(≤160字)、hidden(布尔)、dim(维度字符串)、label(精确标签名)。",
    "metric 仅可为 total 完工轮次、help 帮别人、days 活跃天数、daily 单日最高、fast 首轮限时、old 积压、night 凌晨0–5点、repeat 返修、pinned 置顶、photo 带现场图、dimensions 不同维度数、labels 不同标签数。仅 fast 和 old 必须增加 seconds(正整数秒)。",
    "以下 JSON 仅为输入数据。可用标签 " +
      JSON.stringify(props.data.labels.map((l) => l.name)),
    "参考包 " + source.value,
  ].join("\n");
  try {
    await navigator.clipboard.writeText(text);
    message.value = "已复制提示词，包含当前编辑框和标签名。请检查后再交给 AI。";
  } catch {
    prompt("请复制提示词", text);
  }
}
const source = ref(""),
  message = ref(""),
  preview = ref(-1),
  busy = ref(false);
watch(source, () => {
  preview.value = -1;
  message.value = "";
});
async function work(fn: () => Promise<void>) {
  if (busy.value) return;
  busy.value = true;
  try {
    await fn();
  } catch (e) {
    message.value = (e as Error).message;
  } finally {
    busy.value = false;
  }
}
function write(pack: unknown) {
  source.value = JSON.stringify(
    pack,
    (key, v) => (key === "labelId" ? undefined : v),
    2,
  );
}
function current() {
  work(async () => write((await props.send("pack")).pack));
}
onMounted(current);
function template() {
  const labels = props.data.labels;
  const matched = gtnh.achievements.filter(
    (r) => !("label" in r) || labels.some((l) => l.name === r.label),
  );
  const extra = labels.filter(
    (l) => !matched.some((r) => "label" in r && r.label === l.name),
  );
  write({
    ...gtnh,
    achievements: [
      ...matched,
      ...extra.map((l, i) => ({
        id: "local-" + i,
        name: l.name + "熟练工",
        title: Array.from(l.name).slice(0, 22).join("") + "专家",
        metric: "total",
        goal: 5,
        label: l.name,
      })),
    ],
  });
}
function file(e: Event) {
  const input = e.target as HTMLInputElement;
  const f = input.files?.[0];
  input.value = "";
  if (f)
    work(async () => {
      if (f.size > 240 * 1024) throw Error("文件不能超过 240 KiB");
      source.value = await f.text();
    });
}
function download() {
  const a = document.createElement("a");
  a.href = URL.createObjectURL(
    new Blob([source.value], { type: "application/json" }),
  );
  a.download = "blockboard-pack.json";
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 1000);
}
function check() {
  work(async () => {
    preview.value = -1;
    const rev = props.data.revision;
    if (new Blob([source.value]).size > 240 * 1024)
      throw Error("文件不能超过 240 KiB");
    const r = await props.send("previewPack", { source: source.value });
    if (r.problem) {
      message.value = r.problem;
      return;
    }
    message.value =
      r.name +
      " · " +
      r.levels +
      " 个等级 · " +
      r.count +
      " 项成就。应用后整体替换本区规则，按历史记录重算。";
    sample.value = JSON.parse(source.value);
    preview.value = rev;
  });
}
function apply() {
  work(async () => {
    await props.send("savePack", {
      source: source.value,
      revision: preview.value,
    });
    preview.value = -1;
    await props.refresh();
    message.value = "成就包已应用";
  });
}
</script>
<template>
  <p>
    当前使用「{{ data.awards.name }}」。先导出备份，再选择模板、读入 JSON
    文件或在下方修改。仅应用后生效。
  </p>
  <fieldset :disabled="busy">
    <div class="tools">
      <button @click="current">重新载入</button
      ><button @click="write(standard)">通用模板</button
      ><button @click="template">GTNH 模板</button
      ><button @click="download">导出 JSON</button
      ><button @click="copyPrompt">复制 AI 提示词</button>
    </div>
    <label
      >从文件读入
      <input type="file" accept=".json,application/json" @change="file"
    /></label>
    <details>
      <summary>规则说明与可用标签</summary>
      <p>
        标签名可选，必须与本区一致。GTNH
        模板会按现有标签生成，标签改名会自动跟随。
      </p>
      <p>{{ data.labels.map((l) => l.name).join("、") || "暂无标签" }}</p>
      <p>
        每项需 id（英文数字、短横线、下划线）、name、metric 和 goal。可选 title
        称号、description 描述、hidden 隐藏、label 标签和 dim 维度字符串。
      </p>
      <p>
        total 累计，help 帮他人，days 活跃天，daily 单日最高，fast 首轮限时、old
        积压（两者必填秒数 seconds），night 凌晨 0–5 点，repeat 返修，pinned
        置顶，dimensions 维度数，labels 标签数，photo 带现场图。按 utcOffset
        统计。
      </p>
    </details>
    <textarea
      v-model="source"
      rows="15"
      aria-label="成就包 JSON"
      spellcheck="false"
    ></textarea>
    <p role="status">{{ message }}</p>
    <div
      v-if="preview >= 0 && sample"
      style="max-height: 210px; overflow: auto"
    >
      <small>{{
        sample.levels.map((l) => l.name + " ≥ " + l.min).join("　")
      }}</small>
      <p v-for="b in sample.achievements">
        <strong>{{ b.hidden ? "隐藏 · " : "" }}{{ b.name }}</strong
        >　{{ ruleText(b) }} × {{ b.goal }}　{{
          b.title ? "「" + b.title + "」" : ""
        }}
      </p>
    </div>
    <div class="tools">
      <button @click="check">校验并预览</button
      ><button
        class="primary"
        :disabled="preview !== data.revision"
        @click="apply"
      >
        替换本区成就包
      </button>
      <span v-if="preview >= 0 && preview !== data.revision"
        >工作区已更新，请重新校验</span
      >
    </div>
  </fieldset>
</template>
<style scoped>
fieldset {
  border: none;
  padding: 0;
  margin: 0;
  min-width: 0;
}
textarea {
  font: 13px/1.6 monospace;
  background: #102e35;
  color: #dbfff1;
  tab-size: 2;
}
details {
  margin: 12px 0;
  cursor: pointer;
}
</style>
