<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { Message } from '@arco-design/web-vue';
import type { TableColumnData, TableData } from '@arco-design/web-vue';
import PageHeader from '@/components/PageHeader.vue';
import FilterBar from '@/components/FilterBar.vue';
import DataTable from '@/components/DataTable.vue';
import StatusTag from '@/components/StatusTag.vue';
import EmptyState from '@/components/EmptyState.vue';
import TimelineList from '@/components/TimelineList.vue';
import AppIcon from '@/components/AppIcon.vue';
import * as auditApi from '@/api/audit';
import * as projectApi from '@/api/projects';
import type { AuditEvent, AuditPack, AuditQuery, AuditTimeline, Id, Project, TimelineItem } from '@/api/types';
import { AUDIT_ACTION_OPTIONS, auditActionLabel, severityLabel } from '@/utils/enums';
import { daysAgoText, formatDateTime, todayText, truncateMiddle } from '@/utils/format';

const router = useRouter();

const projects = ref<Project[]>([]);
const projectId = ref<Id | undefined>(undefined);
const action = ref('');
const actor = ref('');
const range = ref('');
const runId = ref('');
const page = ref(1);
const size = ref(10);
const total = ref(0);
const rows = ref<AuditEvent[]>([]);
const loading = ref(false);
const failed = ref(false);

const timelineOpen = ref(false);
const timelineLoading = ref(false);
const timeline = ref<AuditTimeline | null>(null);
const timelineIssueId = ref<Id | undefined>(undefined);
const chainChecked = ref(false);

const evidenceOpen = ref(false);
const evidenceSubmitting = ref(false);
const evidenceJob = ref<AuditPack | null>(null);
const evidenceForm = reactive({
  projectId: undefined as Id | undefined,
  rangeStart: daysAgoText(7),
  rangeEnd: todayText()
});
let evidenceTimer: number | undefined;

const columns: TableColumnData[] = [
  { title: '序号', dataIndex: 'seqNo', width: 80, align: 'right', slotName: 'seqNo' },
  { title: '发生时间', dataIndex: 'occurredAt', width: 166, slotName: 'occurredAt' },
  { title: '项目', dataIndex: 'projectName', width: 110, slotName: 'projectName' },
  { title: '动作', dataIndex: 'action', width: 120, slotName: 'action' },
  { title: '问题', dataIndex: 'issueNo', width: 130, slotName: 'issueNo' },
  { title: '操作人', dataIndex: 'actorName', width: 90, slotName: 'actorName' },
  { title: '来源', dataIndex: 'source', width: 76, slotName: 'source' },
  { title: '理由 / 摘要', dataIndex: 'reason', slotName: 'reason' },
  { title: '链哈希', dataIndex: 'hashCur', width: 130, slotName: 'hash' },
  { title: '操作', width: 66, align: 'right', slotName: 'actions' }
];

const pageIssueCount = computed(() => new Set(rows.value.map((item) => String(item.issueId ?? ''))).size);
const timelineItems = computed<TimelineItem[]>(() => {
  if (!timeline.value) {
    return [];
  }
  return [...timeline.value.events]
    .sort((a, b) => b.seqNo - a.seqNo)
    .map((event) => ({
      title: auditActionLabel(event.action),
      actor: event.actorName || '系统',
      time: formatDateTime(event.occurredAt),
      description: event.reason || '',
      tag: event.source
    }));
});
const chainEvents = computed(() => (timeline.value ? [...timeline.value.events].sort((a, b) => b.seqNo - a.seqNo).slice(0, 3) : []));

const evidenceSteps = computed(() => {
  const status = evidenceJob.value?.status || '';
  const done = ['SUCCESS', 'DONE', 'COMPLETED'].includes(status);
  const failed = status === 'FAILED';
  const steps = [
    { name: '收集事件与报告', desc: '按范围查询 aud_result_event 与报告快照' },
    { name: '打包证据文件', desc: 'ZIP：报告 PDF + 事件明细 Excel + manifest.json' },
    { name: '签名与写入链尾哈希', desc: '平台私钥签名，记录逐文件 SHA-256' }
  ];
  return steps.map((step, index) => ({
    ...step,
    state: done ? 'DONE' : failed && index === 2 ? 'FAILED' : index === 0 ? 'DONE' : status ? 'DOING' : 'WAITING'
  }));
});

function requestParams(): AuditQuery {
  return {
    page: page.value,
    size: size.value,
    projectId: projectId.value,
    action: action.value || undefined,
    actor: actor.value.trim() || undefined,
    runId: runId.value.trim() || undefined,
    dateFrom:
      range.value === 'today'
        ? todayText()
        : range.value === '3d'
          ? daysAgoText(3)
          : range.value === '7d'
            ? daysAgoText(7)
            : undefined,
    dateTo: range.value ? todayText() : undefined
  };
}

async function load(): Promise<void> {
  loading.value = true;
  try {
    const result = await auditApi.listAuditResults(requestParams());
    rows.value = result.items;
    total.value = result.total;
    failed.value = false;
  } catch {
    rows.value = [];
    total.value = 0;
    failed.value = true;
  } finally {
    loading.value = false;
  }
}

async function loadProjects(): Promise<void> {
  if (projects.value.length) {
    return;
  }
  try {
    const result = await projectApi.listProjects({ page: 1, size: 100 });
    projects.value = result.items;
  } catch {
    projects.value = [];
  }
}

function applyFilters(): void {
  page.value = 1;
  void load();
}

function resetFilters(): void {
  projectId.value = undefined;
  action.value = '';
  actor.value = '';
  range.value = '';
  runId.value = '';
  page.value = 1;
  void load();
}

function handlePage(next: number): void {
  page.value = next;
  void load();
}

function handleSize(next: number): void {
  size.value = next;
  page.value = 1;
  void load();
}

async function openTimeline(record: TableData): Promise<void> {
  const issueId = record.issueId as Id | undefined;
  if (!issueId) {
    Message.warning('该事件未关联问题');
    return;
  }
  timelineIssueId.value = issueId;
  timelineOpen.value = true;
  timelineLoading.value = true;
  timeline.value = null;
  chainChecked.value = false;
  try {
    const result = await auditApi.getIssueTimeline(issueId);
    timeline.value = { ...result, events: result.events ?? [] };
    chainChecked.value = Boolean(result.chainValid);
  } catch {
    timeline.value = null;
  } finally {
    timelineLoading.value = false;
  }
}

async function verifyChain(): Promise<void> {
  if (!timelineIssueId.value) {
    return;
  }
  timelineLoading.value = true;
  try {
    const result = await auditApi.getIssueTimeline(timelineIssueId.value);
    timeline.value = { ...result, events: result.events ?? [] };
    chainChecked.value = Boolean(result.chainValid);
    if (result.chainValid === false) {
      Message.error('哈希链校验未通过，存在断裂或篡改风险');
    } else {
      Message.success('哈希链校验通过，事件按 seq_no 连续且链尾一致');
    }
  } finally {
    timelineLoading.value = false;
  }
}

function openIssueDetail(): void {
  const issueId = timeline.value?.issueId ?? timelineIssueId.value;
  if (issueId) {
    timelineOpen.value = false;
    void router.push(`/issues/${issueId}`);
  }
}

function openEvidence(): void {
  evidenceOpen.value = true;
  evidenceJob.value = null;
  evidenceForm.projectId = projectId.value;
  evidenceForm.rangeStart = daysAgoText(7);
  evidenceForm.rangeEnd = todayText();
}

async function submitEvidence(): Promise<void> {
  if (!evidenceForm.rangeStart || !evidenceForm.rangeEnd) {
    Message.error('请选择证据包时间范围');
    return;
  }
  if (evidenceForm.rangeStart > evidenceForm.rangeEnd) {
    Message.error('起始日期不能晚于结束日期');
    return;
  }
  evidenceSubmitting.value = true;
  try {
    const created = await auditApi.createAuditExport({
      projectId: evidenceForm.projectId ?? null,
      rangeStart: evidenceForm.rangeStart,
      rangeEnd: evidenceForm.rangeEnd
    });
    evidenceJob.value = created;
    Message.success(`证据包导出任务已创建：${created.id}`);
    startEvidencePolling(String(created.id));
  } finally {
    evidenceSubmitting.value = false;
  }
}

function startEvidencePolling(id: string): void {
  window.clearInterval(evidenceTimer);
  let attempts = 0;
  evidenceTimer = window.setInterval(async () => {
    attempts += 1;
    try {
      const job = await auditApi.getAuditExport(id);
      evidenceJob.value = job;
      if (['SUCCESS', 'DONE', 'COMPLETED', 'FAILED'].includes(String(job.status)) || attempts > 30) {
        window.clearInterval(evidenceTimer);
      }
    } catch {
      window.clearInterval(evidenceTimer);
    }
  }, 2000);
}

async function verifyEvidence(): Promise<void> {
  if (!evidenceJob.value) {
    return;
  }
  const verified = await auditApi.verifyAuditExport(evidenceJob.value.id);
  evidenceJob.value = verified;
  if (verified.verified === false) {
    Message.error('证据包签名或哈希链校验失败');
  } else {
    Message.success('证据包签名与哈希链校验通过');
  }
}

function downloadEvidence(): void {
  const url = evidenceJob.value?.downloadUrl;
  if (!url) {
    Message.info('证据包尚未生成或服务端未返回下载地址');
    return;
  }
  window.open(url, '_blank', 'noopener');
}

watch(evidenceOpen, (visible) => {
  if (!visible) {
    window.clearInterval(evidenceTimer);
  }
});

onMounted(() => {
  void loadProjects();
  void load();
});
</script>

<template>
  <div class="cs-page">
    <PageHeader
      title="结果审计"
      description="问题全生命周期事件按哈希链只追加不修改；支持按项目、执行记录、动作与时间检索，并导出可离线复核的证据包"
    >
      <template #actions>
        <a-button @click="load">
          <template #icon><AppIcon name="sync" :size="14" /></template>
          刷新
        </a-button>
        <a-button type="primary" @click="openEvidence">
          <template #icon><AppIcon name="download" :size="14" /></template>
          导出证据包
        </a-button>
      </template>
    </PageHeader>

    <div class="cs-grid cs-grid--3">
      <section class="cs-card cs-kpi">
        <div class="cs-kpi__label"><span>事件总数</span><span class="cs-kpi__icon"><AppIcon name="report" :size="15" /></span></div>
        <div class="cs-kpi__value">{{ total }}<span class="cs-kpi__unit">条</span></div>
        <div class="cs-kpi__foot">按项目分段，seq_no 单调递增</div>
      </section>
      <section class="cs-card cs-kpi">
        <div class="cs-kpi__label"><span>当前页事件</span><span class="cs-kpi__icon"><AppIcon name="scan" :size="15" /></span></div>
        <div class="cs-kpi__value">{{ rows.length }}<span class="cs-kpi__unit">条</span></div>
        <div class="cs-kpi__foot">涉及问题 {{ pageIssueCount }} 个</div>
      </section>
      <section class="cs-card cs-kpi">
        <div class="cs-kpi__label"><span>链完整性</span><span class="cs-kpi__icon"><AppIcon name="shield" :size="15" /></span></div>
        <div class="cs-kpi__value">{{ chainChecked ? '100' : '—' }}<span class="cs-kpi__unit">{{ chainChecked ? '%' : '' }}</span></div>
        <div class="cs-kpi__foot">打开问题时间线后可校验哈希链</div>
      </section>
    </div>

    <FilterBar class="cs-mt-16">
      <div class="cs-field">
        <label>项目</label>
        <a-select v-model="projectId" placeholder="全部项目" allow-clear allow-search @change="applyFilters">
          <a-option v-for="project in projects" :key="project.id" :value="project.id">{{ project.name }}</a-option>
        </a-select>
      </div>
      <div class="cs-field">
        <label>动作类型</label>
        <a-select v-model="action" placeholder="全部动作" allow-clear @change="applyFilters">
          <a-option value="">全部动作</a-option>
          <a-option v-for="item in AUDIT_ACTION_OPTIONS" :key="item.value" :value="item.value">{{ item.label }}</a-option>
        </a-select>
      </div>
      <div class="cs-field">
        <label>操作人</label>
        <a-input v-model="actor" placeholder="姓名" allow-clear @press-enter="applyFilters" />
      </div>
      <div class="cs-field">
        <label>执行记录</label>
        <a-input v-model="runId" placeholder="按 runId 检索" allow-clear @press-enter="applyFilters" />
      </div>
      <div class="cs-field">
        <label>时间范围</label>
        <a-select v-model="range" placeholder="全部时间" allow-clear @change="applyFilters">
          <a-option value="">全部时间</a-option>
          <a-option value="today">今天</a-option>
          <a-option value="3d">近 3 天</a-option>
          <a-option value="7d">近 7 天</a-option>
        </a-select>
      </div>
      <template #actions>
        <a-button @click="resetFilters">重置</a-button>
        <a-button type="primary" @click="applyFilters">查询</a-button>
      </template>
    </FilterBar>

    <div class="cs-table-card">
      <div class="cs-table-toolbar">
        <div class="cs-table-toolbar__meta">共 <b>{{ total }}</b> 条审计事件</div>
        <span class="cs-small cs-muted">点击行查看问题时间线与哈希链</span>
      </div>
      <DataTable
        :columns="columns"
        :rows="rows"
        :loading="loading"
        :total="total"
        :page="page"
        :page-size="size"
        empty-title="暂无审计事件"
        :empty-description="failed ? '审计接口加载失败，请确认后端服务与权限。' : '问题发生指派、修复、豁免等动作后，这里会记录不可篡改的事件。'"
        empty-action-text="重新加载"
        @page-change="handlePage"
        @page-size-change="handleSize"
        @row-click="openTimeline"
        @empty-action="load"
      >
        <template #seqNo="{ record }"><span class="cs-mono">{{ record.seqNo }}</span></template>
        <template #occurredAt="{ record }">{{ formatDateTime(String(record.occurredAt || '')) }}</template>
        <template #projectName="{ record }">{{ record.projectName || record.projectId }}</template>
        <template #action="{ record }">
          <span class="cs-tag cs-tag--soft cs-tag--sm">{{ auditActionLabel(String(record.action || '')) }}</span>
        </template>
        <template #issueNo="{ record }">
          <span class="cs-mono">{{ record.issueNo || record.issueId || '—' }}</span>
        </template>
        <template #actorName="{ record }">{{ record.actorName || '系统' }}</template>
        <template #source="{ record }">
          <span class="cs-tag cs-tag--outline cs-tag--sm">{{ record.source || '—' }}</span>
        </template>
        <template #reason="{ record }">
          <span class="cs-ellipsis" :title="String(record.reason || '')">{{ record.reason || '—' }}</span>
        </template>
        <template #hash="{ record }">
          <span class="cs-mono cs-small" :title="String(record.hashCur || '')">{{ truncateMiddle(String(record.hashCur || ''), 8, 6) }}</span>
        </template>
        <template #actions="{ record }">
          <a-button size="mini" @click.stop="openTimeline(record)">时间线</a-button>
        </template>
      </DataTable>
    </div>

    <a-drawer v-model:visible="timelineOpen" :width="640" :footer="false" unmount-on-close>
      <template #title>问题时间线</template>
      <a-spin :loading="timelineLoading" style="width: 100%">
        <div v-if="timeline">
          <div class="cs-row cs-row--wrap cs-mb-12" style="gap: 8px">
            <StatusTag v-if="timeline.severity" kind="severity" :value="String(timeline.severity)" />
            <StatusTag v-if="timeline.status" kind="issue" :value="String(timeline.status)" />
            <span class="cs-tag cs-tag--outline cs-mono">{{ timeline.issueNo }}</span>
            <span v-if="timeline.chainValid" class="cs-tag cs-tag--SUCCESS">哈希链完整</span>
            <span v-else class="cs-tag cs-tag--WARN">待校验</span>
          </div>
          <div class="cs-detail-title" style="font-size: 15px">{{ timeline.issueTitle || '问题事件' }}</div>
          <div class="cs-detail-meta">
            <span>事件 {{ timeline.events.length }} 条</span>
            <span>严重级别 {{ severityLabel(timeline.severity) }}</span>
          </div>

          <div class="cs-drawer-section">
            <div class="cs-drawer-section__title">结果审计事件 <span class="cs-card__sub">{{ timeline.events.length }} 条</span></div>
            <TimelineList :items="timelineItems" empty-text="该问题暂未产生审计事件。" />
          </div>

          <div v-if="chainEvents.length" class="cs-drawer-section">
            <div class="cs-drawer-section__title">哈希链（最近 3 条）</div>
            <div v-for="event in chainEvents" :key="event.id" class="cs-hashbox cs-mb-8">
              <b>seq_no {{ event.seqNo }} · {{ formatDateTime(event.occurredAt) }}</b><br />
              hash_prev: {{ event.hashPrev.slice(0, 48) }}…<br />
              hash_cur : {{ event.hashCur.slice(0, 48) }}…
            </div>
            <div class="cs-small cs-muted">hash_cur = SHA-256(hash_prev | project_id | seq_no | action | issue_id | actor_id | occurred_at)</div>
          </div>

          <div v-if="chainChecked" class="cs-notice cs-notice--success cs-mt-12">
            <AppIcon name="check" :size="14" />
            <span>校验通过：事件按 seq_no 顺序连续，链尾哈希与 manifest 记录一致。</span>
          </div>

          <div class="cs-btns cs-mt-16">
            <a-button @click="timelineOpen = false">关闭</a-button>
            <a-button @click="openIssueDetail">打开问题详情</a-button>
            <a-button type="primary" @click="verifyChain">校验哈希链</a-button>
          </div>
        </div>
        <EmptyState v-else title="暂无时间线" description="未找到该问题的审计事件，或接口暂不可用。" />
      </a-spin>
    </a-drawer>

    <a-modal v-model:visible="evidenceOpen" title="导出审计证据包" :width="620" :footer="false" :mask-closable="false">
      <div class="cs-form-grid">
        <div class="cs-field">
          <label>范围项目</label>
          <a-select v-model="evidenceForm.projectId" placeholder="全部项目" allow-clear allow-search>
            <a-option v-for="project in projects" :key="project.id" :value="project.id">{{ project.name }}</a-option>
          </a-select>
        </div>
        <div class="cs-field">
          <label>时间范围</label>
          <div class="cs-row">
            <a-input v-model="evidenceForm.rangeStart" placeholder="起始 YYYY-MM-DD" />
            <span class="cs-muted">~</span>
            <a-input v-model="evidenceForm.rangeEnd" placeholder="结束 YYYY-MM-DD" />
          </div>
        </div>
      </div>

      <div class="cs-evidence cs-mt-16">
        <div v-for="(step, index) in evidenceSteps" :key="step.name" class="cs-ev-step" :class="`is-${step.state.toLowerCase()}`">
          <span class="cs-ev-step__no">{{ step.state === 'DONE' ? '✓' : index + 1 }}</span>
          <span>
            <b style="font-weight: 500">{{ step.name }}</b>
            <span class="cs-small cs-muted" style="display: block">{{ step.desc }}</span>
          </span>
          <span class="cs-ev-step__meta">
            {{ step.state === 'DONE' ? '完成' : step.state === 'DOING' ? '进行中…' : step.state === 'FAILED' ? '失败' : '等待' }}
          </span>
        </div>
      </div>

      <div v-if="evidenceJob" class="cs-notice cs-mt-16" :class="evidenceJob.status === 'FAILED' ? 'cs-notice--danger' : 'cs-notice--success'">
        <AppIcon :name="evidenceJob.status === 'FAILED' ? 'alert' : 'check'" :size="14" />
        <span>
          证据包编号 <b>{{ evidenceJob.id }}</b> · 状态 {{ evidenceJob.status || '处理中' }} · 事件 {{ evidenceJob.itemCount ?? '—' }} 条 ·
          文件 {{ evidenceJob.fileCount ?? '—' }} 个
          <template v-if="evidenceJob.expireAt"> · 下载有效期至 {{ formatDateTime(evidenceJob.expireAt) }}</template>
        </span>
      </div>

      <div class="cs-row cs-row--between cs-mt-16">
        <span class="cs-small cs-muted">证据包含报告 PDF、事件明细 Excel、manifest.json 与签名，默认 24 小时有效。</span>
        <div class="cs-btns">
          <a-button @click="evidenceOpen = false">关闭</a-button>
          <a-button v-if="evidenceJob" :loading="timelineLoading" @click="verifyEvidence">校验签名</a-button>
          <a-button v-if="evidenceJob" @click="downloadEvidence">下载</a-button>
          <a-button type="primary" :loading="evidenceSubmitting" @click="submitEvidence">开始导出</a-button>
        </div>
      </div>
    </a-modal>
  </div>
</template>
