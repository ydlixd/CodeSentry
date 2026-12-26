import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import * as notificationApi from '@/api/notifications';
import type { Notification } from '@/api/types';

const COLLAPSE_KEY = 'codesentry.sidebar.collapsed';

/** 应用级状态：部署形态、侧栏折叠与站内通知。 */
export const useAppStore = defineStore('app', () => {
  const deployMode = ref<'offline' | 'online'>(
    (import.meta.env.VITE_DEPLOY_MODE as 'offline' | 'online' | undefined) === 'online' ? 'online' : 'offline'
  );
  const appTitle = ref(import.meta.env.VITE_APP_TITLE || '码巡 CodeSentry');
  const version = ref('v1.0');
  const collapsed = ref(window.localStorage.getItem(COLLAPSE_KEY) === '1');
  const notifications = ref<Notification[]>([]);
  const notificationLoading = ref(false);
  const notificationLoaded = ref(false);

const deployLabel = computed(() => (deployMode.value === 'offline' ? '离线部署' : '在线版'));
  const unreadCount = computed(
    () => notifications.value.filter((item) => !(item.read ?? item.readFlag ?? false)).length
  );

  function toggleSidebar(): void {
    collapsed.value = !collapsed.value;
    window.localStorage.setItem(COLLAPSE_KEY, collapsed.value ? '1' : '0');
  }

  async function fetchNotifications(force = false): Promise<void> {
    if (notificationLoading.value || (notificationLoaded.value && !force)) {
      return;
    }
    notificationLoading.value = true;
    try {
      const result = await notificationApi.listNotifications({ page: 1, size: 20 });
      notifications.value = result.items ?? [];
      notificationLoaded.value = true;
    } catch {
      notifications.value = [];
    } finally {
      notificationLoading.value = false;
    }
  }

  async function markRead(id: Notification['id']): Promise<void> {
    const target = notifications.value.find((item) => String(item.id) === String(id));
    if (!target || target.read || target.readFlag === 1) {
      return;
    }
    await notificationApi.markNotificationRead(id);
    target.read = true;
    target.readFlag = 1;
    target.read = true;
  }

  return {
    deployMode,
    deployLabel,
    appTitle,
    version,
    collapsed,
    notifications,
    notificationLoading,
    notificationLoaded,
    unreadCount,
    toggleSidebar,
    fetchNotifications,
    markRead
  };
});
