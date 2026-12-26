<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import type { TableColumnData } from '@arco-design/web-vue';
import PageHeader from '@/components/PageHeader.vue';
import StatCard from '@/components/StatCard.vue';
import LineChart from '@/components/LineChart.vue';
import DonutChart from '@/components/DonutChart.vue';
import DataTable from '@/components/DataTable.vue';
import StatusTag from '@/components/StatusTag.vue';
import EmptyState from '@/components/EmptyState.vue';
import AppIcon from '@/components/AppIcon.vue';
import * as dashboardApi from '@/api/dashboard';
import * as issueApi from '@/api/issues';
import type { DashboardOverview, DashboardOwner, DashboardTrend, Issue, Severity, TopRule } from '@/api/types';
import { SEVERITY_OPTIONS } from '@/utils/enums';
import { formatNumber, formatShortDateTime } from '@/utils/format';

const router = useRouter();

const EMPTY_OVERVIEW: DashboardOverview = {
  total: 0,
  openCount: 0,
  weekNew: 0,
  blockCount: 0,
  successRate: 0,
  runningTasks: 0,
  projectTotal: 0,
  repoTotal: 0,
  severity: { CRITICAL: 0, HIGH: 0, MEDIUM: 0, LOW: 0, INFO: 0 }
};

const overview = ref<DashboardOverview>({ ...EMPTY_OVERVIEW });
const trend = ref<DashboardTrend>({ labels: [], series: [] });
const owners = ref<DashboardOwner[]>([]);
const topRules = ref<TopRule[]>([]);
const todoIssues = ref<Issue[]>([]);
const loading = ref(false);
const failedParts = ref<string[]>([]);

const severityItems = computed(() =>
  SEVERITY_OPTIONS.map((option) => ({
    label: option.label,
    value: overview.value.severity?.[option.value as Severity] ?? 0,
    color: option.color || '#86909C'
  }))
);

const totalIssues = computed(() => {
  if (overview.value.total > 0) {
    return overview.value.total;
  }
  return severityItems.value.reduce((sum, item) => sum + item.value, 0);
});

const ownerRows = computed(() =>
  [...owners.value].sort((a, b) => (b.open ?? 0) - (a.open ?? 0)).slice(0, 5)
);
const maxOwnerOpen = computed(() => Math.max(1, ...ownerRows.value.map((item) => item.open ?? 0)));

const topRuleColumns: TableColumnData[] = [
  { title: '规则 ID', dataIndex: 'ruleId', width: 170, slotName: 'ruleId' },
  { title: '规则名称', dataIndex: 'ruleName', slotName: 'ruleName' },
  { title: '等级', dataIndex: 'severity', width: 86, slotName: 'severity' },
  { title: '命中数', dataIndex: 'hits', width: 80, align: 'right', slotName: 'hits' },
  { title: '误报率', dataIndex: 'fpRate', width: 84, align: 'right', slotName: 'fpRate' }
];

const kpis = computed(() => [
  {
    label: '待处理问题',
    value: overview.value.openCount,
    unit: '条',
    icon: 'alert',
    accent: '#F53F3F',
    background: 'rgba(245, 63, 63, 0.1)',
    foot: `严重 ${overview.value.severity?.CRITICAL ?? 0} · 高危 ${overview.value.severity?.HIGH ?? 0}`,
    route: '/issues'
  },
  {
    label: '本周新增',
    value: overview.value.weekNew,
    unit: '条',
    icon: 'plus',
    accent: '#165DFF',
    background: 'rgba(22, 93, 255, 0.1)',
    foot: overview.value.prevWeekNew
      ? `上周 ${overview.value.prevWeekNew} 条 · 环比 ${overview.value.weekNew >= overview.value.prevWeekNew ? '+' : ''}${
          overview.value.prevWeekNew
            ? Math.round(((overview.value.weekNew - overview.value.prevWeekNew) / overview.value.prevWeekNew) * 1000) / 10
            : 0
        }%`
      : '含基线外新增',
    route: '/issues?range=7d'
  },
  {
    label: '本周门禁阻断',
    value: overview.value.blockCount,
    unit: '次',
    icon: 'shield',
    accent: '#FF7D00',
    background: 'rgba(255, 125, 0, 0.1)',
    foot: `覆盖 ${overview.value.repoTotal} 个仓库`,
    route: '/gate'
  },
  {
    label: '扫描任务成功率',
    value: overview.value.successRate,
    unit: '%',
    icon: 'scan',
    accent: '#00B42A',
    background: 'rgba(0, 180, 42, 0.1)',
    foot: `运行中 ${overview.value.runningTasks} · 排队 ${overview.value.queuedTasks ?? 0}`,
    route: '/tasks'
  }
]);

function go(path: string): void {
  void router.push(path);
}

async function load(): Promise<void> {
  loading.value = true;
  failedParts.value = [];
  // 优先使用 /dashboard/daily（30 天）；接口不可用时自动回退到原有 /dashboard/trend。
  const trendTask = (async () => (await dashboardApi.getDailyTrend(30)) ?? (await dashboardApi.getTrend()))();
  const results = await Promise.allSettled([
    dashboardApi.getOverview(),
    trendTask,
    dashboardApi.getOwners(),
    dashboardApi.getTopRules(),
    issueApi.listIssues({ status: 'OPEN', page: 1, size: 8, sortBy: 'severity', sortOrder: 'asc' }),
    issueApi.listIssues({ status: 'REOPENED', page: 1, size: 8, sortBy: 'severity', sortOrder: 'asc' })
  ]);
  const [overviewResult, trendResult, ownersResult, rulesResult, openResult, reopenedResult] = results;

  if (overviewResult.status === 'fulfilled') {
    overview.value = { ...EMPTY_OVERVIEW, ...overviewResult.value };
  } else {
    failedParts.value.push('概览');
  }
  if (trendResult.status === 'fulfilled') {
    trend.value = {
      labels: trendResult.value.labels ?? [],
      series: trendResult.value.series ?? [],
      rangeDays: trendResult.value.rangeDays
    };
  } else {
    failedParts.value.push('趋势');
  }
  if (ownersResult.status === 'fulfilled') {
    owners.value = ownersResult.value ?? [];
  } else {
    failedParts.value.push('责任人');
  }
  if (rulesResult.status === 'fulfilled') {
    topRules.value = rulesResult.value ?? [];
  } else {
    failedParts.value.push('规则');
  }
  if (openResult.status === 'fulfilled' || reopenedResult.status === 'fulfilled') {
    // 后端 status 仅接受单个状态，需分别查询 OPEN / REOPENED 后合并。
    const severityOrder = new Map(SEVERITY_OPTIONS.map((option, index) => [option.value, index] as const));
    const items = [
      ...(openResult.status === 'fulfilled' ? openResult.value.items ?? [] : []),
      ...(reopenedResult.status === 'fulfilled' ? reopenedResult.value.items ?? [] : [])
    ];
    items.sort((a, b) => (severityOrder.get(a.severity) ?? 99) - (severityOrder.get(b.severity) ?? 99));
    todoIssues.value = items.slice(0, 8);
  } else {
    failedParts.value.push('待办');
  }
  loading.value = false;
}

onMounted(load);
</script>

<template>
  <div class="cs-page">
    <PageHeader
      title="工作台"
      :description="`风险概览 · 当前 ${overview.projectTotal} 个项目、${overview.repoTotal} 个仓库 · 数据来自实时接口`"
    >
      <template #actions>
        <a-button @click="go('/reports')">
          <template #icon><AppIcon name="report" :size="14" /></template>
          生成巡检报告
        </a-button>
        <a-button type="primary" @click="go('/tasks')">
          <template #icon><AppIcon name="play" :size="14" /></template>
          发起扫描
        </a-button>
      </template>
    </PageHeader>

    <a-alert v-if="failedParts.length" type="warning" class="cs-mb-16" :show-icon="true">
      部分数据加载失败（{{ failedParts.join('、') }}），请确认后端服务已启动。
      <a-link style="margin-left: 8px" @click="load">重新加载</a-link>
    </a-alert>

    <a-spin :loading="loading" style="width: 100%">
      <div class="cs-grid cs-grid--4">
        <StatCard
          v-for="item in kpis"
          :key="item.label"
          :label="item.label"
          :value="item.value"
          :unit="item.unit"
          :icon="item.icon"
          :accent="item.accent"
          :background="item.background"
          :foot="item.foot"
          clickable
          @click="go(item.route)"
        />
      </div>

      <div class="cs-grid cs-grid--2-1 cs-mt-16">
        <section class="cs-card">
          <div class="cs-card__head">
            <div class="cs-card__title">近 {{ trend.rangeDays ?? 14 }} 天问题趋势 <span class="cs-card__sub">新增 / 修复 / 遗留</span></div>
          </div>
          <div class="cs-card__body">
            <LineChart :labels="trend.labels" :series="trend.series" :height="208" />
          </div>
        </section>

        <section class="cs-card">
          <div class="cs-card__head">
            <div class="cs-card__title">等级分布 <span class="cs-card__sub">共 {{ totalIssues }} 条</span></div>
            <a-link @click="go('/issues')">下钻</a-link>
          </div>
          <div class="cs-card__body">
            <DonutChart v-if="totalIssues > 0" :items="severityItems" :total="totalIssues" />
            <EmptyState v-else title="暂无问题" description="完成一次扫描后这里会显示风险等级分布。" />
          </div>
        </section>
      </div>

      <div class="cs-grid cs-grid--2-1 cs-mt-16">
        <section class="cs-card">
          <div class="cs-card__head">
            <div class="cs-card__title">待处理问题 <span class="cs-card__sub">按等级排序 · 前 8 条</span></div>
            <a-link @click="go('/issues?status=OPEN,REOPENED')">查看全部</a-link>
          </div>
          <div v-if="todoIssues.length" class="cs-todo-list">
            <button
              v-for="issue in todoIssues"
              :key="issue.id"
              type="button"
              class="cs-todo"
              @click="go(`/issues/${issue.id}`)"
            >
              <StatusTag kind="severity" :value="issue.severity" />
              <span class="cs-todo__main">
                <b>{{ issue.ruleName }}</b>
                <span>{{ issue.filePath }}:{{ issue.lineStart }}</span>
              </span>
              <span class="cs-todo__owner">{{ issue.assigneeName || '未指派' }}</span>
              <span class="cs-todo__time">{{ formatShortDateTime(issue.firstFoundAt) }}</span>
              <StatusTag kind="issue" :value="issue.status" />
            </button>
          </div>
          <EmptyState v-else title="没有待处理问题" description="当前没有 OPEN / REOPENED 状态的问题。" />
        </section>

        <section class="cs-card">
          <div class="cs-card__head">
            <div class="cs-card__title">责任人未处理 TOP5</div>
            <a-link @click="go('/issues')">全部</a-link>
          </div>
          <div class="cs-card__body">
            <div v-if="ownerRows.length" class="cs-bar-list">
              <div v-for="owner in ownerRows" :key="owner.ownerId" class="cs-bar-row">
                <span class="cs-bar-row__name">{{ owner.ownerName || owner.ownerId }}</span>
                <span class="cs-bar-track">
                  <span class="cs-bar-fill" :style="{ width: `${Math.round(((owner.open ?? 0) / maxOwnerOpen) * 100)}%`, background: 'var(--cs-primary)' }" />
                </span>
                <span class="cs-bar-row__val">{{ owner.open ?? 0 }} 条</span>
              </div>
            </div>
            <EmptyState v-else title="暂无责任人数据" description="问题指派后这里会按责任聚合。" />
            <div class="cs-muted cs-small cs-mt-12">未处理问题数；点击左侧「问题清单」可按责任人下钻。</div>
          </div>
        </section>
      </div>

      <section class="cs-card cs-mt-16">
        <div class="cs-card__head">
          <div class="cs-card__title">规则命中 TOP</div>
          <a-link @click="go('/rules')">规则库</a-link>
        </div>
        <DataTable
          :columns="topRuleColumns"
          :rows="topRules"
          :pagination="false"
          :loading="loading"
          row-key="ruleId"
          empty-title="暂无规则命中数据"
          empty-description="完成扫描或等待 dashboard/rules/top 返回数据。"
        >
          <template #ruleId="{ record }">
            <span class="cs-mono">{{ record.ruleId }}</span>
          </template>
          <template #ruleName="{ record }">
            <span class="cs-ellipsis" :title="String(record.ruleName)">{{ record.ruleName }}</span>
          </template>
          <template #severity="{ record }">
            <StatusTag kind="severity" :value="String(record.severity)" />
          </template>
          <template #hits="{ record }">
            <span>{{ formatNumber(Number(record.hits ?? 0)) }}</span>
          </template>
          <template #fpRate="{ record }">
            <span>{{ record.fpRate == null ? '—' : `${record.fpRate}%` }}</span>
          </template>
        </DataTable>
      </section>
    </a-spin>
  </div>
</template>
