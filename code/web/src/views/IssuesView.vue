<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { Message, Modal } from '@arco-design/web-vue';
import type { TableColumnData, TableData } from '@arco-design/web-vue';
import PageHeader from '@/components/PageHeader.vue';
import FilterBar from '@/components/FilterBar.vue';
import DataTable from '@/components/DataTable.vue';
import StatusTag from '@/components/StatusTag.vue';
import AppIcon from '@/components/AppIcon.vue';
import * as issueApi from '@/api/issues';
import * as userApi from '@/api/users';
import * as projectApi from '@/api/projects';
import * as taskApi from '@/api/tasks';
import type { Id, Issue, IssueExportPayload, IssueQuery, ReportFormat, User } from '@/api/types';
import {
  ISSUE_STATUS_OPTIONS,
  LANGUAGE_OPTIONS,
  SEVERITY_OPTIONS,
  severityColor
} from '@/utils/enums';
import { formatDate, formatDateTime, todayText } from '@/utils/format';

const route = useRoute();
const router = useRouter();

const severityLevels = ref<string[]>([]);
const keyword = ref('');
const status = ref('');
const assigneeId = ref<Id | undefined>(undefined);
const language = ref('');
const range = ref('');
const runId = ref('');
const projectFilter = ref<Id | ''>('');
const taskFilter = ref<Id | ''>('');
const projectOptions = ref<Array<{ id: Id; name: string }>>([]);
const taskOptions = ref<Array<{ id: Id; name: string }>>([]);
const page = ref(1);
const size = ref(10);
const total = ref(0);
const rows = ref<Issue[]>([]);
const loading = ref(false);
const loadFailed = ref(false);
const selectedKeys = ref<(string | number)[]>([]);
const users = ref<User[]>([]);

const exportOpen = ref(false);
const exportSubmitting = ref(false);
const exportAllTotal = ref(0);
const exportForm = reactive({
  format: 'PDF' as ReportFormat,
  scope: 'filtered' as 'filtered' | 'all',
  fields: {
    severity: true,
    rule: true,
    file: true,
    owner: true,
    status: true,
    firstFound: true,
    suggestion: true,
    project: false,
    run: false,
    language: false
  }
});

const assignOpen = ref(false);
const assignSaving = ref(false);
const assignForm = reactive({ assigneeId: undefined as Id | undefined });
const fpOpen = ref(false);
const fpSaving = ref(false);
const fpReason = ref('');

const EXPORT_FIELDS: { key: keyof typeof exportForm.fields; label: string }[] = [
  { key: 'severity', label: '风险等级' },
  { key: 'rule', label: '规则 ID / 名称' },
  { key: 'file', label: '文件路径:行号' },
  { key: 'owner', label: '责任人' },
  { key: 'status', label: '问题状态' },
  { key: 'firstFound', label: '首次发现' },
  { key: 'suggestion', label: '修复建议' },
  { key: 'project', label: '所属项目' },
  { key: 'run', label: '执行记录' },
  { key: 'language', label: '语言 / 维度' }
];

const EXPORT_FORMATS: { code: ReportFormat; name: string; desc: string; meta: string }[] = [
  { code: 'PDF', name: 'PDF', desc: '归档与签章', meta: 'A4 版式 · 封面 + 页码' },
  { code: 'EXCEL', name: 'Excel', desc: '二次分析', meta: 'xlsx · 明细 + 列宽' },
  { code: 'WORD', name: 'Word', desc: '评审与批注', meta: 'docx · 可编辑章节' }
];

const statusOptions = computed(() => {
  const options = [...ISSUE_STATUS_OPTIONS];
  if (status.value.includes(',')) {
    options.unshift({
      value: status.value,
      label: status.value
        .split(',')
        .map((code) => ISSUE_STATUS_OPTIONS.find((item) => item.value === code)?.label || code)
        .join(' / ')
    });
  }
  return options;
});

const selectedCount = computed(() => selectedKeys.value.length);
const selectedFieldsCount = computed(() => EXPORT_FIELDS.filter((field) => exportForm.fields[field.key]).length);
const severityChips = SEVERITY_OPTIONS.map((item) => ({ ...item, color: severityColor(item.value) }));

const columns: TableColumnData[] = [
  { title: '等级', dataIndex: 'severity', width: 82, slotName: 'severity' },
  { title: '问题标题', dataIndex: 'ruleName', slotName: 'title' },
  { title: '项目', dataIndex: 'projectName', width: 130, slotName: 'project' },
  { title: '任务', dataIndex: 'taskName', width: 150, slotName: 'task' },
  { title: '规则 ID', dataIndex: 'ruleId', width: 160, slotName: 'ruleId' },
  { title: '文件:行号', dataIndex: 'filePath', width: '26%', slotName: 'file' },
  { title: '状态', dataIndex: 'status', width: 110, slotName: 'status' },
  { title: '责任人', dataIndex: 'assigneeName', width: 90, slotName: 'assignee' },
  { title: '首次发现', dataIndex: 'firstFoundAt', width: 112, slotName: 'firstFound' },
  { title: '操作', width: 72, align: 'right', slotName: 'actions' }
];

function parseQuery(): void {
  const query = route.query;
  severityLevels.value = typeof query.level === 'string' ? query.level.split(',').filter(Boolean) : [];
  status.value = typeof query.status === 'string' ? query.status : '';
  keyword.value = typeof query.q === 'string' ? query.q : '';
  runId.value = typeof query.runId === 'string' ? query.runId : '';
  range.value = typeof query.range === 'string' ? query.range : '';
}

function dateFrom(): string | undefined {
  if (range.value === '7d') {
    return formatDate(new Date(Date.now() - 7 * 86400000).toISOString());
  }
  if (range.value === '14d') {
    return formatDate(new Date(Date.now() - 14 * 86400000).toISOString());
  }
  if (range.value === '30d') {
    return formatDate(new Date(Date.now() - 30 * 86400000).toISOString());
  }
  return undefined;
}

function currentFilters(): IssueQuery & Record<string, string | number | boolean | undefined> {
  return {
    keyword: keyword.value.trim() || undefined,
    severity: severityLevels.value.length ? severityLevels.value.join(',') : undefined,
    status: status.value || undefined,
    assigneeId: assigneeId.value,
    language: language.value || undefined,
    runId: runId.value || undefined,
    projectId: projectFilter.value || undefined,
    taskId: taskFilter.value || undefined,
    dateFrom: dateFrom(),
    dateTo: range.value ? todayText() : undefined
  };
}

async function load(): Promise<void> {
  loading.value = true;
  try {
    const result = await issueApi.listIssues({
      page: page.value,
      size: size.value,
      ...currentFilters(),
      sortBy: 'firstFoundAt',
      sortOrder: 'desc'
    });
    rows.value = result.items;
    total.value = result.total;
    loadFailed.value = false;
  } catch {
    rows.value = [];
    total.value = 0;
    loadFailed.value = true;
  } finally {
    loading.value = false;
  }
}

async function loadProjectOptions(): Promise<void> {
  try {
    const result = await projectApi.listProjects({ page: 1, size: 100 });
    projectOptions.value = (result.items ?? []).map((item) => ({ id: item.id, name: item.name }));
  } catch {
    projectOptions.value = [];
  }
}

/** 任务选项随项目联动：选了项目只列该项目任务，未选则列全部。 */
async function loadTaskOptions(): Promise<void> {
  try {
    const result = await taskApi.listTasks({
      page: 1,
      size: 200,
      projectId: projectFilter.value || undefined
    });
    taskOptions.value = (result.items ?? []).map((item) => ({ id: item.id, name: item.name }));
    if (taskFilter.value && !taskOptions.value.some((item) => String(item.id) === String(taskFilter.value))) {
      taskFilter.value = '';
    }
  } catch {
    taskOptions.value = [];
  }
}

async function loadUsers(): Promise<void> {
  try {
    const result = await userApi.listUsers({ page: 1, size: 100 });
    users.value = result.items;
  } catch {
    users.value = [];
  }
}

function toggleLevel(level: string): void {
  const index = severityLevels.value.indexOf(level);
  if (index >= 0) {
    severityLevels.value.splice(index, 1);
  } else {
    severityLevels.value.push(level);
  }
  page.value = 1;
  void load();
}

function applyFilters(): void {
  page.value = 1;
  selectedKeys.value = [];
  void load();
}

function resetFilters(): void {
  severityLevels.value = [];
  keyword.value = '';
  status.value = '';
  assigneeId.value = undefined;
  language.value = '';
  range.value = '';
  runId.value = '';
  page.value = 1;
  selectedKeys.value = [];
  void router.replace({ path: '/issues' });
  void load();
}

function clearRunFilter(): void {
  runId.value = '';
  page.value = 1;
  void router.replace({ path: '/issues' });
  void load();
}

function handlePageChange(next: number): void {
  page.value = next;
  void load();
}

function handlePageSizeChange(next: number): void {
  size.value = next;
  page.value = 1;
  void load();
}

function openIssue(id: unknown): void {
  void router.push(`/issues/${id}`);
}

function handleRowClick(record: TableData): void {
  openIssue(record.id);
}

function batchAssignOpen(): void {
  assignForm.assigneeId = undefined;
  assignOpen.value = true;
  if (!users.value.length) {
    void loadUsers();
  }
}

async function submitBatchAssign(): Promise<boolean> {
  if (!assignForm.assigneeId) {
    Message.error('请选择责任人');
    return false;
  }
  assignSaving.value = true;
  try {
    await issueApi.batchIssues({
      action: 'ASSIGN',
      ids: selectedKeys.value as Id[],
      assigneeId: assignForm.assigneeId
    });
    Message.success(`已指派 ${selectedKeys.value.length} 条问题`);
    selectedKeys.value = [];
    await load();
    return true;
  } catch {
    return false;
  } finally {
    assignSaving.value = false;
  }
}

function openFalsePositive(): void {
  fpReason.value = '';
  fpOpen.value = true;
}

async function submitBatchFalse(): Promise<boolean> {
  if (fpReason.value.trim().length < 5) {
    Message.error('请填写误报理由（不少于 5 个字符）');
    return false;
  }
  fpSaving.value = true;
  try {
    await issueApi.batchIssues({
      action: 'FALSE_POSITIVE',
      ids: selectedKeys.value as Id[],
      reason: fpReason.value.trim()
    });
    Message.success(`已标记 ${selectedKeys.value.length} 条问题为误报`);
    selectedKeys.value = [];
    await load();
    return true;
  } catch {
    return false;
  } finally {
    fpSaving.value = false;
  }
}

function batchClose(): void {
  Modal.warning({
    title: '批量关闭问题',
    content: `确认关闭已选的 ${selectedKeys.value.length} 条问题？关闭后问题不再进入默认待办列表。`,
    okText: '关闭问题',
    hideCancel: false,
    onOk: async () => {
      await issueApi.batchIssues({ action: 'CLOSE', ids: selectedKeys.value as Id[] });
      Message.success('已批量关闭问题');
      selectedKeys.value = [];
      await load();
    }
  });
}

function openExport(): void {
  exportOpen.value = true;
  exportForm.scope = 'filtered';
  exportForm.format = 'PDF';
  exportAllTotal.value = 0;
  void issueApi
    .listIssues({ page: 1, size: 1 })
    .then((result) => {
      exportAllTotal.value = result.total;
    })
    .catch(() => {
      exportAllTotal.value = 0;
    });
}

async function submitExport(): Promise<void> {
  if (selectedFieldsCount.value < 6) {
    Message.error('至少选择 6 个导出字段');
    return;
  }
  exportSubmitting.value = true;
  try {
    const payload: IssueExportPayload = {
      format: exportForm.format,
      scope: exportForm.scope,
      fields: EXPORT_FIELDS.filter((field) => exportForm.fields[field.key]).map((field) => field.key),
      filters: exportForm.scope === 'filtered' ? currentFilters() : {}
    };
    const fileName = await issueApi.exportIssues(payload, exportForm.format);
    if (fileName) {
      Message.success(`导出完成：${fileName}`);
    }
    exportOpen.value = false;
  } finally {
    exportSubmitting.value = false;
  }
}

function onProjectChange(): void {
  // 项目变化后任务列表联动，并清空已选任务避免出现"不属于该项目"的组合
  taskFilter.value = '';
  void loadTaskOptions().then(() => applyFilters());
}

onMounted(() => {
  parseQuery();
  void load();
  void loadUsers();
  void loadProjectOptions();
  void loadTaskOptions();
});

const totalSelectedLabel = computed(() =>
  severityLevels.value.length ? `已选 ${severityLevels.value.length} 个等级` : '全部等级'
);
</script>

<template>
  <div class="cs-page">
    <PageHeader title="问题清单" description="问题按指纹去重、跨扫描合并；豁免不改变状态，到期自动恢复参与门禁">
      <template #actions>
        <a-button @click="openExport">
          <template #icon><AppIcon name="download" :size="14" /></template>
          导出报告
        </a-button>
        <a-button type="primary" @click="router.push('/gate')">
          <template #icon><AppIcon name="shield" :size="14" /></template>
          门禁判定
        </a-button>
      </template>
    </PageHeader>

    <div v-if="runId" class="cs-notice cs-mb-16">
      <AppIcon name="info" :size="14" />
      <span>当前仅显示执行记录 <b class="cs-mono">{{ runId }}</b> 产生的问题。</span>
      <a-link style="margin-left: auto" @click="clearRunFilter">清除该条件</a-link>
    </div>

    <FilterBar>
      <div class="cs-field" style="flex: 0 0 auto">
        <label>风险等级（{{ totalSelectedLabel }}）</label>
        <div class="cs-row cs-row--wrap">
          <button
            v-for="item in severityChips"
            :key="item.value"
            type="button"
            class="cs-chip"
            :class="{ 'is-on': severityLevels.includes(item.value) }"
            @click="toggleLevel(item.value)"
          >
            <i class="cs-chip__dot" :style="{ background: item.color }" />
            {{ item.label }}
          </button>
        </div>
      </div>
      <div class="cs-field">
        <label>状态</label>
        <a-select v-model="status" placeholder="全部状态" allow-clear @change="applyFilters">
          <a-option value="">全部状态</a-option>
          <a-option v-for="item in statusOptions" :key="item.value" :value="item.value">{{ item.label }}</a-option>
        </a-select>
      </div>
      <div class="cs-field">
        <label>所属项目</label>
        <a-select
          v-model="projectFilter"
          placeholder="全部项目"
          allow-clear
          allow-search
          @change="onProjectChange"
        >
          <a-option v-for="item in projectOptions" :key="item.id" :value="item.id">{{ item.name }}</a-option>
        </a-select>
      </div>
      <div class="cs-field">
        <label>扫描任务</label>
        <a-select v-model="taskFilter" placeholder="全部任务" allow-clear allow-search @change="applyFilters">
          <a-option v-for="item in taskOptions" :key="item.id" :value="item.id">{{ item.name }}</a-option>
        </a-select>
      </div>
      <div class="cs-field">
        <label>责任人</label>
        <a-select v-model="assigneeId" placeholder="全部责任人" allow-clear allow-search @change="applyFilters">
          <a-option v-for="user in users" :key="user.id" :value="user.id">{{ user.displayName }}</a-option>
        </a-select>
      </div>
      <div class="cs-field">
        <label>语言</label>
        <a-select v-model="language" placeholder="全部语言" allow-clear @change="applyFilters">
          <a-option value="">全部语言</a-option>
          <a-option v-for="item in LANGUAGE_OPTIONS" :key="item.value" :value="item.value">{{ item.label }}</a-option>
        </a-select>
      </div>
      <div class="cs-field">
        <label>时间范围</label>
        <a-select v-model="range" placeholder="全部时间" allow-clear @change="applyFilters">
          <a-option value="">全部时间</a-option>
          <a-option value="7d">近 7 天</a-option>
          <a-option value="14d">近 14 天</a-option>
          <a-option value="30d">近 30 天</a-option>
        </a-select>
      </div>
      <div class="cs-field cs-field--grow">
        <label>关键词</label>
        <a-input v-model="keyword" placeholder="标题 / 编号 / 文件路径 / 规则" allow-clear @press-enter="applyFilters" />
      </div>
      <template #actions>
        <a-button @click="resetFilters">清除筛选</a-button>
        <a-button type="primary" @click="applyFilters">查询</a-button>
      </template>
    </FilterBar>

    <div class="cs-table-card">
      <div class="cs-table-toolbar">
        <div v-if="selectedCount" class="cs-row">
          <span>已选 <b>{{ selectedCount }}</b> 项</span>
          <a-button size="small" @click="batchAssignOpen">指派</a-button>
          <a-button size="small" @click="openFalsePositive">标记误报</a-button>
          <a-button size="small" @click="batchClose">关闭</a-button>
          <a-button type="text" size="small" @click="selectedKeys = []">取消选择</a-button>
        </div>
        <div v-else class="cs-table-toolbar__meta">
          共 <b>{{ total }}</b> 条问题
          <span class="cs-muted"> · 严重 {{ rows.filter((item) => item.severity === 'CRITICAL').length }} / 高危 {{ rows.filter((item) => item.severity === 'HIGH').length }}（当前页）</span>
        </div>
        <span class="cs-small cs-muted">每页 {{ size }} 条 · 按首次发现倒序</span>
      </div>
      <DataTable
        v-model:selected-keys="selectedKeys"
        :columns="columns"
        :rows="rows"
        :loading="loading"
        :total="total"
        :page="page"
        :page-size="size"
        selectable
        empty-title="没有符合筛选条件的问题"
        :empty-description="loadFailed ? '问题接口加载失败，请确认后端服务与权限。' : '可以尝试放宽等级、状态或时间范围，或清除全部筛选条件。'"
        empty-action-text="清除筛选"
        @page-change="handlePageChange"
        @page-size-change="handlePageSizeChange"
        @row-click="handleRowClick"
        @empty-action="resetFilters"
      >
        <template #severity="{ record }"><StatusTag kind="severity" :value="String(record.severity)" /></template>
        <template #title="{ record }">
          <span class="cs-strong cs-ellipsis" :title="String(record.ruleName)">{{ record.ruleName }}</span>
          <span v-if="record.isBaseline" class="cs-tag cs-tag--outline cs-tag--sm" style="margin-left: 6px">基线</span>
        </template>
        <template #project="{ record }">
          <span>{{ record.projectName || '—' }}</span>
        </template>
        <template #task="{ record }">
          <span>{{ record.taskName || '—' }}</span>
        </template>
        <template #ruleId="{ record }"><span class="cs-mono">{{ record.ruleId }}</span></template>
        <template #file="{ record }">
          <span class="cs-mono cs-ellipsis" :title="`${record.filePath}:${record.lineStart}`">{{ record.filePath }}:{{ record.lineStart }}</span>
        </template>
        <template #status="{ record }">
          <StatusTag kind="issue" :value="String(record.status)" />
        </template>
        <template #assignee="{ record }">{{ record.assigneeName || '未指派' }}</template>
        <template #firstFound="{ record }">{{ formatDateTime(String(record.firstFoundAt || '')).slice(0, 10) }}</template>
        <template #actions="{ record }">
          <a-button size="mini" @click.stop="openIssue(record.id)">详情</a-button>
        </template>
      </DataTable>
    </div>

    <a-modal v-model:visible="exportOpen" title="导出扫描结果" :width="660" :footer="false" :mask-closable="false">
      <div class="cs-mb-16">
        <div class="cs-row cs-row--between cs-mb-8">
          <b>输出格式</b>
          <span class="cs-small cs-muted">同一数据源三格式条目数一致</span>
        </div>
        <div class="cs-fmt-cards">
          <button
            v-for="item in EXPORT_FORMATS"
            :key="item.code"
            type="button"
            class="cs-fmt-card"
            :class="{ 'is-on': exportForm.format === item.code }"
            @click="exportForm.format = item.code"
          >
            <span class="cs-fmt-card__top">
              <span class="cs-fmt-card__ico"><AppIcon :name="item.code === 'EXCEL' ? 'report' : item.code === 'WORD' ? 'rule' : 'file'" :size="14" /></span>
              {{ item.name }}
            </span>
            <span class="cs-fmt-card__desc">{{ item.desc }}</span>
            <span class="cs-fmt-card__meta">{{ item.meta }}</span>
          </button>
        </div>
      </div>

      <div class="cs-mb-16">
        <b>导出范围</b>
        <div class="cs-radio-rows cs-mt-8">
          <label class="cs-radio-row" :class="{ 'is-on': exportForm.scope === 'filtered' }">
            <input v-model="exportForm.scope" type="radio" value="filtered" />
            当前筛选结果
            <span class="cs-radio-row__meta">{{ total }} 条</span>
          </label>
          <label class="cs-radio-row" :class="{ 'is-on': exportForm.scope === 'all' }">
            <input v-model="exportForm.scope" type="radio" value="all" />
            全部问题（忽略筛选）
            <span class="cs-radio-row__meta">{{ exportAllTotal || '—' }} 条</span>
          </label>
        </div>
      </div>

      <div class="cs-mb-16">
        <div class="cs-row cs-row--between cs-mb-8">
          <b>导出字段</b>
          <span class="cs-small cs-muted">已选 {{ selectedFieldsCount }} / {{ EXPORT_FIELDS.length }}（至少 6 项）</span>
        </div>
        <div class="cs-field-checks">
          <label v-for="field in EXPORT_FIELDS" :key="field.key" class="cs-check-opt">
            <input v-model="exportForm.fields[field.key]" type="checkbox" />
            {{ field.label }}
          </label>
        </div>
      </div>

      <div class="cs-export-est">
        <AppIcon name="info" :size="13" />
        预计导出 <b>{{ exportForm.scope === 'all' ? exportAllTotal || '—' : total }}</b> 条
        <span class="cs-muted">超过 5,000 条将自动转异步任务，完成后可在报表中心下载</span>
      </div>

      <div class="cs-row cs-row--between cs-mt-16">
        <span class="cs-small cs-muted">{{ exportForm.format }} · 字段 {{ selectedFieldsCount }} 项</span>
        <div class="cs-btns">
          <a-button @click="exportOpen = false">取消</a-button>
          <a-button type="primary" :loading="exportSubmitting" @click="submitExport">生成</a-button>
        </div>
      </div>
    </a-modal>

    <a-modal v-model:visible="assignOpen" title="批量指派责任人" :width="440" :on-before-ok="submitBatchAssign" :ok-loading="assignSaving" ok-text="指派">
      <div class="cs-field">
        <label>责任人<span class="req">*</span></label>
        <a-select v-model="assignForm.assigneeId" placeholder="选择用户" allow-search>
          <a-option v-for="user in users" :key="user.id" :value="user.id">
            {{ user.displayName }}（{{ user.username }}）
          </a-option>
        </a-select>
      </div>
      <div class="cs-notice cs-mt-16">
        <AppIcon name="info" :size="14" />
        <span>将同时指派已选 {{ selectedCount }} 条问题，并写入结果审计事件。</span>
      </div>
    </a-modal>

    <a-modal v-model:visible="fpOpen" title="批量标记误报" :width="480" :on-before-ok="submitBatchFalse" :ok-loading="fpSaving" ok-text="标记误报">
      <div class="cs-field">
        <label>误报理由<span class="req">*</span></label>
        <a-textarea v-model="fpReason" :max-length="300" show-word-limit placeholder="说明为何判定为误报（证据、校验位置或框架约束），不少于 5 个字符" />
      </div>
      <div class="cs-notice cs-notice--warn cs-mt-16">
        <AppIcon name="alert" :size="14" />
        <span>黑名单命中的问题不可被误报压制；误报理由将写入审计事件。</span>
      </div>
    </a-modal>
  </div>
</template>
