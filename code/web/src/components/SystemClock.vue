<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { useThemeStore, TIMEZONES } from '@/stores/theme';
import { useAppStore } from '@/stores/app';
import AppIcon from './AppIcon.vue';

/** 顶栏系统时钟：按用户时区展示 HH:mm:ss 与缩写。 */
const theme = useThemeStore();
const app = useAppStore();
const now = ref(new Date());
let timer: number | undefined;

const timeText = computed(() => {
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: theme.timezone,
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false
  }).formatToParts(now.value);
  const pick = (type: string): string => parts.find((part) => part.type === type)?.value ?? '00';
  const hour = pick('hour') === '24' ? '00' : pick('hour');
  return `${hour}:${pick('minute')}:${pick('second')}`;
});

const dateText = computed(() =>
  new Intl.DateTimeFormat('zh-CN', {
    timeZone: theme.timezone,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    weekday: 'long'
  }).format(now.value)
);

const zoneName = computed(
  () => TIMEZONES.find((item) => item.value === theme.timezone)?.label ?? theme.timezone
);

const offsetText = computed(() => {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: theme.timezone,
    timeZoneName: 'shortOffset'
  }).formatToParts(now.value);
  return parts.find((part) => part.type === 'timeZoneName')?.value ?? theme.timezoneAbbr;
});

onMounted(() => {
  timer = window.setInterval(() => {
    now.value = new Date();
  }, 1000);
});

onBeforeUnmount(() => {
  if (timer) {
    window.clearInterval(timer);
  }
});
</script>

<template>
  <a-popover position="br" trigger="click" :arrow="false">
    <button v-if="theme.showClock" class="cs-clock" type="button" title="系统时间与时区">
      <AppIcon name="clock" :size="15" />
      <span class="cs-clock__time">{{ timeText }}</span>
      <span class="cs-clock__zone">{{ theme.timezoneAbbr }}</span>
    </button>
    <template #content>
      <div class="cs-clock-pop">
        <div class="cs-clock-pop__main">{{ timeText }}</div>
        <div class="cs-clock-pop__date">{{ dateText }}</div>
        <div class="cs-clock-pop__row">
          <span>时区</span>
          <b>{{ zoneName }}</b>
        </div>
        <div class="cs-clock-pop__row">
          <span>偏移</span>
          <b>{{ offsetText }}</b>
        </div>
        <div class="cs-clock-pop__row">
          <span>部署形态</span>
          <b>{{ app.deployLabel }}</b>
        </div>
        <div class="cs-clock-pop__hint">时钟每秒刷新；在「系统设置」中可修改展示时区。</div>
      </div>
    </template>
  </a-popover>
</template>
