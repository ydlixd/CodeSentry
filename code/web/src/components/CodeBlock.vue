<script setup lang="ts">
import { computed } from 'vue';
import { Message } from '@arco-design/web-vue';
import { buildCodeLines } from '@/utils/code';
import AppIcon from './AppIcon.vue';

/** 代码片段：行号 + 命中行高亮 + 简易语法着色。 */
const props = withDefaults(
  defineProps<{
    code?: string;
    startLine?: number;
    hitLine?: number;
    language?: string;
    filePath?: string;
    meta?: string;
    maxHeight?: number;
  }>(),
  {
    code: '',
    startLine: 1,
    hitLine: 0,
    language: 'JAVA',
    filePath: '',
    meta: '',
    maxHeight: 360
  }
);

const lines = computed(() => buildCodeLines(props.code || '// 无代码片段', props.startLine, props.hitLine, props.language));

async function copyCode(): Promise<void> {
  try {
    await navigator.clipboard.writeText(props.code || '');
    Message.success('代码片段已复制');
  } catch {
    Message.error('复制失败，请手动选择代码');
  }
}
</script>

<template>
  <div class="cs-code">
    <div class="cs-code__head">
      <span class="cs-code__path">{{ filePath || '代码片段' }}</span>
      <span class="cs-code__meta">{{ meta }}</span>
      <button class="cs-code__copy" type="button" @click="copyCode">
        <AppIcon name="copy" :size="12" />复制
      </button>
    </div>
    <div class="cs-code__body" :style="{ maxHeight: `${maxHeight}px` }">
      <div v-for="line in lines" :key="line.no" class="cs-code__line" :class="{ 'is-hit': line.hit }">
        <span class="cs-code__no">{{ line.no }}</span>
        <code class="cs-code__text" v-html="line.html || '&nbsp;'" />
        <span v-if="line.hit" class="cs-code__mark">← 命中行</span>
      </div>
    </div>
  </div>
</template>
