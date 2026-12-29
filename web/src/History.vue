<script setup lang="ts">
import { archive } from "./archive";
import { computed, ref } from "vue";
import { dateKey } from "./contributions";
import type { Board } from "./board";
const props = defineProps<{
  data: Board;
  img: (id: string, size?: string) => string;
}>();
const emit = defineEmits<{
  open: [id: number];
  save: [op: string, body: object];
}>();
const day = (t: number) => dateKey(t, props.data.awards.utcOffset);
const date = ref(day(Date.now() / 1000)),
  title = ref(""),
  only = ref(false);
function add() {
  const time =
    Date.parse(date.value) / 1000 + (12 - props.data.awards.utcOffset) * 3600;
  emit("save", "milestone", { title: title.value, time });
  title.value = "";
}
function remove(id: number) {
  if (confirm("删除这条里程碑？")) emit("save", "removeMilestone", { id });
}
const events = computed(() => {
  const first = new Set<string>();
  return [
    ...props.data.milestones.map((m) => ({
      ...m,
      note: "里程碑 · " + m.user,
      star: true,
      custom: true,
      photo: "",
    })),
    ...[...props.data.credits].reverse().map((c, i) => {
      const names = props.data.labels.filter(
        (l) => c.labels.includes(l.id) && !first.has(l.id),
      );
      names.forEach((l) => first.add(l.id));
      const milestone = [1, 10, 64, 100].includes(i + 1) || (i + 1) % 100 === 0;
      const note = [
        milestone && "全服第 " + (i + 1) + " 次完工",
        ...names.map((l) => "首次完成「" + l.name + "」"),
        c.user + " · 第 " + c.round + " 轮",
      ]
        .filter(Boolean)
        .join("　");
      return {
        ...c,
        note,
        custom: false,
        star: milestone || !!names.length,
        photo: c.after || c.screenshot,
      };
    }),
  ]
    .filter((e) => !only.value || e.star)
    .sort((a, b) => b.time - a.time);
});
const photos = ref(true),
  busy = ref(false),
  error = ref("");
async function download() {
  busy.value = true;
  error.value = "";
  try {
    await archive(props.data.name, events.value, day, props.img, photos.value);
  } catch (e) {
    error.value = (e as Error).message;
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <form class="tools" @submit.prevent="add">
    <input
      aria-label="纪念日"
      type="date"
      required
      :max="day(Date.now() / 1000)"
      v-model="date"
    />
    <input
      class="grow"
      required
      v-model.trim="title"
      placeholder="例如 星门第一次点亮"
      maxlength="100"
    />
    <button :disabled="!title" class="primary">记录里程碑</button>
  </form>
  <div class="tools">
    <button :disabled="busy || !events.length" @click="download">
      {{ busy ? "导出中…" : "导出离线 HTML" }}
    </button>
    <label><input type="checkbox" v-model="photos" />附缩略图</label>
    <span v-if="error">{{ error }}</span>
    <label><input v-model="only" type="checkbox" />只看里程碑和首次完工</label>
  </div>
  <div v-for="e in events" class="entry">
    <div class="grow">
      <small>{{ day(e.time) }} · {{ e.note }}</small>
      <h3 v-if="e.custom">◆ {{ e.title }}</h3>
      <button v-else @click="$emit('open', e.id)">
        {{ e.star ? "◆ " : "" }}#{{ e.id }} {{ e.title }}
      </button>
    </div>
    <img
      loading="lazy"
      style="width: 22%; border-radius: 6px"
      v-if="e.photo"
      :src="img(e.photo, 'thumb')"
    />
    <button
      v-if="e.custom && (e.user === data.user || data.manager)"
      @click="remove(e.id)"
    >
      删除
    </button>
  </div>
  <p v-if="!events.length">写下基地的第一件大事吧。</p>
</template>
