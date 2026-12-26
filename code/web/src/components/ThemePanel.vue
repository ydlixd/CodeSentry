<script setup lang="ts">
import { Message } from '@arco-design/web-vue';
import { THEME_COLORS, THEME_MODES, useThemeStore } from '@/stores/theme';
import AppIcon from './AppIcon.vue';

/** 主题面板：浅色/深色/跟随系统 + 6 套主题色，修改即持久化并同步服务端。 */
const theme = useThemeStore();

function chooseMode(mode: 'LIGHT' | 'DARK' | 'AUTO'): void {
  theme.setMode(mode);
  Message.info(`已切换为${THEME_MODES.find((item) => item.code === mode)?.name ?? mode}模式`);
}

function chooseColor(code: 'BLUE' | 'CYAN' | 'INDIGO' | 'GREEN' | 'PURPLE' | 'ORANGE'): void {
  theme.setColor(code);
  const def = THEME_COLORS.find((item) => item.code === code);
  Message.success(`主题色已切换：${def?.name ?? code}`);
}

function reset(): void {
  theme.reset();
  Message.success('已恢复默认主题：浅色 · 拂晓蓝');
}
</script>

<template>
  <div class="cs-theme-panel">
    <div class="cs-theme-panel__title">
      <span>外观主题</span>
      <span class="cs-muted">偏好保存到账号</span>
    </div>

    <div class="cs-theme-panel__modes">
      <button
        v-for="item in THEME_MODES"
        :key="item.code"
        type="button"
        class="cs-theme-mode"
        :class="{ 'is-active': theme.mode === item.code }"
        @click="chooseMode(item.code)"
      >
        <AppIcon :name="item.code === 'LIGHT' ? 'sun' : item.code === 'DARK' ? 'moon' : 'monitor'" :size="16" />
        <b>{{ item.name }}</b>
        <span>{{ item.desc }}</span>
      </button>
    </div>

    <div class="cs-theme-panel__label">主题色</div>
    <div class="cs-theme-colors">
      <button
        v-for="item in THEME_COLORS"
        :key="item.code"
        type="button"
        class="cs-theme-color"
        :class="{ 'is-active': theme.color === item.code }"
        :style="{ '--swatch': item.primary }"
        :title="`${item.name} ${item.primary}`"
        @click="chooseColor(item.code)"
      >
        <span class="cs-theme-color__dot" />
        <span>{{ item.name }}</span>
      </button>
    </div>

    <div class="cs-theme-panel__foot">
      <span class="cs-muted">
        {{ theme.syncing ? '正在同步偏好…' : theme.syncedAt ? '偏好已同步到服务端' : '偏好保存于本地' }}
      </span>
      <a-button size="mini" type="text" @click="reset">恢复默认</a-button>
    </div>
  </div>
</template>
