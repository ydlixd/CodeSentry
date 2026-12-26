<script setup lang="ts">
import { computed } from 'vue';
import { Message } from '@arco-design/web-vue';
import PageHeader from '@/components/PageHeader.vue';
import AppIcon from '@/components/AppIcon.vue';
import { useAppStore } from '@/stores/app';
import { useAuthStore } from '@/stores/auth';
import { THEME_COLORS, THEME_MODES, TIMEZONES, useThemeStore } from '@/stores/theme';
import type { ThemeColor, ThemeMode } from '@/api/types';
import { formatDateTime } from '@/utils/format';

const app = useAppStore();
const auth = useAuthStore();
const theme = useThemeStore();

const apiBase = import.meta.env.VITE_API_BASE_URL || '/api/codesentry/v1';
const buildMode = import.meta.env.MODE;
const user = computed(() => auth.user);
const roleNames = computed(() => auth.roles.map((role) => role.name).join(' / ') || '未分配角色');

const extensionTags = computed(() =>
  app.deployMode === 'offline'
    ? ['OfflineFileLicenseProvider', 'OfflinePackageChannel', 'LocalFileStorage', 'Inbox + SMTP']
    : ['OnlineHeartbeatLicenseProvider', 'SubscriptionChannel', 'ObjectStorage', 'Email + Webhook + SMS']
);

function chooseMode(mode: ThemeMode): void {
  theme.setMode(mode);
  Message.info(`外观模式已切换为${THEME_MODES.find((item) => item.code === mode)?.name ?? mode}`);
}

function chooseColor(code: ThemeColor): void {
  theme.setColor(code);
  Message.success('主题色已更新');
}

function changeTimezone(value: string | number | Record<string, unknown> | undefined): void {
  theme.setTimezone(String(value));
}

function changeShowClock(value: string | number | boolean): void {
  theme.setShowClock(Boolean(value));
}

function changePageSize(value: string | number | Record<string, unknown> | undefined): void {
  theme.setPageSize(Number(value) || 20);
}

async function save(): Promise<void> {
  const ok = await theme.pushRemote();
  if (ok) {
    Message.success('偏好已保存到服务端');
  } else {
    Message.warning('服务端同步失败，本地偏好已保存');
  }
}

async function resetAll(): Promise<void> {
  theme.reset();
  await theme.pushRemote();
  Message.success('已恢复默认外观与列表偏好');
}
</script>

<template>
  <div class="cs-page">
    <PageHeader title="系统设置" description="部署形态、账号信息与界面偏好；主题偏好同时保存到本地与用户偏好接口">
      <template #actions>
        <a-button @click="resetAll">恢复默认</a-button>
        <a-button type="primary" :loading="theme.syncing" @click="save">
          <template #icon><AppIcon name="check" :size="14" /></template>
          保存偏好
        </a-button>
      </template>
    </PageHeader>

    <div class="cs-stack">
      <section class="cs-card">
        <div class="cs-card__head">
          <div class="cs-card__title">部署形态</div>
          <span class="cs-tag cs-tag--soft">deploy.mode = {{ app.deployMode }}</span>
        </div>
        <div class="cs-card__body">
          <div class="cs-form-grid">
            <div class="cs-field">
              <label>运行形态</label>
              <div class="cs-row cs-row--wrap">
        <a-radio :model-value="true" disabled>{{ app.deployMode === 'offline' ? '离线部署（offline）' : '在线版（online）' }}</a-radio>
                <span class="cs-tag cs-tag--outline">由 VITE_DEPLOY_MODE 决定</span>
              </div>
              <div class="cs-form-note">
        本地部署可完全离线运行；规则与漏洞库通过签名离线包导入，许可使用本地 HMAC 校验；在线扩展能力可按配置接入。
              </div>
            </div>
            <div class="cs-field">
              <label>扩展点生效实现</label>
              <div class="cs-row cs-row--wrap">
                <span v-for="tag in extensionTags" :key="tag" class="cs-tag cs-tag--outline">{{ tag }}</span>
              </div>
            </div>
          </div>
          <div class="cs-notice cs-mt-16">
            <AppIcon name="info" :size="14" />
            <span>前端构建与 API 地址：<b>{{ apiBase }}</b>；当前构建模式 <b>{{ buildMode }}</b>。部署形态切换需重新构建并重启服务。</span>
          </div>
        </div>
      </section>

      <div class="cs-grid cs-grid--2">
        <section class="cs-card">
          <div class="cs-card__head"><div class="cs-card__title">账号信息</div></div>
          <div class="cs-card__body">
            <div class="cs-profile-head cs-mb-16">
              <span class="cs-avatar" style="width: 42px; height: 42px; font-size: 16px">{{ auth.displayName.slice(0, 1) }}</span>
              <div>
                <div style="font-size: 15px; font-weight: 600">{{ auth.displayName }}</div>
                <div class="cs-muted cs-small">{{ roleNames }}</div>
              </div>
            </div>
            <dl class="cs-kv">
              <dt>登录账号</dt><dd class="cs-mono">{{ user?.username || '—' }}</dd>
              <dt>用户 ID</dt><dd class="cs-mono">{{ user?.id ?? '—' }}</dd>
              <dt>所属组织</dt><dd>{{ user?.orgName || '—' }}</dd>
              <dt>邮箱</dt><dd>{{ user?.email || '—' }}</dd>
              <dt>手机号</dt><dd>{{ user?.phone || '—' }}</dd>
              <dt>最近登录</dt><dd>{{ formatDateTime(user?.lastLoginAt) }}</dd>
            </dl>
          </div>
        </section>

        <section class="cs-card">
          <div class="cs-card__head"><div class="cs-card__title">运行信息</div></div>
          <div class="cs-card__body">
            <dl class="cs-kv">
              <dt>前端版本</dt><dd>{{ app.version }}</dd>
              <dt>API 前缀</dt><dd class="cs-mono">{{ apiBase }}</dd>
              <dt>部署形态</dt><dd>{{ app.deployLabel }}</dd>
              <dt>展示时区</dt><dd>{{ theme.timezone }}</dd>
              <dt>布局</dt><dd>{{ app.collapsed ? '紧凑侧栏' : '标准侧栏' }}</dd>
              <dt>主题</dt><dd>{{ THEME_MODES.find((item) => item.code === theme.mode)?.name }} · {{ theme.colorDef.name }}</dd>
            </dl>
            <div class="cs-row cs-mt-16">
              <a-button size="small" @click="app.toggleSidebar">
                <template #icon><AppIcon :name="app.collapsed ? 'expand' : 'collapse'" :size="12" /></template>
                {{ app.collapsed ? '展开侧栏' : '收起侧栏' }}
              </a-button>
            </div>
          </div>
        </section>
      </div>

      <section class="cs-card">
        <div class="cs-card__head">
          <div class="cs-card__title">界面偏好</div>
          <span class="cs-small cs-muted">
            {{ theme.syncing ? '正在同步…' : theme.syncedAt ? `已同步 ${formatDateTime(theme.syncedAt)}` : '仅保存在本地' }}
          </span>
        </div>
        <div class="cs-card__body">
          <div class="cs-form-grid">
            <div class="cs-field span-2">
              <label>外观模式</label>
              <div class="cs-theme-panel__modes" style="max-width: 560px">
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
            </div>

            <div class="cs-field span-2">
              <label>主题色</label>
              <div class="cs-theme-colors" style="max-width: 560px">
                <button
                  v-for="item in THEME_COLORS"
                  :key="item.code"
                  type="button"
                  class="cs-theme-color"
                  :class="{ 'is-active': theme.color === item.code }"
                  :style="{ '--swatch': item.primary }"
                  @click="chooseColor(item.code)"
                >
                  <span class="cs-theme-color__dot" />
                  {{ item.name }}
                </button>
              </div>
            </div>

            <div class="cs-field">
              <label>展示时区</label>
              <a-select :model-value="theme.timezone" @change="changeTimezone">
                <a-option v-for="zone in TIMEZONES" :key="zone.value" :value="zone.value">{{ zone.label }}</a-option>
              </a-select>
              <div class="cs-form-note">顶栏时钟与列表时间均按此时区展示；后端默认 Asia/Shanghai。</div>
            </div>

            <div class="cs-field">
              <label>列表默认页大小</label>
              <a-select :model-value="theme.pageSize" @change="changePageSize">
                <a-option :value="10">10 条 / 页</a-option>
                <a-option :value="20">20 条 / 页</a-option>
                <a-option :value="50">50 条 / 页</a-option>
                <a-option :value="100">100 条 / 页</a-option>
              </a-select>
              <div class="cs-form-note">保存后作为新建列表的默认分页大小。</div>
            </div>

            <div class="cs-field">
              <label>顶栏系统时钟</label>
              <div class="cs-row">
                <a-switch :model-value="theme.showClock" @change="changeShowClock" />
                <span class="cs-muted cs-small">{{ theme.showClock ? '显示 HH:mm:ss 与时区' : '已隐藏' }}</span>
              </div>
            </div>

            <div class="cs-field">
              <label>偏好存储</label>
              <div class="cs-muted cs-small">
                即时写入 localStorage，并通过 <span class="cs-mono">PUT /users/me/preferences</span> 同步账号偏好；网络异常时保留本地设置。
              </div>
            </div>
          </div>

          <div class="cs-btns cs-mt-16">
            <a-button type="primary" :loading="theme.syncing" @click="save">保存到服务端</a-button>
            <a-button @click="resetAll">恢复默认</a-button>
          </div>
        </div>
      </section>

      <section class="cs-card">
        <div class="cs-card__head"><div class="cs-card__title">通知与审计说明</div></div>
        <div class="cs-card__body">
          <div class="cs-policy">
            <div class="cs-policy__row"><span>通知渠道</span><b>站内信 / 邮件 / Webhook（按部署能力启用）</b></div>
            <div class="cs-policy__row"><span>审计留痕</span><b>关键写操作写入结果审计哈希链</b></div>
            <div class="cs-policy__row"><span>数据留存</span><b>报告 365 天 · 执行日志 180 天</b></div>
            <div class="cs-policy__row"><span>时区与格式</span><b>日期 yyyy-MM-dd HH:mm:ss · Asia/Shanghai</b></div>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>
