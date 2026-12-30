<script setup lang="ts">
import ActivityLog from "./ActivityLog.vue";
import Skills from "./Skills.vue";
import Calendar from "./Calendar.vue";
import Report from "./Report.vue";
import Partners from "./Partners.vue";
import Rankings from "./Rankings.vue";
import SiteMap from "./SiteMap.vue";
import History from "./History.vue";
import { ref, computed } from "vue";
import type { Board, Task } from "./board";
import { areas, dateKey, ruleText } from "./contributions";
const props = defineProps<{
  data: Board;
  send: (op: string, body?: object) => Promise<any>;
  img: (id: string, size?: string) => string;
}>();
const emit = defineEmits<{
  open: [t: Task];
  save: [op: string, body: object];
}>();
const tab = ref("档案"),
  user = ref(props.data.user);
const player = computed(
  () =>
    props.data.awards.players.find((p) => p.user === user.value) ||
    props.data.awards.players[0],
);
const who = computed(() => player.value?.user || props.data.user);
const editing = ref(false),
  avatar = ref(""),
  signature = ref("");
const rows = computed(() =>
  props.data.credits.filter((c) => c.user === who.value),
);
const day = (s: number) => dateKey(s, props.data.awards.utcOffset);
const focus = computed(() => areas(props.data, rows.value));
const unlocked = computed(
  () => player.value?.badges.filter((b) => b.unlocked) || [],
);
const log = computed(() =>
  tab.value === "档案" ? rows.value.slice(0, 5) : props.data.credits,
);
function open(id: number) {
  const t = props.data.tasks.find((t) => t.id === id);
  if (t) emit("open", t);
}
</script>
<template>
  <div class="hub">
    <div class="tools tabs">
      <button
        v-for="s in [
          '档案',
          '成就',
          '专长',
          '日历',
          '回顾',
          '搭档',
          '趣味榜',
          '施工图',
          '年表',
          '动态',
          '流水',
        ]"
        :class="{ active: tab === s }"
        @click="tab = s"
      >
        {{ s }}
      </button>
      <span class="grow"></span>
      <select
        v-if="
          player && !['动态', '流水', '年表', '施工图', '趣味榜'].includes(tab)
        "
        v-model="user"
        aria-label="查看成员"
      >
        <option v-for="p in data.awards.players">{{ p.user }}</option>
      </select>
    </div>
    <ActivityLog
      v-if="tab === '动态'"
      :send="send"
      :revision="data.revision"
      @open="open"
    />
    <Skills v-if="tab === '专长'" :data="data" :who="who" :key="who" />
    <Calendar
      v-if="tab === '日历'"
      :rows="rows"
      :offset="data.awards.utcOffset"
      @open="open"
      :key="who"
    />
    <Report
      v-if="tab === '回顾'"
      :data="data"
      :who="who"
      :img="img"
      @open="open"
    />
    <Partners
      v-if="tab === '搭档'"
      :data="data"
      :who="who"
      @open="open"
      :key="who"
    />
    <Rankings
      v-if="tab === '趣味榜'"
      :data="data"
      @profile="
        user = $event;
        tab = '档案';
      "
    />
    <SiteMap v-if="tab === '施工图'" :data="data" @open="open" />
    <History
      v-if="tab === '年表'"
      :data="data"
      :img="img"
      @open="open"
      @save="(op, body) => emit('save', op, body)"
    />
    <template v-if="player && ['档案', '成就'].includes(tab)">
      <div class="hero">
        <div class="row">
          <div class="portrait">
            {{ player.avatar || who.slice(0, 1).toUpperCase() }}
          </div>
          <div class="grow">
            <small>{{ data.awards.name }} / {{ player.level.name }}</small>
            <h2>
              {{ who }}
              <small v-if="player.title">「{{ player.title }}」</small>
            </h2>
            <small>{{ player.signature }}</small>
          </div>
          <div>
            <strong>{{ player.total }}</strong> 次完工
          </div>
        </div>
        <progress
          :max="player.next ? player.next.min - player.level.min : 1"
          :value="player.next ? player.total - player.level.min : 1"
        ></progress>
        <small
          >{{
            player.next
              ? "距 " +
                player.next.name +
                " 还差 " +
                (player.next.min - player.total) +
                " 次"
              : "已达到最高等级"
          }}
          · {{ unlocked.length }} / {{ player.badges.length }} 成就</small
        >
      </div>
      <template v-if="tab === '档案'">
        <template v-if="who === data.user">
          <button
            v-if="!editing"
            style="margin-top: 12px"
            @click="
              avatar = player.avatar;
              signature = player.signature;
              editing = true;
            "
          >
            编辑名片
          </button>
          <form
            v-else
            class="tools"
            @submit.prevent="
              emit('save', 'profile', { avatar, signature });
              editing = false;
            "
          >
            <input placeholder="头像字或表情" maxlength="2" v-model="avatar" />
            <input v-model="signature" maxlength="80" placeholder="个性签名" />
            <button>保存名片</button
            ><button type="button" @click="editing = false">取消</button>
          </form>
        </template>
        <div class="tiles stats">
          <div
            class="tile"
            v-for="[title, v] in [
              ['活跃天数', new Set(rows.map((c) => day(c.time))).size],
              ['收到回应', rows.reduce((n, c) => n + c.reactions.length, 0)],
              ['帮队友', rows.filter((c) => c.creator !== who).length],
              ['最常参与', focus[0]?.[0] || '—'],
            ]"
          >
            <small>{{ title }}</small>
            <h2>{{ v }}</h2>
          </div>
        </div>
        <h3>最近完工</h3>
      </template>
      <div v-else class="tiles">
        <div
          v-for="b in player.badges"
          class="tile"
          :class="{ won: b.unlocked }"
        >
          <template v-if="b.name"
            ><h3>{{ b.unlocked ? "◆" : "◇" }} {{ b.name }}</h3>
            <p v-if="b.description">{{ b.description }}</p>
            <small>{{ ruleText(b) }} · {{ b.value }} / {{ b.goal }}</small>
            <progress :value="b.value" :max="b.goal"></progress>
            <small
              >{{ b.unlocked ? day(b.unlocked) + " 解锁" : "进行中" }}
              {{ b.title ? " ·「" + b.title + "」" : "" }}</small
            >
            <div
              v-if="b.unlocked && b.title && who === data.user"
              style="margin-top: 8px"
            >
              <button
                @click="
                  emit('save', 'equip', {
                    badge: player.worn === b.id ? '' : b.id,
                  })
                "
              >
                {{ player.worn === b.id ? "摘下称号" : "佩戴称号" }}
              </button>
            </div>
          </template>
          <template v-else
            ><h3>？ 隐藏成就</h3>
            <small>达成后揭晓</small></template
          >
        </div>
      </div>
    </template>
    <template v-if="tab === '档案' || tab === '流水'">
      <div v-for="c in log" :key="c.id + '-' + c.round" class="entry">
        <button class="grow" @click="open(c.id)">
          <small>{{ day(c.time) }} · 第 {{ c.round }} 轮</small><br />{{
            c.user
          }}
          完成 #{{ c.id }} {{ c.title }}
        </button>
        <div>
          <div v-if="c.user !== data.user">
            <button
              style="padding: 4px; font-size: 12px"
              v-for="kind in ['感谢', '救命了', '漂亮']"
              :class="{
                active: c.reactions.some(
                  (r) => r.user === data.user && r.kind === kind,
                ),
              }"
              @click="
                emit('save', 'react', {
                  id: c.id,
                  round: c.round,
                  kind: c.reactions.some(
                    (r) => r.user === data.user && r.kind === kind,
                  )
                    ? ''
                    : kind,
                })
              "
            >
              {{ kind }}
            </button>
          </div>
          <small>{{
            c.reactions.map((r) => r.user + " · " + r.kind).join("，")
          }}</small>
        </div>
      </div>
      <p v-if="!log.length">还没有完成记录</p>
    </template>
  </div>
</template>
<style>
.modal:has(.hub) {
  width: min(900px, 94vw);
}
.hub .tabs {
  margin-top: 0;
}
.hub .tabs button {
  border-color: transparent;
}
.hub .hero {
  border-radius: 14px;
  background:
    radial-gradient(ellipse at top right, #23645d, transparent 70%), #102e35;
  padding: 20px;
  color: white;
}
.hub .hero small {
  color: #b5e4d7;
}
.hub .hero strong {
  font-size: 26px;
}
.hub progress {
  display: block;
  width: 100%;
  height: 9px;
  accent-color: #24bc95;
  margin: 12px 0 6px;
}
.hub .portrait {
  display: grid;
  place-items: center;
  background: #aeeed6;
  color: #124e47;
  width: 48px;
  height: 48px;
  border-radius: 10px;
  font-size: 26px;
  font-weight: 800;
}
.hub .tiles {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(205px, 100%), 1fr));
  gap: 10px;
  margin: 15px 0;
}
.hub .stats {
  grid-template-columns: repeat(4, minmax(0, 1fr));
}
@media (max-width: 700px) {
  .hub .stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .hub .entry {
    flex-wrap: wrap;
  }
  .hub .entry .grow {
    min-width: 115px;
  }
}
.hub .tile {
  border: 1px solid #dde7e9;
  border-radius: 12px;
  padding: 14px;
  min-width: 0;
}
.hub .won {
  background: #eefaf5;
  color: #006457;
  border-color: #bee7d9;
}
.hub .entry {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 0;
  border-bottom: 1px solid #edf1f3;
}
.hub .entry .grow {
  text-align: left;
  border: none;
}
</style>
