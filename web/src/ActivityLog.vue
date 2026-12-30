<script setup lang="ts">
import { ref, watch } from "vue";
type Entry = {
  seq: number;
  time: number;
  id: number;
  actor: string;
  honor: string;
  kind: string;
  title: string;
};
const props = defineProps<{
  revision: number;
  send: (op: string, body?: object) => Promise<any>;
}>();
defineEmits<{ open: [id: number] }>();
const actions: Record<string, string> = {
  new: "发布",
  newClaim: "发布并认领",
  claim: "认领",
  unclaim: "放弃认领",
  release: "解除认领",
  complete: "完成",
  reopen: "重开",
  edit: "更新",
  delete: "删除",
};
const page = ref(1),
  rows = ref<Entry[]>([]),
  more = ref(false),
  loading = ref(false),
  error = ref(""),
  snapshot = ref(0);
let request = 0;
async function load(n: number) {
  const id = ++request;
  loading.value = true;
  error.value = "";
  try {
    const result = await props.send(
      "history",
      n === 1 ? { page: n } : { page: n, end: snapshot.value },
    );
    if (id !== request) return;
    rows.value = result.events;
    more.value = result.more;
    page.value = n;
    snapshot.value = result.end;
  } catch (e) {
    if (id === request) error.value = (e as Error).message;
  } finally {
    if (id === request) loading.value = false;
  }
}
watch(
  () => props.revision,
  () => {
    if (page.value === 1) load(1);
  },
  { immediate: true },
);
</script>
<template>
  <div class="tools">
    <strong>任务动态</strong><span class="grow"></span>
    <button :disabled="loading" @click="load(1)">最新</button>
    <button :disabled="loading || page <= 1" @click="load(page - 1)">
      上一页
    </button>
    <span>第 {{ page }} 页</span>
    <button :disabled="loading || !more" @click="load(page + 1)">下一页</button>
  </div>
  <p v-if="error">{{ error }}</p>
  <p v-else-if="!rows.length">{{ loading ? "正在读取…" : "还没有新动态" }}</p>
  <div class="entry" v-for="r in rows" :key="r.seq">
    <button class="grow" :disabled="!r.title" @click="$emit('open', r.id)">
      <small>{{ new Date(r.time * 1000).toLocaleString("zh-CN") }}</small
      ><br />
      <span v-if="r.honor" style="color: #9b6015">「{{ r.honor }}」</span
      >{{ r.actor }}　
      <strong
        :style="{ color: r.kind === 'complete' ? '#007565' : '#406279' }"
        >{{ actions[r.kind] }}</strong
      >
      　#{{ r.id }} {{ r.title || "（任务已删除）" }}
    </button>
  </div>
</template>
