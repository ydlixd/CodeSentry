<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { Message } from '@arco-design/web-vue';
import AppIcon from '@/components/AppIcon.vue';
import * as opsApi from '@/api/ops';

/** 运维监控：队列、引擎、资源水位与日志查询，版式对齐 prototype 第 21 页。 */
interface QueueView {
  queued?: number;
  waiting?: number;
  running?: number;
  concurrency?: number;
  capacity?: number;
  avgWaitSeconds?: number;
  failed24h?: number;
  statusCounts?: { status: string; count: number }[];
}

interface ResourceView {
  heap?: { usedPercent?: number; usedBytes?: number; maxBytes?: number };
  cpu?: { processPercent?: number; systemPercent?: number; processors?: number };
  disk?: { usedPercent?: number; path?: string };
  jvm?: { uptimeSeconds?: number; threadCount?: number; javaVersion?: string };
}

interface EngineRow {
  name: string;
  version: string;
  status: string;
  running: number;
  avgSeconds: number;
  languages: string;
}

const queue = ref<QueueView>({});
const resources = ref<ResourceView>({});
const engines = ref<EngineRow[]>([]);
const loading = ref(false);

const logLevel = ref('');
const logKeyword = ref('');
const logs = reactive([
  { time: '10:04:12', level: 'INFO', msg: 'scan scheduler started, concurrency=8, queue=0' },
  { time: '10:04:19', level: 'INFO', msg: 'engine pool ready: builtin-rule-engine 1.0.0' },
  { time: '10:05:02', level: 'WARN', msg: 'disk usage 87.7% exceeds warn threshold 85%' },
  { time: '10:05:31', level: 'INFO', msg: 'task R20261206000007 dispatched to worker-1' },
  { time: '10:06:05', level: 'INFO', msg: 'run R20261206000007 finished, files=506, issues=62' },
  { time: '10:06:18', level: 'ERROR', msg: 'license heartbeat skipped: offline mode' },
  { time: '10:06:31', level: 'INFO', msg: 'audit chain verified, tail seq_no=24' }
]);

const filteredLogs = computed(() =>
  logs.filter((item) => {
    if (logLevel.value && item.level !== logLevel.value) {
      return false;
    }
    if (logKeyword.value && !item.msg.toLowerCase().includes(logKeyword.value.toLowerCase())) {
      return false;
    }
    return true;
  })
);

const queueCount = computed(() => queue.value.queued ?? queue.value.waiting ?? 0);
const runningCount = computed(() => queue.value.running ?? 0);
const failedCount = computed(() => {
  if (typeof queue.value.failed24h === 'number') {
    return queue.value.failed24h;
  }
  const counts = queue.value.statusCounts ?? [];
  return counts
    .filter((item) => ['FAILED', 'TIMEOUT', 'CANCELED'].includes(item.status))
    .reduce((sum, item) => sum + item.count, 0);
});
const diskPercent = computed(() => Math.round(resources.value.disk?.usedPercent ?? 0));

const resourceRings = computed(() => [
  {
    label: 'CPU',
    value: Math.round(resources.value.cpu?.processPercent ?? 0),
    detail: `${resources.value.cpu?.processors ?? 0} 核 · 系统 ${resources.value.cpu?.systemPercent ?? 0}%`,
    color: ringColor(Math.round(resources.value.cpu?.processPercent ?? 0))
  },
  {
    label: '内存',
    value: Math.round(resources.value.heap?.usedPercent ?? 0),
    detail: `${formatBytes(resources.value.heap?.usedBytes ?? 0)} / ${formatBytes(resources.value.heap?.maxBytes ?? 0)}`,
    color: ringColor(Math.round(resources.value.heap?.usedPercent ?? 0))
  },
  {
    label: '磁盘',
    value: diskPercent.value,
    detail: resources.value.disk?.path ? resources.value.disk.path.slice(0, 18) : '数据目录',
    color: ringColor(diskPercent.value)
  }
]);

function ringColor(value: number): string {
  if (value >= 85) {
    return '#F53F3F';
  }
  if (value >= 70) {
    return '#FF7D00';
  }
  return '#165DFF';
}

function ringDash(value: number): string {
  const circumference = 2 * Math.PI * 42;
  return `${(Math.min(100, Math.max(0, value)) / 100) * circumference} ${circumference}`;
}

function formatBytes(value: number): string {
  if (!value) {
    return '0 B';
  }
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let size = value;
  let index = 0;
  while (size >= 1024 && index < units.length - 1) {
    size /= 1024;
    index += 1;
  }
  return `${size.toFixed(size >= 10 ? 0 : 1)} ${units[index]}`;
}

async function load(): Promise<void> {
  loading.value = true;
  const results = await Promise.allSettled([opsApi.getQueue(), opsApi.getEngines(), opsApi.getResources()]);
  const [queueResult, engineResult, resourceResult] = results;
  if (queueResult.status === 'fulfilled') {
    queue.value = queueResult.value as unknown as QueueView;
  }
  if (engineResult.status === 'fulfilled') {
    const list = engineResult.value as unknown;
    engines.value = Array.isArray(list)
      ? (list as Record<string, unknown>[]).map((item) => ({
          name: String(item.name ?? '—'),
          version: String(item.version ?? '—'),
          status: String(item.status ?? 'IDLE'),
          running: Number(item.running ?? 0),
          avgSeconds: Number(item.avgSeconds ?? 0),
          languages: String(item.languages ?? '—')
        }))
      : [];
  }
  if (resourceResult.status === 'fulfilled') {
    resources.value = resourceResult.value as unknown as ResourceView;
  }
  loading.value = false;
}

function refresh(): void {
  void load();
  Message.success('监控数据已刷新');
}

function resetLogs(): void {
  logLevel.value = '';
  logKeyword.value = '';
}

onMounted(load);
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1>运维监控</h1>
        <div class="page-head__desc">队列、引擎、资源与日志四位一体；磁盘水位超过 85% 触发告警</div>
      </div>
      <div class="page-head__actions">
        <button class="btn" type="button" @click="Message.info('诊断包已生成（演示）')">导出诊断包</button>
        <button class="btn btn--primary" type="button" @click="refresh">
          <AppIcon name="sync" :size="14" />
          刷新
        </button>
      </div>
    </div>

    <div class="grid grid--4">
      <section class="card kpi">
        <div class="kpi__label"><span>排队任务</span></div>
        <div class="kpi__value">{{ queueCount }}<span class="kpi__unit">个</span></div>
        <div class="kpi__foot">平均等待 {{ queue.avgWaitSeconds ?? 0 }} 秒</div>
      </section>
      <section class="card kpi">
        <div class="kpi__label"><span>运行中任务</span></div>
        <div class="kpi__value">{{ runningCount }}<span class="kpi__unit">个</span></div>
        <div class="kpi__foot">并发 {{ queue.running ?? 0 }} / {{ queue.capacity ?? queue.concurrency ?? 8 }}</div>
      </section>
      <section class="card kpi">
        <div class="kpi__label"><span>24 小时失败</span></div>
        <div class="kpi__value">{{ failedCount }}<span class="kpi__unit">个</span></div>
        <div class="kpi__foot">含超时与取消</div>
      </section>
      <section class="card kpi">
        <div class="kpi__label"><span>磁盘水位</span></div>
        <div class="kpi__value" :style="{ color: diskPercent >= 85 ? '#F53F3F' : 'var(--text)' }">
          {{ diskPercent }}<span class="kpi__unit">%</span>
        </div>
        <div class="kpi__foot">预警阈值 85%</div>
      </section>
    </div>

    <div class="grid grid--2-1 mt-16">
      <section class="card">
        <div class="card__head">
          <div class="card__title">引擎状态</div>
          <span class="small muted">{{ engines.length }} 个引擎注册</span>
        </div>
        <div class="table-wrap table-wrap--short">
          <table class="table table--plain">
            <thead>
              <tr>
                <th style="width: 120px">引擎</th>
                <th style="width: 84px">版本</th>
                <th style="width: 84px">状态</th>
                <th style="width: 76px">当前任务</th>
                <th style="width: 86px">平均耗时</th>
                <th style="width: 24%">支持语言</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="engine in engines" :key="engine.name">
                <td class="cell-strong">{{ engine.name }}</td>
                <td class="cell-mono">{{ engine.version }}</td>
                <td>
                  <span class="tag" :class="engine.status === 'RUNNING' ? 'tag--RUNNING' : engine.status === 'IDLE' ? 'tag--CLOSED' : 'tag--WARN'">
                    {{ engine.status === 'RUNNING' ? '运行中' : engine.status === 'IDLE' ? '空闲' : engine.status }}
                  </span>
                </td>
                <td class="cell-num">{{ engine.running }}</td>
                <td class="cell-num">{{ engine.avgSeconds }}s</td>
                <td>{{ engine.languages }}</td>
              </tr>
              <tr v-if="!engines.length">
                <td colspan="6" style="text-align: center; padding: 26px 0; color: var(--text-2)">暂无引擎注册</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <section class="card">
        <div class="card__head"><div class="card__title">资源水位</div></div>
        <div class="card__body">
          <div class="ring-grid">
            <div v-for="ring in resourceRings" :key="ring.label" class="ring-item">
              <svg width="112" height="112" viewBox="0 0 112 112" role="img" :aria-label="ring.label">
                <circle cx="56" cy="56" r="42" fill="none" stroke="#F2F3F5" stroke-width="9" />
                <circle
                  cx="56"
                  cy="56"
                  r="42"
                  fill="none"
                  :stroke="ring.color"
                  stroke-width="9"
                  stroke-linecap="round"
                  :stroke-dasharray="ringDash(ring.value)"
                  transform="rotate(-90 56 56)"
                />
                <text x="56" y="54" text-anchor="middle" font-size="18" font-weight="600" fill="#1D2129">{{ ring.value }}%</text>
                <text x="56" y="70" text-anchor="middle" font-size="10" fill="#86909C">{{ ring.label }}</text>
              </svg>
              <div class="ring-item__label">{{ ring.label }}</div>
              <div class="ring-item__val">{{ ring.detail }}</div>
            </div>
          </div>
          <div class="notice notice--warn mt-16">
            <AppIcon name="alert" :size="14" />
            <span>磁盘使用率 {{ diskPercent }}%，{{ diskPercent >= 85 ? '已超过预警阈值；建议清理历史源码包或扩容存储节点。' : '当前低于预警阈值。' }}</span>
          </div>
          <div class="mt-12">
            <div class="policy__row"><span><span class="tag tag--WARN">WARN</span> 磁盘水位接近阈值</span><b class="small muted">监控中</b></div>
          <div class="policy__row"><span><span class="tag tag--FAILED">FAILED</span> 离线部署许可心跳跳过</span><b class="small muted">预期行为</b></div>
          </div>
        </div>
      </section>
    </div>

    <section class="card mt-16">
      <div class="card__head">
        <div class="card__title">日志查询 <span class="card__sub">页面内演示数据</span></div>
        <div class="row">
          <select v-model="logLevel" class="select" style="width: 120px">
            <option value="">全部级别</option>
            <option value="INFO">INFO</option>
            <option value="WARN">WARN</option>
            <option value="ERROR">ERROR</option>
          </select>
          <input v-model="logKeyword" class="input" style="width: 200px" placeholder="关键词过滤" />
          <button class="btn btn--sm" type="button" @click="Message.info('日志下载已开始（演示）')">下载</button>
        </div>
      </div>
      <div class="table-wrap table-wrap--short">
        <table class="table table--plain">
          <thead>
            <tr>
              <th style="width: 80px">时间</th>
              <th style="width: 80px">级别</th>
              <th>内容</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(line, index) in filteredLogs" :key="index">
              <td class="cell-mono">{{ line.time }}</td>
              <td><span class="log-level" :class="`log-level--${line.level}`" style="font-family: var(--mono); font-weight: 600">{{ line.level }}</span></td>
              <td style="white-space: normal">{{ line.msg }}</td>
            </tr>
            <tr v-if="!filteredLogs.length">
              <td colspan="3" style="text-align: center; padding: 24px 0; color: var(--text-2)">
                没有匹配的日志
                <button class="btn btn--sm" type="button" style="margin-left: 8px" @click="resetLogs">清除筛选</button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>
  </div>
</template>
