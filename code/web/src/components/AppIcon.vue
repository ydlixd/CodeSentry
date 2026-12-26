<script setup lang="ts">
import { computed } from 'vue';

/** 统一图标组件：沿用原型 20x20 线性图标路径，避免额外图标依赖。 */
const props = withDefaults(
  defineProps<{
    name: string;
    size?: number;
    strokeWidth?: number;
  }>(),
  { size: 16, strokeWidth: 1.5 }
);

const PATHS: Record<string, string> = {
  home: '<path d="M3 8.4 10 2.8l7 5.6V16a1.6 1.6 0 0 1-1.6 1.6H4.6A1.6 1.6 0 0 1 3 16V8.4Z"/><path d="M7.6 17.6v-5.2h4.8v5.2"/>',
  folder: '<path d="M2.8 5.6A1.6 1.6 0 0 1 4.4 4h3.4l1.6 2h6.2a1.6 1.6 0 0 1 1.6 1.6v6.8a1.6 1.6 0 0 1-1.6 1.6H4.4a1.6 1.6 0 0 1-1.6-1.6V5.6Z"/>',
  scan: '<rect x="2.6" y="3.2" width="14.8" height="13.6" rx="2"/><path d="M6 7.2h8M6 10h8M6 12.8h4.6"/>',
  shield: '<path d="M10 2.6 16.6 5v4.8c0 3.8-2.6 6.7-6.6 8-4-1.3-6.6-4.2-6.6-8V5L10 2.6Z"/><path d="m7.2 9.9 2 2 3.6-3.8"/>',
  rule: '<path d="M4.2 3.4h11.6v13.2H4.2z"/><path d="M7 6.6h6M7 9.8h6M7 13h3.6"/>',
  report: '<path d="M4 3.2h8l4 4v9.6H4z"/><path d="M12 3.2v4h4M7 11h6M7 14h4"/>',
  setting: '<circle cx="10" cy="10" r="2.6"/><path d="M10 2.8v1.8M10 15.4v1.8M2.8 10h1.8M15.4 10h1.8M4.9 4.9l1.3 1.3M13.8 13.8l1.3 1.3M15.1 4.9l-1.3 1.3M6.2 13.8l-1.3 1.3"/>',
  plus: '<path d="M10 4v12M4 10h12"/>',
  sync: '<path d="M16.4 8a6.6 6.6 0 0 0-11.7-2.4L2.8 7.4"/><path d="M2.8 4.2v3.2h3.2M3.6 12a6.6 6.6 0 0 0 11.7 2.4l1.9-1.8"/><path d="M17.2 15.8v-3.2h-3.2"/>',
  download: '<path d="M10 3v9M6.2 8.6 10 12.4l3.8-3.8M3.6 16.4h12.8"/>',
  upload: '<path d="M10 17V8M6.2 11.4 10 7.6l3.8 3.8M3.6 3.6h12.8"/>',
  eye: '<path d="M2 10s2.9-4.6 8-4.6S18 10 18 10s-2.9 4.6-8 4.6S2 10 2 10Z"/><circle cx="10" cy="10" r="2.2"/>',
  check: '<path d="m4 10.4 3.6 3.6L16 5.6"/>',
  close: '<path d="M5 5l10 10M15 5 5 15"/>',
  right: '<path d="m8 4.6 5.4 5.4L8 15.4"/>',
  user: '<circle cx="10" cy="6.6" r="2.8"/><path d="M3.8 16.6a6.2 6.2 0 0 1 12.4 0"/>',
  play: '<path d="M6.6 4.2 15 10l-8.4 5.8V4.2Z"/>',
  pause: '<path d="M7 4.4v11.2M13 4.4v11.2"/>',
  back: '<path d="M12 4 5.8 10 12 16M5.8 10h9.4"/>',
  copy: '<rect x="6.6" y="6.6" width="9.4" height="9.4" rx="1.4"/><path d="M13 6.6V4.8A1.4 1.4 0 0 0 11.6 3.4H4.8A1.4 1.4 0 0 0 3.4 4.8v6.8A1.4 1.4 0 0 0 4.8 13h1.8"/>',
  alert: '<path d="M10 3 18 17H2L10 3Z"/><path d="M10 8v4M10 14.4v.2"/>',
  info: '<circle cx="10" cy="10" r="7.4"/><path d="M10 9v4.4M10 6.6v.2"/>',
  clock: '<circle cx="10" cy="10" r="7.2"/><path d="M10 5.8V10l3 1.8"/>',
  file: '<path d="M5 3h6.6L16 7.4V17H5z"/><path d="M11.6 3v4.4H16"/>',
  branch: '<circle cx="6" cy="4.8" r="1.8"/><circle cx="6" cy="15.2" r="1.8"/><circle cx="14.2" cy="7.8" r="1.8"/><path d="M6 6.6v6.8M6 10.6c4.6 0 8.2-1.4 8.2-2.8"/>',
  filter: '<path d="M3.4 5h13.2M6.2 10h7.6M8.6 15h2.8"/>',
  more: '<circle cx="4.8" cy="10" r="1.1" fill="currentColor" stroke="none"/><circle cx="10" cy="10" r="1.1" fill="currentColor" stroke="none"/><circle cx="15.2" cy="10" r="1.1" fill="currentColor" stroke="none"/>',
  search: '<circle cx="8.8" cy="8.8" r="5.2"/><path d="m12.8 12.8 4 4"/>',
  bell: '<path d="M10 2.8a4.8 4.8 0 0 0-4.8 4.8v2.6L4 12.6h12l-1.2-2.4V7.6A4.8 4.8 0 0 0 10 2.8Z"/><path d="M8.2 15.8a1.9 1.9 0 0 0 3.6 0"/>',
  key: '<circle cx="7.2" cy="10.8" r="3.2"/><path d="M9.6 8.4 16.4 3.6M13.6 5.6l2 2M15.4 9.4 17 7.8"/>',
  logout: '<path d="M8 3.6H4.8A1.4 1.4 0 0 0 3.4 5v10a1.4 1.4 0 0 0 1.4 1.4H8M13 6.4 16.6 10 13 13.6M7.4 10h9.2"/>',
  palette: '<path d="M10 2.9a7.1 7.1 0 1 0 0 14.2c1 0 1.6-.7 1.6-1.6 0-.5-.2-.9-.5-1.2-.2-.3-.4-.6-.4-1 0-.8.6-1.4 1.4-1.4h1.3c1.7 0 3-1.4 3-3.1C16.4 5.3 13.6 2.9 10 2.9Z"/><circle cx="6.9" cy="8.1" r=".95" fill="currentColor" stroke="none"/><circle cx="10.3" cy="6.4" r=".95" fill="currentColor" stroke="none"/><circle cx="13.3" cy="8.5" r=".95" fill="currentColor" stroke="none"/>',
  sun: '<circle cx="10" cy="10" r="3.4"/><path d="M10 2.5v2M10 15.5v2M2.5 10h2M15.5 10h2M4.7 4.7l1.4 1.4M13.9 13.9l1.4 1.4M15.3 4.7l-1.4 1.4M6.1 13.9l-1.4 1.4"/>',
  moon: '<path d="M16.2 12.4A6.8 6.8 0 0 1 7.6 3.8 6.8 6.8 0 1 0 16.2 12.4Z"/>',
  monitor: '<rect x="2.8" y="3.4" width="14.4" height="10" rx="1.5"/><path d="M7.4 16.6h5.2M10 13.4v3.2"/>',
  menu: '<path d="M3.4 5.2h13.2M3.4 10h13.2M3.4 14.8h13.2"/>',
  collapse: '<path d="M11.8 5 6.8 10l5 5M3.4 4v12"/>',
  expand: '<path d="M8.2 5l5 5-5 5M16.6 4v12"/>',
  lock: '<rect x="4.4" y="8.8" width="11.2" height="8" rx="1.6"/><path d="M6.8 8.8V6.6a3.2 3.2 0 0 1 6.4 0v2.2"/>',
  calendar: '<rect x="3" y="4.6" width="14" height="12.4" rx="1.6"/><path d="M3 8.2h14M6.6 2.8v3.2M13.4 2.8v3.2"/>',
  trash: '<path d="M3.6 5.6h12.8M8 5.6V3.4h4v2.2M5.4 5.6l.8 11h7.6l.8-11"/>'
};

const path = computed(() => PATHS[props.name] ?? PATHS.info);
</script>

<template>
  <svg
    :width="size"
    :height="size"
    viewBox="0 0 20 20"
    fill="none"
    stroke="currentColor"
    :stroke-width="strokeWidth"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
  >
    <g v-html="path" />
  </svg>
</template>
