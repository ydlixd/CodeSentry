<script setup lang="ts">
import { computed } from 'vue';
import type { TableColumnData, TableData } from '@arco-design/web-vue';
import EmptyState from './EmptyState.vue';

/**
 * 分页表格封装：统一分页、排序、加载、空态与行点击。
 * 列定义沿用 Arco TableColumnData，自定义单元格通过同名插槽透传。
 */
const props = withDefaults(
  defineProps<{
    columns: TableColumnData[];
    rows: readonly unknown[];
    loading?: boolean;
    total?: number;
    page?: number;
    pageSize?: number;
    rowKey?: string;
    pagination?: boolean;
    scrollX?: number;
    scrollY?: number;
    emptyTitle?: string;
    emptyDescription?: string;
    emptyActionText?: string;
    selectable?: boolean;
    selectedKeys?: (string | number)[];
  }>(),
  {
    loading: false,
    total: -1,
    page: 1,
    pageSize: 10,
    rowKey: 'id',
    pagination: true,
    scrollX: 0,
    scrollY: 0,
    emptyTitle: '暂无数据',
    emptyDescription: '当前条件下没有可展示的记录。',
    emptyActionText: '',
    selectable: false,
    selectedKeys: () => []
  }
);

const emit = defineEmits<{
  'page-change': [page: number];
  'page-size-change': [size: number];
  'sort-change': [dataIndex: string, direction: 'ascend' | 'descend'];
  'row-click': [record: TableData];
  'selection-change': [keys: (string | number)[]];
  'update:selected-keys': [keys: (string | number)[]];
  'empty-action': [];
}>();

const tableData = computed<TableData[]>(() => props.rows.map((row) => row as TableData));

const paginationConfig = computed(() => {
  if (!props.pagination) {
    return false;
  }
  return {
    current: props.page,
    pageSize: props.pageSize,
    total: props.total >= 0 ? props.total : props.rows.length,
    showTotal: true,
    showPageSize: true,
    pageSizeOptions: [10, 20, 50, 100],
    size: 'small' as const
  };
});

const scroll = computed(() => {
  if (!props.scrollX && !props.scrollY) {
    return undefined;
  }
  return {
    x: props.scrollX || undefined,
    y: props.scrollY || undefined
  };
});

const rowSelection = computed(() => {
  if (!props.selectable) {
    return undefined;
  }
  return {
    type: 'checkbox' as const,
    selectedRowKeys: props.selectedKeys,
    showCheckedAll: true,
    width: 36
  };
});
</script>

<template>
  <a-table
    class="cs-table"
    :columns="columns"
    :data="tableData"
    :loading="loading"
    :pagination="paginationConfig"
    :row-key="rowKey"
    :bordered="false"
    :scroll="scroll"
    :stripe="false"
    :row-selection="rowSelection"
    @page-change="(page: number) => emit('page-change', page)"
    @page-size-change="(size: number) => emit('page-size-change', size)"
    @sorter-change="(dataIndex: string, direction: 'ascend' | 'descend') => emit('sort-change', dataIndex, direction)"
    @selection-change="
      (keys: (string | number)[]) => {
        emit('selection-change', keys);
        emit('update:selected-keys', keys);
      }
    "
    @row-click="(record: TableData) => emit('row-click', record)"
  >
    <template #empty>
      <EmptyState
        :title="emptyTitle"
        :description="emptyDescription"
        :action-text="emptyActionText"
        @action="emit('empty-action')"
      />
    </template>
    <template v-for="(_, name) in $slots" #[name]="slotProps">
      <slot :name="name" v-bind="slotProps ?? {}" />
    </template>
  </a-table>
</template>
