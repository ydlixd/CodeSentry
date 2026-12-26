<script setup lang="ts">
import type { TimelineItem } from '@/api/types';

/** 处置 / 审计时间线。 */
withDefaults(
  defineProps<{
    items: TimelineItem[];
    emptyText?: string;
  }>(),
  { emptyText: '暂无记录' }
);
</script>

<template>
  <div v-if="items.length" class="cs-timeline">
    <div v-for="(item, index) in items" :key="`${item.title}-${index}`" class="cs-timeline__item">
      <span class="cs-timeline__dot" :class="{ 'is-active': index === 0 }" />
      <div class="cs-timeline__head">
        <b>{{ item.title }}</b>
        <span v-if="item.actor" class="cs-timeline__actor">{{ item.actor }}</span>
        <span v-if="item.tag" class="cs-tag cs-tag--sm cs-tag--outline">{{ item.tag }}</span>
        <span class="cs-timeline__time">{{ item.time || '' }}</span>
      </div>
      <div v-if="item.description" class="cs-timeline__desc">{{ item.description }}</div>
    </div>
  </div>
  <div v-else class="cs-muted cs-timeline__empty">{{ emptyText }}</div>
</template>
