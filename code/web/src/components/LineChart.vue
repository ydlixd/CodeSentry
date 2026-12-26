<script setup lang="ts">
import { computed } from 'vue';

interface ChartSeries {
  name: string;
  values: number[];
  color?: string;
}

const props = withDefaults(
  defineProps<{
    labels: string[];
    series: ChartSeries[];
    height?: number;
    showLegend?: boolean;
  }>(),
  { height: 210, showLegend: true }
);

const WIDTH = 720;
const PAD_LEFT = 36;
const PAD_RIGHT = 16;
const PAD_TOP = 16;
const PAD_BOTTOM = 28;
const COLORS = ['#165DFF', '#36CFC9', '#FF7D00', '#7C3AED', '#00B42A'];

const innerWidth = WIDTH - PAD_LEFT - PAD_RIGHT;
const innerHeight = computed(() => props.height - PAD_TOP - PAD_BOTTOM);
const maxValue = computed(() => {
  const all = props.series.flatMap((item) => item.values);
  return Math.max(1, ...all);
});

const xAt = (index: number): number => {
  if (props.labels.length <= 1) {
    return PAD_LEFT + innerWidth / 2;
  }
  return PAD_LEFT + (index * innerWidth) / (props.labels.length - 1);
};

const yAt = (value: number): number => PAD_TOP + innerHeight.value - (value / maxValue.value) * innerHeight.value;

const gridLines = computed(() =>
  [0, 0.25, 0.5, 0.75, 1].map((ratio) => {
    const value = maxValue.value * ratio;
    return { y: yAt(value), label: Math.round(value) };
  })
);

const renderedSeries = computed(() =>
  props.series.map((item, index) => ({
    name: item.name,
    color: item.color || COLORS[index % COLORS.length],
    points: item.values.map((value, pointIndex) => `${xAt(pointIndex)},${yAt(value)}`).join(' '),
    dots: item.values.map((value, pointIndex) => ({
      cx: xAt(pointIndex),
      cy: yAt(value),
      value
    }))
  }))
);

const xLabels = computed(() =>
  props.labels.map((label, index) => ({
    x: xAt(index),
    text: label.length > 5 ? label.slice(-5) : label
  }))
);
</script>

<template>
  <div v-if="labels.length && series.length" class="cs-line-chart">
    <svg :viewBox="`0 0 ${WIDTH} ${height}`" role="img" aria-label="问题趋势图">
      <g class="cs-line-chart__grid">
        <line v-for="line in gridLines" :key="line.y" :x1="PAD_LEFT" :x2="WIDTH - PAD_RIGHT" :y1="line.y" :y2="line.y" />
        <text v-for="line in gridLines" :key="`t-${line.y}`" :x="PAD_LEFT - 8" :y="line.y + 4" text-anchor="end">
          {{ line.label }}
        </text>
      </g>
      <g v-for="item in renderedSeries" :key="item.name">
        <polyline :points="item.points" fill="none" :stroke="item.color" stroke-width="2" stroke-linejoin="round" stroke-linecap="round" />
        <circle v-for="dot in item.dots" :key="`${item.name}-${dot.cx}`" :cx="dot.cx" :cy="dot.cy" r="2.6" :fill="item.color" />
      </g>
      <g class="cs-line-chart__x">
        <text v-for="label in xLabels" :key="label.x" :x="label.x" :y="height - 8" text-anchor="middle">{{ label.text }}</text>
      </g>
    </svg>
    <div v-if="showLegend" class="cs-legend">
      <span v-for="item in renderedSeries" :key="item.name" class="cs-legend__item">
        <i :style="{ background: item.color }" />{{ item.name }}
      </span>
    </div>
  </div>
  <div v-else class="cs-chart-empty">暂无趋势数据</div>
</template>
