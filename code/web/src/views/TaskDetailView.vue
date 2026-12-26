<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { Message } from '@arco-design/web-vue';
import type { TableColumnData } from '@arco-design/web-vue';
import DataTable from '@/components/DataTable.vue';
import StatusTag from '@/components/StatusTag.vue';
import EmptyState from '@/components/EmptyState.vue';
import AppIcon from '@/components/AppIcon.vue';
import * as taskApi from '@/api/tasks';
import type { RunFile, RunLog, RunStage, ScanRun, ScanTask } from '@/api/types';
import { downloadTextFile, formatDateTime, formatDuration, formatNumber } from '@/utils/format';
import { gateLabel, languageLabel, scopeLabel, severityColor, severityLabel, triggerLabel } from '@/utils/enums';
import DonutChart from '@/components/DonutChart.vue';

const route = useRoute();
const router = useRouter();

const runId = computed(() => String(route.params.id));
const run = ref<ScanRun | null>(null);
const task = ref<ScanTask | null>(null);
const stages = ref<RunStage[]>([]);
const files = ref<RunFile[]>([]);
const filesTotal = ref(0);
const filesPage = ref(1);
const filesSize = ref(10);
const loading = ref(false);
const filesLoading = ref(false);
const loadFailed = ref(false);
const fallbackMode = ref(false);

const cancelOpen = ref(false);
const cancelReason = ref('');
const canceling = ref(false);

interface CanonicalStage {
  code: string;
  name: string;
  aliases: string[];
}

const SEVERITY_CODES = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW', 'INFO'] as const;

/** 阶段编码 → 中文名，用于日志前缀。 */
const STAGE_LABEL: Record<string, string> = {
  PULL: '拉取代码',
  PARSE: '文件解析',
  LANGUAGE: '语言识别',
  ENGINE: '引擎检测',
  NORMALIZE: '结果归一化',
  GATE: '门禁判定',
  REPORT: '报表生成'
};

/** 状态分布图用的状态与配色（与列表页状态标签保持一致）。 */
const ISSUE_STATUS_DONUT = [
  { code: 'OPEN', label: '待处理', color: '#F53F3F' },
  { code: 'REOPENED', label: '重新打开', color: '#F77234' },
  { code: 'FIXED', label: '已修复', color: '#00B42A' },
  { code: 'CLOSED', label: '已关闭', color: '#86909C' },
  { code: 'FALSE_POSITIVE', label: '误报', color: '#722ED1' },
  { code: 'WAIVED', label: '已豁免', color: '#165DFF' }
] as const;

const STAGE_DEFS: CanonicalStage[] = [
  { code: 'PULL', name: '拉取', aliases: ['PULL'] },
  { code: 'PREPROCESS', name: '预处理', aliases: ['PARSE', 'PREPROCESS', 'PRE_PROCESS'] },
  { code: 'DISPATCH', name: '分发', aliases: ['DISPATCH', 'DISTRIBUTE', 'SPLIT'] },
  { code: 'EXECUTE', name: '执行', aliases: ['ENGINE', 'EXECUTE', 'SCAN', 'RUN'] },
  { code: 'NORMALIZE', name: '归一化', aliases: ['NORMALIZE', 'NORMALISE', 'MERGE'] },
  { code: 'PERSIST', name: '入库', aliases: ['PERSIST', 'STORE', 'GATE'] },
  { code: 'FINISH', name: '收尾', aliases: ['FINISH', 'REPORT', 'DONE'] }
];

interface StageView {
  idx: number;
  code: string;
  name: string;
  state: 'DONE' | 'RUNNING' | 'WAITING' | 'FAILED' | 'SKIPPED';
  durationMs: number;
  startedAt: string;
  finishedAt: string;
  errorMsg: string;
  detail: string;
}

function mapStageState(status: string): StageView['state'] {
  switch (status) {
    case 'SUCCESS':
    case 'DONE':
      return 'DONE';
    case 'RUNNING':
      return 'RUNNING';
    case 'FAILED':
      return 'FAILED';
    case 'SKIPPED':
      return 'SKIPPED';
    default:
      return 'WAITING';
  }
}

const stageViews = computed<StageView[]>(() => {
  const apiStages = stages.value;
  return STAGE_DEFS.map((def, index) => {
    const matched =
      apiStages.find((item) => def.aliases.includes((item.stageCode || '').toUpperCase())) ??
      apiStages.find((item) => item.seqNo === index + 1 && !STAGE_DEFS.some((other) => other.code !== def.code && other.aliases.includes((item.stageCode || '').toUpperCase())));
    let state: StageView['state'] = 'WAITING';
    if (matched) {
      state = mapStageState(matched.status);
    } else if (run.value?.status === 'SUCCESS') {
      state = 'DONE';
    }
    return {
      idx: index + 1,
      code: def.code,
      name: matched?.stageName || def.name,
      state,
      durationMs: matched?.costMs ?? 0,
      startedAt: matched?.startedAt ?? '',
      finishedAt: matched?.finishedAt ?? '',
      errorMsg: matched?.errorMsg ?? '',
      detail: matched?.detailJson ?? ''
    };
  });
});

const doneStages = computed(() => stageViews.value.filter((item) => item.state === 'DONE').length);
const progressPercent = computed(() => Math.round((doneStages.value / STAGE_DEFS.length) * 100));

function stageClass(state: StageView['state']): string {
  return `stage--${state.toLowerCase()}`;
}

function stageStateLabel(state: StageView['state']): string {
  switch (state) {
    case 'DONE':
      return '已完成';
    case 'RUNNING':
      return '进行中';
    case 'FAILED':
      return '失败';
    case 'SKIPPED':
      return '已跳过';
    default:
      return '等待';
  }
}

// 覆盖率：后端返回 coverage 时直接用，否则按已扫描文件数 / 文件总数推算
const coveragePercent = computed(() => {
  const direct = run.value?.coverage
  if (typeof direct === 'number' && direct > 0) {
    return Math.round(direct * 100)
  }
  const scanned = run.value?.fileScanned ?? 0
  const total = run.value?.fileTotal ?? 0
  return total > 0 ? Math.min(100, Math.round((scanned / total) * 100)) : 0
})

// 醒目 KPI：每个等级一张卡片，含数量与占比
const severityKpis = computed(() => {
  const counts = run.value?.severityCounts ?? {};
  const total = SEVERITY_CODES.reduce((sum, code) => sum + (counts[code] ?? 0), 0);
  return SEVERITY_CODES.map((code) => {
    const value = counts[code] ?? 0;
    return {
      code,
      label: severityLabel(code),
      value,
      percent: total > 0 ? Math.round((value / total) * 1000) / 10 : 0,
      color: severityColor(code)
    };
  });
});

// 环形图数据（等级分布）
const severityDonut = computed(() =>
  severityKpis.value.map((item) => ({
    label: item.label,
    code: item.code,
    value: item.value,
    color: item.color
  }))
);

const severityTotal = computed(() => severityKpis.value.reduce((sum, item) => sum + item.value, 0));

// 环形图数据（状态分布）
const statusDonut = computed(() => {
  const counts = run.value?.statusCounts ?? {};
  return ISSUE_STATUS_DONUT.map((item) => ({
    label: item.label,
    value: Number(counts[item.code] ?? 0),
    color: item.color
  }));
});

// 堆叠条：一眼看出本次执行的问题构成
const severityStack = computed(() => {
  const total = severityTotal.value || 1;
  return severityKpis.value
    .filter((item) => item.value > 0)
    .map((item) => ({ ...item, width: (item.value / total) * 100 }));
});

const logs = computed<RunLog[]>(() => {
  if (run.value?.logs?.length) {
    // 后端返回 stageCode/level/message/loggedAt，这里转成展示用的 time/level/message
    return run.value.logs.map((item) => {
      const raw = item as unknown as Record<string, string>;
      const stage = raw.stageCode ? STAGE_LABEL[raw.stageCode] ?? raw.stageCode : '';
      return {
        time: raw.loggedAt ? formatDateTime(raw.loggedAt).slice(11) : '',
        level: (raw.level as RunLog['level']) ?? 'INFO',
        message: stage ? `[${stage}] ${raw.message ?? ''}` : raw.message ?? ''
      };
    });
  }
  return stageViews.value
    .filter((stage) => stage.startedAt || stage.state !== 'WAITING')
    .map((stage) => {
      const level: RunLog['level'] = stage.state === 'FAILED' ? 'ERROR' : stage.state === 'RUNNING' ? 'INFO' : 'INFO';
      const time = stage.startedAt ? formatDateTime(stage.startedAt).slice(11) : formatDateTime(run.value?.startedAt).slice(11);
      const detail = stage.errorMsg || stage.detail || '';
      return {
        time,
        level,
        message: `[${stage.name}] ${stage.state === 'DONE' ? '已完成' : stage.state === 'RUNNING' ? '执行中' : stage.state === 'FAILED' ? '失败' : stage.state === 'SKIPPED' ? '已跳过' : '等待'}${detail ? ` · ${detail}` : ''}`
      };
    });
});

const fileColumns: TableColumnData[] = [
  { title: '文件路径', dataIndex: 'filePath', slotName: 'filePath' },
  { title: '语言', dataIndex: 'language', width: 110, slotName: 'language' },
  { title: '行数', dataIndex: 'lineCount', width: 90, align: 'right', slotName: 'lineCount' },
  { title: '问题数', dataIndex: 'issueCount', width: 90, align: 'right', slotName: 'issueCount' },
  { title: '状态', dataIndex: 'status', width: 100, slotName: 'status' }
];

const elapsedText = computed(() => formatDuration(run.value?.durationMs ?? 0));

async function loadFiles(): Promise<void> {
  filesLoading.value = true;
  try {
    const result = await taskApi.listRunFiles(runId.value, { page: filesPage.value, size: filesSize.value });
    files.value = result.items;
    filesTotal.value = result.total;
  } catch {
    files.value = [];
    filesTotal.value = 0;
  } finally {
    filesLoading.value = false;
  }
}

async function load(silent = false): Promise<void> {
  if (!silent) {
    loading.value = true;
  }
  const results = await Promise.allSettled([
    taskApi.getRun(runId.value),
    taskApi.listRunStages(runId.value)
  ]);
  const [runResult, stageResult] = results;
  if (runResult.status === 'fulfilled') {
    run.value = runResult.value;
    loadFailed.value = false;
  } else {
    loadFailed.value = !run.value;
  }
  if (stageResult.status === 'fulfilled') {
    stages.value = stageResult.value;
  }
  loading.value = false;
}

function openCancel(): void {
  cancelReason.value = '';
  cancelOpen.value = true;
}

async function confirmCancel(): Promise<boolean> {
  if (cancelReason.value.trim().length < 5) {
    Message.error('请填写取消原因（不少于 5 个字符）');
    return false;
  }
  canceling.value = true;
  try {
    await taskApi.cancelRun(runId.value, cancelReason.value.trim());
    Message.success('执行已取消，结果标注为不完整');
    await load();
    return true;
  } catch {
    return false;
  } finally {
    canceling.value = false;
  }
}

async function rerun(): Promise<void> {
  if (!run.value?.taskId) {
    Message.warning('该执行记录缺少任务定义，无法重跑');
    return;
  }
  try {
    // 后端返回 { runId, runNo, status }，此前误用 created.id 导致跳到 /tasks/undefined
    const created = await taskApi.runTask(run.value.taskId);
    const nextId = created?.runId;
    if (!nextId) {
      Message.error('重跑未返回执行标识，请到任务列表查看');
      return;
    }
    Message.success('已重新发起执行');
    await router.push(`/tasks/${String(nextId)}`);
  } catch {
    // request 层已提示具体错误
  }
}

/**
 * 跳转到问题清单，并带上本次执行 + 等级 / 状态条件。
 * 问题清单页已支持 runId、level、status 查询参数，进入后自动按条件筛选。
 */
function openIssues(query: Record<string, string>): void {
  const params = new URLSearchParams({ runId: runId.value, ...query });
  void router.push(`/issues?${params.toString()}`);
}

/** 点击等级（KPI 卡片或环形图分段）。 */
function openIssuesBySeverity(code: string): void {
  if (!code) {
    return;
  }
  openIssues({ level: code });
}

/** 点击处置状态分段。 */
function openIssuesByStatus(code: string): void {
  if (!code) {
    return;
  }
  openIssues({ status: code });
}

function downloadLogs(): void {
  if (!logs.value.length) {
    Message.warning('暂无可下载的日志');
    return;
  }
  const content = logs.value
    .map((line) => `${line.time} ${line.level.padEnd(5, ' ')} ${line.message}`)
    .join('\n');
  downloadTextFile(content, `codesentry-${run.value?.runNo || runId.value}.log`);
  Message.success('日志已开始下载');
}

function handleFilesPage(next: number): void {
  filesPage.value = next;
  void loadFiles();
}

function handleFilesSize(next: number): void {
  filesSize.value = next;
  filesPage.value = 1;
  void loadFiles();
}

let timer: number | undefined;

/** 路由参数 0 / 非法 ID 时回落到最近一次真实执行记录，避免详情页空白。 */
async function ensureRunId(): Promise<boolean> {
  if (runId.value && runId.value !== '0' && runId.value !== 'undefined' && runId.value !== 'null') {
    return true;
  }
  try {
    const result = await taskApi.listRuns({ page: 1, size: 1 });
    const first = result.items?.[0];
    if (!first) {
      return false;
    }
    // 雪花 ID 在浏览器中可能丢精度，直接使用列表返回的完整记录渲染骨架，避免二次查询 404。
    run.value = first;
    task.value = null;
    stages.value = [];
    files.value = [];
    loadFailed.value = false;
    fallbackMode.value = true;
    return true;
  } catch {
    return false;
  }
}

async function refresh(): Promise<void> {
  if (!(await ensureRunId())) {
    loadFailed.value = true;
    return;
  }
  if (fallbackMode.value) {
    return;
  }
  await load();
  await loadFiles();
}

onMounted(async () => {
  await refresh();
  timer = window.setInterval(() => {
    if (run.value && (run.value.status === 'RUNNING' || run.value.status === 'QUEUED')) {
      void load(true);
    }
  }, 6000);
});

watch(runId, (next, previous) => {
  if (next && next !== previous) {
    void refresh();
  }
});

onBeforeUnmount(() => {
  if (timer) {
    window.clearInterval(timer);
  }
});
</script>

<template>
  <div class="page task-detail">
    <div class="page-head">
      <div>
        <h1>
          任务详情
          <span class="tag tag--outline" style="margin-left: 6px; vertical-align: 3px">{{ run?.runNo || runId }}</span>
        </h1>
        <div class="page-head__desc">
          <template v-if="run">
            {{ run.projectName || run.projectId }} · {{ run.repoName || run.repoId }} · {{ run.branch }} · 提交
            {{ run.headCommit?.slice(0, 8) || '—' }}
          </template>
          <template v-else>执行记录加载中…</template>
        </div>
      </div>
      <div class="page-head__actions">
        <button class="btn btn--text btn--sm" type="button" @click="router.push('/tasks')">
          <AppIcon name="back" :size="13" />
          返回列表
        </button>
        <button
          v-if="run && (run.status === 'RUNNING' || run.status === 'QUEUED')"
          class="btn btn--danger btn--sm"
          type="button"
          @click="openCancel"
        >
          取消任务
        </button>
        <button v-else class="btn btn--sm" type="button" @click="rerun">重跑</button>
        <button class="btn btn--primary btn--sm" type="button" @click="router.push(`/issues?runId=${runId}`)">
          <AppIcon name="eye" :size="13" />
          查看问题
        </button>
      </div>
    </div>

    <a-spin :loading="loading" style="width: 100%">
      <EmptyState
        v-if="loadFailed && !run"
        title="执行记录加载失败"
        description="请确认执行记录是否存在，以及当前账号是否具备项目访问权限。"
        action-text="重新加载"
        @action="load()"
      />

      <template v-else-if="run">
        <section class="statusbar" :class="`statusbar--${run.status}`">
          <div>
            <div class="statusbar__title">
              <StatusTag kind="run" :value="run.status" />
              <span>{{ run.projectName || run.projectId }} / {{ run.repoName || run.repoId }}</span>
            </div>
            <div class="statusbar__meta">
              <span>耗时 {{ elapsedText }}</span>
              <span>扫描文件 {{ formatNumber(run.fileTotal ?? 0) }}</span>
              <span>命中问题 {{ run.issueTotal ?? 0 }}</span>
              <span>覆盖率 {{ coveragePercent }}%</span>
              <span>门禁 {{ run.gateResult ? gateLabel(run.gateResult) : '未判定' }}</span>
            </div>
          </div>
          <div class="btn-row">
            <span v-if="run.status === 'RUNNING'" class="tag" style="background: rgba(255, 255, 255, 0.18)">
              执行中 {{ progressPercent }}%
            </span>
          </div>
        </section>

        <section class="card mt-16">
          <div class="card__head">
            <div class="card__title">执行阶段 <span class="card__sub">7 阶段流水线</span></div>
          </div>
            <div class="card__body">
              <div class="stages">
                <div v-for="stage in stageViews" :key="stage.code" class="stage" :class="stageClass(stage.state)">
                  <div class="row row--between">
                    <span class="stage__no">{{ stage.state === 'DONE' ? '✓' : stage.idx }}</span>
                    <span class="small muted">{{ stageStateLabel(stage.state) }}</span>
                  </div>
                  <div class="stage__name">{{ stage.name }}</div>
                  <div class="stage__time">
                    {{ stage.durationMs ? `${(stage.durationMs / 1000).toFixed(1)} 秒` : stage.state === 'RUNNING' ? '进行中' : '—' }}
                  </div>
                </div>
              </div>
            </div>
        </section>

        <section class="card mt-16">
          <div class="card__head">
            <div class="card__title">问题分布 <span class="card__sub">本次执行</span></div>
            <span class="small muted">按等级与处置状态统计</span>
          </div>
          <div class="card__body">
            <!-- 醒目 KPI：一眼看到严重与高危 -->
            <div class="sev-kpi">
              <button
                v-for="item in severityKpis"
                :key="item.code"
                type="button"
                class="sev-kpi__item"
                :class="{ 'is-zero': item.value === 0, 'is-clickable': item.value > 0 }"
                :style="{ '--sev-color': item.color }"
                :title="item.value > 0 ? `查看${item.label}问题清单` : `${item.label}暂无问题`"
                @click="openIssuesBySeverity(item.code)"
              >
                <div class="sev-kpi__label">
                  <i class="sev-kpi__dot" />{{ item.label }}
                  <span class="sev-kpi__code">{{ item.code }}</span>
                </div>
                <div class="sev-kpi__value">{{ item.value }}</div>
                <div class="sev-kpi__percent">占 {{ item.percent }}%</div>
              </button>
            </div>

            <!-- 堆叠条：构成一目了然 -->
            <div class="sev-stack" role="img" aria-label="问题等级构成">
              <span
                v-for="item in severityStack"
                :key="item.code"
                class="sev-stack__seg"
                :style="{ width: `${item.width}%`, background: item.color }"
                :title="`${item.label} ${item.value} 条`"
              />
              <span v-if="!severityStack.length" class="sev-stack__empty">本次执行未命中问题</span>
            </div>

            <div class="grid grid--2 mt-16" style="gap: 16px">
              <div>
                <div class="small muted mb-8">等级分布</div>
                <DonutChart
                  :items="severityDonut"
                  :total="severityTotal"
                  center-label="命中问题"
                  clickable
                  @select="(item) => openIssuesBySeverity(item.code ?? '')"
                />
              </div>
              <div>
                <div class="small muted mb-8">状态分布</div>
                <DonutChart
                  :items="statusDonut"
                  :total="statusDonut.reduce((sum, item) => sum + item.value, 0)"
                  center-label="问题状态"
                  clickable
                  @select="(item) => openIssuesByStatus(item.code ?? '')"
                />
              </div>
            </div>
          </div>
        </section>

        <div class="grid grid--2-1 mt-16">
          <section class="card">
            <div class="card__head">
              <div class="card__title">执行日志 <span class="card__sub">{{ run.runNo }}</span></div>
              <div class="btn-row">
                <button class="btn btn--sm" type="button" @click="downloadLogs">下载日志</button>
              </div>
            </div>
            <div class="card__body card__body--tight">
              <div class="log-panel">
                <div class="log-panel__head">
                  <span>codesentry/logs/{{ run.runNo }}.log</span>
                  <span>级别 INFO · 保留 180 天</span>
                </div>
                <div class="log-panel__body">
                  <div v-for="(line, index) in logs" :key="`${line.time}-${index}`" class="log-line">
                    <span class="log-time">{{ line.time }}</span>
                    <span class="log-level" :class="`log-level--${line.level}`">{{ line.level }}</span>
                    <span class="log-msg">{{ line.message }}</span>
                  </div>
                  <div v-if="!logs.length" class="log-line">
                    <span class="log-time">--:--:--</span>
                    <span class="log-level log-level--INFO">INFO</span>
                    <span class="log-msg">暂无执行日志；后端若返回 run.logs 或阶段明细，将在此展示。</span>
                  </div>
                </div>
              </div>
            </div>
          </section>

          <div class="stack">
            <section class="card">
              <div class="card__head"><div class="card__title">引擎耗时 Top3</div></div>
              <div class="card__body">
                <div
                  v-for="(engine, index) in (run.engineTimes ?? []).slice(0, 3)"
                  :key="engine.name"
                  class="policy__row"
                >
                  <span>{{ index + 1 }}. {{ engine.name }}</span>
                  <b>{{ engine.seconds }} s</b>
                </div>
                <div v-if="!(run.engineTimes ?? []).length" class="small muted">暂无引擎耗时数据</div>
                <div v-else class="small muted mt-8">
                  总耗时 {{ ((run.durationMs ?? 0) / 1000).toFixed(1) }} 秒；引擎占用
                  {{ (run.engineTimes ?? []).slice(0, 3).reduce((sum, item) => sum + item.seconds, 0).toFixed(1) }} 秒。
                </div>
              </div>
            </section>

            <section class="card">
              <div class="card__head"><div class="card__title">执行信息</div></div>
              <div class="card__body">
                <dl class="kv">
                  <dt>执行编号</dt>
                  <dd class="cell-mono">{{ run.runNo }}</dd>
                  <dt>触发方式</dt>
                  <dd>{{ triggerLabel(run.triggerType) }}</dd>
                  <dt>扫描范围</dt>
                  <dd>{{ scopeLabel(run.scanScope) }}</dd>
                  <dt>提交号</dt>
                  <dd class="cell-mono">{{ run.headCommit || '—' }}</dd>
                  <dt>规则快照</dt>
                  <dd class="cell-mono" :title="run.ruleSnapshotHash">{{ run.ruleSnapshotHash || '—' }}</dd>
                  <dt>规则集</dt>
                  <dd>{{ task?.ruleSetName || run.ruleSetName || '—' }}</dd>
                  <dt>覆盖率</dt>
                  <dd>{{ Math.round((run.coverage ?? 0) * 100) }}%</dd>
                  <dt>发起人</dt>
                  <dd>{{ run.creatorName || '—' }}</dd>
                  <dt v-if="run.failReason">失败原因</dt>
                  <dd v-if="run.failReason" style="color: var(--danger)">{{ run.failReason }}</dd>
                </dl>
              </div>
            </section>
          </div>
        </div>

        <section class="card mt-16">
          <div class="card__head">
            <div class="card__title">扫描文件 <span class="card__sub">共 {{ filesTotal }} 个</span></div>
          </div>
          <DataTable
            :columns="fileColumns"
            :rows="files"
            :loading="filesLoading"
            :total="filesTotal"
            :page="filesPage"
            :page-size="filesSize"
            empty-title="暂无文件记录"
            empty-description="本次执行尚未产生文件明细，或执行仍在拉取阶段。"
            @page-change="handleFilesPage"
            @page-size-change="handleFilesSize"
          >
            <template #filePath="{ record }">
              <span class="cs-mono cs-ellipsis" :title="String(record.filePath)">{{ record.filePath }}</span>
            </template>
            <template #language="{ record }">{{ languageLabel(String(record.language || '')) }}</template>
            <template #lineCount="{ record }">{{ record.lineCount ?? '—' }}</template>
            <template #issueCount="{ record }">{{ record.issueCount ?? 0 }}</template>
            <template #status="{ record }">
              <span class="cs-tag cs-tag--sm" :class="record.scanned === false ? 'cs-tag--QUEUED' : 'cs-tag--SUCCESS'">
                {{ record.scanned === false ? '未扫描' : '已扫描' }}
              </span>
            </template>
          </DataTable>
        </section>
      </template>
    </a-spin>

    <a-modal
      v-model:visible="cancelOpen"
      title="取消执行记录"
      :width="460"
      :mask-closable="false"
      :ok-loading="canceling"
      :on-before-ok="confirmCancel"
      ok-text="确认取消"
      cancel-text="返回"
    >
      <div class="cs-notice cs-notice--warn">
        <AppIcon name="alert" :size="14" />
        <span>取消后本次结果标记为不完整，已生成的问题保留，但不再更新门禁结论。</span>
      </div>
      <div class="cs-field cs-mt-16">
        <label>取消原因<span class="req">*</span></label>
        <a-textarea v-model="cancelReason" :max-length="200" show-word-limit placeholder="请填写取消原因（不少于 5 个字符），将写入审计日志" />
      </div>
    </a-modal>
  </div>
</template>
<style scoped>
/* 等级 KPI：色块 + 大号数字，突出严重与高危 */
.sev-kpi {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 10px;
}

.sev-kpi__item {
  position: relative;
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid var(--line-2, #e5e6eb);
  border-left: 4px solid var(--sev-color);
  background: linear-gradient(180deg, color-mix(in srgb, var(--sev-color) 8%, #fff) 0%, #fff 70%);
  text-align: left;
  font: inherit;
  transition: transform .15s ease, box-shadow .15s ease;
}

.sev-kpi__item.is-clickable {
  cursor: pointer;
}

.sev-kpi__item.is-clickable:hover {
  transform: translateY(-2px);
  box-shadow: 0 6px 16px color-mix(in srgb, var(--sev-color) 22%, transparent);
}

.sev-kpi__item.is-zero {
  opacity: .55;
}

.sev-kpi__label {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  color: var(--text-2, #4e5969);
}

.sev-kpi__dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--sev-color);
}

.sev-kpi__code {
  margin-left: auto;
  font-size: 10.5px;
  color: var(--text-3, #86909c);
  letter-spacing: .02em;
}

.sev-kpi__value {
  margin-top: 6px;
  font-size: 30px;
  line-height: 1.1;
  font-weight: 700;
  color: var(--sev-color);
  font-variant-numeric: tabular-nums;
}

.sev-kpi__percent {
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--text-3, #86909c);
}

/* 堆叠条：整体构成 */
.sev-stack {
  display: flex;
  height: 14px;
  margin-top: 14px;
  border-radius: 7px;
  overflow: hidden;
  background: var(--fill-1, #f2f3f5);
}

.sev-stack__seg {
  height: 100%;
  transition: width .25s ease;
}

.sev-stack__empty {
  display: flex;
  align-items: center;
  padding-left: 10px;
  font-size: 11.5px;
  color: var(--text-3, #86909c);
}

.mb-8 { margin-bottom: 8px; }

@media (max-width: 1100px) {
  .sev-kpi { grid-template-columns: repeat(3, minmax(0, 1fr)); }
}
</style>
