<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { Message } from '@arco-design/web-vue';
import { useRouter } from 'vue-router';
import AppIcon from '@/components/AppIcon.vue';
import * as userApi from '@/api/users';
import type { CreateUserPayload, Role, User } from '@/api/types';
import { formatDateTime } from '@/utils/format';

/** 用户与角色：用户表 + 角色权限说明卡 + 新增用户弹窗，版式对齐 prototype 第 18 页。 */
const router = useRouter();

const users = ref<User[]>([]);
const roles = ref<Role[]>([]);
const total = ref(0);
const loading = ref(false);
const createOpen = ref(false);
const creating = ref(false);

const form = reactive<CreateUserPayload>({
  username: '',
  displayName: '',
  password: '',
  roleCodes: []
});

const roleNameMap = computed(() => {
  const map = new Map<string, string>();
  roles.value.forEach((role) => map.set(role.code, role.name));
  return map;
});

const activeCount = computed(() => users.value.filter((item) => isActive(item)).length);

const roleCards = computed(() =>
  roles.value.slice(0, 6).map((role) => ({
    ...role,
    abilities: (role.permissions || '').split(',').filter(Boolean).slice(0, 3),
    scope: scopeLabel(role.dataScope)
  }))
);

function isActive(user: User): boolean {
  return user.status === 1 || user.status === '1' || user.status === 'ACTIVE';
}

function roleCodesOf(user: User): string[] {
  const raw = user.roles as unknown;
  if (Array.isArray(raw) && raw.length) {
    return raw.map((item) => (typeof item === 'string' ? item : String((item as Role).code ?? ''))).filter(Boolean);
  }
  return user.roleCodes ?? [];
}

function roleText(user: User): string {
  const codes = roleCodesOf(user);
  if (!codes.length) {
    return '未分配';
  }
  return codes.map((code) => roleNameMap.value.get(code) ?? code).join(' / ');
}

function scopeLabel(scope?: string): string {
  switch (scope) {
    case 'ALL':
      return '全部数据';
    case 'RULE_ALL':
      return '全部规则数据';
    case 'PROJECT':
      return '所属项目';
    case 'READ_ALL':
      return '全局只读';
    default:
      return scope || '未定义';
  }
}

function timeText(value?: string): string {
  return value ? formatDateTime(value) : '—';
}

async function load(): Promise<void> {
  loading.value = true;
  const results = await Promise.allSettled([userApi.listUsers({ page: 1, size: 100 }), userApi.listRoles()]);
  const [userResult, roleResult] = results;
  if (userResult.status === 'fulfilled') {
    users.value = userResult.value.items ?? [];
    total.value = userResult.value.total ?? users.value.length;
  } else {
    users.value = [];
    total.value = 0;
  }
  if (roleResult.status === 'fulfilled') {
    roles.value = roleResult.value;
  }
  loading.value = false;
}

async function toggleUser(user: User): Promise<void> {
  try {
    if (isActive(user)) {
      await userApi.disableUser(user.id);
      Message.success(`已禁用账号 ${user.username}`);
    } else {
      await userApi.enableUser(user.id);
      Message.success(`已启用账号 ${user.username}`);
    }
    await load();
  } catch {
    // request 层已提示
  }
}

function openCreate(): void {
  form.username = '';
  form.displayName = '';
  form.password = '';
  form.roleCodes = [];
  createOpen.value = true;
}

async function submitCreate(): Promise<void> {
  if (!form.username.trim() || !form.displayName.trim()) {
    Message.warning('请填写账号与姓名');
    return;
  }
  if (!form.roleCodes?.length) {
    Message.warning('请至少选择一个角色');
    return;
  }
  creating.value = true;
  try {
    await userApi.createUser({
      username: form.username.trim(),
      displayName: form.displayName.trim(),
      password: form.password || undefined,
      roleCodes: form.roleCodes
    });
    Message.success('用户已创建');
    createOpen.value = false;
    await load();
  } catch {
    // request 层已提示
  } finally {
    creating.value = false;
  }
}

function goAudit(): void {
  void router.push('/audit');
}

onMounted(load);
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1>用户与角色</h1>
        <div class="page-head__desc">共 {{ total }} 个账号，{{ roles.length }} 类角色；数据范围由角色与项目成员关系共同决定</div>
      </div>
      <div class="page-head__actions">
        <button class="btn" type="button" @click="goAudit">
          <AppIcon name="report" :size="14" />
          查看审计日志
        </button>
        <button class="btn btn--primary" type="button" @click="openCreate">
          <AppIcon name="plus" :size="14" />
          新增用户
        </button>
      </div>
    </div>

    <div class="table-card">
      <div class="table-toolbar">
        <div class="table-toolbar__meta">账号列表 · 启用 {{ activeCount }} 个</div>
        <span class="small muted">口令使用 BCrypt(12) 存储</span>
      </div>
      <div class="table-wrap">
        <table class="table">
          <thead>
            <tr>
              <th style="width: 150px">账号</th>
              <th style="width: 100px">姓名</th>
              <th style="width: 120px">角色</th>
              <th style="width: 170px">所属组织</th>
              <th style="width: 84px">状态</th>
              <th style="width: 152px">最后登录</th>
              <th style="width: 76px; text-align: right">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="user in users" :key="String(user.id)" :class="{ muted: !isActive(user) }">
              <td class="cell-mono">{{ user.username }}</td>
              <td class="cell-strong">{{ user.displayName }}</td>
              <td>{{ roleText(user) }}</td>
              <td>{{ user.orgName || '平台默认组织' }}</td>
              <td>
                <span class="tag" :class="isActive(user) ? 'tag--SUCCESS' : 'tag--CLOSED'">
                  {{ isActive(user) ? '启用' : '已禁用' }}
                </span>
              </td>
              <td class="cell-num">{{ timeText(user.lastLoginAt) }}</td>
              <td class="cell-actions">
                <button class="btn btn--sm" type="button" @click="toggleUser(user)">{{ isActive(user) ? '禁用' : '启用' }}</button>
              </td>
            </tr>
            <tr v-if="!users.length && !loading">
              <td colspan="7" style="text-align: center; padding: 28px 0; color: var(--text-2)">暂无用户数据</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <div class="grid grid--3 mt-16">
      <section v-for="role in roleCards" :key="role.code" class="card">
        <div class="card__body">
          <div class="role-card__head">
            <span class="tag tag--soft">{{ role.name }}</span>
            <span class="role-card__code">{{ role.code }}</span>
          </div>
          <div class="small muted mt-8">{{ role.description || '角色权限由平台统一维护。' }}</div>
          <div class="role-card__list">
            <li v-for="ability in role.abilities" :key="ability">{{ ability }}</li>
          </div>
          <div class="small muted mt-8">数据范围：{{ role.scope }}</div>
        </div>
      </section>
    </div>

    <Teleport to="body">
      <div v-if="createOpen" class="overlay" @click.self="createOpen = false">
        <div class="modal modal--sm" role="dialog" aria-modal="true" aria-label="新增用户">
          <div class="modal__head">
            <div class="modal__title">新增用户</div>
            <button class="modal__close" type="button" aria-label="关闭" @click="createOpen = false">✕</button>
          </div>
          <div class="modal__body">
            <div class="form-grid">
              <div class="field">
                <label>账号<span class="req">*</span></label>
                <input v-model="form.username" class="input" placeholder="登录账号，如 zhangwei" />
              </div>
              <div class="field">
                <label>姓名<span class="req">*</span></label>
                <input v-model="form.displayName" class="input" placeholder="显示名称" />
              </div>
              <div class="field span-2">
                <label>初始口令</label>
                <input v-model="form.password" class="input" type="password" placeholder="留空则由系统生成随机口令" />
              </div>
              <div class="field span-2">
                <label>角色<span class="req">*</span></label>
                <div class="radio-group" style="padding-top: 4px">
                  <label v-for="role in roles" :key="role.code" class="radio">
                    <input v-model="form.roleCodes" type="checkbox" :value="role.code" />
                    {{ role.name }}
                  </label>
                </div>
              </div>
            </div>
            <div class="notice mt-16">
              <AppIcon name="alert" :size="14" />
              <span>新用户首次登录后必须修改初始口令；账号创建与角色分配会写入审计日志。</span>
            </div>
          </div>
          <div class="modal__foot">
            <button class="btn" type="button" @click="createOpen = false">取消</button>
            <button class="btn btn--primary" type="button" :disabled="creating" @click="submitCreate">
              {{ creating ? '创建中…' : '创建用户' }}
            </button>
          </div>
        </div>
      </div>
    </Teleport>
  </div>
</template>
