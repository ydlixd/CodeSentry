<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { Message, Modal } from '@arco-design/web-vue';
import StatusTag from '@/components/StatusTag.vue';
import CodeBlock from '@/components/CodeBlock.vue';
import TimelineList from '@/components/TimelineList.vue';
import EmptyState from '@/components/EmptyState.vue';
import AppIcon from '@/components/AppIcon.vue';
import * as issueApi from '@/api/issues';
import * as ruleApi from '@/api/rules';
import * as userApi from '@/api/users';
import type { Id, Issue, IssueEvent, Rule, TimelineItem, User } from '@/api/types';
import { categoryLabel, languageLabel, severityLabel } from '@/utils/enums';
import { formatDateTime } from '@/utils/format';
import { safeJsonParse } from '@/utils/safe-json';

// add by ydlixd 20261210 FE-QA-05：解析失败哨兵，用于区分“非法 JSON”与合法 JSON 的 null。
const JSON_PARSE_FAILED = Symbol('json-parse-failed');

const route = useRoute();
const router = useRouter();

const issueId = computed(() => String(route.params.id));
const issue = ref<Issue | null>(null);
const events = ref<IssueEvent[]>([]);
const rule = ref<Rule | null>(null);
const users = ref<User[]>([]);
const loading = ref(false);
const failed = ref(false);

const assignOpen = ref(false);
const assignSaving = ref(false);
const assignForm = reactive({ assigneeId: undefined as Id | undefined });
const fpOpen = ref(false);
const fpSaving = ref(false);
const fpReason = ref('');
const waiveOpen = ref(false);
const waiveSaving = ref(false);
const waiveForm = reactive({ reason: '', planFixAt: '', expireDays: 30 });

const eventTitles: Record<string, string> = {
  CREATE: '扫描命中',
  ASSIGN: '指派责任人',
  MARK_FIXED: '标记已修复',
  RETEST_PASS: '复测通过',
  RETEST_FAIL: '复测未通过',
  CLOSE: '关闭问题',
  REOPEN: '重新打开',
  FALSE_POSITIVE: '标记误报',
  WAIVE: '豁免生效',
  COMMENT: '评论'
};

const status = computed(() => issue.value?.status ?? 'OPEN');
const canFix = computed(() => !['FIXED', 'CLOSED'].includes(status.value));
const canFalsePositive = computed(() => !['FALSE_POSITIVE', 'CLOSED'].includes(status.value));
const canWaive = computed(() => !['WAIVED', 'CLOSED'].includes(status.value));
const canReopen = computed(() => !['OPEN', 'REOPENED'].includes(status.value));
const canClose = computed(() => status.value !== 'CLOSED');
const canRetest = computed(() => ['FIXED', 'REOPENED', 'WAIVED'].includes(status.value));

const timelineItems = computed<TimelineItem[]>(() =>
  [...events.value]
    .sort((a, b) => (a.createdAt < b.createdAt ? 1 : -1))
    .map((event) => ({
      title: eventTitles[event.eventType] || event.eventType,
      actor: event.operatorName || '系统',
      time: formatDateTime(event.createdAt),
      description: [
        event.fromStatus && event.toStatus ? `${event.fromStatus} → ${event.toStatus}` : '',
        event.remark || '',
        event.payloadJson || ''
      ]
        .filter(Boolean)
        .join(' · '),
      tag: event.fromStatus && event.toStatus ? `${event.fromStatus}→${event.toStatus}` : undefined
    }))
);

const snippetStartLine = computed(() => issue.value?.lineStart ?? 1);
const snippetHitLine = computed(() => issue.value?.lineStart ?? 0);

interface DataflowNode {
  content: string;
  location: string;
}

interface DataflowTrace {
  source: DataflowNode | null;
  propagators: DataflowNode[];
  sink: DataflowNode | null;
}

interface ParsedDataflow {
  traces: DataflowTrace[];
  invalid: boolean;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/** 兼容 Semgrep trace 的 location.start.line 与平铺的 path/line 两种位置结构。 */
function readLocation(value: Record<string, unknown>): string {
  const location = value.location ?? value.loc ?? value.position;
  if (isRecord(location)) {
    const path = typeof location.path === 'string' ? location.path : typeof location.file === 'string' ? location.file : '';
    const start = isRecord(location.start) ? location.start : location;
    const lineValue = start.line ?? start.lineNumber;
    const line = typeof lineValue === 'number' ? lineValue : typeof lineValue === 'string' ? Number(lineValue) : NaN;
    if (path) {
      return Number.isFinite(line) ? `${path}:${line}` : path;
    }
  }
  const path = typeof value.path === 'string' ? value.path : '';
  const lineValue = value.line ?? value.lineNumber;
  const line = typeof lineValue === 'number' ? lineValue : typeof lineValue === 'string' ? Number(lineValue) : NaN;
  if (path) {
    return Number.isFinite(line) ? `${path}:${line}` : path;
  }
  return '';
}

function readDataflowNode(value: unknown): DataflowNode | null {
  if (typeof value === 'string') {
    const content = value.trim();
    return content ? { content, location: '' } : null;
  }
  if (Array.isArray(value)) {
    for (const item of value) {
      const node = readDataflowNode(item);
      if (node) {
        return node;
      }
    }
    return null;
  }
  if (!isRecord(value)) {
    return null;
  }
  const contentValue = value.content ?? value.code ?? value.text ?? value.expression ?? value.label;
  const content = typeof contentValue === 'string' ? contentValue.trim() : '';
  if (!content) {
    return null;
  }
  return { content, location: readLocation(value) };
}

function readDataflowTrace(value: unknown): DataflowTrace | null {
  if (!isRecord(value)) {
    return null;
  }
  const source = readDataflowNode(value.taint_source ?? value.source ?? value.from);
  const sink = readDataflowNode(value.taint_sink ?? value.sink ?? value.to);
  const rawPropagators = value.intermediate_vars ?? value.propagators ?? value.intermediate ?? value.steps ?? value.middle;
  const propagators: DataflowNode[] = [];
  if (Array.isArray(rawPropagators)) {
    for (const item of rawPropagators) {
      const node = readDataflowNode(item);
      if (node) {
        propagators.push(node);
      }
    }
  } else {
    const node = readDataflowNode(rawPropagators);
    if (node) {
      propagators.push(node);
    }
  }
  if (!source && !sink && !propagators.length) {
    return null;
  }
  return { source, propagators, sink };
}

/** 解析 dataflowJson：支持 trace 数组、{ traces } 包装与单条 trace。 */
function parseDataflow(raw?: string | null): ParsedDataflow {
  if (!raw || !raw.trim()) {
    return { traces: [], invalid: false };
  }
  // add by ydlixd 20261210 FE-QA-05：dataflowJson 属问题详情展示数据，解析失败时继续走 invalid=true 的提示，不向上抛未捕获异常。
  const parsed = safeJsonParse<unknown>(raw, JSON_PARSE_FAILED, 'issue.parseDataflow');
  if (parsed === JSON_PARSE_FAILED) {
    return { traces: [], invalid: true };
  }
  let candidates: unknown[];
  if (Array.isArray(parsed)) {
    candidates = parsed;
  } else if (isRecord(parsed)) {
    const nested = parsed.traces ?? parsed.dataflow_traces ?? parsed.dataflow ?? parsed.items;
    candidates = Array.isArray(nested) ? nested : [parsed];
  } else {
    candidates = [parsed];
  }
  const traces: DataflowTrace[] = [];
  for (const item of candidates) {
    const trace = readDataflowTrace(item);
    if (trace) {
      traces.push(trace);
    }
  }
  return { traces, invalid: false };
}

const dataflowInfo = computed(() => parseDataflow(issue.value?.dataflowJson));
const dataflowTraces = computed(() => dataflowInfo.value.traces);
const hasDataflow = computed(() => Boolean(issue.value?.dataflowJson?.trim()));
const dataflowRawText = computed(() => {
  const raw = (issue.value?.dataflowJson ?? '').trim();
  if (!raw) {
    return '';
  }
  const limit = 1200;
  return raw.length > limit ? `${raw.slice(0, limit)}\n…（已截断，原文 ${raw.length} 字符）` : raw;
});
const dataflowSymbols = computed(() => {
  const raw = issue.value?.dataflowSymbols;
  if (!raw) {
    return [];
  }
  const seen = new Set<string>();
  const symbols: string[] = [];
  for (const part of raw.split(/[,，]/)) {
    const symbol = part.trim();
    if (!symbol || seen.has(symbol)) {
      continue;
    }
    seen.add(symbol);
    symbols.push(symbol);
    if (symbols.length >= 20) {
      break;
    }
  }
  return symbols;
});
const showDataflowSymbols = computed(() => !hasDataflow.value && dataflowSymbols.value.length > 0);

async function load(silent = false): Promise<void> {
  if (!silent) {
    loading.value = true;
  }
  const results = await Promise.allSettled([
    issueApi.getIssue(issueId.value),
    issueApi.listIssueEvents(issueId.value)
  ]);
  const [issueResult, eventResult] = results;
  if (issueResult.status === 'fulfilled') {
    issue.value = issueResult.value;
    failed.value = false;
    try {
      const ruleResult = await ruleApi.listRules({ keyword: issueResult.value.ruleId, page: 1, size: 5 });
      rule.value = ruleResult.items.find((item) => item.ruleId === issueResult.value.ruleId) ?? ruleResult.items[0] ?? null;
    } catch {
      rule.value = null;
    }
  } else {
    failed.value = !issue.value;
  }
  if (eventResult.status === 'fulfilled') {
    events.value = eventResult.value;
  }
  loading.value = false;
}

async function loadUsers(): Promise<void> {
  if (users.value.length) {
    return;
  }
  try {
    const result = await userApi.listUsers({ page: 1, size: 100 });
    users.value = result.items;
  } catch {
    users.value = [];
  }
}

function openAssign(): void {
  assignForm.assigneeId = issue.value?.assigneeId;
  assignOpen.value = true;
  void loadUsers();
}

async function submitAssign(): Promise<boolean> {
  if (!assignForm.assigneeId) {
    Message.error('请选择责任人');
    return false;
  }
  assignSaving.value = true;
  try {
    await issueApi.assignIssue(issueId.value, { assigneeId: assignForm.assigneeId });
    Message.success('责任人已更新');
    await load(true);
    return true;
  } catch {
    return false;
  } finally {
    assignSaving.value = false;
  }
}

function markFixed(): void {
  Modal.confirm({
    title: '标记已修复',
    content: '确认该问题已在代码中修复？标记后将进入复测队列，复测通过后自动关闭。',
    okText: '标记已修复',
    hideCancel: false,
    onOk: async () => {
      await issueApi.fixIssue(issueId.value, { remark: '界面标记已修复' });
      Message.success('已标记修复，等待复测');
      await load(true);
    }
  });
}

function openFalsePositive(): void {
  fpReason.value = '';
  fpOpen.value = true;
}

async function submitFalsePositive(): Promise<boolean> {
  // 后端 FalsePositiveRequest 要求 10-500 字，此处保持一致，避免提交后才报参数错误
  const fpText = fpReason.value.trim();
  if (fpText.length < 10 || fpText.length > 500) {
    Message.error('误报理由需 10-500 字，当前 ' + fpText.length + ' 字');
    return false;
  }
  fpSaving.value = true;
  try {
    await issueApi.markFalsePositive(issueId.value, { reason: fpReason.value.trim() });
    Message.success('已标记为误报');
    await load(true);
    return true;
  } catch {
    return false;
  } finally {
    fpSaving.value = false;
  }
}

function openWaive(): void {
  waiveForm.reason = '';
  waiveForm.planFixAt = '';
  waiveForm.expireDays = 30;
  waiveOpen.value = true;
}

async function submitWaive(): Promise<boolean> {
  if (waiveForm.reason.trim().length < 5) {
    Message.error('请填写豁免理由（不少于 5 个字符）');
    return false;
  }
  if (waiveForm.expireDays < 1 || waiveForm.expireDays > 90) {
    Message.error('豁免有效期需在 1-365 天之间');
    return false;
  }
  waiveSaving.value = true;
  try {
    // 后端契约字段为 days / fixPlan，此前传 expireDays / planFixAt 会被校验拒绝
    await issueApi.waiveIssue(issueId.value, {
      reason: waiveForm.reason.trim(),
      days: waiveForm.expireDays,
      fixPlan: waiveForm.planFixAt || undefined
    });
    Message.success('豁免申请已提交，等待审批');
    await load(true);
    return true;
  } catch {
    return false;
  } finally {
    waiveSaving.value = false;
  }
}

function reopen(): void {
  Modal.warning({
    title: '重新打开问题',
    content: '确认重新打开该问题？问题将回到待处理状态并重新计入门禁候选集。',
    okText: '重新打开',
    hideCancel: false,
    onOk: async () => {
      await issueApi.reopenIssue(issueId.value, { remark: '界面重新打开' });
      Message.success('问题已重新打开');
      await load(true);
    }
  });
}

function close(): void {
  Modal.warning({
    title: '关闭问题',
    content: '确认关闭该问题？关闭后不再出现在默认待办中，但仍保留审计记录。',
    okText: '关闭问题',
    hideCancel: false,
    onOk: async () => {
      await issueApi.closeIssue(issueId.value, { remark: '界面关闭问题' });
      Message.success('问题已关闭');
      await load(true);
    }
  });
}

function retest(): void {
  Modal.confirm({
    title: '发起复测',
    content: '复测将使用最新规则快照重新扫描命中位置，未再命中时自动关闭问题。',
    okText: '发起复测',
    hideCancel: false,
    onOk: async () => {
      await issueApi.retestIssue(issueId.value, { remark: '界面发起复测' });
      Message.success('已发起复测');
      await load(true);
    }
  });
}

onMounted(() => load());
</script>

<template>
  <div class="cs-page">
    <div class="cs-row cs-mb-12">
      <a-button type="text" size="small" @click="router.push('/issues')">
        <template #icon><AppIcon name="back" :size="13" /></template>
        返回问题清单
      </a-button>
      <span v-if="issue" class="cs-muted cs-small" style="margin-left: auto">指纹 {{ issue.fingerprint }}</span>
    </div>

    <a-spin :loading="loading" style="width: 100%">
      <EmptyState
        v-if="failed && !issue"
        title="问题加载失败"
        description="请确认问题是否存在，以及当前账号是否具备项目访问权限。"
        action-text="重新加载"
        @action="load()"
      />

      <div v-else-if="issue" class="cs-detail-grid">
        <div class="cs-stack">
          <section class="cs-card">
            <div class="cs-card__body">
              <div class="cs-row cs-row--wrap" style="gap: 8px">
                <StatusTag kind="severity" :value="issue.severity" />
                <StatusTag kind="issue" :value="issue.status" />
                <span v-if="issue.isBaseline" class="cs-tag cs-tag--outline">基线问题</span>
                <span v-else class="cs-tag cs-tag--soft">新增问题</span>
                <span v-if="issue.waiver" class="cs-tag cs-tag--WAIVED">已豁免</span>
              </div>
              <div class="cs-detail-title cs-mt-8">{{ issue.ruleName }}（{{ issue.filePath.split('/').pop() }}）</div>
              <div class="cs-detail-meta">
                <span class="cs-mono">{{ issue.issueNo }}</span>
                <span>项目：{{ issue.projectName || issue.projectId }}</span>
                <span>仓库：{{ issue.repoName || issue.repoId || '—' }}</span>
                <span>规则：<b class="cs-mono">{{ issue.ruleId }}</b></span>
                <span>{{ categoryLabel(issue.category) }} · {{ languageLabel(issue.language) }}</span>
              </div>
            </div>
          </section>

          <section v-if="issue.waiver" class="cs-notice cs-notice--warn">
            <AppIcon name="alert" :size="14" />
            <span>
              已存在豁免记录 <b>{{ issue.waiver.id }}</b>，有效期至 {{ formatDateTime(issue.waiver.expireAt) }}；豁免期内不进入门禁候选集。
            </span>
          </section>

          <section class="cs-card">
            <div class="cs-card__head">
              <div class="cs-card__title">命中位置 <span class="cs-card__sub">上下文代码片段</span></div>
              <a-button size="mini" @click="router.push(`/tasks/${issue.runId}`)">
                <template #icon><AppIcon name="scan" :size="12" /></template>
                关联执行
              </a-button>
            </div>
            <div class="cs-card__body">
              <CodeBlock
                v-if="issue.codeSnippet"
                :code="issue.codeSnippet"
                :start-line="snippetStartLine"
                :hit-line="snippetHitLine"
                :language="issue.language"
                :file-path="`${issue.filePath}:${issue.lineStart}`"
                :meta="`分支 ${issue.branch || '—'} · 提交 ${issue.headCommit?.slice(0, 8) || '—'}`"
                :max-height="380"
              />
              <EmptyState
                v-else
                title="暂无代码片段"
                description="后端未返回命中代码片段，可在仓库对应位置查看上下文。"
              />
            </div>
          </section>

          <section v-if="hasDataflow || showDataflowSymbols" class="cs-card">
            <div class="cs-card__head">
              <div class="cs-card__title">
                数据流
                <span class="cs-card__sub">
                  {{
                    hasDataflow
                      ? dataflowTraces.length
                        ? `${dataflowTraces.length} 条链路 · source → propagators → sink`
                        : '原始轨迹摘要'
                      : '数据流符号'
                  }}
                </span>
              </div>
              <span v-if="hasDataflow && dataflowTraces.length" class="cs-tag cs-tag--soft">静态分析</span>
              <span v-else-if="showDataflowSymbols" class="cs-tag cs-tag--outline">增量关联</span>
            </div>
            <div class="cs-card__body">
              <template v-if="hasDataflow">
                <div v-if="dataflowTraces.length" class="df-list">
                  <div v-for="(trace, index) in dataflowTraces" :key="index" class="df-trace">
                    <div class="df-node df-node--source">
                      <div class="df-node__head">
                        <span class="df-node__label">SOURCE</span>
                        <span v-if="trace.source?.location" class="df-node__loc">{{ trace.source.location }}</span>
                      </div>
                      <code class="df-node__code">{{ trace.source?.content || '—' }}</code>
                    </div>
                    <div class="df-arrow" aria-hidden="true"><AppIcon name="right" :size="14" /></div>
                    <div class="df-node df-node--prop">
                      <div class="df-node__head">
                        <span class="df-node__label">PROPAGATORS</span>
                        <span class="df-node__loc">{{ trace.propagators.length }} 个</span>
                      </div>
                      <div v-if="trace.propagators.length" class="df-props">
                        <code v-for="(node, nodeIndex) in trace.propagators" :key="nodeIndex" class="df-prop">
                          <span>{{ node.content }}</span>
                          <span v-if="node.location" class="df-prop__loc">{{ node.location }}</span>
                        </code>
                      </div>
                      <span v-else class="df-node__empty">无中间传播节点</span>
                    </div>
                    <div class="df-arrow" aria-hidden="true"><AppIcon name="right" :size="14" /></div>
                    <div class="df-node df-node--sink">
                      <div class="df-node__head">
                        <span class="df-node__label">SINK</span>
                        <span v-if="trace.sink?.location" class="df-node__loc">{{ trace.sink.location }}</span>
                      </div>
                      <code class="df-node__code">{{ trace.sink?.content || '—' }}</code>
                    </div>
                  </div>
                </div>
                <template v-else>
                  <div class="cs-notice cs-notice--warn">
                    <AppIcon name="alert" :size="14" />
                    <span>
                      {{
                        dataflowInfo.invalid
                          ? '数据流 JSON 解析失败，以下为原始文本摘要。'
                          : '未能从数据流 JSON 中识别出 source → sink 链路，以下为原始文本摘要。'
                      }}
                    </span>
                  </div>
                  <pre class="df-raw cs-mt-12">{{ dataflowRawText }}</pre>
                </template>
              </template>
              <template v-else>
                <div class="cs-muted cs-small cs-mb-8">命中行提取的数据流符号，最多展示 20 个。</div>
                <div class="cs-row cs-row--wrap" style="gap: 6px">
                  <span v-for="symbol in dataflowSymbols" :key="symbol" class="cs-tag cs-tag--soft cs-mono">{{ symbol }}</span>
                </div>
                <div class="cs-notice cs-mt-12">
                  <AppIcon name="info" :size="14" />
                  <span>用于增量扫描反向关联：变更这些符号所在文件时，会回溯到本次命中。</span>
                </div>
              </template>
            </div>
          </section>

          <section class="cs-card">
            <div class="cs-card__head"><div class="cs-card__title">修复建议</div></div>
            <div class="cs-card__body">
              <div style="font-size: 13px; line-height: 1.8">
                {{ rule?.remediation || '暂无修复建议；请参考规则说明与代码上下文进行处理。' }}
              </div>
              <div v-if="rule?.description" class="cs-notice cs-mt-12">
                <AppIcon name="info" :size="14" />
                <span>{{ rule.description }}</span>
              </div>
              <div v-if="rule?.cweId" class="cs-muted cs-small cs-mt-12">CWE：{{ rule.cweId }} · 引擎：{{ rule.engineCode || '内置规则引擎' }}</div>
            </div>
          </section>

          <section class="cs-card">
            <div class="cs-card__head">
              <div class="cs-card__title">处置时间线 <span class="cs-card__sub">{{ events.length }} 条记录</span></div>
            </div>
            <div class="cs-card__body">
              <TimelineList :items="timelineItems" empty-text="该问题暂未产生流转事件。" />
            </div>
          </section>
        </div>

        <div class="cs-stack">
          <section class="cs-card">
            <div class="cs-card__head">
              <div class="cs-card__title">属性</div>
              <span v-if="issue.waiver" class="cs-tag cs-tag--WAIVED">豁免中</span>
            </div>
            <div class="cs-card__body">
              <dl class="cs-kv">
                <dt>问题状态</dt><dd><StatusTag kind="issue" :value="issue.status" /></dd>
                <dt>风险等级</dt><dd>{{ severityLabel(issue.severity) }}</dd>
                <dt>责任人</dt><dd>{{ issue.assigneeName || '未指派' }}</dd>
                <dt>首次发现</dt><dd>{{ formatDateTime(issue.firstFoundAt) }}</dd>
                <dt>最近命中</dt><dd>{{ formatDateTime(issue.lastFoundAt) }}</dd>
                <dt>复测次数</dt><dd>{{ issue.retestCount ?? 0 }} 次</dd>
                <dt>基线标识</dt><dd>{{ issue.isBaseline ? '基线问题（默认不计入门禁）' : '新增问题（计入门禁）' }}</dd>
                <dt>检测维度</dt><dd>{{ categoryLabel(issue.category) }}</dd>
                <dt>豁免状态</dt>
                <dd>{{ issue.waiver ? `生效至 ${formatDateTime(issue.waiver.expireAt)}` : '无生效豁免' }}</dd>
                <dt>关联执行</dt>
                <dd><a class="cs-mono" @click="router.push(`/tasks/${issue.runId}`)">{{ issue.runNo || issue.runId }}</a></dd>
              </dl>
            </div>
          </section>

          <section class="cs-card">
            <div class="cs-card__head"><div class="cs-card__title">流转操作</div></div>
            <div class="cs-card__body">
              <div class="cs-side-actions">
                <a-button @click="openAssign">
                  <template #icon><AppIcon name="user" :size="14" /></template>
                  指派责任人
                </a-button>
                <a-button :disabled="!canFix" @click="markFixed">
                  <template #icon><AppIcon name="check" :size="14" /></template>
                  标记已修复
                </a-button>
                <a-button :disabled="!canFalsePositive" @click="openFalsePositive">
                  <template #icon><AppIcon name="alert" :size="14" /></template>
                  标记误报
                </a-button>
                <a-button :disabled="!canWaive" @click="openWaive">
                  <template #icon><AppIcon name="shield" :size="14" /></template>
                  申请豁免
                </a-button>
                <a-button :disabled="!canRetest" @click="retest">
                  <template #icon><AppIcon name="sync" :size="14" /></template>
                  发起复测
                </a-button>
                <a-button :disabled="!canReopen" @click="reopen">重新打开</a-button>
                <a-button :disabled="!canClose" status="danger" @click="close">关闭问题</a-button>
              </div>
              <div class="cs-muted cs-small cs-mt-12">
                状态流转受状态机约束；豁免需项目负责人或系统管理员审批，有效期 1-90 天，到期自动恢复。
              </div>
            </div>
          </section>
        </div>
      </div>
    </a-spin>

    <a-modal v-model:visible="assignOpen" title="指派责任人" :width="440" :on-before-ok="submitAssign" :ok-loading="assignSaving" ok-text="指派">
      <div class="cs-field">
        <label>责任人<span class="req">*</span></label>
        <a-select v-model="assignForm.assigneeId" placeholder="选择用户" allow-search>
          <a-option v-for="user in users" :key="user.id" :value="user.id">
            {{ user.displayName }}（{{ user.username }}）
          </a-option>
        </a-select>
      </div>
      <div class="cs-muted cs-small cs-mt-12">指派后按提交作者自动映射的默认责任人将被覆盖，并写入审计事件。</div>
    </a-modal>

    <a-modal v-model:visible="fpOpen" title="标记误报" :width="480" :on-before-ok="submitFalsePositive" :ok-loading="fpSaving" ok-text="标记误报">
      <div class="cs-field">
        <label>误报理由<span class="req">*</span></label>
        <a-textarea v-model="fpReason" :max-length="300" show-word-limit placeholder="说明为何判定为误报（证据、校验位置或框架约束），不少于 5 个字符" />
      </div>
      <div class="cs-notice cs-notice--warn cs-mt-16">
        <AppIcon name="alert" :size="14" />
        <span>黑名单命中的问题不可被误报压制；误报理由将写入审计事件。</span>
      </div>
    </a-modal>

    <a-modal v-model:visible="waiveOpen" title="申请豁免" :width="500" :on-before-ok="submitWaive" :ok-loading="waiveSaving" ok-text="提交豁免">
      <div class="cs-stack" style="gap: 14px">
        <div class="cs-field">
          <label>豁免理由<span class="req">*</span></label>
          <a-textarea v-model="waiveForm.reason" :max-length="300" show-word-limit placeholder="说明无法立即修复的原因、补偿性控制与计划修复时间" />
        </div>
        <div class="cs-form-grid" style="gap: 12px">
          <div class="cs-field">
            <label>计划修复日期</label>
            <a-input v-model="waiveForm.planFixAt" placeholder="YYYY-MM-DD" />
          </div>
          <div class="cs-field">
            <label>豁免有效期（天）</label>
            <a-input-number v-model="waiveForm.expireDays" :min="1" :max="90" />
          </div>
        </div>
        <div class="cs-notice">
          <AppIcon name="info" :size="14" />
          <span>豁免不改变问题状态，到期自动恢复；需项目负责人或系统管理员审批后生效。</span>
        </div>
      </div>
    </a-modal>
  </div>
</template>

<style scoped>
.df-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.df-trace {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 20px minmax(0, 1fr) 20px minmax(0, 1fr);
  align-items: stretch;
  gap: 6px;
  padding: 12px;
  border: 1px solid var(--cs-border-2);
  border-radius: 8px;
  background: var(--cs-surface-2);
}

.df-node {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 12px;
  border: 1px solid var(--cs-border-2);
  border-radius: 6px;
  background: var(--cs-surface);
}

.df-node--source {
  border-left: 3px solid var(--cs-primary);
}

.df-node--prop {
  border-left: 3px solid var(--cs-teal);
}

.df-node--sink {
  border-left: 3px solid var(--cs-danger);
}

.df-node__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.df-node__label {
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.04em;
  color: var(--cs-text-2);
}

.df-node__code {
  font-family: var(--cs-mono);
  font-size: 12px;
  line-height: 1.6;
  color: var(--cs-text);
  white-space: pre-wrap;
  word-break: break-word;
}

.df-node__loc,
.df-prop__loc {
  font-family: var(--cs-mono);
  font-size: 11px;
  color: var(--cs-text-2);
  word-break: break-all;
}

.df-node__empty {
  font-size: 12px;
  color: var(--cs-text-2);
}

.df-props {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.df-prop {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 6px 8px;
  border-radius: 4px;
  background: var(--cs-surface-3);
  font-family: var(--cs-mono);
  font-size: 12px;
  line-height: 1.5;
  color: var(--cs-text);
  white-space: pre-wrap;
  word-break: break-word;
}

.df-arrow {
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--cs-text-2);
}

.df-raw {
  margin: 0;
  padding: 12px;
  max-height: 260px;
  overflow: auto;
  border: 1px solid var(--cs-border-2);
  border-radius: 6px;
  background: var(--cs-surface-2);
  font-family: var(--cs-mono);
  font-size: 12px;
  line-height: 1.6;
  color: var(--cs-text-3);
  white-space: pre-wrap;
  word-break: break-word;
}

@media (max-width: 900px) {
  .df-trace {
    grid-template-columns: minmax(0, 1fr);
  }

  .df-arrow {
    height: 16px;
    transform: rotate(90deg);
  }
}
</style>

