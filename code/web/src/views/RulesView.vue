<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { Message } from '@arco-design/web-vue';
import type { TableColumnData } from '@arco-design/web-vue';
import PageHeader from '@/components/PageHeader.vue';
import FilterBar from '@/components/FilterBar.vue';
import DataTable from '@/components/DataTable.vue';
import StatusTag from '@/components/StatusTag.vue';
import EmptyState from '@/components/EmptyState.vue';
import AppIcon from '@/components/AppIcon.vue';
import * as ruleApi from '@/api/rules';
import * as projectApi from '@/api/projects';
import type { Category, Id, Language, Project, Rule, RuleSet, Severity } from '@/api/types';
import { CATEGORY_OPTIONS, LANGUAGE_OPTIONS, SEVERITY_OPTIONS, categoryLabel, languageLabel } from '@/utils/enums';
import { formatDateTime } from '@/utils/format';

const tab = ref<'rules' | 'sets'>('rules');
const route = useRoute();
const router = useRouter();

const language = ref('');
const category = ref('');
const keyword = ref('');
const enabledOnly = ref(false);
const page = ref(1);
const size = ref(20);
const total = ref(0);
const rules = ref<Rule[]>([]);
const ruleLoading = ref(false);
const ruleFailed = ref(false);

const selectedRule = ref<Rule | null>(null);
const ruleDrawer = ref(false);

const createOpen = ref(false);
const creating = ref(false);
const createForm = reactive({
  ruleId: '',
  name: '',
  language: 'JAVA' as Language,
  category: 'SECURITY' as Category,
  severity: 'HIGH' as Severity,
  description: '',
  remediation: '',
  patternJson: ''
});

const ruleSets = ref<RuleSet[]>([]);
const setLoading = ref(false);
const setFailed = ref(false);
const projects = ref<Project[]>([]);
const bindOpen = ref(false);
const binding = ref(false);
const bindForm = reactive({ ruleSetId: undefined as Id | undefined, projectId: undefined as Id | undefined });

const ruleColumns: TableColumnData[] = [
  { title: '规则 ID', dataIndex: 'ruleId', width: 170, slotName: 'ruleId' },
  { title: '规则名称', dataIndex: 'name', slotName: 'name' },
  { title: '语言', dataIndex: 'language', width: 100, slotName: 'language' },
  { title: '维度', dataIndex: 'category', width: 100, slotName: 'category' },
  { title: '默认等级', dataIndex: 'severity', width: 90, slotName: 'severity' },
  { title: '启用', dataIndex: 'status', width: 70, slotName: 'status' },
  { title: '命中数', dataIndex: 'hits', width: 82, align: 'right', slotName: 'hits' },
  { title: '误报率', dataIndex: 'fpRate', width: 82, align: 'right', slotName: 'fpRate' },
  { title: '操作', width: 72, align: 'right', slotName: 'actions' }
];

const setColumns: TableColumnData[] = [
  { title: '规则集', dataIndex: 'name', slotName: 'name' },
  { title: '版本', dataIndex: 'version', width: 110, slotName: 'version' },
  { title: '规则数', dataIndex: 'ruleCount', width: 90, align: 'right', slotName: 'ruleCount' },
  { title: '维护人', dataIndex: 'ownerName', width: 120, slotName: 'ownerName' },
  { title: '更新', dataIndex: 'updatedAt', width: 166, slotName: 'updatedAt' },
  { title: '操作', width: 112, align: 'right', slotName: 'actions' }
];

async function loadRules(): Promise<void> {
  ruleLoading.value = true;
  try {
    const result = await ruleApi.listRules({
      page: page.value,
      size: size.value,
      keyword: keyword.value.trim() || undefined,
      language: language.value || undefined,
      category: category.value || undefined,
      status: enabledOnly.value ? 1 : undefined
    });
    rules.value = result.items;
    total.value = result.total;
    ruleFailed.value = false;
  } catch {
    rules.value = [];
    total.value = 0;
    ruleFailed.value = true;
  } finally {
    ruleLoading.value = false;
  }
}

async function loadRuleSets(): Promise<void> {
  setLoading.value = true;
  try {
    const result = await ruleApi.listRuleSets({ page: 1, size: 100 });
    ruleSets.value = result.items;
    setFailed.value = false;
  } catch {
    ruleSets.value = [];
    setFailed.value = true;
  } finally {
    setLoading.value = false;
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

function switchTab(next: 'rules' | 'sets'): void {
  tab.value = next;
  if (next === 'sets' && !ruleSets.value.length) {
    void loadRuleSets();
  }
}

function applyFilters(): void {
  page.value = 1;
  void loadRules();
}

function resetFilters(): void {
  language.value = '';
  category.value = '';
  keyword.value = '';
  enabledOnly.value = false;
  page.value = 1;
  void loadRules();
}

function handlePage(next: number): void {
  page.value = next;
  void loadRules();
}

function handleSize(next: number): void {
  size.value = next;
  page.value = 1;
  void loadRules();
}

async function toggleRule(rule: Rule, enabled: boolean): Promise<void> {
  const nextStatus = enabled ? 1 : 0;
  try {
    await ruleApi.updateRule(rule.id, { status: nextStatus });
    rule.status = nextStatus;
    Message.success(`规则「${rule.name}」已${enabled ? '启用' : '停用'}`);
  } catch {
    // 失败时保持原状态，错误提示由请求层统一处理
  }
}

function handleRuleSwitch(rule: Rule, value: boolean | string | number): void {
  void toggleRule(rule, Boolean(value));
}

function openRule(rule: Rule): void {
  selectedRule.value = rule;
  ruleDrawer.value = true;
}

function openCreate(): void {
  createForm.ruleId = '';
  createForm.name = '';
  createForm.language = 'JAVA';
  createForm.category = 'SECURITY';
  createForm.severity = 'HIGH';
  createForm.description = '';
  createForm.remediation = '';
  createForm.patternJson = '';
  createOpen.value = true;
}

async function submitCreate(): Promise<boolean> {
  if (!createForm.name.trim() || !createForm.patternJson.trim()) {
    Message.error('请填写规则名称与检测表达式');
    return false;
  }
  creating.value = true;
  try {
    await ruleApi.createRule({
      ruleId: createForm.ruleId.trim() || undefined,
      name: createForm.name.trim(),
      language: createForm.language,
      category: createForm.category,
      severity: createForm.severity,
      description: createForm.description.trim() || undefined,
      remediation: createForm.remediation.trim() || undefined,
      patternJson: createForm.patternJson.trim()
    });
    Message.success('自定义规则已创建');
    page.value = 1;
    await loadRules();
    return true;
  } catch {
    return false;
  } finally {
    creating.value = false;
  }
}

function openBind(set: RuleSet): void {
  bindForm.ruleSetId = set.id;
  bindForm.projectId = projects.value[0]?.id;
  bindOpen.value = true;
  void loadProjects();
}

async function submitBind(): Promise<boolean> {
  const ruleSetId = bindForm.ruleSetId;
  const projectId = bindForm.projectId;
  if (!ruleSetId || !projectId) {
    Message.error('请选择规则集与项目');
    return false;
  }
  binding.value = true;
  try {
    await ruleApi.bindRuleSet(ruleSetId, { projectId });
    Message.success('规则集已绑定到项目');
    return true;
  } catch {
    return false;
  } finally {
    binding.value = false;
  }
}

onMounted(() => {
  const queryTab = String(route.query.tab || '');
  if (queryTab === 'sets') {
    void router.replace('/rule-sets');
    return;
  }
  if (queryTab === 'custom') {
    void router.replace('/rules/custom');
    return;
  }
  void loadRules();
  void loadProjects();
});
</script>

<template>
  <div class="cs-page">
    <PageHeader
      title="规则库"
      description="内置基线规则与自定义规则统一管理；规则变更写入审计日志，执行时保存规则快照"
    >
      <template #actions>
        <a-button @click="loadRules">
          <template #icon><AppIcon name="sync" :size="14" /></template>
          刷新
        </a-button>
        <a-button type="primary" @click="openCreate">
          <template #icon><AppIcon name="plus" :size="14" /></template>
          新建自定义规则
        </a-button>
      </template>
    </PageHeader>

    <div class="cs-tabs">
      <button type="button" class="cs-tab" :class="{ 'is-active': tab === 'rules' }" @click="switchTab('rules')">
        规则库
      </button>
      <button type="button" class="cs-tab" :class="{ 'is-active': tab === 'sets' }" @click="switchTab('sets')">
        规则集
      </button>
    </div>

    <template v-if="tab === 'rules'">
      <FilterBar>
        <div class="cs-field">
          <label>语言</label>
          <a-select v-model="language" placeholder="全部语言" allow-clear @change="applyFilters">
            <a-option value="">全部语言</a-option>
            <a-option v-for="item in LANGUAGE_OPTIONS" :key="item.value" :value="item.value">{{ item.label }}</a-option>
          </a-select>
        </div>
        <div class="cs-field">
          <label>维度</label>
          <a-select v-model="category" placeholder="全部维度" allow-clear @change="applyFilters">
            <a-option value="">全部维度</a-option>
            <a-option v-for="item in CATEGORY_OPTIONS" :key="item.value" :value="item.value">{{ item.label }}</a-option>
          </a-select>
        </div>
        <div class="cs-field cs-field--grow">
          <label>关键词</label>
          <a-input v-model="keyword" placeholder="规则 ID / 名称" allow-clear @press-enter="applyFilters" />
        </div>
        <div class="cs-field" style="flex: 0 0 auto">
          <label>启用状态</label>
          <a-switch v-model="enabledOnly" @change="applyFilters">
            <template #checked>仅看已启用</template>
            <template #unchecked>全部规则</template>
          </a-switch>
        </div>
        <template #actions>
          <a-button @click="resetFilters">重置</a-button>
          <a-button type="primary" @click="applyFilters">查询</a-button>
        </template>
      </FilterBar>

      <div class="cs-table-card">
        <div class="cs-table-toolbar">
          <div class="cs-table-toolbar__meta">共 <b>{{ total }}</b> 条规则 · 当前页已启用 {{ rules.filter((item) => item.status === 1).length }} 条</div>
          <span class="cs-small cs-muted">点击行查看规则详情与检测表达式</span>
        </div>
        <DataTable
          :columns="ruleColumns"
          :rows="rules"
          :loading="ruleLoading"
          :total="total"
          :page="page"
          :page-size="size"
          empty-title="没有匹配的规则"
          :empty-description="ruleFailed ? '规则接口加载失败，请确认后端服务与权限。' : '请调整语言、维度或关键词。'"
          empty-action-text="清除筛选"
          @page-change="handlePage"
          @page-size-change="handleSize"
          @row-click="(record) => { const found = rules.find((item) => String(item.id) === String(record.id)); if (found) openRule(found); }"
          @empty-action="resetFilters"
        >
          <template #ruleId="{ record }"><span class="cs-mono">{{ record.ruleId }}</span></template>
          <template #name="{ record }">
            <span class="cs-strong cs-ellipsis" :title="String(record.name)">{{ record.name }}</span>
          </template>
          <template #language="{ record }">{{ languageLabel(String(record.language || '')) }}</template>
          <template #category="{ record }">{{ categoryLabel(String(record.category || '')) }}</template>
          <template #severity="{ record }"><StatusTag kind="severity" :value="String(record.severity)" /></template>
          <template #status="{ record }">
            <a-switch
              :model-value="record.status === 1"
              size="small"
              @change="(value: string | number | boolean) => handleRuleSwitch(record as unknown as Rule, value)"
              @click.stop
            />
          </template>
          <template #hits="{ record }">{{ record.hits ?? 0 }}</template>
          <template #fpRate="{ record }">{{ record.fpRate == null ? '—' : `${record.fpRate}%` }}</template>
          <template #actions="{ record }">
            <a-button size="mini" @click.stop="openRule(record as unknown as Rule)">详情</a-button>
          </template>
        </DataTable>
      </div>
    </template>

    <template v-else>
      <div class="cs-table-card">
        <div class="cs-table-toolbar">
          <div class="cs-table-toolbar__meta">共 <b>{{ ruleSets.length }}</b> 个规则集</div>
          <span class="cs-small cs-muted">内置基线 / 项目自定义 / 离线导入包</span>
        </div>
        <DataTable
          :columns="setColumns"
          :rows="ruleSets"
          :loading="setLoading"
          :pagination="false"
          empty-title="暂无规则集"
          :empty-description="setFailed ? '规则集接口加载失败，请确认后端服务。' : '内置规则集尚未初始化。'"
          empty-action-text="重新加载"
          @empty-action="loadRuleSets"
        >
          <template #name="{ record }">
            <b>{{ record.name }}</b>
            <span v-if="record.builtin" class="cs-tag cs-tag--soft cs-tag--sm" style="margin-left: 8px">内置</span>
          </template>
          <template #version="{ record }"><span class="cs-mono">{{ record.version || '—' }}</span></template>
          <template #ruleCount="{ record }">{{ record.ruleCount ?? record.rules?.length ?? '—' }}</template>
          <template #ownerName="{ record }">{{ record.ownerName || '—' }}</template>
          <template #updatedAt="{ record }">{{ formatDateTime(String(record.updatedAt || '')) }}</template>
          <template #actions="{ record }">
            <a-button size="mini" @click="openBind(record as unknown as RuleSet)">绑定项目</a-button>
          </template>
        </DataTable>
      </div>
    </template>

    <a-drawer v-model:visible="ruleDrawer" :width="560" :footer="false" unmount-on-close>
      <template #title>
        <span>{{ selectedRule?.name || '规则详情' }}</span>
      </template>
      <div v-if="selectedRule">
        <div class="cs-row cs-row--wrap cs-mb-16" style="gap: 8px">
          <StatusTag kind="severity" :value="selectedRule.severity" />
          <span class="cs-tag cs-tag--soft">{{ categoryLabel(selectedRule.category) }}</span>
          <span class="cs-tag cs-tag--outline">{{ languageLabel(selectedRule.language) }}</span>
          <span class="cs-tag" :class="selectedRule.status === 1 ? 'cs-tag--SUCCESS' : 'cs-tag--CLOSED'">
            {{ selectedRule.status === 1 ? '已启用' : '已停用' }}
          </span>
          <span v-if="selectedRule.builtin" class="cs-tag cs-tag--outline">内置规则</span>
        </div>
        <div class="cs-mono cs-muted cs-small cs-mb-16">{{ selectedRule.ruleId }}</div>

        <div class="cs-drawer-section">
          <div class="cs-drawer-section__title">规则说明</div>
          <div class="cs-card" style="box-shadow: none">
            <div class="cs-card__body" style="font-size: 12.5px; line-height: 1.8">
              {{ selectedRule.description || '暂无说明' }}
            </div>
          </div>
        </div>

        <div class="cs-drawer-section">
          <div class="cs-drawer-section__title">修复建议</div>
          <div class="cs-notice cs-notice--success">
            <AppIcon name="check" :size="14" />
            <span>{{ selectedRule.remediation || '暂无修复建议' }}</span>
          </div>
        </div>

        <div class="cs-drawer-section">
          <div class="cs-drawer-section__title">检测表达式 / 参数</div>
          <pre class="cs-fingerprint" style="white-space: pre-wrap">{{ selectedRule.patternJson || selectedRule.defaultParams || '—' }}</pre>
        </div>

        <div class="cs-drawer-section">
          <div class="cs-drawer-section__title">元信息</div>
          <dl class="cs-kv">
            <dt>规则 ID</dt><dd class="cs-mono">{{ selectedRule.ruleId }}</dd>
            <dt>CWE</dt><dd>{{ selectedRule.cweId || '—' }}</dd>
            <dt>引擎</dt><dd>{{ selectedRule.engineCode || '内置规则引擎' }}</dd>
            <dt>版本</dt><dd>{{ selectedRule.version ?? '—' }}</dd>
            <dt>命中数</dt><dd>{{ selectedRule.hits ?? 0 }}</dd>
            <dt>误报率</dt><dd>{{ selectedRule.fpRate ?? 0 }}%</dd>
            <dt>更新时间</dt><dd>{{ formatDateTime(selectedRule.updatedAt) }}</dd>
          </dl>
        </div>
      </div>
      <EmptyState v-else title="未选择规则" description="从规则列表点击一行查看详情。" />
    </a-drawer>

    <a-modal v-model:visible="createOpen" title="新建自定义规则" :width="640" :on-before-ok="submitCreate" :ok-loading="creating" ok-text="创建规则">
      <div class="cs-form-grid">
        <div class="cs-field">
          <label>规则 ID</label>
          <a-input v-model="createForm.ruleId" placeholder="如 CS-CUSTOM-SQLI-001（留空由服务端生成）" />
        </div>
        <div class="cs-field">
          <label>规则名称<span class="req">*</span></label>
          <a-input v-model="createForm.name" placeholder="如 自定义 SQL 拼接检查" />
        </div>
        <div class="cs-field">
          <label>语言</label>
          <a-select v-model="createForm.language">
            <a-option v-for="item in LANGUAGE_OPTIONS" :key="item.value" :value="item.value">{{ item.label }}</a-option>
          </a-select>
        </div>
        <div class="cs-field">
          <label>检测维度</label>
          <a-select v-model="createForm.category">
            <a-option v-for="item in CATEGORY_OPTIONS" :key="item.value" :value="item.value">{{ item.label }}</a-option>
          </a-select>
        </div>
        <div class="cs-field">
          <label>默认等级</label>
          <a-select v-model="createForm.severity">
            <a-option v-for="item in SEVERITY_OPTIONS" :key="item.value" :value="item.value">{{ item.label }}</a-option>
          </a-select>
        </div>
        <div class="cs-field span-2">
          <label>检测表达式<span class="req">*</span></label>
          <a-textarea v-model="createForm.patternJson" :auto-size="{ minRows: 4, maxRows: 8 }" placeholder='如 {"type":"regex","pattern":"Runtime\\\\.getRuntime\\\\(\\\\)\\\\.exec"}' />
        </div>
        <div class="cs-field span-2">
          <label>规则说明</label>
          <a-textarea v-model="createForm.description" :max-length="500" show-word-limit />
        </div>
        <div class="cs-field span-2">
          <label>修复建议</label>
          <a-textarea v-model="createForm.remediation" :max-length="500" show-word-limit />
        </div>
      </div>
      <div class="cs-notice cs-mt-16">
        <AppIcon name="info" :size="14" />
        <span>自定义规则创建后默认启用；规则变更会在下一次执行时生成新的规则快照。</span>
      </div>
    </a-modal>

    <a-modal v-model:visible="bindOpen" title="绑定规则集到项目" :width="480" :on-before-ok="submitBind" :ok-loading="binding" ok-text="绑定">
      <div class="cs-stack" style="gap: 14px">
        <div class="cs-field">
          <label>规则集</label>
          <a-input :model-value="ruleSets.find((item) => String(item.id) === String(bindForm.ruleSetId))?.name || ''" disabled />
        </div>
        <div class="cs-field">
          <label>目标项目<span class="req">*</span></label>
          <a-select v-model="bindForm.projectId" placeholder="选择项目" allow-search>
            <a-option v-for="project in projects" :key="project.id" :value="project.id">
              {{ project.name }}（{{ project.projectKey }}）
            </a-option>
          </a-select>
        </div>
        <div class="cs-notice">
          <AppIcon name="info" :size="14" />
          <span>绑定后仅影响后续执行；历史执行保留原规则快照，结论不随规则更新而改写。</span>
        </div>
      </div>
    </a-modal>
  </div>
</template>
