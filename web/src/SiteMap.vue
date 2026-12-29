<script setup lang="ts">
import { computed, ref } from "vue";
import { target, type Board } from "./board";
const props = defineProps<{ data: Board }>();
defineEmits<{ open: [id: number] }>();
const dim = ref(""),
  mode = ref("状态"),
  active = ref("");
const sites = computed(() =>
  [
    ...props.data.tasks
      .filter((t) => !t.done)
      .map((t) => ({
        ...t,
        user: t.assignee || "待认领",
        state: t.assignee ? "进行中" : "待认领",
      })),
    ...props.data.credits.map((c) => ({ ...c, state: "已完成" })),
  ].flatMap((t) =>
    t.context ? [{ ...t, dim: t.context.dim, point: target(t.context) }] : [],
  ),
);
const dims = computed(() => [...new Set(sites.value.map((t) => t.dim))]);
const plot = computed(() => {
  const points = sites.value.filter(
    (t) => t.dim === (dim.value || dims.value[0]),
  );
  const colors = new Map<string, string>();
  const xs = points.map((t) => t.point.x),
    zs = points.map((t) => t.point.z);
  const left = Math.min(...xs),
    top = Math.min(...zs),
    width = Math.max(...xs) - left,
    height = Math.max(...zs) - top;
  const scale = Math.min(540 / Math.max(width, 1), 260 / Math.max(height, 1));
  const dots = points.map((t) => {
    const l = props.data.labels.find((l) => t.labels.includes(l.id));
    const category =
      mode.value === "标签"
        ? l?.name || "未分类"
        : mode.value === "成员"
          ? t.user
          : t.state;
    const state =
      t.state === "已完成"
        ? "#50d9ab"
        : t.state === "进行中"
          ? "#ffc362"
          : "#acbccc";
    if (!colors.has(category))
      colors.set(
        category,
        mode.value === "标签"
          ? l?.color || "#acbccc"
          : mode.value === "成员"
            ? "hsl(" + colors.size * 137 + " 75% 65%)"
            : state,
      );
    return {
      ...t,
      category,
      cx: 300 + (t.point.x - left - width / 2) * scale,
      cy: 160 + (t.point.z - top - height / 2) * scale,
    };
  });
  return {
    colors,
    dots: dots.filter((t) => !active.value || active.value === t.category),
  };
});
</script>
<template>
  <div v-if="dims.length">
    <div class="tools">
      <select
        :value="dim || dims[0]"
        @change="
          dim = ($event.target as HTMLSelectElement).value;
          active = '';
        "
      >
        <option v-for="d in dims" :value="d">DIM {{ d }}</option>
      </select>
      <select v-model="mode" @change="active = ''">
        <option v-for="s in ['状态', '成员', '标签']" :value="s">
          按{{ s }}着色
        </option>
      </select>
      <small>北 ↑　东 →　{{ plot.dots.length }} 处 · 点击圆点查看任务</small>
    </div>
    <svg viewBox="0 0 600 320" class="map">
      <circle
        v-for="t in plot.dots"
        :cx="t.cx"
        :cy="t.cy"
        r="7"
        stroke="#fff"
        :fill="plot.colors.get(t.category)"
        @click="$emit('open', t.id)"
      >
        <title>#{{ t.id }} {{ t.title }} · {{ t.category }}</title>
      </circle>
    </svg>
    <div class="tools">
      <button
        v-for="[k, color] in plot.colors"
        :class="{ active: active === k }"
        @click="active = active === k ? '' : k"
      >
        <span :style="{ color }">●</span> {{ k }}
      </button>
    </div>
    <div v-for="t in plot.dots" class="entry">
      <button class="grow" @click="$emit('open', t.id)">
        #{{ t.id }} {{ t.title }} · {{ t.user }}
        <small>{{
          [t.point.x, t.point.y, t.point.z].map(Math.floor).join(" / ")
        }}</small>
      </button>
    </div>
  </div>
  <p v-else>还没有带位置的任务，游戏内可快捷记录现场。</p>
</template>
<style scoped>
.map {
  width: 100%;
  border-radius: 12px;
  background:
    radial-gradient(#476168 1px, transparent 1px) 0 0 / 16px 16px,
    #102e35;
}
circle {
  cursor: pointer;
}
circle:hover {
  stroke-width: 4;
}
</style>
