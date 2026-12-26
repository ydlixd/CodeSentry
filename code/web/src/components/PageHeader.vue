<script setup lang="ts">
/** 页面标题区：标题、描述与右侧动作。 */
defineProps<{
  title: string;
  description?: string;
}>();
</script>

<template>
  <div class="cs-page-head">
    <div class="cs-page-head__main">
      <h1>{{ title }}</h1>
      <p v-if="description" class="cs-page-head__desc">{{ description }}</p>
    </div>
    <div v-if="$slots.actions" class="cs-page-head__actions">
      <slot name="actions" />
    </div>
  </div>
</template>
