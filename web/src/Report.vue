<script setup lang="ts">
import { computed, ref } from "vue";
import { areas, dateKey, countBy } from "./contributions";
import type { Board, Credit } from "./board";
const props = defineProps<{
  data: Board;
  who: string;
  img: (id: string, size?: string) => string;
}>();
defineEmits<{ open: [id: number] }>();
const day = (c: Credit) => dateKey(c.time, props.data.awards.utcOffset);
const monthly = ref(true),
  team = ref(false),
  period = ref("");
const periods = computed(() => [
  ...new Set(
    [
      dateKey(Date.now() / 1000, props.data.awards.utcOffset),
      ...props.data.credits.map(day),
    ].map((d) => d.slice(0, monthly.value ? 7 : 4)),
  ),
]);
const date = computed(() => period.value || periods.value[0]);
const rows = computed(() =>
  props.data.credits.filter(
    (c) =>
      (team.value || c.user === props.who) && day(c).startsWith(date.value),
  ),
);
const top = computed(() => areas(props.data, rows.value));
const busy = computed(() => countBy(rows.value, day)[0]);
const oldest = computed(
  () =>
    rows.value
      .slice()
      .sort((a, b) => b.time - b.created - (a.time - a.created))[0],
);
const photos = computed(() =>
  rows.value.filter((c) => c.after || c.screenshot).slice(0, 6),
);
const awards = computed(() =>
  props.data.awards.players
    .filter((p) => team.value || p.user === props.who)
    .flatMap((p) =>
      p.badges
        .filter(
          (b) =>
            b.unlocked &&
            dateKey(b.unlocked, props.data.awards.utcOffset).startsWith(
              date.value,
            ),
        )
        .map((b) => p.user + " · " + b.name),
    ),
);
</script>
<template>
  <div class="tools">
    <button
      :class="{ active: monthly }"
      @click="
        monthly = true;
        period = '';
      "
    >
      月报
    </button>
    <button
      :class="{ active: !monthly }"
      @click="
        monthly = false;
        period = '';
      "
    >
      年报
    </button>
    <select
      :value="date"
      @change="period = ($event.target as HTMLSelectElement).value"
    >
      <option v-for="d in periods">{{ d }}</option>
    </select>
    <label><input type="checkbox" v-model="team" />全员合刊</label>
  </div>
  <div class="hero">
    <small
      >{{ data.name }}　/　{{ team ? "全体成员" : who }}　/　{{ date }}</small
    >
    <h2>
      共完成 {{ rows.length }} 项工程，活跃 {{ new Set(rows.map(day)).size }} 天
    </h2>
    <template v-if="busy"
      ><div>
        最忙的 {{ busy[0] }} 完成 {{ busy[1] }} 项，整{{
          monthly ? "月" : "年"
        }}帮队友完成 {{ rows.filter((c) => c.creator !== c.user).length }} 项。
      </div>
      <div v-if="top.length">
        主要领域　{{
          top
            .slice(0, 3)
            .map(([k, n]) => k + " × " + n)
            .join("　")
        }}
      </div></template
    >
  </div>
  <p v-if="oldest">从发布到完工最久的一项</p>
  <button v-if="oldest" @click="$emit('open', oldest.id)">
    #{{ oldest.id }} {{ oldest.title }} · {{ oldest.user }} ·
    {{ Math.floor((oldest.time - oldest.created) / 86400) }} 天
  </button>
  <p v-if="awards.length">本期解锁　{{ awards.join("　/　") }}</p>
  <div class="tiles">
    <button v-for="c in photos" @click="$emit('open', c.id)">
      <img
        :src="img(c.after || c.screenshot!, 'thumb')"
        style="display: block; width: 100%; border-radius: 6px"
        loading="lazy"
      />#{{ c.id }} {{ c.title }}
    </button>
  </div>
</template>
