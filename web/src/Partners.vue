<script setup lang="ts">
import type { Board } from "./board";
import { computed, ref } from "vue";
import { areas, dateKey } from "./contributions";
const props = defineProps<{ data: Board; who: string }>();
defineEmits<{ open: [id: number] }>();
const selected = ref("");
const pairs = computed(() => {
  const map = new Map<string, { sent: number; received: number }>();
  for (const c of props.data.credits) {
    const sent = c.user === props.who;
    if (c.creator === c.user || (!sent && c.creator !== props.who)) continue;
    const other = sent ? c.creator : c.user;
    const pair = map.get(other) || { sent: 0, received: 0 };
    pair[sent ? "sent" : "received"]++;
    map.set(other, pair);
  }
  return [...map].sort(
    ([, a], [, b]) => b.sent + b.received - a.sent - a.received,
  );
});
const partner = computed(() => selected.value || pairs.value[0]?.[0]);
const history = computed(() =>
  props.data.credits.filter(
    (c) =>
      (c.user === props.who && c.creator === partner.value) ||
      (c.creator === props.who && c.user === partner.value),
  ),
);
</script>
<template>
  <h3>{{ who }} 的搭档</h3>
  <p>按发布者和完工者配对，每轮只给完工者记一次贡献。</p>
  <div v-for="[name, p] in pairs" class="entry">
    <button
      :class="{ active: name === partner }"
      class="grow"
      @click="selected = name"
    >
      {{ name }}
    </button>
    <span>帮对方 {{ p.sent }} 次</span><span>得到帮助 {{ p.received }} 次</span>
  </div>
  <p v-if="!history.length">还没有互相接单的记录</p>
  <template v-else>
    <p>
      {{ who }} × {{ partner }}　首次合作于
      {{ dateKey(history.at(-1)!.time, data.awards.utcOffset) }} · 共
      {{ history.length }} 次 · 最常合作领域
      {{ areas(data, history)[0]?.[0] || "未分类" }}
    </p>
    <div class="entry" v-for="c in history">
      <button class="grow" @click="$emit('open', c.id)">
        {{ c.creator }} 提出 → {{ c.user }} 完成　#{{ c.id }} {{ c.title }}
      </button>
    </div>
  </template>
</template>
