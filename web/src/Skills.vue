<script setup lang="ts">
import { ref, computed } from "vue";
import type { Board } from "./board";
import { areas } from "./contributions";
const props = defineProps<{ data: Board; who: string }>();
const other = ref("");
const by = (name: string) =>
  new Map(
    areas(
      props.data,
      props.data.credits.filter((c) => c.user === name),
    ),
  );
const mine = computed(() => by(props.who)),
  peer = computed(() => by(other.value));
const labels = computed(() =>
  props.data.labels
    .map((l) => l.name)
    .sort((a, b) => value(b) - value(a))
    .slice(0, 8),
);
function value(k: string) {
  return Math.max(mine.value.get(k) || 0, peer.value.get(k) || 0);
}
const peak = computed(() => Math.max(1, ...labels.value.map(value)));
function xy(i: number, r: number) {
  const a = (i * Math.PI * 2) / labels.value.length;
  return [200 + 108 * r * Math.sin(a), 152 - 108 * r * Math.cos(a)];
}
function path(v: number | Map<string, number>) {
  return labels.value
    .map((l, i) =>
      xy(i, typeof v === "number" ? v : (v.get(l) || 0) / peak.value).join(","),
    )
    .join(" ");
}
const style = computed(() => {
  const [a, b] = [...mine.value];
  if (!a) return "开荒中 · 等待第一项带标签的工程";
  if (mine.value.size >= 4 && b[1] >= a[1] * 0.7)
    return "多面手 · 在 " + mine.value.size + " 个领域留下了足迹";
  if (!b || a[1] >= b[1] * 2) return a[0] + " 专家 · 已完工 " + a[1] + " 次";
  return "双线发展 · " + a[0] + " 和 " + b[0] + " 都很拿手";
});
</script>
<template>
  <h3>{{ style }}</h3>
  <div class="tools">
    <strong style="color: #007565">◆ {{ who }}</strong>
    <select v-model="other" style="color: #b45b0b" aria-label="对比成员">
      <option value="">选择对比成员</option>
      <option v-for="m in data.members.filter((m) => m.name !== who)">
        {{ m.name }}
      </option>
    </select>
  </div>
  <svg
    v-if="labels.length >= 3"
    viewBox="0 0 400 305"
    style="width: 100%; max-height: 330px"
  >
    <polygon
      v-for="r in [1, 0.75, 0.5, 0.25]"
      :points="path(r)"
      fill="#f4f9f8"
      stroke="#cfdfdc"
    />
    <g v-for="(l, i) in labels">
      <line
        x1="200"
        y1="152"
        :x2="xy(i, 1)[0]"
        :y2="xy(i, 1)[1]"
        stroke="#cfdfdc"
      />
      <text
        :x="xy(i, 1.22)[0]"
        :y="xy(i, 1.22)[1] + 5"
        font-size="12"
        text-anchor="middle"
      >
        {{ l.slice(0, 9) }}
      </text>
    </g>
    <polygon
      :points="path(mine)"
      fill="#00897542"
      stroke="#008975"
      stroke-width="2"
    />
    <polygon
      v-if="other"
      :points="path(peer)"
      fill="#ffae352c"
      stroke="#d48018"
      stroke-width="2"
    />
  </svg>
  <p>按完工时标签计次。雷达显示最多八个活跃领域，少于三个标签时只显示明细。</p>
  <div v-for="l in data.labels" class="entry">
    <span class="grow">{{ l.name }}</span
    ><strong style="color: #007565">{{ mine.get(l.name) || 0 }}</strong
    ><strong v-if="other" style="color: #b45b0b">{{
      peer.get(l.name) || 0
    }}</strong>
  </div>
</template>
