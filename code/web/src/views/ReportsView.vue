<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { Message } from '@arco-design/web-vue';
import type { TableColumnData } from '@arco-design/web-vue';
import PageHeader from '@/components/PageHeader.vue';
import DataTable from '@/components/DataTable.vue';
import EmptyState from '@/components/EmptyState.vue';
import AppIcon from '@/components/AppIcon.vue';
import * as reportApi from '@/api/reports';
import * as projectApi from '@/api/projects';
import type { Id, Project, Report, ReportFormat, ReportTemplate, ReportType } from '@/api/types';
import { REPORT_FORMAT_OPTIONS, reportFormatLabel, reportTypeLabel } from '@/utils/enums';
import { daysAgoText, formatBytes, formatDateTime, todayText } from '@/utils/format';

const tabs: { key: ReportType; label: string }[] = [
  { key: 'PATROL', label: '巡检报告' },
  { key: 'QUALITY', label: '质量报表' },
  { key: 'AUDIT', label: '审计报表' }
];

const router = useRouter();

const tab = ref<ReportType>('PATROL');
const formatFilter = ref('');
const page = ref(1);
const size = ref(20);
const total = ref(0);
const rows = ref<Report[]>([]);
const loading = ref(false);
const failed = ref(false);
const projects = ref<Project[]>([]);
const templates = ref<ReportTemplate[]>([]);

const generateOpen = ref(false);
const generating = ref(false);
const form = reactive({
  reportType: 'PATROL' as ReportType,
  projectId: undefined as Id | undefined,
  rangeStart: daysAgoText(7),
  rangeEnd: todayText(),
  format: 'PDF' as ReportFormat,
  templateCode: ''
});

const detailOpen = ref(false);
const detail = ref<Report | null>(null);
const detailLoading = ref(false);

const columns: TableColumnData[] = [
  { title: '报告', dataIndex: 'reportNo', slotName: 'reportNo' },
  { title: '类型', dataIndex: 'reportType', width: 100, slotName: 'reportType' },
  { title: '格式', dataIndex: 'format', width: 80, slotName: 'format' },
  { title: '范围项目', dataIndex: 'projectName', width: 120, slotName: 'projectName' },
  { title: '时间范围', dataIndex: 'rangeStart', width: 190, slotName: 'range' },
  { title: '状态', dataIndex: 'status', width: 110, slotName: 'status' },
  { title: '文件大小', dataIndex: 'sizeBytes', width: 90, align: 'right', slotName: 'size' },
  { title: '生成时间', dataIndex: 'createdAt', width: 166, slotName: 'createdAt' },
  { title: '操作', width: 130, align: 'right', slotName: 'actions' }
];

const activeReports = computed(() => rows.value.some((item) => item.status === 'RUNNING' || item.status === 'QUEUED'));

function statusLabel(status: string, progress?: number): string {
  switch (status) {
    case 'SUCCESS':
      return '已完成';
    case 'RUNNING':
      return `生成中 ${progress ?? 0}%`;
    case 'QUEUED':
      return '排队中';
    case 'FAILED':
      return '生成失败';
    case 'EXPIRED':
      return '已过期';
    default:
      return status;
  }
}

function statusClass(status: string): string {
  switch (status) {
    case 'SUCCESS':
      return 'cs-tag--SUCCESS';
    case 'RUNNING':
    case 'QUEUED':
      return 'cs-tag--RUNNING';
    case 'FAILED':
      return 'cs-tag--FAILED';
    case 'EXPIRED':
      return 'cs-tag--EXPIRED';
    default:
      return 'cs-tag--outline';
  }
}

async function load(silent = false): Promise<void> {
  if (!silent) {
    loading.value = true;
  }
  try {
    const result = await reportApi.listReports({
      page: page.value,
      size: size.value,
      reportType: tab.value,
      format: formatFilter.value || undefined
    });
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

async function loadTemplates(): Promise<void> {
  try {
    templates.value = await reportApi.listTemplates();
  } catch {
    templates.value = [];
  }
}

function changeTab(key: ReportType): void {
  tab.value = key;
  page.value = 1;
  form.reportType = key;
  void load();
}

function applyFormat(): void {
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

async function openGenerate(): Promise<void> {
  form.reportType = tab.value;
  form.projectId = projects.value[0]?.id;
  form.rangeStart = daysAgoText(7);
  form.rangeEnd = todayText();
  form.format = 'PDF';
  form.templateCode = '';
  generateOpen.value = true;
  await Promise.all([loadProjects(), loadTemplates()]);
}

function defaultTemplateCode(): string {
  return templates.value.find(
    (item) => item.reportType === form.reportType && item.format === form.format
  )?.code ?? '';
}

async function submitGenerate(): Promise<boolean> {
  if (!form.rangeStart || !form.rangeEnd) {
    Message.error('请选择时间范围');
    return false;
  }
  if (form.rangeStart > form.rangeEnd) {
    Message.error('起始日期不能晚于结束日期');
    return false;
  }
  generating.value = true;
  try {
    const created = await reportApi.createReport({
      reportType: form.reportType,
      projectId: form.projectId ?? null,
      format: form.format,
      rangeStart: form.rangeStart,
      rangeEnd: form.rangeEnd,
      templateCode: form.templateCode || defaultTemplateCode() || undefined
    });
    Message.success(`报表已提交生成：${created.reportNo || created.id}`);
    tab.value = form.reportType;
    page.value = 1;
    await load();
    return true;
  } catch {
    return false;
  } finally {
    generating.value = false;
  }
}

async function download(report: Report): Promise<void> {
  if (report.status !== 'SUCCESS') {
    Message.info(`报表当前状态：${statusLabel(report.status, report.progress)}，完成后可下载`);
    return;
  }
  const fileName = await reportApi.downloadReport(report.id, report.format);
  if (fileName) {
    Message.success(`开始下载：${fileName}`);
  }
}

async function openDetail(report: Report): Promise<void> {
  detail.value = report;
  detailOpen.value = true;
  detailLoading.value = true;
  try {
    detail.value = await reportApi.getReport(report.id);
  } catch {
    // 详情接口失败时保留列表中的记录
  } finally {
    detailLoading.value = false;
  }
}

function reportTitle(report: Report): string {
  if (report.name) {
    return report.name;
  }
  const project = projects.value.find((item) => String(item.id) === String(report.projectId));
  return `${project?.name || report.projectName || '全平台'} ${reportTypeLabel(report.reportType)}`;
}

let pollTimer: number | undefined;

onMounted(async () => {
  await loadProjects();
  await load();
  pollTimer = window.setInterval(() => {
    if (activeReports.value) {
      void load(true);
    }
  }, 5000);
});

onBeforeUnmount(() => {
  if (pollTimer) {
    window.clearInterval(pollTimer);
  }
});
</script>

<template>
  <div class="cs-page">
    <PageHeader
      title="报表中心"
      description="报告按执行快照复现，不因规则更新而改写历史结论；同一数据源支持 PDF / Excel / Word 三格式导出"
    >
      <template #actions>
        <a-button @click="load()">
          <template #icon><AppIcon name="sync" :size="14" /></template>
          刷新
        </a-button>
        <a-button type="primary" @click="openGenerate">
          <template #icon><AppIcon name="plus" :size="14" /></template>
          生成报表
        </a-button>
      </template>
    </PageHeader>

    <div class="cs-tabs">
      <button
        v-for="item in tabs"
        :key="item.key"
        type="button"
        class="cs-tab"
        :class="{ 'is-active': tab === item.key }"
        @click="changeTab(item.key)"
      >
        {{ item.label }}
      </button>
    </div>

    <div class="cs-table-card">
      <div class="cs-table-toolbar">
        <div class="cs-table-toolbar__meta">共 <b>{{ total }}</b> 份{{ reportTypeLabel(tab) }}</div>
        <div class="cs-row">
          <span class="cs-small cs-muted">按格式过滤</span>
          <a-select v-model="formatFilter" style="width: 130px" @change="applyFormat">
            <a-option value="">全部格式</a-option>
            <a-option v-for="item in REPORT_FORMAT_OPTIONS" :key="item.value" :value="item.value">{{ item.label }}</a-option>
          </a-select>
        </div>
      </div>
      <DataTable
        :columns="columns"
        :rows="rows"
        :loading="loading"
        :total="total"
        :page="page"
        :page-size="size"
        empty-title="暂无报表"
        :empty-description="failed ? '报表接口加载失败，请确认后端服务与权限。' : '点击右上角「生成报表」创建第一份报告。'"
        empty-action-text="生成报表"
        @page-change="handlePage"
        @page-size-change="handleSize"
        @row-click="(record) => { const found = rows.find((item) => String(item.id) === String(record.id)); if (found) openDetail(found); }"
        @empty-action="openGenerate"
      >
        <template #reportNo="{ record }">
          <span class="cs-strong">{{ reportTitle(record as unknown as Report) }}</span>
          <span class="cs-mono cs-muted cs-small" style="display: block">{{ record.reportNo }}</span>
        </template>
        <template #reportType="{ record }">{{ reportTypeLabel(String(record.reportType || '')) }}</template>
        <template #format="{ record }">
          <span class="cs-tag cs-tag--outline">{{ reportFormatLabel(String(record.format || '')) }}</span>
        </template>
        <template #projectName="{ record }">{{ record.projectName || (record.projectId ? record.projectId : '全平台') }}</template>
        <template #range="{ record }">
          <span class="cs-small">{{ record.rangeStart || '—' }} ~ {{ record.rangeEnd || '—' }}</span>
        </template>
        <template #status="{ record }">
          <span class="cs-tag" :class="statusClass(String(record.status))">{{ statusLabel(String(record.status), record.progress as number) }}</span>
        </template>
        <template #size="{ record }">{{ formatBytes(record.sizeBytes as number) }}</template>
        <template #createdAt="{ record }">{{ formatDateTime(String(record.createdAt || '')) }}</template>
        <template #actions="{ record }">
          <a-button size="mini" @click.stop="router.push(`/reports/${record.id}`)">预览</a-button>
          <a-button size="mini" @click.stop="openDetail(record as unknown as Report)">详情</a-button>
          <a-button
            size="mini"
            :disabled="record.status !== 'SUCCESS'"
            @click.stop="download(record as unknown as Report)"
          >
            下载
          </a-button>
        </template>
      </DataTable>
    </div>

    <a-modal v-model:visible="generateOpen" title="生成报表" :width="620" :on-before-ok="submitGenerate" :ok-loading="generating" ok-text="开始生成">
      <div class="cs-form-grid">
        <div class="cs-field">
          <label>报表类型<span class="req">*</span></label>
          <a-select v-model="form.reportType">
            <a-option v-for="item in tabs" :key="item.key" :value="item.key">{{ item.label }}</a-option>
          </a-select>
        </div>
        <div class="cs-field">
          <label>范围项目</label>
          <a-select v-model="form.projectId" placeholder="全平台（不限定项目）" allow-clear allow-search>
            <a-option v-for="project in projects" :key="project.id" :value="project.id">
              {{ project.name }}（{{ project.projectKey }}）
            </a-option>
          </a-select>
        </div>
        <div class="cs-field">
          <label>起始日期<span class="req">*</span></label>
          <a-input v-model="form.rangeStart" placeholder="YYYY-MM-DD" />
        </div>
        <div class="cs-field">
          <label>结束日期<span class="req">*</span></label>
          <a-input v-model="form.rangeEnd" placeholder="YYYY-MM-DD" />
        </div>
        <div class="cs-field span-2">
          <label>输出格式</label>
          <div class="cs-fmt-cards">
            <button
              v-for="item in REPORT_FORMAT_OPTIONS"
              :key="item.value"
              type="button"
              class="cs-fmt-card"
              :class="{ 'is-on': form.format === item.value }"
              @click="form.format = item.value as ReportFormat"
            >
              <span class="cs-fmt-card__top">
                <span class="cs-fmt-card__ico">
                  <AppIcon :name="item.value === 'EXCEL' ? 'report' : item.value === 'WORD' ? 'rule' : 'file'" :size="14" />
                </span>
                {{ item.label }}
              </span>
              <span class="cs-fmt-card__desc">{{ item.value === 'PDF' ? '归档与签章' : item.value === 'EXCEL' ? '二次分析' : '评审与批注' }}</span>
            </button>
          </div>
        </div>
        <div v-if="templates.length" class="cs-field span-2">
          <label>报表模板</label>
          <a-select v-model="form.templateCode" placeholder="使用服务端默认模板" allow-clear>
            <a-option
              v-for="template in templates.filter((item) => item.reportType === form.reportType && item.format === form.format)"
              :key="template.code"
              :value="template.code"
            >
              {{ template.name }} {{ template.version || '' }}
            </a-option>
          </a-select>
        </div>
      </div>
      <div class="cs-notice cs-mt-16">
        <AppIcon name="info" :size="14" />
        <span>同一数据源的 PDF / Excel / Word 条目数一致；模板版本会固化到报表记录，文件默认保留 365 天。</span>
      </div>
    </a-modal>

    <a-drawer v-model:visible="detailOpen" :width="520" :footer="false">
      <template #title>报表详情</template>
      <a-spin :loading="detailLoading" style="width: 100%">
        <div v-if="detail">
          <div class="cs-row cs-row--wrap cs-mb-12" style="gap: 8px">
            <span class="cs-tag" :class="statusClass(String(detail.status))">{{ statusLabel(String(detail.status), detail.progress) }}</span>
            <span class="cs-tag cs-tag--outline">{{ reportFormatLabel(detail.format) }}</span>
            <span class="cs-tag cs-tag--soft">{{ reportTypeLabel(detail.reportType) }}</span>
          </div>
          <div class="cs-detail-title">{{ reportTitle(detail) }}</div>
          <div class="cs-mono cs-muted cs-small cs-mt-8">{{ detail.reportNo }}</div>

          <dl class="cs-kv cs-mt-16">
            <dt>范围项目</dt><dd>{{ detail.projectName || '全平台' }}</dd>
            <dt>统计区间</dt><dd>{{ detail.rangeStart || '—' }} ~ {{ detail.rangeEnd || '—' }}</dd>
            <dt>模板编码</dt><dd class="cs-mono">{{ detail.templateCode || '默认模板' }}</dd>
            <dt>文件大小</dt><dd>{{ formatBytes(detail.sizeBytes) }}</dd>
            <dt>发起人</dt><dd>{{ detail.requesterName || '—' }}</dd>
            <dt>开始时间</dt><dd>{{ formatDateTime(detail.startedAt) }}</dd>
            <dt>完成时间</dt><dd>{{ formatDateTime(detail.finishedAt) }}</dd>
            <dt>过期时间</dt><dd>{{ formatDateTime(detail.expireAt) }}</dd>
            <dt v-if="detail.errorMsg">失败原因</dt>
            <dd v-if="detail.errorMsg" style="color: var(--cs-danger)">{{ detail.errorMsg }}</dd>
          </dl>

          <div v-if="detail.scopeJson" class="cs-drawer-section">
            <div class="cs-drawer-section__title">范围快照</div>
            <pre class="cs-fingerprint" style="white-space: pre-wrap">{{ detail.scopeJson }}</pre>
          </div>

          <div class="cs-btns cs-mt-16">
            <a-button type="primary" :disabled="detail.status !== 'SUCCESS'" @click="download(detail)">
              <template #icon><AppIcon name="download" :size="13" /></template>
              下载 {{ reportFormatLabel(detail.format) }}
            </a-button>
            <a-button @click="detailOpen = false">关闭</a-button>
          </div>
        </div>
        <EmptyState v-else title="报表不存在" description="报表可能已被清理或无权访问。" />
      </a-spin>
    </a-drawer>
  </div>
</template>
