<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { Message, Modal } from '@arco-design/web-vue';
import type { TableColumnData, TableData } from '@arco-design/web-vue';
import PageHeader from '@/components/PageHeader.vue';
import FilterBar from '@/components/FilterBar.vue';
import DataTable from '@/components/DataTable.vue';
import StatusTag from '@/components/StatusTag.vue';
import EmptyState from '@/components/EmptyState.vue';
import AppIcon from '@/components/AppIcon.vue';
import * as repoApi from '@/api/repos';
import * as projectApi from '@/api/projects';
import type { Branch, Id, Language, Project, Repo, RepoTestResult } from '@/api/types';
import { LANGUAGE_OPTIONS, languageLabel } from '@/utils/enums';
import { formatDateTime } from '@/utils/format';

const rows = ref<Repo[]>([]);
const projects = ref<Project[]>([]);
const keyword = ref('');
const syncStatus = ref('');
const page = ref(1);
const size = ref(20);
const total = ref(0);
const loading = ref(false);
const loadFailed = ref(false);

const wizardOpen = ref(false);
const step = ref(1);
const testing = ref(false);
const creating = ref(false);
const testResult = ref<RepoTestResult | null>(null);
const form = reactive({
  projectId: undefined as Id | undefined,
  name: '',
  repoUrl: '',
  protocol: 'SSH',
  username: '',
  password: '',
  defaultBranch: 'master',
  branchPattern: 'release/*',
  language: 'JAVA' as Language,
  autoScan: 1
});

const branchOpen = ref(false);
const branchLoading = ref(false);
const branchRepo = ref<Repo | null>(null);
const branches = ref<Branch[]>([]);

const columns: TableColumnData[] = [
  { title: '仓库名', dataIndex: 'name', width: 180, slotName: 'name' },
  { title: '地址', dataIndex: 'repoUrl', slotName: 'repoUrl' },
  { title: '所属项目', dataIndex: 'projectName', width: 130, slotName: 'projectName' },
  { title: '默认分支', dataIndex: 'defaultBranch', width: 110, slotName: 'defaultBranch' },
  { title: '主语言', dataIndex: 'language', width: 100, slotName: 'language' },
  { title: '状态', dataIndex: 'syncStatus', width: 96, slotName: 'syncStatus' },
  { title: '最近同步', dataIndex: 'lastSyncAt', width: 166, slotName: 'lastSyncAt' },
  { title: '操作', width: 150, align: 'right', slotName: 'actions' }
];

const testChecks = computed(() => {
  if (testResult.value?.checks?.length) {
    return testResult.value.checks.map((check) => ({
      name: check.name,
      passed: check.passed,
      message: check.message || ''
    }));
  }
  if (testResult.value) {
    return [
      {
        name: '仓库连通性与凭证认证',
        passed: testResult.value.ok,
        message: testResult.value.message || (testResult.value.ok ? '连通性正常' : '连通性失败')
      }
    ];
  }
  return [];
});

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

async function load(): Promise<void> {
  loading.value = true;
  try {
    const result = await repoApi.listRepos({
      page: page.value,
      size: size.value,
      keyword: keyword.value.trim() || undefined,
      status: syncStatus.value || undefined
    });
    rows.value = result.items;
    total.value = result.total;
    loadFailed.value = false;
  } catch {
    rows.value = [];
    total.value = 0;
    loadFailed.value = true;
  } finally {
    loading.value = false;
  }
}

function search(): void {
  page.value = 1;
  void load();
}

function reset(): void {
  keyword.value = '';
  syncStatus.value = '';
  page.value = 1;
  void load();
}

function openWizard(): void {
  step.value = 1;
  testResult.value = null;
  form.projectId = projects.value[0]?.id;
  form.name = '';
  form.repoUrl = '';
  form.protocol = 'SSH';
  form.username = '';
  form.password = '';
  form.defaultBranch = 'master';
  form.branchPattern = 'release/*';
  form.language = 'JAVA';
  form.autoScan = 1;
  wizardOpen.value = true;
  void loadProjects().then(() => {
    // 首次打开时项目列表是异步加载的，若用户还没选就默认选中第一个，避免卡在第一步
    if (!form.projectId && projects.value.length) {
      form.projectId = projects.value[0].id;
    }
  });
}

function nextStep(): void {
  if (step.value === 1) {
    if (!form.projectId) {
      Message.error('请选择所属项目');
      return;
    }
    if (!form.name.trim()) {
      Message.error('请填写仓库名称');
      return;
    }
    if (!form.repoUrl.trim()) {
      Message.error('请填写仓库地址');
      return;
    }
    step.value = 2;
    return;
  }
  if (step.value === 2) {
    if (!form.defaultBranch.trim()) {
      Message.error('请填写默认分支');
      return;
    }
    step.value = 3;
    testResult.value = null;
  }
}

async function runTest(): Promise<void> {
  testing.value = true;
  testResult.value = null;
  try {
    const result = await repoApi.testRepoConnection({
      projectId: form.projectId as Id,
      repoUrl: form.repoUrl.trim(),
      protocol: form.protocol,
      username: form.username.trim() || undefined,
      password: form.password || undefined,
      defaultBranch: form.defaultBranch.trim() || undefined,
      branchPattern: form.branchPattern.trim() || undefined
    });
    testResult.value = result;
    if (result.ok) {
      Message.success('连通性测试通过');
    } else {
      Message.error(result.message || '连通性测试未通过');
    }
  } catch {
    testResult.value = { ok: false, message: '连通性测试失败，请检查地址与凭证' };
  } finally {
    testing.value = false;
  }
}

async function finishWizard(): Promise<void> {
  if (!testResult.value?.ok) {
    Message.error('请先通过连通性测试');
    return;
  }
  creating.value = true;
  try {
    await repoApi.createRepo({
      projectId: form.projectId as Id,
      name: form.name.trim(),
      repoUrl: form.repoUrl.trim(),
      protocol: form.protocol,
      username: form.username.trim() || undefined,
      password: form.password || undefined,
      defaultBranch: form.defaultBranch.trim(),
      branchPattern: form.branchPattern.trim(),
      language: form.language,
      autoScan: form.autoScan
    });
    Message.success(`仓库「${form.name}」已接入，等待首次同步`);
    wizardOpen.value = false;
    page.value = 1;
    await load();
  } finally {
    creating.value = false;
  }
}

async function sync(repo: Repo): Promise<void> {
  await repoApi.syncRepo(repo.id);
  Message.success(`仓库「${repo.name}」已触发同步`);
  await load();
}

function remove(repo: Repo): void {
  Modal.warning({
    title: '移除仓库',
    content: `确认移除仓库「${repo.name}」？历史执行记录与问题保留，但后续无法再发起扫描。`,
    okText: '移除',
    hideCancel: false,
    onOk: async () => {
      await repoApi.deleteRepo(repo.id);
      Message.success('仓库已移除');
      await load();
    }
  });
}

async function openBranches(repo: Repo): Promise<void> {
  branchRepo.value = repo;
  branchOpen.value = true;
  branchLoading.value = true;
  try {
    branches.value = await repoApi.listBranches(repo.id);
  } catch {
    branches.value = [];
  } finally {
    branchLoading.value = false;
  }
}

function handleRowClick(record: TableData): void {
  const repo = rows.value.find((item) => String(item.id) === String(record.id));
  if (repo) {
    void openBranches(repo);
  }
}

function handlePageChange(next: number): void {
  page.value = next;
  void load();
}

function handlePageSizeChange(next: number): void {
  size.value = next;
  page.value = 1;
  void load();
}

onMounted(() => {
  void load();
  void loadProjects();
});
</script>

<template>
  <div class="cs-page">
    <PageHeader
      title="仓库接入"
      description="支持 GitLab / Gitee / GitHub，SSH 与 HTTPS 凭证加密存储（AES-256-GCM）；接入后自动同步分支与默认分支"
    >
      <template #actions>
        <a-button @click="load">
          <template #icon><AppIcon name="sync" :size="14" /></template>
          刷新
        </a-button>
        <a-button type="primary" @click="openWizard">
          <template #icon><AppIcon name="plus" :size="14" /></template>
          新增仓库
        </a-button>
      </template>
    </PageHeader>

    <FilterBar>
      <div class="cs-field cs-field--grow">
        <label>关键词</label>
        <a-input v-model="keyword" placeholder="仓库名 / 地址 / 项目" allow-clear @press-enter="search" />
      </div>
      <div class="cs-field">
        <label>同步状态</label>
        <a-select v-model="syncStatus" placeholder="全部状态" allow-clear>
          <a-option value="">全部状态</a-option>
          <a-option value="SUCCESS">正常</a-option>
          <a-option value="SYNCING">同步中</a-option>
          <a-option value="FAILED">同步失败</a-option>
          <a-option value="IDLE">待同步</a-option>
        </a-select>
      </div>
      <template #actions>
        <a-button @click="reset">重置</a-button>
        <a-button type="primary" @click="search">查询</a-button>
      </template>
    </FilterBar>

    <div class="cs-table-card">
      <div class="cs-table-toolbar">
        <div class="cs-table-toolbar__meta">共 <b>{{ total }}</b> 个仓库</div>
        <span class="cs-small cs-muted">凭证仅展示掩码，明文不出服务端</span>
      </div>
      <DataTable
        :columns="columns"
        :rows="rows"
        :loading="loading"
        :total="total"
        :page="page"
        :page-size="size"
        empty-title="暂无仓库"
        :empty-description="loadFailed ? '仓库接口加载失败，请确认后端服务与权限。' : '通过三步向导接入第一个仓库，开始扫描。'"
        empty-action-text="新增仓库"
        @page-change="handlePageChange"
        @page-size-change="handlePageSizeChange"
        @row-click="handleRowClick"
        @empty-action="openWizard"
      >
        <template #name="{ record }"><b>{{ record.name }}</b></template>
        <template #repoUrl="{ record }">
          <span class="cs-mono cs-ellipsis" :title="String(record.repoUrl)">{{ record.repoUrl }}</span>
        </template>
        <template #projectName="{ record }">{{ record.projectName || record.projectId }}</template>
        <template #defaultBranch="{ record }"><span class="cs-mono">{{ record.defaultBranch || '—' }}</span></template>
        <template #language="{ record }">{{ languageLabel(String(record.language || '')) }}</template>
        <template #syncStatus="{ record }">
          <StatusTag
            kind="plain"
            :label="record.syncStatus === 'FAILED' ? '同步失败' : record.syncStatus === 'SYNCING' ? '同步中' : record.syncStatus === 'IDLE' ? '待同步' : '正常'"
            :class="record.syncStatus === 'FAILED' ? 'cs-tag--BLOCK' : record.syncStatus === 'SYNCING' ? 'cs-tag--RUNNING' : record.syncStatus === 'IDLE' ? 'cs-tag--QUEUED' : 'cs-tag--SUCCESS'"
          />
        </template>
        <template #lastSyncAt="{ record }">{{ formatDateTime(String(record.lastSyncAt || '')) }}</template>
        <template #actions="{ record }">
          <a-button size="mini" @click.stop="sync(record as unknown as Repo)">同步</a-button>
          <a-button size="mini" @click.stop="openBranches(record as unknown as Repo)">分支</a-button>
          <a-button size="mini" status="danger" @click.stop="remove(record as unknown as Repo)">移除</a-button>
        </template>
      </DataTable>
    </div>

    <a-modal v-model:visible="wizardOpen" title="新增仓库 · 三步接入" :width="660" :mask-closable="false">
      <div class="cs-steps">
        <div class="cs-step" :class="step === 1 ? 'is-active' : 'is-done'">
          <span class="cs-step__no">{{ step > 1 ? '✓' : 1 }}</span><span class="cs-step__label">基本信息</span>
          <i class="cs-step__line" />
        </div>
        <div class="cs-step" :class="step === 2 ? 'is-active' : step > 2 ? 'is-done' : ''">
          <span class="cs-step__no">{{ step > 2 ? '✓' : 2 }}</span><span class="cs-step__label">分支范围</span>
          <i class="cs-step__line" />
        </div>
        <div class="cs-step" :class="step === 3 ? 'is-active' : ''">
          <span class="cs-step__no">3</span><span class="cs-step__label">连通性测试</span>
        </div>
      </div>

      <div v-if="step === 1" class="cs-form-grid">
        <div class="cs-field">
          <label>仓库名称<span class="req">*</span></label>
          <a-input v-model="form.name" placeholder="如 pay-core" />
        </div>
        <div class="cs-field">
          <label>所属项目<span class="req">*</span></label>
          <a-select v-model="form.projectId" placeholder="选择项目" allow-search>
            <a-option v-for="project in projects" :key="project.id" :value="project.id">
              {{ project.name }}（{{ project.projectKey }}）
            </a-option>
          </a-select>
        </div>
        <div class="cs-field span-2">
          <label>仓库地址<span class="req">*</span></label>
          <a-input v-model="form.repoUrl" placeholder="git@gitlab.example.internal:group/repo.git 或 https://..." />
        </div>
        <div class="cs-field">
          <label>协议</label>
          <a-select v-model="form.protocol">
            <a-option value="SSH">SSH</a-option>
            <a-option value="HTTPS">HTTPS</a-option>
          </a-select>
        </div>
        <div class="cs-field">
          <label>访问账号</label>
          <a-input v-model="form.username" placeholder="HTTPS 用户名 / SSH 用户名（可选）" />
        </div>
        <div class="cs-field span-2">
          <label>访问令牌 / 口令</label>
          <a-input-password v-model="form.password" placeholder="凭证加密存储，仅用于内网仓库认证" />
        </div>
        <div class="cs-notice span-2">
          <AppIcon name="info" :size="14" />
          <span>凭证以 AES-256-GCM 加密存储，界面仅展示掩码；离线部署不会主动访问外部服务，请确认仓库域名可解析。</span>
        </div>
      </div>

      <div v-else-if="step === 2" class="cs-form-grid">
        <div class="cs-field">
          <label>默认分支<span class="req">*</span></label>
          <a-input v-model="form.defaultBranch" placeholder="master" />
        </div>
        <div class="cs-field">
          <label>分支匹配模式</label>
          <a-input v-model="form.branchPattern" placeholder="release/*,main" />
        </div>
        <div class="cs-field">
          <label>主语言</label>
          <a-select v-model="form.language">
            <a-option v-for="item in LANGUAGE_OPTIONS" :key="item.value" :value="item.value">{{ item.label }}</a-option>
          </a-select>
        </div>
        <div class="cs-field">
          <label>提交触发自动扫描</label>
          <a-switch v-model="form.autoScan" :checked-value="1" :unchecked-value="0" />
        </div>
        <div class="cs-notice span-2">
          <AppIcon name="info" :size="14" />
          <span>分支范围决定扫描与 Webhook 监听范围；增量扫描的变更集合为 diff(base, head) 与未跟踪新文件的并集。</span>
        </div>
      </div>

      <div v-else>
        <div class="cs-row cs-row--between cs-mb-12">
          <span class="cs-small cs-muted">{{ form.repoUrl }}</span>
          <a-button size="small" :loading="testing" @click="runTest">
            {{ testResult ? '重新测试' : '开始测试' }}
          </a-button>
        </div>
        <div v-if="testChecks.length" class="cs-check-list">
          <div
            v-for="check in testChecks"
            :key="check.name"
            class="cs-check-item"
            :class="check.passed ? 'is-done' : 'is-fail'"
          >
            <span class="cs-check-item__ico">{{ check.passed ? '✓' : '✕' }}</span>
            <span>{{ check.name }}</span>
            <span class="cs-check-item__meta">{{ check.message }}</span>
          </div>
        </div>
        <EmptyState
          v-else
          title="尚未执行连通性测试"
          description="测试将校验域名解析、凭证认证、默认分支可读取与分支模式匹配。"
        />
        <div v-if="testResult" class="cs-mt-16">
          <div class="cs-notice" :class="testResult.ok ? 'cs-notice--success' : 'cs-notice--danger'">
            <AppIcon :name="testResult.ok ? 'check' : 'alert'" :size="14" />
            <span>
              {{ testResult.ok ? '连通性测试通过，可完成接入。' : `连通性测试失败：${testResult.message || '请检查地址与凭证'}` }}
              <template v-if="testResult.defaultBranch"> 默认分支 {{ testResult.defaultBranch }}；分支 {{ testResult.branchCount ?? '—' }} 个。</template>
            </span>
          </div>
        </div>
      </div>

      <template #footer>
        <div class="cs-row cs-row--between" style="width: 100%">
          <span class="cs-small cs-muted">
            {{ step === 1 ? '凭证仅存储于服务端' : step === 2 ? '分支范围可稍后在仓库详情调整' : '测试通过后才能完成接入' }}
          </span>
          <div class="cs-btns">
            <a-button @click="wizardOpen = false">取消</a-button>
            <a-button v-if="step > 1" @click="step -= 1">上一步</a-button>
            <a-button v-if="step < 2" type="primary" @click="nextStep">下一步</a-button>
            <template v-else-if="step === 2">
              <a-button type="primary" @click="nextStep">下一步</a-button>
            </template>
            <template v-else>
              <a-button type="primary" :loading="testing" @click="runTest">开始测试</a-button>
              <a-button type="primary" :loading="creating" :disabled="!testResult?.ok" @click="finishWizard">完成接入</a-button>
            </template>
          </div>
        </div>
      </template>
    </a-modal>

    <a-modal v-model:visible="branchOpen" title="仓库分支" :width="520" :footer="false">
      <a-spin :loading="branchLoading" style="width: 100%">
        <div class="cs-muted cs-small cs-mb-12">{{ branchRepo?.name }} · 默认分支 {{ branchRepo?.defaultBranch || '—' }}</div>
        <div v-if="branches.length" class="cs-check-list">
          <div v-for="branch in branches" :key="branch.name" class="cs-check-item">
            <span class="cs-check-item__ico"><AppIcon name="branch" :size="11" /></span>
            <span class="cs-mono">{{ branch.name }}</span>
            <span v-if="branch.isDefault" class="cs-tag cs-tag--soft cs-tag--sm">默认</span>
            <span class="cs-check-item__meta">{{ branch.commit?.slice(0, 8) || '' }}</span>
          </div>
        </div>
        <EmptyState v-else title="暂无分支" description="点击仓库操作中的「分支」从远端同步分支列表。" />
      </a-spin>
    </a-modal>
  </div>
</template>
