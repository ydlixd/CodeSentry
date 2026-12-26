<script setup lang="ts">
import AppIcon from './AppIcon.vue';

/** 指标卡：工作台/审计概览复用。 */
withDefaults(
  defineProps<{
    label: string;
    value: number | string;
    unit?: string;
    icon?: string;
    accent?: string;
    background?: string;
    foot?: string;
    clickable?: boolean;
  }>(),
  { unit: '', icon: 'report', accent: 'var(--cs-primary)', background: 'var(--cs-primary-bg)', foot: '', clickable: false }
);
</script>

<template>
  <section class="cs-card cs-kpi" :class="{ 'is-clickable': clickable }">
    <div class="cs-kpi__label">
      <span>{{ label }}</span>
      <span class="cs-kpi__icon" :style="{ color: accent, background }">
        <AppIcon :name="icon" :size="15" />
      </span>
    </div>
    <div class="cs-kpi__value">
      {{ value }}<span v-if="unit" class="cs-kpi__unit">{{ unit }}</span>
    </div>
    <div v-if="foot" class="cs-kpi__foot">{{ foot }}</div>
    <slot />
  </section>
</template>
