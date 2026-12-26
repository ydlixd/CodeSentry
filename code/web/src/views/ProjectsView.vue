<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { Message } from '@arco-design/web-vue';
import type { TableColumnData, TableData } from '@arco-design/web-vue';
import PageHeader from '@/components/PageHeader.vue';
import FilterBar from '@/components/FilterBar.vue';
import DataTable from '@/components/DataTable.vue';
import StatusTag from '@/components/StatusTag.vue';
import AppIcon from '@/components/AppIcon.vue';
import * as projectApi from '@/api/projects';
import * as userApi from '@/api/users';
import type { Id, Project, User } from '@/api/types';
import { formatDateTime } from '@/utils/format';

const router = useRouter();

const keyword = ref('');
const status = ref('');
const page = ref(1);
const size = ref(20);
const total = ref(0);
const rows = ref<Project[]>([]);
const loading = ref(false);
const loadFailed = ref(false);
const sortBy = ref('updatedAt');
const sortOrder = ref<'ascend' | 'descend'>('descend');

const createOpen = ref(false);
const creating = ref(false);
const users = ref<User[]>([]);
const form = reactive({
  projectKey: '',
  name: '',
  description: '',
  ownerId: undefined as Id | undefined,
  status: 1
});

const columns: TableColumnData[] = [
  { title: '项目名', dataIndex: 'name', width: 220, slotName: 'name' },
  { title: '项目标识', dataIndex: 'projectKey', width: 120, slotName: 'projectKey' },
  { title: '负责人', dataIndex: 'ownerName', width: 110, slotName: 'ownerName' },
  { title: '仓库数', dataIndex: 'repoCount', width: 84, align: 'right', slotName: 'repoCount' },
  { title: '未处理问题', dataIndex: 'openIssueCount', width: 104, align: 'right', slotName: 'openIssueCount' },
  { title: '最近门禁', dataIndex: 'gateResult', width: 100, slotName: 'gateResult' },
  { title: '更新时间', dataIndex: 'updatedAt', width: 156, sortable: { sortDirections: ['ascend', 'descend'] }, slotName: 'updatedAt' },
  { title: '操作', width: 76, align: 'right', slotName: 'actions' }
];

async function load(): Promise<void> {
  loading.value = true;
  try {
    const result = await projectApi.listProjects({
      page: page.value,
      size: size.value,
      keyword: keyword.value.trim() || undefined,
      status: status.value === '' ? undefined : Number(status.value),
      sortBy: sortBy.value,
      sortOrder: sortOrder.value === 'ascend' ? 'asc' : 'desc'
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
  status.value = '';
  page.value = 1;
  void load();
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

function handleSortChange(dataIndex: string, direction: 'ascend' | 'descend'): void {
  sortBy.value = dataIndex;
  sortOrder.value = direction;
  page.value = 1;
  void load();
}

function openProject(project: Project): void {
  void router.push(`/projects/${project.id}`);
}

function handleRowClick(record: TableData): void {
  openProject(record as unknown as Project);
}

async function openCreate(): Promise<void> {
  createOpen.value = true;
  form.projectKey = '';
  form.name = '';
  form.description = '';
  form.ownerId = undefined;
  form.status = 1;
  if (!users.value.length) {
    try {
      const result = await userApi.listUsers({ page: 1, size: 100 });
      users.value = result.items;
    } catch {
      users.value = [];
    }
  }
}

async function submitCreate(): Promise<boolean> {
  if (!form.projectKey.trim() || !form.name.trim()) {
    Message.error('请填写项目标识与项目名称');
    return false;
  }
  if (!/^[a-z0-9-]+$/.test(form.projectKey.trim())) {
    Message.error('项目标识仅支持小写字母、数字与中划线');
    return false;
  }
  creating.value = true;
  try {
    const created = await projectApi.createProject({
      projectKey: form.projectKey.trim(),
      name: form.name.trim(),
      description: form.description.trim() || undefined,
      ownerId: form.ownerId,
      status: form.status
    });
    Message.success(`项目「${created.name}」创建成功`);
    page.value = 1;
    await load();
    return true;
  } catch {
    return false;
  } finally {
    creating.value = false;
  }
}

onMounted(load);
</script>

<template>
  <div class="cs-page">
    <PageHeader
      title="项目列表"
      :description="`共 ${total} 个项目；项目是仓库、规则集与门禁阈值的最小管理单元`"
    >
      <template #actions>
        <a-button @click="load">
          <template #icon><AppIcon name="sync" :size="14" /></template>
          刷新
        </a-button>
        <a-button type="primary" @click="openCreate">
          <template #icon><AppIcon name="plus" :size="14" /></template>
          新建项目
        </a-button>
      </template>
    </PageHeader>

    <FilterBar>
      <div class="cs-field cs-field--grow">
        <label>关键词</label>
        <a-input v-model="keyword" placeholder="项目名 / 项目标识 / 描述" allow-clear @press-enter="search" />
      </div>
      <div class="cs-field">
        <label>状态</label>
        <a-select v-model="status" placeholder="全部状态" allow-clear>
          <a-option value="">全部状态</a-option>
          <a-option value="1">启用</a-option>
          <a-option value="0">归档</a-option>
        </a-select>
      </div>
      <template #actions>
        <a-button @click="reset">重置</a-button>
        <a-button type="primary" @click="search">查询</a-button>
      </template>
    </FilterBar>

    <div class="cs-table-card">
      <div class="cs-table-toolbar">
        <div class="cs-table-toolbar__meta">筛选结果 <b>{{ total }}</b> 个项目</div>
        <span class="cs-small cs-muted">最近门禁按最近一次判定展示</span>
      </div>
      <DataTable
        :columns="columns"
        :rows="rows"
        :loading="loading"
        :total="total"
        :page="page"
        :page-size="size"
        empty-title="暂无项目"
        :empty-description="loadFailed ? '项目接口加载失败，请确认后端服务与登录状态。' : '还没有项目，点击右上角新建项目开始接入。'"
        :empty-action-text="loadFailed ? '重新加载' : '新建项目'"
        @page-change="handlePageChange"
        @page-size-change="handlePageSizeChange"
        @sort-change="handleSortChange"
        @row-click="handleRowClick"
        @empty-action="loadFailed ? load() : openCreate()"
      >
        <template #name="{ record }">
          <div class="cs-project-cell">
            <span class="cs-project-cell__avatar">{{ String(record.name || '?').slice(0, 1) }}</span>
            <span class="cs-project-cell__text">
              <b>{{ record.name }}</b>
              <span>{{ record.description || '暂无描述' }}</span>
            </span>
          </div>
        </template>
        <template #projectKey="{ record }">
          <span class="cs-mono">{{ record.projectKey }}</span>
        </template>
        <template #ownerName="{ record }">
          {{ record.ownerName || '—' }}
        </template>
        <template #repoCount="{ record }">
          {{ record.repoCount ?? 0 }}
        </template>
        <template #openIssueCount="{ record }">
          <b :style="{ color: Number(record.openIssueCount ?? 0) > 0 ? 'var(--cs-danger)' : 'var(--cs-success)' }">
            {{ record.openIssueCount ?? 0 }}
          </b>
        </template>
        <template #gateResult="{ record }">
          <StatusTag v-if="record.gateResult" kind="gate" :value="String(record.gateResult)" />
          <span v-else class="cs-muted">未判定</span>
        </template>
        <template #updatedAt="{ record }">
          {{ formatDateTime(String(record.updatedAt || '')) }}
        </template>
        <template #actions="{ record }">
          <a-button size="mini" @click.stop="openProject(record as unknown as Project)">进入</a-button>
        </template>
      </DataTable>
    </div>

    <a-modal
      v-model:visible="createOpen"
      title="新建项目"
      :width="560"
      :mask-closable="false"
      :on-before-ok="submitCreate"
      :ok-loading="creating"
      ok-text="创建项目"
    >
      <div class="cs-form-grid">
        <div class="cs-field">
          <label>项目标识<span class="req">*</span></label>
          <a-input v-model="form.projectKey" placeholder="如 payment-core（小写字母/数字/中划线）" />
          <span class="cs-form-note">创建后不可修改，用于问题编号前缀。</span>
        </div>
        <div class="cs-field">
          <label>项目名称<span class="req">*</span></label>
          <a-input v-model="form.name" placeholder="如 支付中台" />
        </div>
        <div class="cs-field">
          <label>项目负责人</label>
          <a-select v-model="form.ownerId" placeholder="选择负责人" allow-clear allow-search>
            <a-option v-for="user in users" :key="user.id" :value="user.id">
              {{ user.displayName }}（{{ user.username }}）
            </a-option>
          </a-select>
        </div>
        <div class="cs-field">
          <label>状态</label>
          <a-select v-model="form.status">
            <a-option :value="1">启用</a-option>
            <a-option :value="0">归档</a-option>
          </a-select>
        </div>
        <div class="cs-field span-2">
          <label>项目描述</label>
          <a-textarea v-model="form.description" :max-length="300" show-word-limit placeholder="说明业务范围、质量目标与门禁要求" />
        </div>
      </div>
    </a-modal>
  </div>
</template>
