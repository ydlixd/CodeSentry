<template>
  <div class="page">
    <div class="page__head">
      <div>
        <div class="page__title">通知中心</div>
        <div class="page__sub">接收扫描完成、报表就绪、门禁判定与问题流转等站内消息</div>
      </div>
      <div class="row">
        <input v-model="keyword" class="input" style="width: 200px" placeholder="搜索标题 / 内容" @keyup.enter="reload" />
        <button class="btn btn--sm" type="button" :disabled="marking" @click="readAll">
          {{ marking ? '处理中…' : '全部已读' }}
        </button>
      </div>
    </div>

    <section class="card">
      <div class="card__body">
        <div class="row row--between mb-12" style="flex-wrap: wrap; gap: 8px">
          <div class="row" style="gap: 6px; flex-wrap: wrap">
            <button
              v-for="item in readTabs"
              :key="item.value"
              type="button"
              class="chip"
              :class="{ 'is-active': readFilter === item.value }"
              @click="switchRead(item.value)"
            >
              {{ item.label }}
            </button>
          </div>
          <div class="row" style="gap: 6px; flex-wrap: wrap">
            <button
              v-for="item in typeTabs"
              :key="item.value"
              type="button"
              class="chip"
              :class="{ 'is-active': typeFilter === item.value }"
              @click="switchType(item.value)"
            >
              {{ item.label }}
              <span v-if="item.value && unreadByType[item.value]" class="num">{{ unreadByType[item.value] }}</span>
            </button>
          </div>
        </div>

        <div v-if="loading" class="empty">加载中…</div>
        <div v-else-if="!items.length" class="empty">暂无通知</div>
        <div v-else class="notif-center">
          <div
            v-for="item in items"
            :key="item.id"
            class="notif-center__item"
            :class="{ 'is-unread': item.readFlag === 0 }"
            @click="open(item)"
          >
            <div class="notif-center__dot" aria-hidden="true"></div>
            <div class="notif-center__main">
              <div class="notif-center__head">
                <span class="tag tag--soft">{{ item.bizLabel || bizLabel(item.bizType) }}</span>
                <span class="notif-center__title">{{ item.title }}</span>
                <span v-if="item.severity" class="tag" :class="severityClass(item.severity)">
                  {{ severityText(item.severity) }}
                </span>
              </div>
              <div class="notif-center__content">{{ item.content }}</div>
              <div class="notif-center__meta">
                <span>{{ formatTime(item.sentAt) }}</span>
                <span v-if="item.projectId" class="muted">项目 {{ item.projectId }}</span>
                <a v-if="item.link && item.link !== '/notifications'" class="link" @click.stop="jump(item)">查看详情</a>
              </div>
            </div>
          </div>
        </div>

        <div class="row row--between mt-12">
          <span class="small muted">共 {{ total }} 条 · 未读 {{ unreadTotal }} 条</span>
          <span class="row" style="gap: 6px">
            <button class="btn btn--sm" type="button" :disabled="page <= 1" @click="go(page - 1)">上一页</button>
            <span class="small muted num">{{ page }} / {{ pages }}</span>
            <button class="btn btn--sm" type="button" :disabled="page >= pages" @click="go(page + 1)">下一页</button>
          </span>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { Message } from '@arco-design/web-vue';
import * as notifApi from '@/api/notifications';
import type { Notification } from '@/api/types';

const router = useRouter();

const items = ref<Notification[]>([]);
const total = ref(0);
const page = ref(1);
const size = 20;
const loading = ref(false);
const marking = ref(false);
const keyword = ref('');
const readFilter = ref<number | undefined>(undefined);
const typeFilter = ref<string | undefined>(undefined);
const unreadTotal = ref(0);
const unreadByType = ref<Record<string, number>>({});

const readTabs = [
  { label: '全部', value: undefined as number | undefined },
  { label: '未读', value: 0 },
  { label: '已读', value: 1 }
];

const typeTabs = computed(() => [
  { label: '全部类型', value: undefined as string | undefined },
  { label: '扫描完成', value: 'SCAN_DONE' },
  { label: '报表就绪', value: 'REPORT_READY' },
  { label: '门禁判定', value: 'GATE' },
  { label: '问题流转', value: 'ISSUE' }
]);

const pages = computed(() => Math.max(1, Math.ceil(total.value / size)));

function bizLabel(type?: string): string {
  switch (type) {
    case 'SCAN_DONE':
      return '扫描完成';
    case 'SCAN_FAILED':
      return '扫描失败';
    case 'REPORT_READY':
      return '报表就绪';
    case 'GATE':
      return '门禁判定';
    case 'ISSUE':
      return '问题流转';
    default:
      return '系统消息';
  }
}

function severityText(value: string): string {
  switch (value) {
    case 'CRITICAL':
      return '严重';
    case 'HIGH':
      return '高危';
    case 'MEDIUM':
      return '中危';
    case 'LOW':
      return '低危';
    default:
      return value;
  }
}

function severityClass(value: string): string {
  switch (value) {
    case 'CRITICAL':
      return 'tag--critical';
    case 'HIGH':
      return 'tag--high';
    case 'MEDIUM':
      return 'tag--medium';
    default:
      return 'tag--low';
  }
}

function formatTime(value?: string): string {
  if (!value) {
    return '';
  }
  return value.replace('T', ' ').slice(0, 19);
}

async function load(): Promise<void> {
  loading.value = true;
  try {
    const result = await notifApi.listNotifications({
      page: page.value,
      size,
      readFlag: readFilter.value,
      bizType: typeFilter.value,
      keyword: keyword.value.trim() || undefined
    });
    items.value = result.items ?? [];
    total.value = result.total ?? 0;
  } catch {
    items.value = [];
    total.value = 0;
  } finally {
    loading.value = false;
  }
}

async function loadSummary(): Promise<void> {
  try {
    const summary = await notifApi.unreadSummary();
    unreadTotal.value = summary.total ?? 0;
    unreadByType.value = summary.byType ?? {};
  } catch {
    unreadTotal.value = 0;
  }
}

function reload(): void {
  page.value = 1;
  void load();
}

function switchRead(value: number | undefined): void {
  readFilter.value = value;
  reload();
}

function switchType(value: string | undefined): void {
  typeFilter.value = value;
  reload();
}

function go(target: number): void {
  if (target < 1 || target > pages.value) {
    return;
  }
  page.value = target;
  void load();
}

async function open(item: Notification): Promise<void> {
  if (item.readFlag === 0) {
    try {
      await notifApi.markNotificationRead(item.id);
      item.readFlag = 1;
      await loadSummary();
    } catch {
      // 已读失败不阻塞跳转
    }
  }
  jump(item);
}

function jump(item: Notification): void {
  if (item.link && item.link !== '/notifications') {
    void router.push(item.link);
  }
}

async function readAll(): Promise<void> {
  marking.value = true;
  try {
    await notifApi.markAllRead();
    Message.success('已全部标记为已读');
    await Promise.all([load(), loadSummary()]);
  } finally {
    marking.value = false;
  }
}

onMounted(async () => {
  await Promise.all([load(), loadSummary()]);
});
</script>

<style scoped>
.notif-center {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.notif-center__item {
  display: flex;
  gap: 10px;
  padding: 12px 14px;
  border: 1px solid var(--color-border-2, #e5e6eb);
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.15s ease, border-color 0.15s ease;
}

.notif-center__item:hover {
  border-color: var(--brand-color, #165dff);
}

.notif-center__item.is-unread {
  background: var(--color-fill-1, #f7f8fa);
}

.notif-center__dot {
  width: 8px;
  height: 8px;
  margin-top: 7px;
  border-radius: 50%;
  background: transparent;
  flex: none;
}

.notif-center__item.is-unread .notif-center__dot {
  background: #f53f3f;
}

.notif-center__main {
  flex: 1;
  min-width: 0;
}

.notif-center__head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.notif-center__title {
  font-weight: 600;
}

.notif-center__content {
  margin-top: 4px;
  color: var(--color-text-2, #4e5969);
  font-size: 13px;
  line-height: 1.6;
}

.notif-center__meta {
  margin-top: 6px;
  display: flex;
  gap: 12px;
  font-size: 12px;
  color: var(--color-text-3, #86909c);
}

.link {
  cursor: pointer;
  color: var(--brand-color, #165dff);
}
</style>
