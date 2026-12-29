<script setup lang="ts">
import { ref } from "vue";
defineProps<{ before: string | null; after: string }>();
const split = ref(50);
</script>
<template>
  <div class="compare">
    <div class="frame">
      <img :src="after" alt="完工后" />
      <img
        v-if="before"
        :src="before"
        alt="施工前"
        :style="{ clipPath: 'inset(0 ' + (100 - split) + '% 0 0)' }"
      />
      <span v-if="before" :style="{ left: split + '%' }"></span>
    </div>
    <div class="row">
      <a v-if="before" :href="before" target="_blank">施工前</a>
      <input
        v-if="before"
        class="grow"
        type="range"
        min="0"
        max="100"
        v-model.number="split"
        aria-label="前后对比"
      />
      <a :href="after" target="_blank">完工后</a>
    </div>
  </div>
</template>
<style scoped>
.compare {
  margin: 12px 0;
}
.frame {
  position: relative;
  background: #102e35;
  aspect-ratio: 16/9;
  overflow: hidden;
  border-radius: 10px;
}
.frame img {
  width: 100%;
  height: 100%;
  object-fit: contain;
  position: absolute;
  inset: 0;
}
.frame span {
  position: absolute;
  height: 100%;
  width: 2px;
  background: white;
}
.row {
  padding-top: 6px;
}
input {
  accent-color: var(--accent);
}
</style>
