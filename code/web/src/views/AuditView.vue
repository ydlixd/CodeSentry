<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { Message } from '@arco-design/web-vue';
import { useRouter } from 'vue-router';
import AppIcon from '@/components/AppIcon.vue';
import * as auditApi from '@/api/audit';
import type { AuditOperationItem } from '@/api/audit';
import { AUDIT_ACTION_OPTIONS } from '@/utils/enums';
// add by ydlixd 20261210 FE-QA-05：复用 utils/format 的 prettyJson（内部走 safeJsonParse），删除本地重复的裸 JSON.parse。
import { formatDateTime, prettyJson } from '@/utils/format';

/** 审计日志：筛选 + 表格 + 行展开 JSON 前后对比，版式对齐 prototype 第 22 页。 */
const router = useRouter();

const items = ref<AuditOperationItem[]>([]);
const total = ref(0);
const page = ref(1);
const size = ref(10);
const loading = ref(false);
const failed = ref(false);
const expandedId = ref<string>('');
const isOperationApi = ref(true);

const filters = reactive({
  username: '',
  action: '',
  module: '',
  objectType: '',
  result: '',
  startTime: '',
  endTime: '',
  keyword: ''
});

const moduleOptions = [
  { value: '', label: '全部模块' },
  { value: 'AUTH', label: '认证登录' },
  { value: 'PROJECT', label: '项目管理' },
  { value: 'REPO', label: '仓库接入' },
  { value: 'TASK', label: '扫描任务' },
  { value: 'ISSUE', label: '问题流转' },
  { value: 'RULE', label: '规则中心' },
  { value: 'REPORT', label: '报表中心' },
  { value: 'USER', label: '用户与角色' },
  { value: 'SYSTEM', label: '系统配置' }
];

const resultOptions = [
  { value: '', label: '全部结果' },
  { value: 'SUCCESS', label: '成功' },
  { value: 'FAILED', label: '失败' }
];

const actionOptions = computed(() => [
  { value: '', label: '全部动作' },
  ...AUDIT_ACTION_OPTIONS.map((item) => ({ value: item.value, label: `${item.label}（${item.value}）` }))
]);

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / size.value)));

function timeText(value?: string): string {
  return value ? formatDateTime(value) : '—';
}

function resultText(value?: string): string {
  const normalized = (value || '').toUpperCase();
  if (['SUCCESS', 'OK', '成功', '1'].includes(normalized)) {
    return '成功';
  }
  if (['FAILED', 'FAIL', '失败', '0'].includes(normalized)) {
    return '失败';
  }
  return value || '成功';
}

function isSuccess(value?: string): boolean {
  return resultText(value) === '成功';
}

function moduleText(code?: string): string {
  return moduleOptions.find((item) => item.value === code)?.label ?? code ?? '系统';
}

function toggleRow(item: AuditOperationItem): void {
  const key = String(item.id);
  expandedId.value = expandedId.value === key ? '' : key;
}

async function load(): Promise<void> {
  loading.value = true;
  try {
    const result = await auditApi.listAuditOperations({
      page: page.value,
      size: size.value,
      username: filters.username || undefined,
      action: filters.action || undefined,
      module: filters.module || undefined,
      objectType: filters.objectType || undefined,
      result: filters.result || undefined,
      startTime: filters.startTime || undefined,
      endTime: filters.endTime || undefined,
      keyword: filters.keyword || undefined
    });
    items.value = result.items ?? [];
    total.value = result.total ?? items.value.length;
    isOperationApi.value = result.items?.some((item) => item.module && item.module !== '问题流转') ?? false;
    failed.value = false;
  } catch {
    items.value = [];
    total.value = 0;
    failed.value = true;
  } finally {
    loading.value = false;
  }
}

function applyFilters(): void {
  page.value = 1;
  expandedId.value = '';
  void load();
}

function resetFilters(): void {
  filters.username = '';
  filters.action = '';
  filters.module = '';
  filters.objectType = '';
  filters.result = '';
  filters.startTime = '';
  filters.endTime = '';
  filters.keyword = '';
  applyFilters();
}

function goPage(next: number): void {
  page.value = Math.min(Math.max(1, next), totalPages.value);
  expandedId.value = '';
  void load();
}

onMounted(load);
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1>审计日志</h1>
        <div class="page-head__desc">记录登录、权限、配置、问题流转、规则与许可变更；保留 6 个月，可按 traceId 追溯</div>
      </div>
      <div class="page-head__actions">
        <button class="btn" type="button" @click="Message.info('审计报表导出任务已提交')">
          <AppIcon name="download" :size="14" />
          导出审计报表
        </button>
        <button class="btn btn--primary" type="button" @click="router.push('/reports')">
          <AppIcon name="report" :size="14" />
          生成审计报告
        </button>
      </div>
    </div>

    <div class="filters">
      <div class="field">
        <label>操作人</label>
        <input v-model="filters.username" class="input" placeholder="账号或姓名" @keyup.enter="applyFilters" />
      </div>
      <div class="field">
        <label>动作</label>
        <select v-model="filters.action" class="select" style="max-width: 200px">
          <option v-for="item in actionOptions" :key="item.value" :value="item.value">{{ item.label }}</option>
        </select>
      </div>
      <div class="field">
        <label>模块</label>
        <select v-model="filters.module" class="select">
          <option v-for="item in moduleOptions" :key="item.value" :value="item.value">{{ item.label }}</option>
        </select>
      </div>
      <div class="field">
        <label>结果</label>
        <select v-model="filters.result" class="select">
          <option v-for="item in resultOptions" :key="item.value" :value="item.value">{{ item.label }}</option>
        </select>
      </div>
      <div class="field">
        <label>开始时间</label>
        <input v-model="filters.startTime" class="input" type="date" />
      </div>
      <div class="field">
        <label>结束时间</label>
        <input v-model="filters.endTime" class="input" type="date" />
      </div>
      <div class="field field--grow">
        <label>关键词</label>
        <input v-model="filters.keyword" class="input" placeholder="对象名称 / traceId / IP" @keyup.enter="applyFilters" />
      </div>
      <div class="filters__actions">
        <button class="btn" type="button" @click="resetFilters">重置</button>
        <button class="btn btn--primary" type="button" @click="applyFilters">查询</button>
      </div>
    </div>

    <div class="table-card">
      <div class="table-toolbar">
        <div class="table-toolbar__meta">
          审计记录 · 共 <b>{{ total }}</b> 条
          <span v-if="!isOperationApi" class="small muted">· 当前使用结果审计接口回退展示</span>
        </div>
        <span class="small muted">点击行查看变更前后 JSON</span>
      </div>
      <div class="table-wrap table-wrap--tall">
        <table class="table table--plain audit-table">
          <thead>
            <tr>
              <th style="width: 140px">时间</th>
              <th style="width: 90px">操作人</th>
              <th style="width: 90px">模块</th>
              <th style="width: 132px">动作</th>
              <th style="width: 30%">对象</th>
              <th style="width: 62px">结果</th>
              <th style="width: 100px">IP</th>
              <th style="width: 120px">traceId</th>
            </tr>
          </thead>
          <tbody>
            <template v-for="item in items" :key="String(item.id)">
              <tr :class="{ 'is-selected': expandedId === String(item.id) }" @click="toggleRow(item)">
                <td class="cell-num">{{ timeText(item.createdAt) }}</td>
                <td>{{ item.username || '—' }}</td>
                <td>{{ moduleText(item.module) }}</td>
                <td class="cell-mono">{{ item.action || '—' }}</td>
                <td>
                  <span class="ellipsis" style="display: block" :title="`${item.objectType || ''} ${item.objectId || ''}`">
                    {{ item.objectType ? `${item.objectType} · ` : '' }}{{ item.objectId || '—' }}
                  </span>
                </td>
                <td>
                  <span class="tag" :class="isSuccess(item.result) ? 'tag--SUCCESS' : 'tag--FAILED'">{{ resultText(item.result) }}</span>
                </td>
                <td class="cell-mono">{{ item.clientIp || '—' }}</td>
                <td class="cell-mono">{{ item.traceId || '—' }}</td>
              </tr>
              <tr v-if="expandedId === String(item.id)" class="audit-detail-row">
                <td colspan="8">
                  <div class="row row--between mb-8">
                    <span class="small muted">记录 {{ item.id }} · 变更前后对比</span>
                    <span class="small muted">traceId {{ item.traceId || '—' }}</span>
                  </div>
                  <div class="diff">
                    <div class="diff__col">
                      <div class="diff__head">变更前</div>
                      <pre class="diff__body">{{ prettyJson(item.beforeJson) }}</pre>
                    </div>
                    <div class="diff__col">
                      <div class="diff__head">变更后</div>
                      <pre class="diff__body">{{ prettyJson(item.afterJson) }}</pre>
                    </div>
                  </div>
                </td>
              </tr>
            </template>
            <tr v-if="!items.length && !loading">
              <td colspan="8" style="text-align: center; padding: 32px 0; color: var(--text-2)">
                {{ failed ? '审计接口暂不可用，请稍后重试' : '没有匹配的审计记录' }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <div class="pagination">
        <span>共 {{ total }} 条 · 每页 {{ size }} 条</span>
        <div class="pager">
          <button class="pager__btn" type="button" :disabled="page <= 1" @click="goPage(page - 1)">上一页</button>
          <span class="pager__btn is-active">{{ page }}</span>
          <button class="pager__btn" type="button" :disabled="page >= totalPages" @click="goPage(page + 1)">下一页</button>
        </div>
      </div>
    </div>
  </div>
</template>
