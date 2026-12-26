<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { Message, Modal } from '@arco-design/web-vue';
import type { TableColumnData, TableData } from '@arco-design/web-vue';
import DataTable from '@/components/DataTable.vue';
import StatusTag from '@/components/StatusTag.vue';
import EmptyState from '@/components/EmptyState.vue';
import AppIcon from '@/components/AppIcon.vue';
import * as projectApi from '@/api/projects';
import * as repoApi from '@/api/repos';
import * as ruleApi from '@/api/rules';
import * as gateApi from '@/api/gate';
import * as taskApi from '@/api/tasks';
import * as userApi from '@/api/users';
import type {
  Branch,
  GateConfig,
  Id,
  Project,
  ProjectMember,
  Repo,
  RuleSet,
  ScanRun,
  User
} from '@/api/types';
import { formatDateTime } from '@/utils/format';
import { ROLE_OPTIONS, scopeLabel, triggerLabel } from '@/utils/enums';

const route = useRoute();
const router = useRouter();

const projectId = computed(() => String(route.params.id));
const tab = ref<string>(typeof route.query.tab === 'string' ? route.query.tab : 'overview');
const project = ref<Project | null>(null);
const members = ref<ProjectMember[]>([]);
const repos = ref<Repo[]>([]);
const ruleSets = ref<RuleSet[]>([]);
const gateConfig = ref<GateConfig | null>(null);
const recentRuns = ref<ScanRun[]>([]);
const loading = ref(false);
const loadError = ref(false);

const userOptions = ref<User[]>([]);
const memberOpen = ref(false);
const memberSaving = ref(false);
const memberForm = reactive({ userId: undefined as Id | undefined, roleCode: 'DEVELOPER' });

const editOpen = ref(false);
const editSaving = ref(false);
const editForm = reactive({ name: '', description: '' });

const branchOpen = ref(false);
const branchLoading = ref(false);
const branches = ref<Branch[]>([]);
const branchRepo = ref<Repo | null>(null);

const bindOpen = ref(false);
const binding = ref(false);
const bindRuleSetId = ref<Id | undefined>(undefined);

const gateSaving = ref(false);
const gateForm = reactive({
  blockCritical: 1,
  blockHigh: 1,
  enableHighWarn: 0,
  warnMedium: 1,
  baselineIgnore: 0,
  timeoutSeconds: 90,
  maxNewCritical: 0,
  maxNewHigh: 0
});

const gateBlocking = computed(() => Boolean(gateForm.blockCritical));

const openIssueCount = computed(() => project.value?.openIssueCount ?? 0);
const totalIssueCount = computed(() => project.value?.totalIssueCount ?? 0);
const boundRuleSet = computed(
  () => ruleSets.value.find((item) => String(item.id) === String(project.value?.ruleSetId ?? '')) ?? null
);

const memberColumns: TableColumnData[] = [
  { title: '姓名', dataIndex: 'displayName', width: 130, slotName: 'displayName' },
  { title: '账号', dataIndex: 'username', width: 160, slotName: 'username' },
  { title: '角色', dataIndex: 'roleCode', width: 140, slotName: 'roleCode' },
  { title: '所属组织', dataIndex: 'orgName', slotName: 'orgName' },
  { title: '加入时间', dataIndex: 'joinedAt', width: 170, slotName: 'joinedAt' },
  { title: '操作', width: 90, align: 'right', slotName: 'actions' }
];

const repoColumns: TableColumnData[] = [
  { title: '仓库名', dataIndex: 'name', width: 190, slotName: 'name' },
  { title: '地址', dataIndex: 'repoUrl', slotName: 'repoUrl' },
  { title: '默认分支', dataIndex: 'defaultBranch', width: 110, slotName: 'defaultBranch' },
  { title: '语言', dataIndex: 'language', width: 100, slotName: 'language' },
  { title: '同步状态', dataIndex: 'syncStatus', width: 100, slotName: 'syncStatus' },
  { title: '最近同步', dataIndex: 'lastSyncAt', width: 170, slotName: 'lastSyncAt' },
  { title: '操作', width: 130, align: 'right', slotName: 'actions' }
];

const runColumns: TableColumnData[] = [
  { title: '执行编号', dataIndex: 'runNo', width: 170, slotName: 'runNo' },
  { title: '分支', dataIndex: 'branch', width: 120, slotName: 'branch' },
  { title: '触发', dataIndex: 'triggerType', width: 84, slotName: 'triggerType' },
  { title: '范围', dataIndex: 'scanScope', width: 80, slotName: 'scanScope' },
  { title: '状态', dataIndex: 'status', width: 96, slotName: 'status' },
  { title: '问题数', dataIndex: 'issueTotal', width: 80, align: 'right', slotName: 'issueTotal' },
  { title: '开始时间', dataIndex: 'startedAt', slotName: 'startedAt' }
];

const ruleSetColumns: TableColumnData[] = [
  { title: '规则集', dataIndex: 'name', slotName: 'name' },
  { title: '版本', dataIndex: 'version', width: 110, slotName: 'version' },
  { title: '规则数', dataIndex: 'ruleCount', width: 90, align: 'right', slotName: 'ruleCount' },
  { title: '维护人', dataIndex: 'ownerName', width: 120, slotName: 'ownerName' },
  { title: '操作', width: 110, align: 'right', slotName: 'actions' }
];

const tabs = [
  { key: 'overview', name: '概览' },
  { key: 'repos', name: '仓库' },
  { key: 'members', name: '成员' },
  { key: 'gate', name: '门禁' },
  { key: 'ruleset', name: '规则集' }
];

function switchTab(key: string): void {
  tab.value = key;
  void router.replace({ query: { ...route.query, tab: key } });
}

async function load(): Promise<void> {
  loading.value = true;
  loadError.value = false;
  const results = await Promise.allSettled([
    projectApi.getProject(projectId.value),
    repoApi.listRepos({ projectId: projectId.value, page: 1, size: 100 }),
    projectApi.listProjectMembers(projectId.value, { page: 1, size: 100 }),
    ruleApi.listRuleSets({ page: 1, size: 100 }),
    gateApi.getGateConfig(projectId.value),
    taskApi.listRuns({ projectId: projectId.value, page: 1, size: 5 })
  ]);
  const [projectResult, repoResult, memberResult, ruleSetResult, gateResult, runResult] = results;

  if (projectResult.status === 'fulfilled') {
    project.value = projectResult.value;
    editForm.name = projectResult.value.name;
    editForm.description = projectResult.value.description ?? '';
  } else {
    loadError.value = true;
  }
  if (repoResult.status === 'fulfilled') {
    repos.value = repoResult.value.items;
  }
  if (memberResult.status === 'fulfilled') {
    members.value = memberResult.value.items;
  }
  if (ruleSetResult.status === 'fulfilled') {
    ruleSets.value = ruleSetResult.value.items;
  }
  if (gateResult.status === 'fulfilled') {
    gateConfig.value = gateResult.value;
    gateForm.blockCritical = gateResult.value.blockCritical ?? 1;
    gateForm.blockHigh = gateResult.value.blockHigh ?? 1;
    gateForm.enableHighWarn = gateResult.value.enableHighWarn ?? 0;
    gateForm.warnMedium = gateResult.value.warnMedium ?? 1;
    gateForm.baselineIgnore = gateResult.value.baselineIgnore ?? 0;
    gateForm.timeoutSeconds = gateResult.value.timeoutSeconds ?? 90;
    gateForm.maxNewCritical = gateResult.value.maxNewCritical ?? 0;
    gateForm.maxNewHigh = gateResult.value.maxNewHigh ?? 0;
  }
  if (runResult.status === 'fulfilled') {
    recentRuns.value = runResult.value.items;
  }
  loading.value = false;
}

async function loadUsers(): Promise<void> {
  if (userOptions.value.length) {
    return;
  }
  try {
    const result = await userApi.listUsers({ page: 1, size: 100 });
    userOptions.value = result.items;
  } catch {
    userOptions.value = [];
  }
}

function openMember(): void {
  memberForm.userId = undefined;
  memberForm.roleCode = 'DEVELOPER';
  memberOpen.value = true;
  void loadUsers();
}

async function submitMember(): Promise<boolean> {
  if (!memberForm.userId) {
    Message.error('请选择要添加的用户');
    return false;
  }
  memberSaving.value = true;
  try {
    await projectApi.addProjectMember(projectId.value, {
      userId: memberForm.userId,
      roleCode: memberForm.roleCode
    });
    Message.success('成员已添加');
    const result = await projectApi.listProjectMembers(projectId.value, { page: 1, size: 100 });
    members.value = result.items;
    return true;
  } catch {
    return false;
  } finally {
    memberSaving.value = false;
  }
}

function removeMember(member: ProjectMember): void {
  Modal.warning({
    title: '移除项目成员',
    content: `确认将「${member.displayName}」移出当前项目？该用户将失去本项目的仓库与问题访问权限。`,
    okText: '移除',
    hideCancel: false,
    onOk: async () => {
      await projectApi.removeProjectMember(projectId.value, member.userId);
      Message.success('成员已移除');
      const result = await projectApi.listProjectMembers(projectId.value, { page: 1, size: 100 });
      members.value = result.items;
    }
  });
}

function openEdit(): void {
  if (!project.value) {
    return;
  }
  editForm.name = project.value.name;
  editForm.description = project.value.description ?? '';
  editOpen.value = true;
}

async function submitEdit(): Promise<boolean> {
  if (!editForm.name.trim()) {
    Message.error('项目名称不能为空');
    return false;
  }
  editSaving.value = true;
  try {
    const updated = await projectApi.updateProject(projectId.value, {
      name: editForm.name.trim(),
      description: editForm.description.trim() || undefined
    });
    project.value = updated;
    Message.success('项目信息已更新');
    return true;
  } catch {
    return false;
  } finally {
    editSaving.value = false;
  }
}

async function syncRepo(repo: Repo): Promise<void> {
  await repoApi.syncRepo(repo.id);
  Message.success(`仓库「${repo.name}」已触发同步`);
  await load();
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

async function saveGate(): Promise<void> {
  gateSaving.value = true;
  try {
    const saved = await gateApi.updateGateConfig({
      name: gateConfig.value?.name || `${project.value?.name ?? '项目'}门禁`,
      projectId: projectId.value,
      blockCritical: gateForm.blockCritical,
      blockHigh: gateForm.blockHigh,
      enableHighWarn: gateForm.enableHighWarn,
      warnMedium: gateForm.warnMedium,
      baselineIgnore: gateForm.baselineIgnore,
      timeoutSeconds: gateForm.timeoutSeconds,
      maxNewCritical: gateForm.maxNewCritical,
      maxNewHigh: gateForm.maxNewHigh
    });
    gateConfig.value = saved;
    Message.success('门禁阈值已保存');
  } finally {
    gateSaving.value = false;
  }
}

async function openBind(): Promise<void> {
  bindOpen.value = true;
  bindRuleSetId.value = project.value?.ruleSetId;
  if (!ruleSets.value.length) {
    try {
      const result = await ruleApi.listRuleSets({ page: 1, size: 100 });
      ruleSets.value = result.items;
    } catch {
      ruleSets.value = [];
    }
  }
}

async function submitBind(): Promise<boolean> {
  if (!bindRuleSetId.value) {
    Message.error('请选择规则集');
    return false;
  }
  binding.value = true;
  try {
    await ruleApi.bindRuleSet(bindRuleSetId.value, {
      projectId: projectId.value,
      ruleIds: ruleSets.value.find((item) => String(item.id) === String(bindRuleSetId.value))?.rules?.map((rule) => rule.id)
    });
    Message.success('规则集已绑定，下一次执行将使用新的规则快照');
    await load();
    return true;
  } catch {
    return false;
  } finally {
    binding.value = false;
  }
}

function openRun(record: TableData): void {
  void router.push(`/tasks/${record.id}`);
}

function chooseBindRuleSet(id: unknown): void {
  bindRuleSetId.value = id as Id;
  bindOpen.value = true;
}

function openRepoRow(record: TableData): void {
  void openBranches(record as unknown as Repo);
}

onMounted(load);
</script>

<template>
  <div class="cs-page">
    <div class="cs-row cs-mb-12">
      <a-button type="text" size="small" @click="router.push('/projects')">
        <template #icon><AppIcon name="back" :size="13" /></template>
        返回项目列表
      </a-button>
      <span class="cs-muted cs-small" style="margin-left: auto">项目 ID：{{ projectId }}</span>
    </div>

    <a-spin :loading="loading" style="width: 100%">
      <EmptyState
        v-if="loadError && !project"
        title="项目加载失败"
        description="请确认项目是否存在，以及当前账号是否具备项目访问权限。"
        action-text="重新加载"
        @action="load"
      />

      <template v-else-if="project">
        <section class="cs-card">
          <div class="cs-card__body">
            <div class="cs-detail-head">
              <div class="cs-project-avatar">{{ project.name.slice(0, 1) }}</div>
              <div style="flex: 1; min-width: 0">
                <div class="cs-row cs-row--wrap" style="gap: 10px">
                  <span class="cs-detail-title">{{ project.name }}</span>
                  <span class="cs-tag cs-tag--outline">{{ project.projectKey }}</span>
                  <StatusTag v-if="project.gateResult" kind="gate" :value="project.gateResult" />
                  <StatusTag v-else kind="plain" label="暂无门禁结论" />
                  <StatusTag
                    kind="plain"
                    :label="project.status === 0 ? '已归档' : '启用中'"
                    :class="project.status === 0 ? 'cs-tag--CLOSED' : 'cs-tag--SUCCESS'"
                  />
                </div>
                <div class="cs-detail-meta">
                  <span>负责人：{{ project.ownerName || '—' }}</span>
                  <span>所属组织：{{ project.orgName || '—' }}</span>
                  <span>规则集：{{ project.ruleSetName || boundRuleSet?.name || '未绑定' }}</span>
                  <span>语言范围：{{ project.languageScope || '全部' }}</span>
                  <span>更新：{{ formatDateTime(project.updatedAt) }}</span>
                </div>
                <div class="cs-muted cs-small cs-mt-8">{{ project.description || '暂无项目描述' }}</div>
              </div>
              <div class="cs-btns">
                <a-button @click="openEdit">编辑项目</a-button>
                <a-button type="primary" @click="router.push('/tasks')">
                  <template #icon><AppIcon name="play" :size="14" /></template>
                  发起扫描
                </a-button>
              </div>
            </div>

            <div class="cs-stat-strip cs-mt-16">
              <div class="cs-stat-strip__item">
                <div class="cs-stat-strip__label">未处理问题</div>
                <div class="cs-stat-strip__value" style="color: var(--cs-danger)">{{ openIssueCount }}</div>
              </div>
              <div class="cs-stat-strip__item">
                <div class="cs-stat-strip__label">问题总数</div>
                <div class="cs-stat-strip__value">{{ totalIssueCount }}</div>
              </div>
              <div class="cs-stat-strip__item">
                <div class="cs-stat-strip__label">仓库数量</div>
                <div class="cs-stat-strip__value">{{ repos.length || project.repoCount || 0 }}</div>
              </div>
              <div class="cs-stat-strip__item">
                <div class="cs-stat-strip__label">项目成员</div>
                <div class="cs-stat-strip__value">{{ members.length || project.memberCount || 0 }}</div>
              </div>
            </div>
          </div>
        </section>

        <div class="cs-tabs cs-mt-16">
          <button
            v-for="item in tabs"
            :key="item.key"
            type="button"
            class="cs-tab"
            :class="{ 'is-active': tab === item.key }"
            @click="switchTab(item.key)"
          >
            {{ item.name }}
          </button>
        </div>

        <div v-if="tab === 'overview'" class="cs-grid cs-grid--2-1">
          <div class="cs-stack">
            <section class="cs-card">
              <div class="cs-card__head"><div class="cs-card__title">项目信息</div></div>
              <div class="cs-card__body">
                <dl class="cs-kv">
                  <dt>项目名称</dt><dd>{{ project.name }}</dd>
                  <dt>项目标识</dt><dd class="cs-mono">{{ project.projectKey }}</dd>
                  <dt>项目负责人</dt><dd>{{ project.ownerName || '—' }}</dd>
                  <dt>所属组织</dt><dd>{{ project.orgName || '—' }}</dd>
                  <dt>绑定规则集</dt><dd>{{ project.ruleSetName || boundRuleSet?.name || '继承全局默认' }}</dd>
                  <dt>语言范围</dt><dd>{{ project.languageScope || '全部语言' }}</dd>
                  <dt>基线执行</dt><dd class="cs-mono">{{ project.baselineRunId || '未设置' }}</dd>
                  <dt>创建时间</dt><dd>{{ formatDateTime(project.createdAt) }}</dd>
                  <dt>更新时间</dt><dd>{{ formatDateTime(project.updatedAt) }}</dd>
                </dl>
              </div>
            </section>

            <section class="cs-card">
              <div class="cs-card__head">
                <div class="cs-card__title">最近执行 <span class="cs-card__sub">最近 5 次</span></div>
                <a-link @click="router.push(`/tasks`)">全部任务</a-link>
              </div>
              <DataTable
                :columns="runColumns"
                :rows="recentRuns"
                :pagination="false"
                empty-title="暂无执行记录"
                empty-description="发起一次扫描后这里会显示执行状态与问题数。"
                @row-click="openRun"
              >
                <template #runNo="{ record }">
                  <span class="cs-mono">{{ record.runNo }}</span>
                </template>
                <template #triggerType="{ record }">{{ triggerLabel(String(record.triggerType || '')) }}</template>
                <template #scanScope="{ record }">{{ scopeLabel(String(record.scanScope || '')) }}</template>
                <template #status="{ record }"><StatusTag kind="run" :value="String(record.status)" /></template>
                <template #issueTotal="{ record }">{{ record.issueTotal ?? 0 }}</template>
                <template #startedAt="{ record }">{{ formatDateTime(String(record.startedAt || '')) }}</template>
              </DataTable>
            </section>
          </div>

          <div class="cs-stack">
            <section class="cs-card">
              <div class="cs-card__head">
                <div class="cs-card__title">门禁阈值摘要</div>
                <a-link @click="switchTab('gate')">调整阈值</a-link>
              </div>
              <div class="cs-card__body">
                <div class="cs-policy">
                  <div class="cs-policy__row"><span>严重问题</span><b>{{ gateForm.blockCritical ? '阻断合入' : '仅告警' }}</b></div>
                  <div class="cs-policy__row"><span>高危问题</span><b>{{ gateForm.blockHigh ? '阻断合入' : '告警' }}</b></div>
                  <div class="cs-policy__row"><span>高危转告警</span><b>{{ gateForm.enableHighWarn ? '已开启' : '已关闭' }}</b></div>
                  <div class="cs-policy__row"><span>中危问题</span><b>{{ gateForm.warnMedium ? '输出告警' : '忽略' }}</b></div>
                  <div class="cs-policy__row"><span>基线问题</span><b>{{ gateForm.baselineIgnore ? '不计入候选集' : '计入候选集' }}</b></div>
                  <div class="cs-policy__row"><span>判定超时</span><b>{{ gateForm.timeoutSeconds }} 秒</b></div>
                </div>
                <div class="cs-notice cs-mt-12">
                  <AppIcon name="info" :size="14" />
                  <span>基线问题默认不参与门禁；豁免生效期内的问题不进入候选集，到期自动恢复。</span>
                </div>
              </div>
            </section>

            <section class="cs-card">
              <div class="cs-card__head"><div class="cs-card__title">规则集生效说明</div></div>
              <div class="cs-card__body">
                <div class="cs-policy">
                  <div class="cs-policy__row"><span>生效范围</span><b>本项目全部仓库与分支</b></div>
                  <div class="cs-policy__row"><span>快照策略</span><b>每次执行保存规则快照</b></div>
                  <div class="cs-policy__row"><span>项目覆盖</span><b>项目级参数优先</b></div>
                  <div class="cs-policy__row"><span>变更留痕</span><b>绑定与解绑写入审计</b></div>
                </div>
              </div>
            </section>
          </div>
        </div>

        <div v-else-if="tab === 'repos'" class="cs-table-card">
          <div class="cs-table-toolbar">
            <div class="cs-table-toolbar__meta">共 <b>{{ repos.length }}</b> 个仓库</div>
            <a-button type="primary" size="small" @click="router.push('/repos')">
              <template #icon><AppIcon name="plus" :size="12" /></template>
              接入仓库
            </a-button>
          </div>
          <DataTable
            :columns="repoColumns"
            :rows="repos"
            :pagination="false"
            empty-title="暂无仓库"
            empty-description="前往「仓库接入」为本项目添加代码仓库。"
            empty-action-text="去接入仓库"
            @row-click="openRepoRow"
            @empty-action="router.push('/repos')"
          >
            <template #name="{ record }"><b>{{ record.name }}</b></template>
            <template #repoUrl="{ record }">
              <span class="cs-mono cs-ellipsis" :title="String(record.repoUrl)">{{ record.repoUrl }}</span>
            </template>
            <template #defaultBranch="{ record }"><span class="cs-mono">{{ record.defaultBranch || '—' }}</span></template>
            <template #language="{ record }">{{ record.language || '—' }}</template>
            <template #syncStatus="{ record }">
              <StatusTag
                kind="plain"
                :label="record.syncStatus === 'FAILED' ? '同步失败' : record.syncStatus === 'SYNCING' ? '同步中' : '正常'"
                :class="record.syncStatus === 'FAILED' ? 'cs-tag--BLOCK' : record.syncStatus === 'SYNCING' ? 'cs-tag--RUNNING' : 'cs-tag--SUCCESS'"
              />
            </template>
            <template #lastSyncAt="{ record }">{{ formatDateTime(String(record.lastSyncAt || '')) }}</template>
            <template #actions="{ record }">
              <a-button size="mini" @click.stop="syncRepo(record as unknown as Repo)">同步</a-button>
              <a-button size="mini" @click.stop="openBranches(record as unknown as Repo)">分支</a-button>
            </template>
          </DataTable>
        </div>

        <div v-else-if="tab === 'members'" class="cs-table-card">
          <div class="cs-table-toolbar">
            <div class="cs-table-toolbar__meta">共 <b>{{ members.length }}</b> 名成员</div>
            <a-button type="primary" size="small" @click="openMember">
              <template #icon><AppIcon name="plus" :size="12" /></template>
              添加成员
            </a-button>
          </div>
          <DataTable
            :columns="memberColumns"
            :rows="members"
            :pagination="false"
            empty-title="暂无项目成员"
            empty-description="添加成员后，研发人员可查看与处理本项目问题。"
            empty-action-text="添加成员"
            @empty-action="openMember"
          >
            <template #displayName="{ record }"><b>{{ record.displayName }}</b></template>
            <template #username="{ record }"><span class="cs-mono">{{ record.username || '—' }}</span></template>
            <template #roleCode="{ record }"><StatusTag kind="role" :value="String(record.roleCode || '')" /></template>
            <template #orgName="{ record }">{{ record.orgName || '—' }}</template>
            <template #joinedAt="{ record }">{{ formatDateTime(String(record.joinedAt || '')) }}</template>
            <template #actions="{ record }">
              <a-button size="mini" status="danger" @click.stop="removeMember(record as unknown as ProjectMember)">移除</a-button>
            </template>
          </DataTable>
        </div>

        <div v-else-if="tab === 'gate'" class="cs-grid cs-grid--2-1">
          <section class="cs-card">
            <div class="cs-card__head">
              <div class="cs-card__title">门禁阈值配置 <span class="cs-card__sub">{{ project.name }}</span></div>
              <span class="cs-tag cs-tag--soft">{{ gateConfig?.name || '项目门禁' }}</span>
            </div>
            <div class="cs-card__body">
              <div class="cs-form-grid">
                <div class="cs-field">
                  <label>严重问题处置</label>
                  <a-select v-model="gateForm.blockCritical">
                    <a-option :value="1">阻断（BLOCK）</a-option>
                    <a-option :value="0">仅告警（WARN）</a-option>
                  </a-select>
                </div>
                <div class="cs-field">
                  <label>高危问题处置</label>
                  <a-select v-model="gateForm.blockHigh">
                    <a-option :value="1">阻断（BLOCK）</a-option>
                    <a-option :value="0">仅告警（WARN）</a-option>
                  </a-select>
                </div>
                <div class="cs-field">
                  <label>中危问题处置</label>
                  <a-select v-model="gateForm.warnMedium">
                    <a-option :value="1">告警并记录</a-option>
                    <a-option :value="0">忽略</a-option>
                  </a-select>
                </div>
                <div class="cs-field">
                  <label>判定超时（秒）</label>
                  <a-input-number v-model="gateForm.timeoutSeconds" :min="30" :max="600" :step="10" />
                </div>
                <div class="cs-field">
                  <label>允许新增严重问题</label>
                  <a-input-number v-model="gateForm.maxNewCritical" :min="0" :max="9999" />
                </div>
                <div class="cs-field">
                  <label>允许新增高危问题</label>
                  <a-input-number v-model="gateForm.maxNewHigh" :min="0" :max="9999" />
                </div>
              </div>

              <div class="cs-mt-16" style="display: flex; flex-direction: column; gap: 12px">
                <div class="cs-row cs-row--between">
                  <span>高危问题转为告警（灰度期）</span>
                  <a-switch v-model="gateForm.enableHighWarn" :checked-value="1" :unchecked-value="0" />
                </div>
                <div class="cs-row cs-row--between">
                  <span>将基线问题计入候选集</span>
                  <a-switch v-model="gateForm.baselineIgnore" :checked-value="1" :unchecked-value="0" />
                </div>
              </div>

              <div class="cs-btns cs-mt-16">
                <a-button type="primary" :loading="gateSaving" @click="saveGate">保存阈值</a-button>
                <a-button @click="router.push('/gate')">前往门禁判定</a-button>
              </div>
            </div>
          </section>

          <section class="cs-card">
            <div class="cs-card__head"><div class="cs-card__title">判定规则说明</div></div>
            <div class="cs-card__body">
              <div class="cs-policy">
                <div class="cs-policy__row"><span>候选集</span><b>非基线、无生效豁免、非误报</b></div>
                <div class="cs-policy__row"><span>严重</span><b>立即阻断</b></div>
                <div class="cs-policy__row"><span>高危</span><b>阻断，可申请豁免</b></div>
                <div class="cs-policy__row"><span>中危</span><b>告警并记录</b></div>
                <div class="cs-policy__row"><span>超时</span><b>超过阈值返回 NOT_READY</b></div>
                <div class="cs-policy__row"><span>豁免</span><b>不改变状态，到期自动恢复</b></div>
              </div>
              <div class="cs-notice cs-mt-12">
                <AppIcon name="info" :size="14" />
                <span>当前严重问题策略：{{ gateBlocking ? '阻断' : '告警' }}；阈值修改写入审计日志。</span>
              </div>
            </div>
          </section>
        </div>

        <div v-else-if="tab === 'ruleset'" class="cs-grid cs-grid--2-1">
          <section class="cs-card">
            <div class="cs-card__head">
              <div class="cs-card__title">已绑定规则集</div>
              <a-button size="small" type="primary" @click="openBind">更换规则集</a-button>
            </div>
            <div class="cs-card__body">
              <div v-if="boundRuleSet || project.ruleSetName" class="cs-detail-head">
                <span class="cs-kpi__icon" style="width: 44px; height: 44px; border-radius: 10px; color: var(--cs-primary); background: var(--cs-primary-bg)">
                  <AppIcon name="rule" :size="22" />
                </span>
                <div style="flex: 1; min-width: 0">
                  <div class="cs-row" style="font-size: 15px; font-weight: 600">
                    {{ boundRuleSet?.name || project.ruleSetName }}
                    <span class="cs-tag cs-tag--soft">{{ boundRuleSet?.version || '默认' }}</span>
                  </div>
                  <div class="cs-muted cs-small cs-mt-8">{{ boundRuleSet?.description || '项目当前使用该规则集执行扫描与门禁判定。' }}</div>
                  <dl class="cs-kv cs-mt-12">
                    <dt>规则数量</dt><dd>{{ boundRuleSet?.ruleCount ?? boundRuleSet?.rules?.length ?? '—' }} 条</dd>
                    <dt>维护人</dt><dd>{{ boundRuleSet?.ownerName || '—' }}</dd>
                    <dt>最近更新</dt><dd>{{ formatDateTime(boundRuleSet?.updatedAt) }}</dd>
                    <dt>规则集 ID</dt><dd class="cs-mono">{{ boundRuleSet?.id ?? project.ruleSetId ?? '—' }}</dd>
                  </dl>
                </div>
              </div>
              <EmptyState
                v-else
                title="尚未绑定规则集"
                description="未绑定项目将继承全局默认规则集，建议按业务线显式绑定。"
                action-text="立即绑定"
                @action="openBind"
              />
            </div>
          </section>

          <section class="cs-card">
            <div class="cs-card__head"><div class="cs-card__title">规则集生效说明</div></div>
            <div class="cs-card__body">
              <div class="cs-policy">
                <div class="cs-policy__row"><span>生效范围</span><b>本项目全部仓库与分支</b></div>
                <div class="cs-policy__row"><span>快照策略</span><b>每次执行保存规则快照</b></div>
                <div class="cs-policy__row"><span>参数覆盖</span><b>项目级覆盖优先</b></div>
                <div class="cs-policy__row"><span>变更留痕</span><b>绑定与解绑写入审计</b></div>
              </div>
            </div>
          </section>

          <section class="cs-card" style="grid-column: 1 / -1">
            <div class="cs-card__head"><div class="cs-card__title">可选规则集</div></div>
            <DataTable
              :columns="ruleSetColumns"
              :rows="ruleSets"
              :pagination="false"
              empty-title="暂无规则集"
              empty-description="请先在规则中心配置规则集。"
            >
              <template #name="{ record }">
                <b>{{ record.name }}</b>
                <span v-if="String(record.id) === String(project.ruleSetId)" class="cs-tag cs-tag--soft" style="margin-left: 8px">已绑定</span>
              </template>
              <template #version="{ record }"><span class="cs-mono">{{ record.version || '—' }}</span></template>
              <template #ruleCount="{ record }">{{ record.ruleCount ?? record.rules?.length ?? '—' }}</template>
              <template #ownerName="{ record }">{{ record.ownerName || '—' }}</template>
              <template #actions="{ record }">
                <a-button
                  size="mini"
                  :disabled="String(record.id) === String(project.ruleSetId)"
                  @click="chooseBindRuleSet(record.id)"
                >
                  绑定
                </a-button>
              </template>
            </DataTable>
          </section>
        </div>
      </template>
    </a-spin>

    <a-modal
      v-model:visible="memberOpen"
      title="添加项目成员"
      :width="460"
      :on-before-ok="submitMember"
      :ok-loading="memberSaving"
      ok-text="添加"
    >
      <div class="cs-stack" style="gap: 14px">
        <div class="cs-field">
          <label>用户<span class="req">*</span></label>
          <a-select v-model="memberForm.userId" placeholder="选择用户" allow-search>
            <a-option v-for="user in userOptions" :key="user.id" :value="user.id">
              {{ user.displayName }}（{{ user.username }}）
            </a-option>
          </a-select>
        </div>
        <div class="cs-field">
          <label>角色</label>
          <a-select v-model="memberForm.roleCode">
            <a-option v-for="role in ROLE_OPTIONS.filter((item) => item.value !== 'SYS_ADMIN')" :key="role.value" :value="role.value">
              {{ role.label }}
            </a-option>
          </a-select>
        </div>
        <div class="cs-notice">
          <AppIcon name="info" :size="14" />
          <span>成员数据范围由角色与项目成员关系共同决定；项目负责人可管理成员与门禁。</span>
        </div>
      </div>
    </a-modal>

    <a-modal
      v-model:visible="editOpen"
      title="编辑项目"
      :width="520"
      :on-before-ok="submitEdit"
      :ok-loading="editSaving"
      ok-text="保存"
    >
      <div class="cs-stack" style="gap: 14px">
        <div class="cs-field">
          <label>项目名称<span class="req">*</span></label>
          <a-input v-model="editForm.name" />
        </div>
        <div class="cs-field">
          <label>项目描述</label>
          <a-textarea v-model="editForm.description" :max-length="300" show-word-limit />
        </div>
        <div class="cs-muted cs-small">项目标识与创建时间不可修改。</div>
      </div>
    </a-modal>

    <a-modal v-model:visible="branchOpen" title="仓库分支" :width="520" :footer="false">
      <a-spin :loading="branchLoading" style="width: 100%">
        <div class="cs-muted cs-small cs-mb-12">{{ branchRepo?.name }} · 默认分支 {{ branchRepo?.defaultBranch || '—' }}</div>
        <div v-if="branches.length" class="cs-check-list">
          <div v-for="branch in branches" :key="branch.name" class="cs-check-item">
            <span class="cs-check-item__ico">
              <AppIcon name="branch" :size="11" />
            </span>
            <span class="cs-mono">{{ branch.name }}</span>
            <span v-if="branch.isDefault" class="cs-tag cs-tag--soft cs-tag--sm">默认</span>
            <span class="cs-check-item__meta">{{ branch.commit?.slice(0, 8) || '' }}</span>
          </div>
        </div>
        <EmptyState v-else title="暂无分支" description="点击仓库操作中的「分支」从远端同步分支列表。" />
      </a-spin>
    </a-modal>

    <a-modal
      v-model:visible="bindOpen"
      title="绑定规则集"
      :width="480"
      :on-before-ok="submitBind"
      :ok-loading="binding"
      ok-text="绑定"
    >
      <div class="cs-field">
        <label>选择规则集<span class="req">*</span></label>
        <a-select v-model="bindRuleSetId" placeholder="选择规则集" allow-search>
          <a-option v-for="set in ruleSets" :key="set.id" :value="set.id">
            {{ set.name }} {{ set.version || '' }}
          </a-option>
        </a-select>
      </div>
      <div class="cs-notice cs-mt-16">
        <AppIcon name="info" :size="14" />
        <span>绑定后仅影响后续执行；历史执行保留原规则快照，结论不随规则更新而改写。</span>
      </div>
    </a-modal>
  </div>
</template>
