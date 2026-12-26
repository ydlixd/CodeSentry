<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { Message } from '@arco-design/web-vue';
import AppIcon from '@/components/AppIcon.vue';
import { useAppStore } from '@/stores/app';
import { useAuthStore } from '@/stores/auth';
import { THEME_COLORS, THEME_MODES, TIMEZONES, useThemeStore } from '@/stores/theme';
import type { Notification, ThemeColor, ThemeMode } from '@/api/types';

interface NavItem {
  path: string;
  name: string;
}

interface NavGroup {
  key: string;
  name: string;
  icon: string;
  items: NavItem[];
}

type PopKey = 'clock' | 'theme' | 'notif' | 'user';

/** 控制台外壳：类名、尺寸、间距取自 prototype/index.html 与 styles.css。 */
const router = useRouter();
const route = useRoute();
const app = useAppStore();
const auth = useAuthStore();
const theme = useThemeStore();

const navGroups: NavGroup[] = [
  { key: 'workbench', name: '工作台', icon: 'home', items: [{ path: '/dashboard', name: '风险概览' }] },
  {
    key: 'project',
    name: '项目管理',
    icon: 'folder',
    items: [
      { path: '/projects', name: '项目列表' },
      { path: '/repos', name: '仓库接入' }
    ]
  },
  {
    key: 'scan',
    name: '扫描任务',
    icon: 'scan',
    items: [
      { path: '/tasks', name: '任务列表' },
      { path: '/gate', name: '门禁判定' }
    ]
  },
  {
    key: 'risk',
    name: '风险视图',
    icon: 'shield',
    items: [
      { path: '/issues', name: '问题清单' },
      { path: '/board', name: '风险看板' },
      { path: '/result-exclusions', name: '结果名单' }
    ]
  },
  {
    key: 'rule',
    name: '规则中心',
    icon: 'rule',
    items: [
      { path: '/rules', name: '规则库' },
      { path: '/rule-sets', name: '规则集' },
      { path: '/rules/custom', name: '自定义规则' }
    ]
  },
  { key: 'report', name: '报表中心', icon: 'report', items: [{ path: '/reports', name: '报表列表' }] },
  {
    key: 'system',
    name: '系统管理',
    icon: 'setting',
    items: [
      { path: '/users', name: '用户与角色' },
      { path: '/settings', name: '系统配置' },
      { path: '/offline', name: '离线包与许可' },
      { path: '/ops', name: '运维监控' },
      { path: '/notifications', name: '通知中心' },
      { path: '/audit', name: '审计日志' },
      { path: '/audit-results', name: '结果审计' }
    ]
  }
];

const openGroups = reactive<Record<string, boolean>>({
  workbench: true,
  project: true,
  scan: true,
  risk: true,
  rule: true,
  report: true,
  system: true
});

const breadcrumbLinks: Record<string, string> = {
  工作台: '/dashboard',
  风险概览: '/dashboard',
  项目管理: '/projects',
  项目列表: '/projects',
  仓库接入: '/repos',
  扫描任务: '/tasks',
  任务列表: '/tasks',
  门禁判定: '/gate',
  风险视图: '/issues',
  问题清单: '/issues',
  风险看板: '/board',
  结果名单: '/result-exclusions',
  规则中心: '/rules',
  规则库: '/rules',
  规则集: '/rule-sets',
  自定义规则: '/rules/custom',
  报表中心: '/reports',
  报表列表: '/reports',
  报表预览: '/reports',
  系统管理: '/settings',
  系统配置: '/settings',
  用户与角色: '/users',
  离线包与许可: '/offline',
  运维监控: '/ops',
  审计日志: '/audit',
  通知中心: '/notifications',
  结果审计: '/audit-results'
};

const ROLE_LABELS: Record<string, string> = {
  SYS_ADMIN: '系统管理员',
  RULE_ADMIN: '规则管理员',
  PROJECT_OWNER: '项目负责人',
  DEVELOPER: '开发人员',
  AUDITOR: '审计员'
};

const TZ_NAMES: Record<string, string> = {
  'Asia/Shanghai': '中国标准时间 UTC+08:00',
  'Asia/Hong_Kong': '香港时间 UTC+08:00',
  'Asia/Singapore': '新加坡时间 UTC+08:00',
  'Asia/Tokyo': '日本标准时间 UTC+09:00',
  UTC: '协调世界时 UTC+00:00',
  'Europe/London': '格林尼治标准时间 UTC+00:00'
};

const activePath = computed(() => route.meta.activeMenu || route.path);

const breadcrumbs = computed<string[]>(() => {
  if (route.name === 'dashboard') {
    // 原型顶栏面包屑为「工作台 / 风险概览」
    return ['工作台', '风险概览'];
  }
  const meta = route.meta.breadcrumb;
  if (Array.isArray(meta) && meta.length) {
    return meta;
  }
  return route.meta.title ? [route.meta.title] : ['工作台'];
});

function breadcrumbTarget(label: string, index: number): string {
  if (index === breadcrumbs.value.length - 1) {
    return '';
  }
  return breadcrumbLinks[label] ?? '';
}

const userInitial = computed(() => (auth.displayName || '码').slice(0, 1));
/** 顶栏空间有限：超过 4 个字的显示名按尾部缩写（如「系统管理员」→「管理员」），完整名称保留在用户菜单。 */
const userShortName = computed(() => {
  const name = auth.displayName || '未登录';
  return name.length > 4 ? name.slice(-3) : name;
});

function roleCodeOf(value: unknown): string {
  if (typeof value === 'string') {
    return value;
  }
  if (value && typeof value === 'object' && 'code' in value) {
    return String((value as { code: unknown }).code ?? '');
  }
  return '';
}

const roleCode = computed(() => {
  const raw = auth.user?.roles as unknown;
  if (Array.isArray(raw)) {
    for (const item of raw) {
      const code = roleCodeOf(item);
      if (code) {
        return code;
      }
    }
  }
  return auth.roleCodes[0] ?? '';
});
const roleLabel = computed(() => ROLE_LABELS[roleCode.value] || roleCode.value || '系统用户');
const userMenuTitle = computed(() =>
  roleLabel.value && roleLabel.value !== auth.displayName ? `${auth.displayName} · ${roleLabel.value}` : auth.displayName
);
const modeName = computed(() => THEME_MODES.find((item) => item.code === theme.mode)?.name ?? theme.mode);
const syncText = computed(() => {
  if (theme.syncing) {
    return '正在同步偏好…';
  }
  if (theme.syncedAt) {
    return '已同步到服务端';
  }
  return '偏好保存于本地';
});

function isGroupActive(group: NavGroup): boolean {
  return group.items.some((item) => isItemActive(item));
}

function isItemActive(item: NavItem): boolean {
  if (activePath.value === item.path) {
    return true;
  }
  if (item.path === '/rule-sets' && route.path === '/rules' && route.query.tab === 'sets') {
    return true;
  }
  if (item.path === '/rules/custom' && route.path === '/rules' && route.query.tab === 'custom') {
    return true;
  }
  return false;
}

function toggleGroup(key: string): void {
  openGroups[key] = !openGroups[key];
}

function navigate(path: string): void {
  closePops();
  if (route.path !== path) {
    void router.push(path);
  }
}

/* ---------- 顶栏浮层 ---------- */
const activePop = ref<PopKey | null>(null);

function togglePop(key: PopKey): void {
  const next = activePop.value === key ? null : key;
  activePop.value = next;
  if (next === 'notif') {
    void app.fetchNotifications(true);
  }
}

function closePops(): void {
  activePop.value = null;
}

/* ---------- 系统时钟 ---------- */
const now = ref(new Date());
let clockTimer: number | undefined;

function pad2(value: number): string {
  return value < 10 ? `0${value}` : String(value);
}

const timeText = computed(() => {
  try {
    const parts = new Intl.DateTimeFormat('en-GB', {
      timeZone: theme.timezone,
      hour: '2-digit',
      minute: '2-digit',
      second: '2-digit',
      hour12: false
    }).formatToParts(now.value);
    const map: Record<string, string> = {};
    parts.forEach((part) => {
      map[part.type] = part.value;
    });
    const hour = map.hour === '24' ? '00' : map.hour;
    return `${hour}:${map.minute}:${map.second}`;
  } catch {
    return `${pad2(now.value.getHours())}:${pad2(now.value.getMinutes())}:${pad2(now.value.getSeconds())}`;
  }
});

const dateText = computed(() => {
  try {
    const parts = new Intl.DateTimeFormat('en-GB', {
      timeZone: theme.timezone,
      year: 'numeric',
      month: '2-digit',
      day: '2-digit'
    }).formatToParts(now.value);
    const map: Record<string, string> = {};
    parts.forEach((part) => {
      map[part.type] = part.value;
    });
    return `${map.year}-${map.month}-${map.day}`;
  } catch {
    return `${now.value.getFullYear()}-${pad2(now.value.getMonth() + 1)}-${pad2(now.value.getDate())}`;
  }
});

const weekText = computed(() => {
  try {
    return new Intl.DateTimeFormat('zh-CN', { timeZone: theme.timezone, weekday: 'long' }).format(now.value);
  } catch {
    return `星期${'日一二三四五六'.charAt(now.value.getDay())}`;
  }
});

const tzName = computed(() => TZ_NAMES[theme.timezone] ?? TIMEZONES.find((item) => item.value === theme.timezone)?.label ?? theme.timezone);

/* ---------- 主题面板 ---------- */
function setThemeMode(mode: ThemeMode): void {
  theme.setMode(mode);
}

function setThemeColor(color: ThemeColor): void {
  theme.setColor(color);
}

function swatchStyle(primary: string, active: boolean): Record<string, string> {
  return {
    background: primary,
    boxShadow: active ? `0 0 0 2px var(--card), 0 0 0 3.5px ${primary}` : 'inset 0 0 0 1px rgba(0, 0, 0, .08)'
  };
}

/* ---------- 通知 ---------- */
/** 顶栏「查看全部」：跳转到通知中心列表。 */
function goNotificationCenter(): void {
  closePops();
  void router.push('/notifications');
}

function isUnread(item: Notification): boolean {
  return !(item.read ?? item.readFlag ?? false);
}

function notifTime(value?: string): string {
  if (!value) {
    return '';
  }
  return value ? value.replace('T', ' ').slice(5, 16) : '';
}

async function openNotification(item: Notification): Promise<void> {
  try {
    await app.markRead(item.id);
  } catch {
    // 已读失败不阻塞跳转
  }
  closePops();
  if (item.link) {
    void router.push(item.link);
  }
}

async function markAllRead(): Promise<void> {
  const unread = app.notifications.filter(isUnread);
  await Promise.all(
    unread.map((item) =>
      app.markRead(item.id).catch(() => {
        // 单条失败不影响其它通知
      })
    )
  );
  Message.success('已全部标记为已读');
}

/* ---------- 用户菜单 ---------- */
function goPage(path: string): void {
  closePops();
  void router.push(path);
}

function logout(): void {
  closePops();
  auth.logout();
  Message.success('已安全退出');
  void router.replace('/login');
}

/* ---------- 全局搜索 ---------- */
const searchOpen = ref(false);
const searchKeyword = ref('');
const searchInputRef = ref<HTMLInputElement | null>(null);

const allNavItems = computed(() => navGroups.flatMap((group) => group.items));

const searchResults = computed(() => {
  const query = searchKeyword.value.trim().toLowerCase();
  if (!query) {
    return [];
  }
  return allNavItems.value.filter(
    (item) => item.name.toLowerCase().includes(query) || item.path.toLowerCase().includes(query)
  );
});

function openSearch(): void {
  closePops();
  searchOpen.value = true;
  void nextTick(() => {
    searchInputRef.value?.focus();
  });
}

function gotoSearch(path: string): void {
  searchOpen.value = false;
  searchKeyword.value = '';
  void router.push(path);
}

/* ---------- 全局事件 ---------- */
function onDocumentClick(event: MouseEvent): void {
  const target = event.target as HTMLElement | null;
  if (target && target.closest('.pop-wrap')) {
    return;
  }
  closePops();
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape') {
    closePops();
    searchOpen.value = false;
    return;
  }
  const tag = document.activeElement?.tagName ?? '';
  if (event.key === '/' && !/^(INPUT|TEXTAREA|SELECT)$/.test(tag)) {
    event.preventDefault();
    openSearch();
  }
}

watch(
  () => route.path,
  () => {
    closePops();
    searchOpen.value = false;
  }
);

onMounted(() => {
  document.body.dataset.deploy = app.deployMode;
  void theme.loadRemote();
  void app.fetchNotifications();
  clockTimer = window.setInterval(() => {
    now.value = new Date();
  }, 1000);
  document.addEventListener('click', onDocumentClick);
  document.addEventListener('keydown', onKeydown);
});

onBeforeUnmount(() => {
  if (clockTimer) {
    window.clearInterval(clockTimer);
  }
  document.removeEventListener('click', onDocumentClick);
  document.removeEventListener('keydown', onKeydown);
});
</script>

<template>
  <div class="shell">
    <aside class="sidebar">
      <div class="brand">
        <div class="brand__logo" aria-hidden="true">
          <svg width="34" height="34" viewBox="0 0 34 34" fill="none">
            <path
              d="M17 2.6 29 6.7v9.1c0 7.4-4.9 13.1-12 15.8C9.9 28.9 5 23.2 5 15.8V6.7L17 2.6Z"
              fill="#165DFF"
              fill-opacity=".16"
              stroke="#4E7BFF"
              stroke-width="1.5"
            />
            <circle cx="17" cy="15" r="7.6" stroke="#36CFC9" stroke-width="1.1" stroke-dasharray="3 3" opacity=".75" />
            <circle cx="17" cy="15" r="3.1" fill="#36CFC9" />
            <path d="M17 15 23.8 9.4" stroke="#E8F0FF" stroke-width="1.4" stroke-linecap="round" />
            <path
              d="M17 4.4v2.8M17 22.8v2.8M6.4 15h2.8M24.8 15h2.8"
              stroke="#4E7BFF"
              stroke-width="1.1"
              stroke-linecap="round"
              opacity=".65"
            />
          </svg>
        </div>
        <div class="brand__text">
          <div class="brand__name">码巡 CodeSentry</div>
          <div class="brand__slogan">巡代码，识隐患</div>
        </div>
      </div>

      <nav class="nav" aria-label="主导航">
        <div v-for="group in navGroups" :key="group.key" class="nav-group" :class="{ 'is-open': openGroups[group.key] }">
          <button
            type="button"
            class="nav-group__head"
            :class="{ 'is-active': isGroupActive(group) }"
            :title="group.name"
            @click="toggleGroup(group.key)"
          >
            <AppIcon :name="group.icon" :size="16" class="nav-ico" />
            <span>{{ group.name }}</span>
            <AppIcon name="right" :size="10" class="nav-arrow" />
          </button>
          <div class="nav-sub">
            <button
              v-for="item in group.items"
              :key="item.path"
              type="button"
              class="nav-item"
              :class="{ 'is-active': isItemActive(item) }"
              :title="item.name"
              @click="navigate(item.path)"
            >
              <span>{{ item.name }}</span>
            </button>
          </div>
        </div>
      </nav>

      <div class="sidebar__foot">
        <span class="sidebar__dot" />
        <span>CodeSentry {{ app.version }}</span>
      </div>
    </aside>

    <div class="main">
      <header class="topbar">
        <div class="topbar__left">
          <nav class="crumb" aria-label="面包屑">
            <router-link to="/dashboard" class="crumb__home" title="工作台">
              <AppIcon name="home" :size="13" />
            </router-link>
            <span class="crumb__sep">/</span>
            <template v-for="(item, index) in breadcrumbs" :key="`${item}-${index}`">
              <router-link v-if="breadcrumbTarget(item, index)" :to="breadcrumbTarget(item, index)" class="crumb__link">
                {{ item }}
              </router-link>
              <b v-else-if="index === breadcrumbs.length - 1">{{ item }}</b>
              <span v-else>{{ item }}</span>
              <span v-if="index < breadcrumbs.length - 1" class="crumb__sep">/</span>
            </template>
          </nav>
        </div>

        <div class="topbar__right">
          <span class="deploy-badge">{{ app.deployLabel }}</span>

          <div class="searchbox" id="searchbox" @click="openSearch">
            <span class="searchbox__icon" aria-hidden="true">
              <svg width="15" height="15" viewBox="0 0 16 16" fill="none">
                <circle cx="7.2" cy="7.2" r="4.6" stroke="#86909C" stroke-width="1.3" />
                <path d="M10.6 10.6 14 14" stroke="#86909C" stroke-width="1.3" stroke-linecap="round" />
              </svg>
            </span>
            <input
              id="global-search"
              class="searchbox__input"
              type="text"
              placeholder="搜索问题 / 项目 / 规则"
              autocomplete="off"
              @click.stop="openSearch"
              @keydown.enter.prevent="openSearch"
            />
            <kbd class="searchbox__kbd">/</kbd>
          </div>

          <div v-if="theme.showClock" class="pop-wrap">
            <button class="clock-btn" id="clock-btn" type="button" title="系统时间与时区" aria-label="系统时间" @click="togglePop('clock')">
              <AppIcon name="clock" :size="15" />
              <span class="clock-btn__time num">{{ timeText }}</span>
              <span class="clock-btn__zone">{{ theme.timezoneAbbr }}</span>
            </button>
            <div v-if="activePop === 'clock'" class="popover popover--clock">
              <div class="pop-head">
                <span>系统时间</span>
                <span class="small muted">{{ theme.timezoneAbbr }}</span>
              </div>
              <div class="clock-pop__body">
                <div class="clock-pop__time">
                  <span>{{ timeText }}</span>
                  <span class="clock-pop__zone">{{ theme.timezoneAbbr }}</span>
                </div>
                <div class="clock-pop__date">{{ dateText }} {{ weekText }}</div>
                <div class="clock-pop__rows">
                  <div class="clock-pop__row"><span>时区</span><b>{{ theme.timezone }} · {{ theme.timezoneAbbr }}</b></div>
                  <div class="clock-pop__row"><span>时区说明</span><b>{{ tzName }}</b></div>
                  <div class="clock-pop__row"><span>与服务端偏差</span><b>+0.38 秒（模拟）</b></div>
                  <div class="clock-pop__row"><span>同步状态</span><b>已同步（NTP）</b></div>
                </div>
                <div class="clock-pop__tip">时间按用户时区渲染并每秒刷新；标签页隐藏时暂停计时以降低开销，恢复可见后立即校准。</div>
              </div>
            </div>
          </div>

          <div class="pop-wrap">
            <button class="icon-btn" id="theme-btn" type="button" title="外观主题" aria-label="外观主题" @click="togglePop('theme')">
              <AppIcon name="palette" :size="18" />
            </button>
            <div v-if="activePop === 'theme'" class="popover popover--theme">
              <div class="pop-head">
                <span>外观主题</span>
                <span class="small muted">{{ modeName }}</span>
              </div>
              <div class="theme-pop__body">
                <div class="theme-pop__label"><span>模式</span><span class="small">切换即时生效，不刷新页面</span></div>
                <div class="seg">
                  <button
                    v-for="item in THEME_MODES"
                    :key="item.code"
                    type="button"
                    class="seg__btn"
                    :class="{ 'is-on': theme.mode === item.code }"
                    @click="setThemeMode(item.code)"
                  >
                    {{ item.name }}
                  </button>
                </div>
                <div class="theme-pop__label">
                  <span>主题色</span>
                  <span class="small">{{ theme.colorDef.name }} · {{ theme.colorDef.primary }}</span>
                </div>
                <div class="swatches">
                  <button
                    v-for="item in THEME_COLORS"
                    :key="item.code"
                    type="button"
                    class="swatch"
                    :class="{ 'is-on': theme.color === item.code }"
                    :style="swatchStyle(item.primary, theme.color === item.code)"
                    :title="`${item.name} ${item.primary}`"
                    :aria-label="item.name"
                    @click="setThemeColor(item.code)"
                  >
                    <AppIcon v-if="theme.color === item.code" name="check" :size="13" />
                  </button>
                </div>
                <div class="small muted mt-8">深色模式覆盖侧栏、顶栏、卡片、表格、表单、弹窗与代码块；A4 报表保持白纸黑字。</div>
              </div>
              <div class="theme-pop__foot">
                <button class="btn btn--sm" type="button" @click="theme.reset()">恢复默认</button>
                <span class="cell-mono">{{ syncText }}</span>
              </div>
            </div>
          </div>

          <div class="pop-wrap">
            <button class="icon-btn" id="notif-btn" type="button" title="通知" aria-label="通知" @click="togglePop('notif')">
              <AppIcon name="bell" :size="18" />
              <span v-if="app.unreadCount > 0" class="badge-dot" id="notif-dot">{{ app.unreadCount }}</span>
            </button>
            <div v-if="activePop === 'notif'" class="popover">
              <div class="pop-head">
                <span>通知</span>
                <span class="small muted">{{ app.unreadCount }} 条未读</span>
              </div>
              <div class="notif-list">
                <div v-if="app.notificationLoading" class="notif-empty">通知加载中…</div>
                <template v-else-if="app.notifications.length">
                  <div v-for="item in app.notifications" :key="item.id" class="notif-item" @click="openNotification(item)">
                    <div class="notif-item__title">
                      <i v-if="isUnread(item)" class="notif-unread" />
                      {{ item.title }}
                    </div>
                    <div class="notif-item__desc">{{ item.content || '点击查看详情' }}</div>
                    <div class="notif-item__time">{{ notifTime(item.sentAt || item.createdAt) }}</div>
                  </div>
                  <button class="pop-item" type="button" style="justify-content: center; color: var(--primary)" @click.stop="markAllRead">
                    全部标记为已读
                  </button>
                  <button class="pop-item" type="button" style="justify-content: center" @click.stop="goNotificationCenter">
                    查看全部通知
                  </button>
                </template>
                <template v-else>
                  <div class="notif-empty">暂无通知</div>
                  <button class="pop-item" type="button" style="justify-content: center" @click.stop="goNotificationCenter">
                    前往通知中心
                  </button>
                </template>
              </div>
            </div>
          </div>

          <div class="pop-wrap">
            <button class="avatar-btn" id="user-btn" type="button" aria-label="用户菜单" @click="togglePop('user')">
              <span class="avatar">{{ userInitial }}</span>
              <span class="avatar-btn__name">{{ userShortName }}</span>
              <svg width="10" height="10" viewBox="0 0 10 10" fill="none">
                <path d="M2 4l3 3 3-3" stroke="#86909C" stroke-width="1.3" stroke-linecap="round" stroke-linejoin="round" />
              </svg>
            </button>
            <div v-if="activePop === 'user'" class="popover popover--user">
              <div class="pop-head"><span>{{ userMenuTitle }}</span></div>
              <button class="pop-item" type="button" @click.stop="Message.info(`${auth.displayName} · ${roleLabel}`)">
                <AppIcon name="user" :size="14" />个人信息
              </button>
              <button class="pop-item" type="button" @click.stop="goPage('/settings')">
                <AppIcon name="setting" :size="14" />系统配置
              </button>
              <button class="pop-item" type="button" @click.stop="goPage('/settings')">
                <AppIcon name="key" :size="14" />许可与部署指纹
              </button>
              <div class="pop-divider" />
              <button class="pop-item pop-item--danger" type="button" @click.stop="logout">
                <AppIcon name="logout" :size="14" />退出登录
              </button>
            </div>
          </div>
        </div>
      </header>

      <main class="view">
        <router-view v-slot="{ Component }">
          <transition name="cs-fade" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </main>
    </div>

    <Teleport to="body">
      <div v-if="searchOpen" class="overlay" @click.self="searchOpen = false">
        <div class="modal modal--lg" role="dialog" aria-modal="true" aria-label="全局搜索">
          <div class="modal__head">
            <div class="modal__title">全局搜索</div>
            <button class="modal__close" type="button" aria-label="关闭" @click="searchOpen = false">✕</button>
          </div>
          <div class="modal__body">
            <div class="searchbox" style="width: 100%; height: 38px; border-color: var(--primary); background: #fff">
              <span class="searchbox__icon" aria-hidden="true">
                <svg width="15" height="15" viewBox="0 0 16 16" fill="none">
                  <circle cx="7.2" cy="7.2" r="4.6" stroke="#86909C" stroke-width="1.3" />
                  <path d="M10.6 10.6 14 14" stroke="#86909C" stroke-width="1.3" stroke-linecap="round" />
                </svg>
              </span>
              <input
                ref="searchInputRef"
                v-model="searchKeyword"
                class="searchbox__input"
                type="text"
                placeholder="输入问题标题、编号、项目或规则 ID"
                autocomplete="off"
                style="font-size: 13px"
              />
            </div>
            <div class="mt-12" style="max-height: 52vh; overflow: auto">
              <div v-if="!searchKeyword.trim()" class="search-empty">输入关键词开始搜索，例如「SQL」「PAY」「CS-JAVA」。</div>
              <div v-else-if="!searchResults.length" class="search-empty">没有找到与「{{ searchKeyword }}」匹配的内容。</div>
              <div v-else class="search-result-group">
                <div class="search-result-group__title">页面</div>
                <button
                  v-for="item in searchResults"
                  :key="item.path"
                  class="search-result"
                  type="button"
                  @click="gotoSearch(item.path)"
                >
                  <span class="search-result__title">{{ item.name }}</span>
                  <span class="search-result__meta">{{ item.path }}</span>
                </button>
              </div>
            </div>
          </div>
          <div class="modal__foot">
            <span class="small muted modal__foot-left">Esc 关闭 · 结果支持点击跳转</span>
            <button class="btn" type="button" @click="searchOpen = false">关闭</button>
          </div>
        </div>
      </div>
    </Teleport>
  </div>
</template>
