<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { Message, Modal } from '@arco-design/web-vue';
import type { TableColumnData } from '@arco-design/web-vue';
import PageHeader from '@/components/PageHeader.vue';
import DataTable from '@/components/DataTable.vue';
import StatusTag from '@/components/StatusTag.vue';
import FilterBar from '@/components/FilterBar.vue';
import AppIcon from '@/components/AppIcon.vue';
import * as exclusionApi from '@/api/exclusions';
import * as projectApi from '@/api/projects';
import type {
  ExclusionScope,
  ExclusionType,
  Id,
  Project,
  ResultExclusion
} from '@/api/types';
import { EXCLUSION_SCOPE_OPTIONS } from '@/utils/enums';
import { daysAgoText, formatDateTime, todayText } from '@/utils/format';

const tab = ref<ExclusionType>('WHITE');
const projectId = ref<Id | undefined>(undefined);
const status = ref('');
const page = ref(1);
const size = ref(10);
const total = ref(0);
const rows = ref<ResultExclusion[]>([]);
const loading = ref(false);
const failed = ref(false);
const whiteTotal = ref(0);
const blackTotal = ref(0);
const projects = ref<Project[]>([]);

const createOpen = ref(false);
const creating = ref(false);
const form = reactive({
  exclusionType: 'WHITE' as ExclusionType,
  projectId: undefined as Id | undefined,
  scope: 'ISSUE' as ExclusionScope,
  targetRef: '',
  ruleId: '',
  reason: '',
  validFrom: todayText(),
  validTo: daysAgoText(-90)
});

const scopeHints: Record<ExclusionScope, string> = {
  ISSUE: '输入问题编号，如 I202612050001',
  FINGERPRINT: '输入 sha256: 开头的稳定指纹（跨扫描不变化）',
  FILE: '输入文件路径或目录通配，如 src/main/java/**',
  RULE: '输入规则 ID，如 CS-JAVA-SQLI-001'
};

const columns: TableColumnData[] = [
  { title: '范围', dataIndex: 'scope', width: 96, slotName: 'scope' },
  { title: '目标值', dataIndex: 'targetRef', width: '21%', slotName: 'target' },
  { title: '规则', dataIndex: 'ruleId', width: 150, slotName: 'rule' },
  { title: '理由', dataIndex: 'reason', width: '21%', slotName: 'reason' },
  { title: '有效期', dataIndex: 'validFrom', width: 190, slotName: 'validity' },
  { title: '状态', dataIndex: 'status', width: 90, slotName: 'status' },
  { title: '申请人', dataIndex: 'applyByName', width: 90, slotName: 'applyBy' },
  { title: '审批人', dataIndex: 'approveByName', width: 90, slotName: 'approveBy' },
  { title: '操作', width: 110, align: 'right', slotName: 'actions' }
];

const currentTabLabel = computed(() => (tab.value === 'WHITE' ? '白名单（抑制）' : '黑名单（保护）'));

async function load(): Promise<void> {
  loading.value = true;
  try {
    const result = await exclusionApi.listResultExclusions({
      exclusionType: tab.value,
      projectId: projectId.value,
      status: status.value || undefined,
      page: page.value,
      size: size.value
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

async function loadCounts(): Promise<void> {
  try {
    const [white, black] = await Promise.all([
      exclusionApi.listResultExclusions({ exclusionType: 'WHITE', page: 1, size: 1 }),
      exclusionApi.listResultExclusions({ exclusionType: 'BLACK', page: 1, size: 1 })
    ]);
    whiteTotal.value = white.total;
    blackTotal.value = black.total;
  } catch {
    whiteTotal.value = 0;
    blackTotal.value = 0;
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

function switchTab(key: ExclusionType): void {
  tab.value = key;
  page.value = 1;
  void load();
}

function applyFilters(): void {
  page.value = 1;
  void load();
}

function resetFilters(): void {
  projectId.value = undefined;
  status.value = '';
  page.value = 1;
  void load();
}

function openCreate(): void {
  form.exclusionType = tab.value;
  form.projectId = projects.value[0]?.id;
  form.scope = 'ISSUE';
  form.targetRef = '';
  form.ruleId = '';
  form.reason = '';
  form.validFrom = todayText();
  form.validTo = daysAgoText(-90);
  createOpen.value = true;
  void loadProjects();
}

async function submitCreate(): Promise<boolean> {
  if (!form.targetRef.trim()) {
    Message.error('请填写目标值');
    return false;
  }
  if (form.reason.trim().length < 10) {
    Message.error('理由不少于 10 个字符');
    return false;
  }
  if (form.validFrom > form.validTo) {
    Message.error('生效日期不能晚于失效日期');
    return false;
  }
  creating.value = true;
  try {
    await exclusionApi.createResultExclusion({
      projectId: form.projectId ?? null,
      exclusionType: form.exclusionType,
      scope: form.scope,
      targetRef: form.targetRef.trim(),
      ruleId: form.ruleId.trim() || undefined,
      reason: form.reason.trim(),
      validFrom: form.validFrom,
      validTo: form.validTo
    });
    Message.success('名单已提交，等待审批后生效');
    tab.value = form.exclusionType;
    page.value = 1;
    await Promise.all([load(), loadCounts()]);
    return true;
  } catch {
    return false;
  } finally {
    creating.value = false;
  }
}

function approve(item: ResultExclusion): void {
  Modal.confirm({
    title: '审批名单',
    content: `确认审批通过该${item.exclusionType === 'WHITE' ? '白名单（抑制）' : '黑名单（保护）'}记录？审批后立即生效。`,
    okText: '审批通过',
    hideCancel: false,
    onOk: async () => {
      await exclusionApi.approveResultExclusion(item.id, '界面审批通过');
      Message.success('名单已审批通过');
      await Promise.all([load(), loadCounts()]);
    }
  });
}

function revoke(item: ResultExclusion): void {
  Modal.warning({
    title: '撤销名单',
    content: '撤销后立即失效，相关问题将重新参与门禁候选集；该操作会写入结果审计事件。',
    okText: '撤销',
    hideCancel: false,
    onOk: async () => {
      await exclusionApi.revokeResultExclusion(item.id, '界面撤销');
      Message.success('名单已撤销');
      await Promise.all([load(), loadCounts()]);
    }
  });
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

onMounted(() => {
  void load();
  void loadCounts();
  void loadProjects();
});
</script>

<template>
  <div class="cs-page">
    <PageHeader
      title="结果名单"
      description="结果级白名单（抑制）与黑名单（保护）：白名单不删除数据，仅影响门禁候选集与默认展示；黑名单优先且不可被压制"
    >
      <template #actions>
        <a-button @click="load">
          <template #icon><AppIcon name="sync" :size="14" /></template>
          刷新
        </a-button>
        <a-button type="primary" @click="openCreate">
          <template #icon><AppIcon name="plus" :size="14" /></template>
          新建名单
        </a-button>
      </template>
    </PageHeader>

    <div class="cs-notice cs-mb-16">
      <AppIcon name="info" :size="14" />
      <span>
        <b>黑名单优先于白名单</b>：判定顺序为 黑名单（保护）&gt; 白名单（抑制）&gt; 基线判定 &gt; 豁免。白名单不删除任何数据；
        黑名单命中的问题禁止被白名单、豁免或误报压制，门禁始终计入。
      </span>
    </div>

    <div class="cs-tabs">
      <button type="button" class="cs-tab" :class="{ 'is-active': tab === 'WHITE' }" @click="switchTab('WHITE')">
        白名单（抑制）
        <span class="cs-tab__count">{{ whiteTotal }}</span>
      </button>
      <button type="button" class="cs-tab" :class="{ 'is-active': tab === 'BLACK' }" @click="switchTab('BLACK')">
        黑名单（保护）
        <span class="cs-tab__count">{{ blackTotal }}</span>
      </button>
    </div>

    <FilterBar>
      <div class="cs-field">
        <label>项目</label>
        <a-select v-model="projectId" placeholder="全部项目" allow-clear allow-search @change="applyFilters">
          <a-option v-for="project in projects" :key="project.id" :value="project.id">{{ project.name }}</a-option>
        </a-select>
      </div>
      <div class="cs-field">
        <label>状态</label>
        <a-select v-model="status" placeholder="全部状态" allow-clear @change="applyFilters">
          <a-option value="">全部状态</a-option>
          <a-option value="PENDING">待审批</a-option>
          <a-option value="ACTIVE">生效</a-option>
          <a-option value="EXPIRED">已过期</a-option>
          <a-option value="REVOKED">已撤销</a-option>
        </a-select>
      </div>
      <template #actions>
        <a-button @click="resetFilters">重置</a-button>
        <a-button type="primary" @click="applyFilters">查询</a-button>
      </template>
    </FilterBar>

    <div class="cs-table-card">
      <div class="cs-table-toolbar">
        <div class="cs-table-toolbar__meta">{{ currentTabLabel }} · 共 <b>{{ total }}</b> 条 · 生效 {{ rows.filter((item) => item.status === 'ACTIVE').length }} 条</div>
        <span class="cs-small cs-muted">到期任务每日 00:20 置为 EXPIRED 并写入结果审计</span>
      </div>
      <DataTable
        :columns="columns"
        :rows="rows"
        :loading="loading"
        :total="total"
        :page="page"
        :page-size="size"
        empty-title="暂无名单"
        :empty-description="failed ? '名单接口加载失败，请确认后端服务与权限。' : '点击右上角「新建名单」创建抑制或保护名单。'"
        empty-action-text="新建名单"
        @page-change="handlePage"
        @page-size-change="handleSize"
        @empty-action="openCreate"
      >
        <template #scope="{ record }">
          {{ EXCLUSION_SCOPE_OPTIONS.find((item) => item.value === record.scope)?.label || record.scope }}
          <span class="cs-muted cs-small" style="display: block">{{ record.projectName || (record.projectId ? record.projectId : '全局') }}</span>
        </template>
        <template #target="{ record }">
          <span class="cs-mono cs-ellipsis" :title="String(record.targetRef)">{{ record.targetRef }}</span>
        </template>
        <template #rule="{ record }"><span class="cs-mono">{{ record.ruleId || '—' }}</span></template>
        <template #reason="{ record }">
          <span class="cs-ellipsis" :title="String(record.reason)">{{ record.reason }}</span>
        </template>
        <template #validity="{ record }">
          <span class="cs-small">{{ formatDateTime(String(record.validFrom || '')).slice(0, 10) }} ~ {{ formatDateTime(String(record.validTo || '')).slice(0, 10) }}</span>
        </template>
        <template #status="{ record }"><StatusTag kind="exclusion" :value="String(record.status)" /></template>
        <template #applyBy="{ record }">{{ record.applyByName || '—' }}</template>
        <template #approveBy="{ record }">{{ record.approveByName || '—' }}</template>
        <template #actions="{ record }">
          <a-button v-if="record.status === 'PENDING'" size="mini" type="primary" @click.stop="approve(record as unknown as ResultExclusion)">审批</a-button>
          <a-button
            v-if="record.status === 'PENDING' || record.status === 'ACTIVE'"
            size="mini"
            status="danger"
            @click.stop="revoke(record as unknown as ResultExclusion)"
          >
            撤销
          </a-button>
          <span v-if="record.status !== 'PENDING' && record.status !== 'ACTIVE'" class="cs-muted cs-small">—</span>
        </template>
      </DataTable>
    </div>

    <a-modal v-model:visible="createOpen" title="新建结果名单" :width="640" :on-before-ok="submitCreate" :ok-loading="creating" ok-text="提交名单">
      <div class="cs-form-grid">
        <div class="cs-field span-2">
          <label>名单类型<span class="req">*</span></label>
          <div class="cs-seg" style="max-width: 360px">
            <button type="button" class="cs-seg__btn" :class="{ 'is-on': form.exclusionType === 'WHITE' }" @click="form.exclusionType = 'WHITE'">
              白名单（抑制）
            </button>
            <button type="button" class="cs-seg__btn" :class="{ 'is-on': form.exclusionType === 'BLACK' }" @click="form.exclusionType = 'BLACK'">
              黑名单（保护）
            </button>
          </div>
          <div class="cs-form-note cs-mt-8">
            {{ form.exclusionType === 'WHITE'
              ? '白名单需项目负责人/规则管理员审批后生效；命中后不计入门禁候选集，数据保留。'
              : '黑名单由规则管理员/系统管理员直接生效；命中后禁止被白名单、豁免或误报压制。' }}
          </div>
        </div>
        <div class="cs-field">
          <label>所属项目</label>
          <a-select v-model="form.projectId" placeholder="全局（不限定项目）" allow-clear allow-search>
            <a-option v-for="project in projects" :key="project.id" :value="project.id">{{ project.name }}</a-option>
          </a-select>
        </div>
        <div class="cs-field">
          <label>匹配范围<span class="req">*</span></label>
          <a-select v-model="form.scope">
            <a-option v-for="item in EXCLUSION_SCOPE_OPTIONS" :key="item.value" :value="item.value">{{ item.label }}</a-option>
          </a-select>
        </div>
        <div class="cs-field span-2">
          <label>目标值<span class="req">*</span></label>
          <a-input v-model="form.targetRef" :placeholder="scopeHints[form.scope]" />
          <div class="cs-form-note">{{ scopeHints[form.scope] }}</div>
        </div>
        <div class="cs-field">
          <label>关联规则</label>
          <a-input v-model="form.ruleId" placeholder="如 CS-JAVA-SQLI-001" />
        </div>
        <div class="cs-field">
          <label>生效日期</label>
          <a-input v-model="form.validFrom" placeholder="YYYY-MM-DD" />
        </div>
        <div class="cs-field">
          <label>失效日期</label>
          <a-input v-model="form.validTo" placeholder="YYYY-MM-DD" />
        </div>
        <div class="cs-field span-2">
          <label>理由<span class="req">*</span></label>
          <a-textarea v-model="form.reason" :max-length="300" show-word-limit placeholder="说明抑制/保护原因与补偿性控制，至少 10 个字符；将展示在名单列表与审计事件中" />
        </div>
      </div>
      <div class="cs-notice cs-mt-12">
        <AppIcon name="info" :size="14" />
        <span>名单变更与审批写入 <b>aud_result_event</b> 哈希链；到期次日 00:20 自动失效。</span>
      </div>
    </a-modal>
  </div>
</template>
