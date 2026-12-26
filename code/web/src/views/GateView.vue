<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { Message } from '@arco-design/web-vue';
import type { TableColumnData, TableData } from '@arco-design/web-vue';
import PageHeader from '@/components/PageHeader.vue';
import DataTable from '@/components/DataTable.vue';
import StatusTag from '@/components/StatusTag.vue';
import EmptyState from '@/components/EmptyState.vue';
import AppIcon from '@/components/AppIcon.vue';
import * as gateApi from '@/api/gate';
import * as projectApi from '@/api/projects';
import * as issueApi from '@/api/issues';
import type { GateConfig, GateResult, Id, Issue, Project } from '@/api/types';
import { gateLabel, severityLabel } from '@/utils/enums';
import { formatDateTime, formatDuration } from '@/utils/format';

const router = useRouter();

const projects = ref<Project[]>([]);
const form = reactive({
  projectId: undefined as Id | undefined,
  branch: 'master',
  commit: '',
  env: '生产'
});
const evaluating = ref(false);
const result = ref<GateResult | null>(null);
const blocking = ref<Issue[]>([]);
const config = ref<GateConfig | null>(null);

const page = ref(1);
const size = ref(10);
const total = ref(0);
const history = ref<GateResult[]>([]);
const historyLoading = ref(false);

const historyColumns: TableColumnData[] = [
  { title: '判定 ID', dataIndex: 'id', width: 170, slotName: 'id' },
  { title: '项目', dataIndex: 'projectName', width: 120, slotName: 'projectName' },
  { title: '分支', dataIndex: 'branch', width: 120, slotName: 'branch' },
  { title: '提交', dataIndex: 'headCommit', width: 100, slotName: 'headCommit' },
  { title: '结论', dataIndex: 'result', width: 92, slotName: 'result' },
  { title: '候选集', dataIndex: 'candidateCnt', width: 96, align: 'right', slotName: 'candidateCnt' },
  { title: '耗时', dataIndex: 'durationMs', width: 96, slotName: 'durationMs' },
  { title: '判定时间', dataIndex: 'createdAt', width: 166, slotName: 'createdAt' }
];

const blockingColumns: TableColumnData[] = [
  { title: '等级', dataIndex: 'severity', width: 82, slotName: 'severity' },
  { title: '规则', dataIndex: 'ruleId', width: 170, slotName: 'ruleId' },
  { title: '文件:行号', dataIndex: 'filePath', slotName: 'file' },
  { title: '问题状态', dataIndex: 'status', width: 110, slotName: 'status' },
  { title: '操作', width: 68, align: 'right', slotName: 'actions' }
];

const resultReason = computed(() => {
  if (!result.value) {
    return '';
  }
  if (result.value.reason) {
    return result.value.reason;
  }
  const critical = result.value.criticalCnt ?? 0;
  const high = result.value.highCnt ?? 0;
  const medium = result.value.mediumCnt ?? 0;
  switch (result.value.result) {
    case 'BLOCK':
      return critical > 0 ? `候选集中存在 ${critical} 个严重问题，按策略立即阻断。` : `候选集中存在 ${high} 个高危问题，按策略阻断。`;
    case 'WARN':
      return `候选集存在中危问题 ${medium} 个，按策略告警并记录。`;
    case 'PASS':
      return '候选集中无阻断等级问题，允许合入。';
    default:
      return '门禁判定未完成或执行超时，结果不完整，请重试。';
  }
});

const resultIcon = computed(() => {
  switch (result.value?.result) {
    case 'PASS':
      return 'check';
    case 'BLOCK':
      return 'close';
    case 'WARN':
      return 'alert';
    default:
      return 'clock';
  }
});

const resultColor = computed(() => {
  switch (result.value?.result) {
    case 'PASS':
      return '#00891F';
    case 'BLOCK':
      return '#D93026';
    case 'WARN':
      return '#B77900';
    default:
      return '#4E5969';
  }
});

const candidateTotal = computed(() => {
  if (!result.value) {
    return 0;
  }
  return (
    result.value.candidateCnt ??
    (result.value.criticalCnt ?? 0) + (result.value.highCnt ?? 0) + (result.value.mediumCnt ?? 0) + (result.value.lowCnt ?? 0)
  );
});

async function loadProjects(): Promise<void> {
  try {
    const projectResult = await projectApi.listProjects({ page: 1, size: 100 });
    projects.value = projectResult.items;
    if (!form.projectId && projects.value.length) {
      form.projectId = projects.value[0].id;
      await loadConfig();
    }
  } catch {
    projects.value = [];
  }
}

async function loadConfig(): Promise<void> {
  if (!form.projectId) {
    return;
  }
  try {
    config.value = await gateApi.getGateConfig(form.projectId);
  } catch {
    config.value = null;
  }
}

async function loadHistory(): Promise<void> {
  historyLoading.value = true;
  try {
    const resultPage = await gateApi.listGateResults({
      page: page.value,
      size: size.value,
      projectId: form.projectId
    });
    history.value = resultPage.items;
    total.value = resultPage.total;
  } catch {
    history.value = [];
    total.value = 0;
  } finally {
    historyLoading.value = false;
  }
}

async function evaluate(): Promise<void> {
  if (!form.projectId) {
    Message.error('请选择项目');
    return;
  }
  if (!form.branch.trim()) {
    Message.error('请填写分支');
    return;
  }
  if (!form.commit.trim()) {
    Message.error('请填写提交号');
    return;
  }
  if (!/^[0-9a-f]{7,40}$/i.test(form.commit.trim())) {
    Message.error('提交号需为 7-40 位十六进制字符');
    return;
  }
  evaluating.value = true;
  try {
    const evaluated = await gateApi.evaluateGate({
      projectId: form.projectId,
      branch: form.branch.trim(),
      commit: form.commit.trim(),
      env: form.env
    });
    result.value = evaluated;
    blocking.value = evaluated.blockingIssues ?? [];
    if (!blocking.value.length && evaluated.runId) {
      try {
        const issues = await issueApi.listIssues({
          runId: evaluated.runId,
          status: 'OPEN,REOPENED',
          page: 1,
          size: 50
        });
        blocking.value = issues.items;
      } catch {
        blocking.value = [];
      }
    }
    Message.success(`门禁判定完成：${gateLabel(evaluated.result)}`);
    await loadHistory();
  } finally {
    evaluating.value = false;
  }
}

function handleProjectChange(value: unknown): void {
  form.projectId = value as Id;
  result.value = null;
  blocking.value = [];
  page.value = 1;
  void loadConfig();
  void loadHistory();
}

function handleHistoryPage(next: number): void {
  page.value = next;
  void loadHistory();
}

function handleHistorySize(next: number): void {
  size.value = next;
  page.value = 1;
  void loadHistory();
}

function openHistory(record: TableData): void {
  const item = history.value.find((entry) => String(entry.id) === String(record.id));
  if (!item) {
    return;
  }
  result.value = item;
  blocking.value = item.blockingIssues ?? [];
  Message.info(`已载入历史判定：${gateLabel(item.result)}`);
}

function openIssue(record: TableData): void {
  void router.push(`/issues/${record.id}`);
}

onMounted(async () => {
  await loadProjects();
  await loadHistory();
});
</script>

<template>
  <div class="cs-page">
    <PageHeader
      title="门禁判定"
      description="面向流水线的合入判定：先构造候选集，再按等级从严到宽匹配；超时返回 NOT_READY"
    >
      <template #actions>
        <span class="cs-tag cs-tag--soft">POST /api/codesentry/v1/gate/evaluate</span>
      </template>
    </PageHeader>

    <div class="cs-grid cs-grid--1-2">
      <section class="cs-card">
        <div class="cs-card__head"><div class="cs-card__title">查询条件</div></div>
        <div class="cs-card__body">
          <div class="cs-stack" style="gap: 14px">
            <div class="cs-field">
              <label>项目<span class="req">*</span></label>
              <a-select :model-value="form.projectId" placeholder="选择项目" allow-search @change="handleProjectChange">
                <a-option v-for="project in projects" :key="project.id" :value="project.id">
                  {{ project.name }}（{{ project.projectKey }}）
                </a-option>
              </a-select>
            </div>
            <div class="cs-field">
              <label>分支<span class="req">*</span></label>
              <a-input v-model="form.branch" placeholder="master" />
            </div>
            <div class="cs-field">
              <label>提交号<span class="req">*</span></label>
              <a-input v-model="form.commit" placeholder="commit sha（7-40 位）" />
            </div>
            <div class="cs-field">
              <label>环境</label>
              <a-select v-model="form.env">
                <a-option value="生产">生产</a-option>
                <a-option value="预发">预发</a-option>
                <a-option value="测试">测试</a-option>
              </a-select>
            </div>
            <a-button type="primary" long :loading="evaluating" @click="evaluate">查询门禁结论</a-button>
            <div class="cs-muted cs-small">
              判定仅使用本次执行命中的问题与生效豁免；基线问题默认不参与。
            </div>
          </div>
        </div>
      </section>

      <div class="cs-stack">
        <section v-if="result" class="cs-gate-result" :class="`cs-gate-result--${result.result}`">
          <div class="cs-gate-result__badge">
            <AppIcon :name="resultIcon" :size="38" :stroke-width="1.6" />
          </div>
          <div style="flex: 1; min-width: 0">
            <div class="cs-gate-result__code" :style="{ color: resultColor }">
              {{ result.result }} · {{ gateLabel(result.result) }}
            </div>
            <div class="cs-gate-result__title">
              {{ result.projectName || projects.find((item) => String(item.id) === String(form.projectId))?.name || form.projectId }} /
              {{ result.branch || form.branch }}
            </div>
            <div class="cs-gate-result__desc">{{ resultReason }}</div>
            <div class="cs-gate-result__meta">
              <span>提交 <b class="cs-mono">{{ result.headCommit || form.commit }}</b></span>
              <span>环境 {{ result.env || form.env }}</span>
              <span>判定时间 {{ formatDateTime(result.createdAt) }}</span>
              <span>耗时 {{ formatDuration(result.durationMs) }}</span>
              <span>候选集 {{ candidateTotal }} 条</span>
            </div>
          </div>
        </section>
        <EmptyState
          v-else
          title="尚未执行判定"
          description="选择项目、分支与提交号后查询门禁结论；也可从下方历史记录载入。"
        />

        <section class="cs-card">
          <div class="cs-card__head">
            <div class="cs-card__title">策略摘要 <span class="cs-card__sub">项目级配置</span></div>
            <a-link @click="router.push(`/projects/${form.projectId}?tab=gate`)">调整阈值</a-link>
          </div>
          <div class="cs-card__body">
            <div class="cs-policy">
              <div class="cs-policy__row"><span>严重（CRITICAL）</span><b>{{ config?.blockCritical ? '阻断，禁止合入' : '仅告警' }}</b></div>
              <div class="cs-policy__row"><span>高危（HIGH）</span><b>{{ config?.blockHigh ? '阻断，可申请豁免' : '告警' }}</b></div>
              <div class="cs-policy__row"><span>中危（MEDIUM）</span><b>{{ config?.warnMedium ? '告警并记录' : '忽略' }}</b></div>
              <div class="cs-policy__row"><span>高危转告警</span><b>{{ config?.enableHighWarn ? '已开启' : '已关闭' }}</b></div>
              <div class="cs-policy__row"><span>超时阈值</span><b>{{ config?.timeoutSeconds ?? 90 }} 秒</b></div>
              <div class="cs-policy__row"><span>豁免规则</span><b>生效期内不进入候选集</b></div>
            </div>
          </div>
        </section>
      </div>
    </div>

    <section class="cs-card cs-mt-16">
      <div class="cs-card__head">
        <div class="cs-card__title">阻断项列表 <span class="cs-card__sub">{{ blocking.length }} 条</span></div>
        <a-button size="small" type="text" @click="router.push(`/issues?runId=${result?.runId || ''}`)">查看全部候选</a-button>
      </div>
      <DataTable
        :columns="blockingColumns"
        :rows="blocking"
        :pagination="false"
        empty-title="候选集为空"
        empty-description="当前策略下没有阻断项，门禁结论为 PASS。"
        @row-click="openIssue"
      >
        <template #severity="{ record }"><StatusTag kind="severity" :value="String(record.severity)" /></template>
        <template #ruleId="{ record }"><span class="cs-mono">{{ record.ruleId }}</span></template>
        <template #file="{ record }">
          <span class="cs-mono cs-ellipsis" :title="`${record.filePath}:${record.lineStart}`">{{ record.filePath }}:{{ record.lineStart }}</span>
        </template>
        <template #status="{ record }"><StatusTag kind="issue" :value="String(record.status)" /></template>
        <template #actions="{ record }">
          <a-button size="mini" @click.stop="openIssue(record)">详情</a-button>
        </template>
      </DataTable>
    </section>

    <section class="cs-card cs-mt-16">
      <div class="cs-card__head">
        <div class="cs-card__title">历史判定 <span class="cs-card__sub">共 {{ total }} 条</span></div>
        <a-button size="small" @click="loadHistory">刷新</a-button>
      </div>
      <DataTable
        :columns="historyColumns"
        :rows="history"
        :loading="historyLoading"
        :total="total"
        :page="page"
        :page-size="size"
        empty-title="暂无历史判定"
        empty-description="执行一次门禁查询后，判定记录会保留在这里。"
        @page-change="handleHistoryPage"
        @page-size-change="handleHistorySize"
        @row-click="openHistory"
      >
        <template #id="{ record }"><span class="cs-mono">{{ record.id }}</span></template>
        <template #projectName="{ record }">{{ record.projectName || record.projectId }}</template>
        <template #branch="{ record }"><span class="cs-mono">{{ record.branch || '—' }}</span></template>
        <template #headCommit="{ record }"><span class="cs-mono">{{ record.headCommit?.slice(0, 8) || '—' }}</span></template>
        <template #result="{ record }"><StatusTag kind="gate" :value="String(record.result)" /></template>
        <template #candidateCnt="{ record }">{{ record.candidateCnt ?? record.criticalCnt ?? 0 }}</template>
        <template #durationMs="{ record }">{{ formatDuration(record.durationMs) }}</template>
        <template #createdAt="{ record }">{{ formatDateTime(String(record.createdAt || '')) }}</template>
      </DataTable>
    </section>

    <div class="cs-muted cs-small cs-mt-12">
      提示：阻断项等级顺序为 {{ severityLabel('CRITICAL') }} → {{ severityLabel('HIGH') }} → {{ severityLabel('MEDIUM') }}；候选集为空时返回 PASS。
    </div>
  </div>
</template>
