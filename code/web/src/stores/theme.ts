import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import * as authApi from '@/api/auth';
import type { ThemeColor, ThemeMode, UserPreference } from '@/api/types';
import { getAccessToken } from '@/utils/auth-token';
import { safeJsonParse } from '@/utils/safe-json';

export interface ThemeColorDef {
  code: ThemeColor;
  name: string;
  primary: string;
  strong: string;
  weak: string;
  bg: string;
  rgb: string;
}

export const THEME_COLORS: ThemeColorDef[] = [
  { code: 'BLUE', name: '拂晓蓝', primary: '#165DFF', strong: '#0E42D2', weak: '#E8F0FF', bg: '#F2F7FF', rgb: '22, 93, 255' },
  { code: 'CYAN', name: '青碧', primary: '#0FC6C2', strong: '#0B9E9B', weak: '#E0FAF9', bg: '#F0FDFC', rgb: '15, 198, 194' },
  { code: 'INDIGO', name: '靛蓝', primary: '#4F46E5', strong: '#3D35C7', weak: '#ECEAFF', bg: '#F5F3FF', rgb: '79, 70, 229' },
  { code: 'GREEN', name: '极光绿', primary: '#00B42A', strong: '#00891F', weak: '#E8FFEA', bg: '#F2FFF5', rgb: '0, 180, 42' },
  { code: 'PURPLE', name: '酱紫', primary: '#7C3AED', strong: '#6427D1', weak: '#F3EEFF', bg: '#FAF5FF', rgb: '124, 58, 237' },
  { code: 'ORANGE', name: '日暮橙', primary: '#FF7D00', strong: '#D96500', weak: '#FFF3E8', bg: '#FFF9F2', rgb: '255, 125, 0' }
];

export const THEME_MODES: { code: ThemeMode; name: string; desc: string }[] = [
  { code: 'LIGHT', name: '浅色', desc: '明亮办公环境' },
  { code: 'DARK', name: '深色', desc: '低光环境护眼' },
  { code: 'AUTO', name: '跟随系统', desc: '随操作系统外观切换' }
];

export const TIMEZONES: { value: string; label: string; abbr: string }[] = [
  { value: 'Asia/Shanghai', label: '中国标准时间（CST）', abbr: 'CST' },
  { value: 'Asia/Hong_Kong', label: '香港时间（HKT）', abbr: 'HKT' },
  { value: 'Asia/Singapore', label: '新加坡时间（SGT）', abbr: 'SGT' },
  { value: 'Asia/Tokyo', label: '日本标准时间（JST）', abbr: 'JST' },
  { value: 'UTC', label: '协调世界时（UTC）', abbr: 'UTC' },
  { value: 'Europe/London', label: '英国时间（GMT/BST）', abbr: 'GMT' }
];

const STORAGE_KEY = 'codesentry.pref.v1';

interface PersistedPref {
  mode: ThemeMode;
  color: ThemeColor;
  timezone: string;
  showClock: boolean;
  pageSize: number;
}

function defaults(): PersistedPref {
  return { mode: 'LIGHT', color: 'BLUE', timezone: 'Asia/Shanghai', showClock: true, pageSize: 20 };
}

function readLocal(): PersistedPref {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) {
      return defaults();
    }
    // add by ydlixd 20261210 FE-QA-05：localStorage 可能被手工改坏或残留旧版本结构，解析失败/非对象时回退默认偏好，避免页面白屏。
    const parsed = safeJsonParse<Partial<PersistedPref> | null>(raw, null, 'theme.readLocal');
    if (!parsed || typeof parsed !== 'object') {
      return defaults();
    }
    return { ...defaults(), ...parsed };
  } catch {
    return defaults();
  }
}

function systemPrefersDark(): boolean {
  return window.matchMedia('(prefers-color-scheme: dark)').matches;
}

/** 将十六进制主色转换为 RGB 三元组，供 rgba 使用。 */
function hexToRgb(hex: string): string {
  const normalized = hex.replace('#', '');
  const value = Number.parseInt(normalized, 16);
  return `${(value >> 16) & 255}, ${(value >> 8) & 255}, ${value & 255}`;
}

/** 与白色 / 黑色按比例混合，生成 Arco 的 1-7 主色阶。 */
function mixHex(hex: string, target: '#ffffff' | '#000000', weight: number): string {
  const source = hex.replace('#', '');
  const targetValue = target === '#ffffff' ? 255 : 0;
  const sourceValue = Number.parseInt(source, 16);
  const channels = [(sourceValue >> 16) & 255, (sourceValue >> 8) & 255, sourceValue & 255];
  return `#${channels
    .map((channel) => Math.round(channel * (1 - weight) + targetValue * weight).toString(16).padStart(2, '0'))
    .join('')}`;
}

/** 主题：模式（浅色/深色/跟随系统）、6 套主色、时区与时间显示偏好，持久化到 localStorage + 用户偏好接口。 */
export const useThemeStore = defineStore('theme', () => {
  const initial = readLocal();
  const mode = ref<ThemeMode>(initial.mode);
  const color = ref<ThemeColor>(initial.color);
  const timezone = ref(initial.timezone);
  const showClock = ref(initial.showClock);
  const pageSize = ref(initial.pageSize);
  const syncing = ref(false);
  const syncedAt = ref('');
  let syncTimer: number | undefined;
  let mediaBound = false;

  const colorDef = computed<ThemeColorDef>(
    () => THEME_COLORS.find((item) => item.code === color.value) ?? THEME_COLORS[0]
  );
  const resolvedMode = computed<'light' | 'dark'>(() => {
    if (mode.value === 'AUTO') {
      return systemPrefersDark() ? 'dark' : 'light';
    }
    return mode.value === 'DARK' ? 'dark' : 'light';
  });
  const effectiveMode = computed<ThemeMode>(() => (resolvedMode.value === 'dark' ? 'DARK' : 'LIGHT'));
  const timezoneAbbr = computed(
    () => TIMEZONES.find((item) => item.value === timezone.value)?.abbr ?? timezone.value.split('/').pop() ?? ''
  );

  function apply(): void {
    const root = document.documentElement;
    const dark = resolvedMode.value === 'dark';
    root.dataset.theme = dark ? 'dark' : 'light';
    root.style.colorScheme = dark ? 'dark' : 'light';
    document.body.setAttribute('arco-theme', dark ? 'dark' : 'light');

    const def = colorDef.value;
    root.style.setProperty('--cs-primary', def.primary);
    root.style.setProperty('--cs-primary-strong', def.strong);
    root.style.setProperty('--cs-primary-weak', def.weak);
    root.style.setProperty('--cs-primary-bg', def.bg);
    root.style.setProperty('--cs-primary-rgb', def.rgb || hexToRgb(def.primary));
    // Arco Design 主色阶（1-7），保证按钮、链接、选中态跟随主题色
    const shades = [
      mixHex(def.primary, '#ffffff', 0.9),
      mixHex(def.primary, '#ffffff', 0.78),
      mixHex(def.primary, '#ffffff', 0.62),
      mixHex(def.primary, '#ffffff', 0.42),
      mixHex(def.primary, '#ffffff', 0.16),
      def.primary,
      def.strong
    ];
    shades.forEach((shade, index) => {
      root.style.setProperty(`--primary-${index + 1}`, hexToRgb(shade));
    });
  }

  function persistLocal(): void {
    const payload: PersistedPref = {
      mode: mode.value,
      color: color.value,
      timezone: timezone.value,
      showClock: showClock.value,
      pageSize: pageSize.value
    };
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(payload));
  }

  function toPreference(): UserPreference {
    return {
      themeMode: mode.value,
      themeColor: color.value,
      timezone: timezone.value,
      showClock: showClock.value ? 1 : 0,
      pageSize: pageSize.value
    };
  }

  /** 推送偏好到服务端（localStorage 始终即时生效）。 */
  async function pushRemote(): Promise<boolean> {
    if (!getAccessToken()) {
      return false;
    }
    syncing.value = true;
    try {
      await authApi.updatePreferences(toPreference());
      syncedAt.value = new Date().toISOString();
      return true;
    } catch {
      return false;
    } finally {
      syncing.value = false;
    }
  }

  function scheduleRemoteSync(): void {
    window.clearTimeout(syncTimer);
    syncTimer = window.setTimeout(() => {
      void pushRemote();
    }, 500);
  }

  function commit(): void {
    persistLocal();
    apply();
    scheduleRemoteSync();
  }

  function setMode(next: ThemeMode): void {
    mode.value = next;
    commit();
  }

  function setColor(next: ThemeColor): void {
    color.value = next;
    commit();
  }

  function setTimezone(next: string): void {
    timezone.value = next;
    commit();
  }

  function setShowClock(next: boolean): void {
    showClock.value = next;
    commit();
  }

  function setPageSize(next: number): void {
    pageSize.value = next;
    commit();
  }

  function reset(): void {
    const def = defaults();
    mode.value = def.mode;
    color.value = def.color;
    timezone.value = def.timezone;
    showClock.value = def.showClock;
    pageSize.value = def.pageSize;
    commit();
  }

  /** 登录后从服务端读取偏好并合并（服务端为空时保留本地）。 */
  async function loadRemote(): Promise<void> {
    try {
      const pref = await authApi.getPreferences();
      if (pref) {
        mode.value = pref.themeMode || mode.value;
        color.value = pref.themeColor || color.value;
        timezone.value = pref.timezone || timezone.value;
        showClock.value = Boolean(pref.showClock);
        pageSize.value = pref.pageSize || pageSize.value;
        persistLocal();
        apply();
        syncedAt.value = new Date().toISOString();
      }
    } catch {
      // 偏好接口不可用时保持本地设置
    }
  }

  function init(): void {
    apply();
    if (!mediaBound) {
      const media = window.matchMedia('(prefers-color-scheme: dark)');
      media.addEventListener('change', () => {
        if (mode.value === 'AUTO') {
          apply();
        }
      });
      mediaBound = true;
    }
  }

  return {
    mode,
    color,
    timezone,
    showClock,
    pageSize,
    syncing,
    syncedAt,
    colorDef,
    resolvedMode,
    effectiveMode,
    timezoneAbbr,
    init,
    apply,
    setMode,
    setColor,
    setTimezone,
    setShowClock,
    setPageSize,
    reset,
    loadRemote,
    pushRemote
  };
});
