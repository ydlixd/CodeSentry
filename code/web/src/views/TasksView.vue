<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { Message } from '@arco-design/web-vue';
import type { TableColumnData, TableData } from '@arco-design/web-vue';
import PageHeader from '@/components/PageHeader.vue';
import DataTable from '@/components/DataTable.vue';
import StatusTag from '@/components/StatusTag.vue';
import AppIcon from '@/components/AppIcon.vue';
import EmptyState from '@/components/EmptyState.vue';
import * as taskApi from '@/api/tasks';
import * as projectApi from '@/api/projects';
import * as repoApi from '@/api/repos';
import * as ruleApi from '@/api/rules';
import type { Id, Project, Repo, RuleSet, ScanRun, ScanScope, TriggerType } from '@/api/types';
import { scopeLabel, severityColor, triggerLabel } from '@/utils/enums';
import { formatDateTime, formatDuration } from '@/utils/format';

const router = useRouter();

const tabs = [
  { key: 'ALL', label: '全部' },
  { key: 'QUEUED', label: '排队' },
  { key: 'RUNNING', label: '执行中' },
  { key: 'SUCCESS', label: '成功' },
  { key: 'FAILED', label: '失败 / 超时' }
];

const statusTab = ref('ALL');
const keyword = ref('');
const page = ref(1);
const size = ref(20);
const total = ref(0);
const rows = ref<ScanRun[]>([]);
const loading = ref(false);
const loadFailed = ref(false);
const sortBy = ref('startedAt');
const sortOrder = ref<'ascend' | 'descend'>('descend');

const drawerOpen = ref(false);
const saving = ref(false);
const projects = ref<Project[]>([]);
const repos = ref<Repo[]>([]);
const ruleSets = ref<RuleSet[]>([]);

const form = reactive({
  projectId: undefined as Id | undefined,
  repoId: undefined as Id | undefined,
  name: '',
  branch: 'master',
  scanScope: 'INCREMENTAL' as ScanScope,
  triggerType: 'MANUAL' as TriggerType,
  cronExpr: '',
  ruleSetId: undefined as Id | undefined,
  pathInclude: '',
  pathExclude: '',
  timeoutSeconds: 600,
  runNow: true
});

const repoOptions = computed(() =>
  repos.value.filter((repo) => String(repo.projectId) === String(form.projectId ?? ''))
);

const columns: TableColumnData[] = [
  { title: '执行编号', dataIndex: 'runNo', width: 180, slotName: 'runNo' },
  { title: '项目', dataIndex: 'projectName', width: 120, slotName: 'projectName' },
  { title: '仓库', dataIndex: 'repoName', width: 140, slotName: 'repoName' },
  { title: '分支', dataIndex: 'branch', width: 130, slotName: 'branch' },
  { title: '类型', dataIndex: 'runType', width: 78, slotName: 'runType' },
  { title: '范围', dataIndex: 'scanScope', width: 76, slotName: 'scanScope' },
  { title: '触发', dataIndex: 'triggerType', width: 76, slotName: 'triggerType' },
  { title: '状态', dataIndex: 'status', width: 94, slotName: 'status' },
  { title: '问题数（按等级）', dataIndex: 'issueTotal', width: 268, slotName: 'issueTotal' },
  { title: '耗时', dataIndex: 'durationMs', width: 108, slotName: 'durationMs' },
  { title: '发起人', dataIndex: 'creatorName', width: 96, slotName: 'creatorName' },
  { title: '开始时间', dataIndex: 'startedAt', width: 166, sortable: { sortDirections: ['ascend', 'descend'] }, slotName: 'startedAt' }
];

/** 单行的问题等级构成：严重/高危/中危/低危/提示。 */
const SEVERITY_META = [
  { code: 'CRITICAL', label: '严重', short: '严重' },
  { code: 'HIGH', label: '高危', short: '高' },
  { code: 'MEDIUM', label: '中危', short: '中' },
  { code: 'LOW', label: '低危', short: '低' },
  { code: 'INFO', label: '提示', short: '提示' }
] as const;

function severityChipsOf(record: Record<string, unknown>): Array<{
  code: string;
  label: string;
  short: string;
  value: number;
  color: string;
}> {
  const counts = (record.severityCounts ?? {}) as Record<string, number>;
  return SEVERITY_META.map((item) => ({
    code: item.code,
    label: item.label,
    short: item.short,
    value: Number(counts[item.code] ?? 0),
    color: severityColor(item.code)
  }));
}

async function load(): Promise<void> {
  loading.value = true;
  try {
    const status = statusTab.value === 'ALL' ? undefined : statusTab.value === 'FAILED' ? 'FAILED,TIMEOUT' : statusTab.value;
    const result = await taskApi.listRuns({
      page: page.value,
      size: size.value,
      keyword: keyword.value.trim() || undefined,
      status,
      sortBy: sortBy.value,
      sortOrder: sortOrder.value === 'ascend' ? 'asc' : 'desc'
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

function changeTab(key: string): void {
  statusTab.value = key;
  page.value = 1;
  void load();
}

function search(): void {
  page.value = 1;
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

function handleSortChange(dataIndex: string, direction: 'ascend' | 'descend'): void {
  sortBy.value = dataIndex;
  sortOrder.value = direction;
  page.value = 1;
  void load();
}

function openDetail(record: TableData): void {
  void router.push(`/tasks/${record.id}`);
}

async function loadOptions(): Promise<void> {
  try {
    const [projectResult, repoResult, ruleSetResult] = await Promise.all([
      projectApi.listProjects({ page: 1, size: 100 }),
      repoApi.listRepos({ page: 1, size: 200 }),
      ruleApi.listRuleSets({ page: 1, size: 100 })
    ]);
    projects.value = projectResult.items;
    repos.value = repoResult.items;
    ruleSets.value = ruleSetResult.items;
  } catch {
    // 下拉数据加载失败时保留空选项，由字段校验拦截提交
  }
}

async function openDrawer(): Promise<void> {
  form.projectId = projects.value[0]?.id;
  form.repoId = undefined;
  form.name = '';
  form.branch = 'master';
  form.scanScope = 'INCREMENTAL';
  form.triggerType = 'MANUAL';
  form.cronExpr = '';
  form.ruleSetId = undefined;
  form.pathInclude = '';
  form.pathExclude = '';
  form.timeoutSeconds = 600;
  form.runNow = true;
  drawerOpen.value = true;
  await loadOptions();
  if (form.projectId) {
    onProjectChange(form.projectId);
  }
}

function onProjectChange(value: unknown): void {
  form.projectId = value as Id;
  form.repoId = undefined;
  form.branch = 'master';
  form.name = '';
  const first = repoOptions.value[0];
  if (first) {
    form.repoId = first.id;
    form.branch = first.defaultBranch || 'master';
    form.name = `${first.name} 扫描`;
  }
}

function onRepoChange(value: unknown): void {
  form.repoId = value as Id;
  const repo = repos.value.find((item) => String(item.id) === String(value));
  if (repo) {
    form.branch = repo.defaultBranch || 'master';
    if (!form.name) {
      form.name = `${repo.name} 扫描`;
    }
  }
}

async function submit(): Promise<void> {
  if (!form.projectId || !form.repoId) {
    Message.error('请选择项目与仓库');
    return;
  }
  if (!form.name.trim() || !form.branch.trim()) {
    Message.error('请填写任务名称与分支');
    return;
  }
  if (form.triggerType === 'SCHEDULE' && !form.cronExpr.trim()) {
    Message.error('定时触发需要填写 Cron 表达式');
    return;
  }
  saving.value = true;
  try {
    const task = await taskApi.createTask({
      projectId: form.projectId,
      repoId: form.repoId,
      name: form.name.trim(),
      branch: form.branch.trim(),
      scanScope: form.scanScope,
      triggerType: form.triggerType,
      cronExpr: form.triggerType === 'SCHEDULE' ? form.cronExpr.trim() : undefined,
      ruleSetId: form.ruleSetId,
      pathInclude: form.pathInclude.trim() || undefined,
      pathExclude: form.pathExclude.trim() || undefined,
      timeoutSeconds: form.timeoutSeconds,
      enabled: true
    });
    if (form.runNow) {
      const run = await taskApi.runTask(task.id);
      Message.success(`任务已创建并进入队列：${run.runNo}`);
      drawerOpen.value = false;
      if (run?.runId) {
        await router.push(`/tasks/${String(run.runId)}`);
        return;
      }
    } else {
      Message.success('任务已保存，可在任务列表中发起执行');
      drawerOpen.value = false;
    }
    await load();
  } finally {
    saving.value = false;
  }
}

onMounted(load);
</script>

<template>
  <div class="cs-page">
    <PageHeader
      title="扫描任务"
      description="列表按执行记录展示；支持手动、提交、定时、流水线四类触发，同仓库串行执行"
    >
      <template #actions>
        <a-button @click="load">
          <template #icon><AppIcon name="sync" :size="14" /></template>
          刷新
        </a-button>
        <a-button @click="router.push('/gate')">
          <template #icon><AppIcon name="shield" :size="14" /></template>
          门禁判定
        </a-button>
        <a-button type="primary" @click="openDrawer">
          <template #icon><AppIcon name="plus" :size="14" /></template>
          新建任务
        </a-button>
      </template>
    </PageHeader>

    <div class="cs-tabs">
      <button
        v-for="item in tabs"
        :key="item.key"
        type="button"
        class="cs-tab"
        :class="{ 'is-active': statusTab === item.key }"
        @click="changeTab(item.key)"
      >
        {{ item.label }}
      </button>
    </div>

    <div class="cs-row cs-row--between cs-mb-12">
      <div class="cs-row">
        <a-input v-model="keyword" placeholder="任务号 / 仓库 / 分支" allow-clear style="width: 260px" @press-enter="search" />
        <a-button @click="search">查询</a-button>
      </div>
      <span class="cs-small cs-muted">共 {{ total }} 条执行记录</span>
    </div>

    <div class="cs-table-card">
      <DataTable
        :columns="columns"
        :rows="rows"
        :loading="loading"
        :total="total"
        :page="page"
        :page-size="size"
        empty-title="暂无执行记录"
        :empty-description="loadFailed ? '任务接口加载失败，请确认后端服务与权限。' : '新建扫描任务并立即执行，或等待提交/定时触发。'"
        empty-action-text="新建任务"
        @page-change="handlePageChange"
        @page-size-change="handlePageSizeChange"
        @sort-change="handleSortChange"
        @row-click="openDetail"
        @empty-action="openDrawer"
      >
        <template #runNo="{ record }">
          <span class="cs-mono" style="color: var(--cs-primary)">{{ record.runNo }}</span>
        </template>
        <template #projectName="{ record }">{{ record.projectName || record.projectId }}</template>
        <template #repoName="{ record }">{{ record.repoName || record.repoId || '—' }}</template>
        <template #branch="{ record }"><span class="cs-mono">{{ record.branch }}</span></template>
        <template #scanScope="{ record }">{{ scopeLabel(String(record.scanScope || '')) }}</template>
        <template #triggerType="{ record }">{{ triggerLabel(String(record.triggerType || '')) }}</template>
        <template #status="{ record }"><StatusTag kind="run" :value="String(record.status)" /></template>
        <template #runType="{ record }">
          <span class="run-type" :class="record.runType === 'FIRST' ? 'is-first' : 'is-rerun'">
            {{ record.runType === 'FIRST' ? '首扫' : '重跑' }}
          </span>
        </template>
        <template #issueTotal="{ record }">
          <div class="sev-cell">
            <span class="sev-cell__total">{{ record.issueTotal ?? 0 }}</span>
            <span class="sev-cell__chips">
              <span
                v-for="item in severityChipsOf(record)"
                :key="item.code"
                class="sev-chip"
                :class="{ 'is-zero': item.value === 0 }"
                :style="{ '--sev-color': item.color }"
                :title="`${item.label} ${item.value} 条`"
              >
                {{ item.short }}<b>{{ item.value }}</b>
              </span>
            </span>
          </div>
        </template>
        <template #durationMs="{ record }">
          {{ record.status === 'RUNNING' ? '进行中' : record.status === 'QUEUED' ? '—' : formatDuration(Number(record.durationMs || 0)) }}
        </template>
        <template #creatorName="{ record }">{{ record.creatorName || '—' }}</template>
        <template #startedAt="{ record }">{{ formatDateTime(String(record.startedAt || record.queuedAt || '')) }}</template>
      </DataTable>
    </div>

    <a-drawer v-model:visible="drawerOpen" title="新建扫描任务" :width="520" :footer="false" unmount-on-close>
      <div class="cs-muted cs-small cs-mb-16">任务创建后进入队列，等待同仓库互斥锁与并发配额。</div>
      <div class="cs-stack" style="gap: 16px">
        <div class="cs-field">
          <label>所属项目<span class="req">*</span></label>
          <a-select :model-value="form.projectId" placeholder="选择项目" allow-search @change="onProjectChange">
            <a-option v-for="project in projects" :key="project.id" :value="project.id">
              {{ project.name }}（{{ project.projectKey }}）
            </a-option>
          </a-select>
        </div>
        <div class="cs-field">
          <label>目标仓库<span class="req">*</span></label>
          <a-select :model-value="form.repoId" placeholder="选择仓库" allow-search @change="onRepoChange">
            <a-option v-for="repo in repoOptions" :key="repo.id" :value="repo.id">{{ repo.name }}</a-option>
          </a-select>
        </div>
        <div class="cs-field">
          <label>任务名称<span class="req">*</span></label>
          <a-input v-model="form.name" placeholder="如 pay-core 增量扫描" />
        </div>
        <div class="cs-field">
          <label>扫描分支<span class="req">*</span></label>
          <a-input v-model="form.branch" placeholder="master" />
        </div>
        <div class="cs-form-grid" style="gap: 12px">
          <div class="cs-field">
            <label>扫描范围</label>
            <a-select v-model="form.scanScope">
              <a-option value="INCREMENTAL">增量（仅变更及一跳调用）</a-option>
              <a-option value="FULL">全量（分支全部源码）</a-option>
            </a-select>
          </div>
          <div class="cs-field">
            <label>触发方式</label>
            <a-select v-model="form.triggerType">
              <a-option value="MANUAL">手动</a-option>
              <a-option value="COMMIT">提交</a-option>
              <a-option value="SCHEDULE">定时</a-option>
              <a-option value="PIPELINE">流水线</a-option>
            </a-select>
          </div>
        </div>
        <div v-if="form.triggerType === 'SCHEDULE'" class="cs-field">
          <label>Cron 表达式<span class="req">*</span></label>
          <a-input v-model="form.cronExpr" placeholder="0 2 * * *（每天 02:00）" />
        </div>
        <div class="cs-field">
          <label>规则集</label>
          <a-select v-model="form.ruleSetId" placeholder="使用项目绑定规则集" allow-clear allow-search>
            <a-option v-for="set in ruleSets" :key="set.id" :value="set.id">
              {{ set.name }} {{ set.version || '' }}
            </a-option>
          </a-select>
        </div>
        <div class="cs-form-grid" style="gap: 12px">
          <div class="cs-field">
            <label>包含路径</label>
            <a-input v-model="form.pathInclude" placeholder="src/main/java/**" />
          </div>
          <div class="cs-field">
            <label>排除路径</label>
            <a-input v-model="form.pathExclude" placeholder="**/generated/**" />
          </div>
        </div>
        <div class="cs-field">
          <label>执行超时（秒）</label>
          <a-input-number v-model="form.timeoutSeconds" :min="30" :max="3600" :step="30" />
        </div>
        <div class="cs-row cs-row--between">
          <span>创建后立即执行</span>
          <a-switch v-model="form.runNow" />
        </div>
        <div class="cs-notice">
          <AppIcon name="info" :size="14" />
          <span>增量扫描要求存在有效基线；若无基线将自动转为全量扫描。单仓库同时只允许一个运行中执行。</span>
        </div>
        <div class="cs-btns">
          <a-button type="primary" :loading="saving" @click="submit">保存并执行</a-button>
          <a-button @click="drawerOpen = false">取消</a-button>
        </div>
        <EmptyState
          v-if="!projects.length"
          title="暂无可选项目"
          description="请先创建项目并接入仓库，或检查当前账号的数据权限。"
        />
      </div>
    </a-drawer>
  </div>
</template>

<style scoped>
/* 执行类型标签 */
.run-type {
  display: inline-block;
  padding: 1px 8px;
  border-radius: 10px;
  font-size: 11.5px;
  line-height: 18px;
  border: 1px solid transparent;
  white-space: nowrap;
}

.run-type.is-first {
  color: #165dff;
  background: #eaf1ff;
  border-color: #bcd2ff;
}

.run-type.is-rerun {
  color: #86909c;
  background: #f2f3f5;
  border-color: #e5e6eb;
}

/* 问题数：总数 + 五个等级，强制单行不换行 */
.sev-cell {
  display: flex;
  align-items: center;
  gap: 8px;
  white-space: nowrap;
  overflow: hidden;
}

.sev-cell__total {
  min-width: 34px;
  font-size: 15px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  color: var(--text-1, #1d2129);
}

.sev-cell__chips {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  flex-wrap: nowrap;
}

.sev-chip {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 0 5px;
  border-radius: 4px;
  font-size: 10.5px;
  line-height: 17px;
  white-space: nowrap;
  color: var(--sev-color);
  background: color-mix(in srgb, var(--sev-color) 12%, #fff);
  border: 1px solid color-mix(in srgb, var(--sev-color) 34%, #fff);
}

.sev-chip b {
  font-size: 12px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

/* 有问题的等级加粗色块，零值淡化，形成对比 */
.sev-chip:not(.is-zero) {
  box-shadow: inset 0 -1.5px 0 color-mix(in srgb, var(--sev-color) 45%, transparent);
}

.sev-chip.is-zero {
  opacity: .32;
  border-style: dashed;
}
</style>
