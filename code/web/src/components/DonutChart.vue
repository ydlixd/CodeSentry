<script setup lang="ts">
import { computed, ref } from 'vue';

export interface DonutItem {
  /** 展示名称（如「严重」）。 */
  label: string;
  /** 业务编码（如 CRITICAL），点击时回传。 */
  code?: string;
  value: number;
  color: string;
}

const props = withDefaults(
  defineProps<{
    items: DonutItem[];
    total?: number;
    centerLabel?: string;
    /** 是否可点击：悬停放大并触发 select 事件。 */
    clickable?: boolean;
  }>(),
  { total: 0, centerLabel: '问题总数', clickable: false }
);

const emit = defineEmits<{ (event: 'select', item: DonutItem): void }>();

const SIZE = 168;
const CENTER = SIZE / 2;
const RADIUS = 62;
const STROKE = 17;
/** 悬停时加粗的增量，形成"放大"效果。 */
const HOVER_EXTRA = 7;
const CIRCUMFERENCE = 2 * Math.PI * RADIUS;

/** 当前悬停的分段编码，用于放大与高亮。 */
const hovered = ref<string>('');

const totalValue = computed(() => {
  if (props.total > 0) {
    return props.total;
  }
  return props.items.reduce((sum, item) => sum + item.value, 0);
});

const segments = computed(() => {
  let offset = 0;
  return props.items.map((item) => {
    const length = totalValue.value > 0 ? (CIRCUMFERENCE * item.value) / totalValue.value : 0;
    const key = item.code ?? item.label;
    const segment = {
      ...item,
      key,
      dashArray: `${length} ${Math.max(0, CIRCUMFERENCE - length)}`,
      dashOffset: -offset,
      percent: totalValue.value > 0 ? Math.round((item.value / totalValue.value) * 1000) / 10 : 0,
      hovered: hovered.value === key && item.value > 0,
      empty: length <= 0
    };
    offset += length;
    return segment;
  });
});

/** 中心区域显示悬停分段的信息，未悬停时显示总数。 */
const centerValue = computed(() => {
  const target = segments.value.find((segment) => segment.hovered);
  return target ? target.value : totalValue.value;
});

const centerText = computed(() => {
  const target = segments.value.find((segment) => segment.hovered);
  return target ? `${target.label} ${target.percent}%` : props.centerLabel;
});

function onEnter(segment: { key: string; value: number }): void {
  if (!props.clickable || segment.value <= 0) {
    return;
  }
  hovered.value = segment.key;
}

function onLeave(): void {
  hovered.value = '';
}

function onClick(item: DonutItem): void {
  if (!props.clickable || item.value <= 0) {
    return;
  }
  emit('select', item);
}
</script>

<template>
  <div class="cs-donut" :class="{ 'is-clickable': clickable }">
    <svg :width="SIZE" :height="SIZE" :viewBox="`0 0 ${SIZE} ${SIZE}`" role="img" aria-label="分布环形图">
      <circle :cx="CENTER" :cy="CENTER" :r="RADIUS" fill="none" stroke="var(--cs-border-2)" :stroke-width="STROKE" />
      <g :transform="`rotate(-90 ${CENTER} ${CENTER})`">
        <circle
          v-for="segment in segments"
          :key="segment.key"
          :cx="CENTER"
          :cy="CENTER"
          :r="RADIUS"
          fill="none"
          :stroke="segment.color"
          :stroke-width="segment.hovered ? STROKE + HOVER_EXTRA : STROKE"
          :stroke-dasharray="segment.dashArray"
          :stroke-dashoffset="segment.dashOffset"
          stroke-linecap="butt"
          class="cs-donut__seg"
          :class="{ 'is-hovered': segment.hovered, 'is-empty': segment.empty }"
          @mouseenter="onEnter(segment)"
          @mouseleave="onLeave"
          @click="onClick(segment)"
        />
      </g>
      <text :x="CENTER" :y="CENTER - 2" text-anchor="middle" class="cs-donut__value">{{ centerValue }}</text>
      <text :x="CENTER" :y="CENTER + 16" text-anchor="middle" class="cs-donut__label">{{ centerText }}</text>
    </svg>
    <div class="cs-donut__legend">
      <div
        v-for="segment in segments"
        :key="segment.key"
        class="cs-donut__row"
        :class="{ 'is-hovered': segment.hovered, 'is-clickable': clickable && segment.value > 0 }"
        @mouseenter="onEnter(segment)"
        @mouseleave="onLeave"
        @click="onClick(segment)"
      >
        <i :style="{ background: segment.color }" />
        <span>{{ segment.label }}</span>
        <b>{{ segment.value }}</b>
        <em>{{ segment.percent }}%</em>
      </div>
    </div>
  </div>
</template>

<style scoped>
.cs-donut__seg {
  transition: stroke-width 0.15s ease, opacity 0.15s ease;
}

.cs-donut.is-clickable .cs-donut__seg:not(.is-empty) {
  cursor: pointer;
}

.cs-donut__seg.is-empty {
  pointer-events: none;
}

.cs-donut__row.is-clickable {
  cursor: pointer;
}

.cs-donut__row.is-hovered {
  background: var(--color-fill-1, #f7f8fa);
}
</style>
