<script setup lang="ts">
import AppIcon from './AppIcon.vue';

/** 空态：数据为空或接口失败时展示，可带一个恢复动作。 */
withDefaults(
  defineProps<{
    title?: string;
    description?: string;
    actionText?: string;
    icon?: string;
  }>(),
  { title: '暂无数据', description: '当前条件下没有可展示的记录。', actionText: '', icon: 'scan' }
);

const emit = defineEmits<{ action: [] }>();
</script>

<template>
  <div class="cs-empty">
    <div class="cs-empty__art">
      <AppIcon :name="icon" :size="30" :stroke-width="1.2" />
    </div>
    <div class="cs-empty__title">{{ title }}</div>
    <div class="cs-empty__desc">{{ description }}</div>
    <slot name="extra" />
    <a-button v-if="actionText" size="small" type="outline" @click="emit('action')">
      {{ actionText }}
    </a-button>
  </div>
</template>
