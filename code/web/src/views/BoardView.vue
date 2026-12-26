<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from '@/components/AppIcon.vue';
import LineChart from '@/components/LineChart.vue';
import * as dashboardApi from '@/api/dashboard';
import * as issueApi from '@/api/issues';
import * as projectApi from '@/api/projects';
import type { DashboardTrend, Issue, Project, Severity, TopRule } from '@/api/types';
import { SEVERITY_OPTIONS, languageLabel, severityColor, severityLabel } from '@/utils/enums';

/** 风险看板：按项目 / 时间 / 责任人 / 规则四个维度聚合问题，版式对齐 prototype 第 11 页。 */
const route = useRoute();
const router = useRouter();

const loading = ref(false);
const issues = ref<Issue[]>([]);
const projects = ref<Project[]>([]);
const trend = ref<DashboardTrend>({ labels: [], series: [] });
const topRules = ref<TopRule[]>([]);

const tabDefs = [
  { key: 'project', label: '按项目' },
  { key: 'time', label: '按时间' },
  { key: 'owner', label: '按责任人' },
  { key: 'rule', label: '按规则' }
];

const activeTab = computed(() => {
  const raw = String(route.query.tab || 'project');
  return tabDefs.some((item) => item.key === raw) ? raw : 'project';
});
const activeTabLabel = computed(() => tabDefs.find((item) => item.key === activeTab.value)?.label ?? '按项目');

const severityCodes: Severity[] = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW', 'INFO'];

const projectCount = computed(() => projects.value.length);
const repoCount = computed(() => projects.value.reduce((sum, item) => sum + (item.repoCount ?? 0), 0));
const openCount = computed(
  () => issues.value.filter((item) => item.status === 'OPEN' || item.status === 'REOPENED').length
);
const topRuleCount = computed(() => topRules.value.length);

interface StackedItem {
  label: string;
  values: number[];
  total: number;
}

function emptyCounts(): number[] {
  return severityCodes.map(() => 0);
}

const stackedItems = computed<StackedItem[]>(() => {
  if (activeTab.value === 'time') {
    const labels = trend.value.labels.slice(-7);
    return labels.map((label) => {
      const values = emptyCounts();
      issues.value.forEach((issue) => {
        const found = String(issue.firstFoundAt || '').slice(5, 10);
        if (found === label) {
          const index = severityCodes.indexOf(issue.severity);
          if (index >= 0) {
            values[index] += 1;
          }
        }
      });
      return { label: label.slice(5, 10), values, total: values.reduce((a, b) => a + b, 0) };
    });
  }

  const groups = new Map<string, { label: string; values: number[] }>();

  if (activeTab.value === 'owner') {
    issues.value.forEach((issue) => {
      const key = String(issue.assigneeId ?? 'unassigned');
      if (!groups.has(key)) {
        groups.set(key, { label: issue.assigneeName || '未指派', values: emptyCounts() });
      }
      const item = groups.get(key);
      if (item) {
        const index = severityCodes.indexOf(issue.severity);
        if (index >= 0) {
          item.values[index] += 1;
        }
      }
    });
  } else if (activeTab.value === 'rule') {
    issues.value.forEach((issue) => {
      const key = issue.ruleId;
      if (!groups.has(key)) {
        groups.set(key, { label: key.replace(/^CS-/, ''), values: emptyCounts() });
      }
      const item = groups.get(key);
      if (item) {
        const index = severityCodes.indexOf(issue.severity);
        if (index >= 0) {
          item.values[index] += 1;
        }
      }
    });
  } else {
    projects.value.forEach((project) => {
      groups.set(String(project.id), { label: project.name, values: emptyCounts() });
    });
    issues.value.forEach((issue) => {
      const key = String(issue.projectId);
      if (!groups.has(key)) {
        groups.set(key, { label: issue.projectName || key, values: emptyCounts() });
      }
      const item = groups.get(key);
      if (item) {
        const index = severityCodes.indexOf(issue.severity);
        if (index >= 0) {
          item.values[index] += 1;
        }
      }
    });
  }

  return [...groups.values()]
    .map((item) => ({ ...item, total: item.values.reduce((a, b) => a + b, 0) }))
    .sort((a, b) => b.total - a.total)
    .slice(0, 8);
});

const stackedChart = computed(() => {
  const rowHeight = 26;
  const labelWidth = 108;
  const valueWidth = 64;
  const gap = 8;
  const width = 640;
  const barX = labelWidth + gap;
  const barWidth = width - barX - valueWidth - gap;
  const max = Math.max(1, ...stackedItems.value.flatMap((item) => item.values));
  const rows = stackedItems.value.map((item, index) => {
    const y = index * rowHeight + 5;
    let acc = 0;
    const segments = item.values.map((value, valueIndex) => {
      const segmentWidth = (value / max) * barWidth;
      const x = barX + acc;
      acc += segmentWidth;
      return {
        x,
        y: y + 5,
        width: Math.max(1.5, segmentWidth),
        color: severityColor(severityCodes[valueIndex]),
        value,
        name: severityLabel(severityCodes[valueIndex])
      };
    });
    return { ...item, y, segments };
  });
  return { width, height: stackedItems.value.length * rowHeight + 6, barX, barWidth, rows };
});

const languageItems = computed(() => {
  const map = new Map<string, number>();
  issues.value.forEach((issue) => {
    const key = issue.language || 'UNKNOWN';
    map.set(key, (map.get(key) ?? 0) + 1);
  });
  return [...map.entries()]
    .map(([code, value]) => ({ code, label: languageLabel(code), value }))
    .sort((a, b) => b.value - a.value)
    .slice(0, 6);
});

const languageChart = computed(() => {
  const rowHeight = 28;
  const labelWidth = 96;
  const valueWidth = 36;
  const gap = 10;
  const width = 360;
  const barX = labelWidth + gap;
  const barWidth = width - barX - valueWidth - gap;
  const max = Math.max(1, ...languageItems.value.map((item) => item.value));
  const rows = languageItems.value.map((item, index) => {
    const y = index * rowHeight + 4;
    return {
      ...item,
      y,
      barWidth: Math.max(2, (item.value / max) * barWidth)
    };
  });
  return { width, height: languageItems.value.length * rowHeight + 6, barX, barWidth, rows };
});

const trendSeries = computed(() =>
  trend.value.series.map((series, index) => ({
    ...series,
    color: series.color || SEVERITY_OPTIONS[index % SEVERITY_OPTIONS.length]?.color || '#165DFF'
  }))
);

const displayTopRules = computed(() => topRules.value.slice(0, 10));

function switchTab(key: string): void {
  if (activeTab.value === key) {
    return;
  }
  void router.replace({ path: '/board', query: { ...route.query, tab: key } });
}

function go(path: string): void {
  void router.push(path);
}

async function load(): Promise<void> {
  loading.value = true;
  const results = await Promise.allSettled([
    issueApi.listIssues({ page: 1, size: 500 }),
    projectApi.listProjects({ page: 1, size: 100 }),
    dashboardApi.getTrend(),
    dashboardApi.getTopRules()
  ]);
  const [issueResult, projectResult, trendResult, ruleResult] = results;
  if (issueResult.status === 'fulfilled') {
    issues.value = issueResult.value.items ?? [];
  }
  if (projectResult.status === 'fulfilled') {
    projects.value = projectResult.value.items ?? [];
  }
  if (trendResult.status === 'fulfilled') {
    trend.value = trendResult.value;
  }
  if (ruleResult.status === 'fulfilled') {
    topRules.value = ruleResult.value ?? [];
  }
  loading.value = false;
}

onMounted(load);
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1>风险看板</h1>
        <div class="page-head__desc">按项目、时间、责任人、规则四个维度下钻，快速定位问题集中区域</div>
      </div>
      <div class="page-head__actions">
        <button class="btn" type="button">
          <AppIcon name="download" :size="14" />
          导出看板
        </button>
        <button class="btn btn--primary" type="button" @click="go('/issues')">查看问题清单</button>
      </div>
    </div>

    <div class="grid grid--4">
      <section class="card kpi">
        <div class="kpi__label"><span>项目</span></div>
        <div class="kpi__value" style="font-size: 24px">{{ projectCount }}</div>
        <div class="kpi__foot">项目 {{ projectCount }} / 仓库 {{ repoCount }}</div>
      </section>
      <section class="card kpi">
        <div class="kpi__label"><span>问题</span></div>
        <div class="kpi__value" style="font-size: 24px">{{ issues.length }}</div>
        <div class="kpi__foot">问题 {{ issues.length }} 条</div>
      </section>
      <section class="card kpi">
        <div class="kpi__label"><span>未处理</span></div>
        <div class="kpi__value" style="font-size: 24px">{{ openCount }}</div>
        <div class="kpi__foot">未处理 {{ openCount }} 条</div>
      </section>
      <section class="card kpi">
        <div class="kpi__label"><span>规则命中</span></div>
        <div class="kpi__value" style="font-size: 24px">{{ topRuleCount }}</div>
        <div class="kpi__foot">规则命中 TOP10</div>
      </section>
    </div>

    <div class="grid grid--2-1 mt-16">
      <section class="card">
        <div class="card__head">
          <div class="card__title">等级分布堆叠 <span class="card__sub">当前维度：{{ activeTabLabel }}</span></div>
        </div>
        <div class="card__body">
          <div class="chart">
            <svg :viewBox="`0 0 ${stackedChart.width} ${stackedChart.height}`" preserveAspectRatio="xMidYMid meet" role="img">
              <g v-for="row in stackedChart.rows" :key="row.label">
                <text x="0" :y="row.y + 15" font-size="11.5" fill="#4E5969">{{ row.label }}</text>
                <rect :x="stackedChart.barX" :y="row.y + 5" :width="stackedChart.barWidth" height="11" rx="2" fill="#F7F8FA" />
                <rect
                  v-for="(segment, index) in row.segments"
                  :key="index"
                  :x="segment.x"
                  :y="segment.y"
                  :width="segment.width"
                  height="11"
                  :fill="segment.color"
                >
                  <title>{{ row.label }} · {{ segment.name }}：{{ segment.value }}</title>
                </rect>
                <text :x="stackedChart.width - 2" :y="row.y + 15" text-anchor="end" font-size="11.5" fill="#1D2129">{{ row.total }}</text>
              </g>
            </svg>
          </div>
          <div class="legend mt-12">
            <span v-for="item in SEVERITY_OPTIONS" :key="item.value" class="legend__item">
              <i class="legend__dot" :style="{ background: item.color }" />{{ item.label }}
            </span>
          </div>
        </div>
      </section>

      <section class="card">
        <div class="card__head">
          <div class="card__title">语言分布 <span class="card__sub">按问题数</span></div>
        </div>
        <div class="card__body">
          <div class="chart">
            <svg :viewBox="`0 0 ${languageChart.width} ${languageChart.height}`" preserveAspectRatio="xMidYMid meet" role="img">
              <g v-for="row in languageChart.rows" :key="row.code">
                <text x="0" :y="row.y + 15" font-size="11.5" fill="#4E5969">{{ row.label }}</text>
                <rect :x="languageChart.barX" :y="row.y + 6" :width="languageChart.barWidth" height="9" rx="4.5" fill="#F2F3F5" />
                <rect :x="languageChart.barX" :y="row.y + 6" :width="row.barWidth" height="9" rx="4.5" fill="#165DFF">
                  <title>{{ row.label }}：{{ row.value }}</title>
                </rect>
                <text :x="languageChart.width - 2" :y="row.y + 15" text-anchor="end" font-size="11.5" fill="#1D2129" font-weight="500">
                  {{ row.value }}
                </text>
              </g>
            </svg>
          </div>
          <div class="small muted mt-8">按当前问题清单统计，共 {{ issues.length }} 条。</div>
        </div>
      </section>
    </div>

    <div class="mt-16">
      <section class="card">
        <div class="card__head">
          <div class="card__title">趋势曲线 <span class="card__sub">近 14 天</span></div>
        </div>
        <div class="card__body">
          <LineChart :labels="trend.labels" :series="trendSeries" :height="200" :show-legend="false" />
          <div class="legend mt-8">
            <span v-for="item in trendSeries" :key="item.name" class="legend__item">
              <i class="legend__dot" :style="{ background: item.color }" />{{ item.name }}
            </span>
          </div>
        </div>
      </section>
    </div>

    <div class="mt-16">
      <section class="card">
        <div class="card__head">
          <div class="card__title">规则命中 TOP10</div>
          <div class="tabs tabs--pill">
            <button
              v-for="item in tabDefs"
              :key="item.key"
              type="button"
              class="tab"
              :class="{ 'is-active': activeTab === item.key }"
              @click="switchTab(item.key)"
            >
              {{ item.label }}
            </button>
          </div>
        </div>
        <div class="table-wrap table-wrap--short">
          <table class="table">
            <thead>
              <tr>
                <th style="width: 34px">#</th>
                <th style="width: 132px">规则 ID</th>
                <th style="width: 30%">规则名称</th>
                <th style="width: 72px">等级</th>
                <th style="width: 84px">语言</th>
                <th style="width: 50px">命中</th>
                <th style="width: 60px">误报率</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(rule, index) in displayTopRules" :key="rule.ruleId">
                <td class="cell-num">{{ index + 1 }}</td>
                <td class="cell-mono">{{ rule.ruleId }}</td>
                <td>
                  <span class="ellipsis" style="display: block" :title="rule.ruleName">{{ rule.ruleName }}</span>
                </td>
                <td>
                  <span class="tag" :class="`tag--${rule.severity}`">
                    <i class="tag__dot" />{{ severityLabel(rule.severity) }}
                  </span>
                </td>
                <td>{{ languageLabel(rule.language) }}</td>
                <td class="cell-num">{{ rule.hits }}</td>
                <td class="cell-num">{{ rule.fpRate == null ? '—' : `${rule.fpRate}%` }}</td>
              </tr>
              <tr v-if="!displayTopRules.length">
                <td colspan="7" style="text-align: center; color: var(--text-2); padding: 28px 0">暂无规则命中数据</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </div>
  </div>
</template>
