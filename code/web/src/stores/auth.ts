import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import * as authApi from '@/api/auth';
import type { LoginRequest, Role, User } from '@/api/types';
import { clearTokens, getAccessToken, setTokens } from '@/utils/auth-token';

/** 登录态：令牌、当前用户与角色判断。 */
export const useAuthStore = defineStore('auth', () => {
  const user = ref<User | null>(null);
  const loading = ref(false);
  const initialized = ref(false);

  const isLoggedIn = computed(() => Boolean(getAccessToken()));
  const displayName = computed(() => user.value?.displayName || user.value?.username || '未登录');
  const roles = computed<Role[]>(() => {
    if (!user.value) {
      return [];
    }
    if (user.value.roles?.length) {
      return user.value.roles;
    }
    return (user.value.roleCodes ?? []).map((code) => ({ code, name: code }));
  });
  const roleCodes = computed<string[]>(() => roles.value.map((role) => role.code));
  const isAdmin = computed(() => roleCodes.value.includes('SYS_ADMIN'));

  function hasRole(code: string): boolean {
    return roleCodes.value.includes(code);
  }

  async function fetchMe(): Promise<User> {
    const current = await authApi.getMe();
    user.value = current;
    initialized.value = true;
    return current;
  }

  /** 登录：保存令牌后立即拉取 /auth/me，确保进入工作台时用户信息完整。 */
  async function login(payload: LoginRequest): Promise<User> {
    loading.value = true;
    try {
      const result = await authApi.login(payload);
      setTokens({ accessToken: result.accessToken, refreshToken: result.refreshToken });
      if (result.user) {
        user.value = result.user;
      }
      const current = await fetchMe();
      return current;
    } catch (error) {
      clearTokens();
      user.value = null;
      throw error;
    } finally {
      loading.value = false;
    }
  }

  /** 若已有令牌但用户信息为空，尝试恢复会话。 */
  async function hydrate(): Promise<boolean> {
    if (!getAccessToken()) {
      initialized.value = true;
      return false;
    }
    try {
      await fetchMe();
      return true;
    } catch {
      reset();
      return false;
    }
  }

  function reset(): void {
    clearTokens();
    user.value = null;
    initialized.value = true;
  }

  function logout(): void {
    reset();
  }

  return {
    user,
    loading,
    initialized,
    isLoggedIn,
    displayName,
    roles,
    roleCodes,
    isAdmin,
    hasRole,
    login,
    fetchMe,
    hydrate,
    reset,
    logout
  };
});
