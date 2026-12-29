<script setup lang="ts">
import type { Board, Credit } from "./board";
import { computed, ref } from "vue";
import { countBy, dateKey } from "./contributions";
const props = defineProps<{ data: Board }>();
defineEmits<{ profile: [user: string] }>();
const categories: Record<string, (c: Credit) => boolean> = {
  "建设者 · 完工": () => true,
  "救火队 · 帮队友": (c) => c.user !== c.creator,
  "考古队 · 积压一周": (c) => c.time - c.created >= 604800,
  "夜班组 · 凌晨 0–5 点": (c) =>
    new Date(
      (c.time + props.data.awards.utcOffset * 3600) * 1000,
    ).getUTCHours() < 5,
  "闪电侠 · 首轮五分钟内": (c) => c.round === 1 && c.time - c.created <= 300,
  "检修班 · 返修": (c) => c.round > 1,
};
const category = ref(Object.keys(categories)[0]),
  period = ref("全部"),
  tag = ref("");
const ranks = computed(() => {
  const today = dateKey(Date.now() / 1000, props.data.awards.utcOffset);
  const monday = new Date(today);
  monday.setUTCDate(monday.getUTCDate() - ((monday.getUTCDay() + 6) % 7));
  const start =
    (
      {
        本周: monday.toISOString().slice(0, 10),
        本月: today.slice(0, 7),
        今年: today.slice(0, 4),
      } as Record<string, string>
    )[period.value] || "";
  return countBy(
    props.data.credits.filter(
      (c) =>
        dateKey(c.time, props.data.awards.utcOffset) >= start &&
        (!tag.value || c.labels.includes(tag.value)) &&
        categories[category.value](c),
    ),
    (c) => c.user,
  );
});
</script>
<template>
  <div class="tools">
    <select v-model="category">
      <option v-for="(_, k) in categories">{{ k }}</option>
    </select>
    <select v-model="period">
      <option v-for="s in ['本周', '本月', '今年', '全部']">{{ s }}</option>
    </select>
    <select v-model="tag">
      <option value="">全部标签</option>
      <option v-for="l in data.labels" :value="l.id">{{ l.name }}</option>
    </select>
  </div>
  <div v-for="[user, n] in ranks" class="entry">
    <strong>#{{ ranks.findIndex(([, v]) => v === n) + 1 }}</strong>
    <button
      :disabled="!data.members.some((m) => m.name === user)"
      @click="$emit('profile', user)"
    >
      {{ user }}
    </button>
    <progress class="grow" :value="n" :max="ranks[0][1]"></progress>{{ n }} 次
  </div>
  <p v-if="!ranks.length">本期还没有符合条件的记录</p>
</template>
