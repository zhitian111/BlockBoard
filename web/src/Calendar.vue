<script setup lang="ts">
import { computed, ref } from "vue";
import type { Credit } from "./board";
import { dateKey, countBy } from "./contributions";
const props = defineProps<{ rows: Credit[]; offset: number }>();
defineEmits<{ open: [id: number] }>();
const today = dateKey(Date.now() / 1000, props.offset);
const selected = ref(""),
  year = ref(today.slice(0, 4));
const day = (c: Credit) => dateKey(c.time, props.offset);
const counts = computed(() => new Map(countBy(props.rows, day)));
const days = computed(() => {
  const jan = Date.UTC(+year.value, 0, 1);
  const n = (Date.UTC(+year.value + 1, 0, 1) - jan) / 86400000;
  return Array.from({ length: n }, (_, i) =>
    dateKey(jan / 1000 + 86400 * i, 0),
  );
});
const matches = computed(() =>
  props.rows.filter((c) => day(c) === selected.value),
);
</script>
<template>
  <div class="tools">
    <select v-model="year" @change="selected = ''">
      <option
        v-for="y in new Set(
          [today, ...counts.keys()].map((d) => d.slice(0, 4)),
        )"
      >
        {{ y }}
      </option>
    </select>
    <strong>{{ days.filter((d) => counts.has(d)).length }} 个活跃日</strong
    ><small>按工作区时间 · 点击方格查看当天记录</small>
  </div>
  <div style="overflow: auto; padding-bottom: 12px">
    <div class="calendar">
      <button
        v-for="(d, i) in days"
        :style="{
          gridRow:
            i === 0 ? ((new Date(d).getUTCDay() + 6) % 7) + 1 : undefined,
          background: ['#edf2f2', '#b8edda', '#65ceb0', '#13987d', '#005e55'][
            Math.min(4, counts.get(d) || 0)
          ],
        }"
        :disabled="d > today"
        :title="d + ' · ' + (counts.get(d) || 0) + ' 次'"
        :aria-label="d"
        :class="{ chosen: selected === d }"
        @click="selected = d"
      ></button>
    </div>
  </div>
  <small>由浅到深分别为 0、1、2、3、4 次及以上</small>
  <h3 style="margin-top: 18px">
    {{
      selected ||
      "最忙的一天 · " +
        (days
          .filter((d) => counts.has(d))
          .sort((a, b) => counts.get(b)! - counts.get(a)!)[0] || "暂无")
    }}
  </h3>
  <p v-if="selected && !matches.length">这天没有完工记录</p>
  <div v-for="c in matches" class="entry">
    <button class="grow" @click="$emit('open', c.id)">
      #{{ c.id }} {{ c.title }} · 第 {{ c.round }} 轮
    </button>
  </div>
</template>
<style scoped>
.calendar {
  display: grid;
  grid-auto-flow: column;
  grid-template-rows: repeat(7, 1fr);
  grid-auto-columns: minmax(10px, 1fr);
  gap: 3px;
}
.calendar button {
  padding: 0;
  border: 0;
  border-radius: 3px;
  aspect-ratio: 1;
}
.calendar button:is(.chosen, :hover) {
  box-shadow: inset 0 0 0 2px #173a41;
}
</style>
