<script setup lang="ts">
/** 筛选栏：白色卡片容器，字段与操作按钮分区。 */
</script>

<template>
  <div class="cs-filters">
    <div class="cs-filters__fields">
      <slot />
    </div>
    <div v-if="$slots.actions" class="cs-filters__actions">
      <slot name="actions" />
    </div>
  </div>
</template>
