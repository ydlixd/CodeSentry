<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { Message } from '@arco-design/web-vue';
import AppIcon from '@/components/AppIcon.vue';
import * as ruleApi from '@/api/rules';
import type { Rule, RuleSet } from '@/api/types';
import { CATEGORY_OPTIONS, hasCategory, severityLabel } from '@/utils/enums';

/** 规则集：左侧规则集树 + 右侧规则启用与参数覆盖，版式对齐 prototype 第 13 页。 */
const ruleSets = ref<RuleSet[]>([]);
const rules = ref<Rule[]>([]);
const selectedSetId = ref('');
/** 右侧是否只显示当前规则集包含的规则（默认是，符合“选中规则集看其规则”的直觉）。 */
const onlySetRules = ref(true);
const search = ref('');
const selected = reactive<Record<string, boolean>>({});
const params = reactive<Record<string, string>>({});

const groups = [
  { key: 'builtin', name: '内置基线' },
  { key: 'custom', name: '项目自定义' },
  { key: 'imported', name: '导入包' }
];

const selectedSet = computed(() => ruleSets.value.find((item) => String(item.id) === selectedSetId.value) ?? null);

const treeGroups = computed(() =>
  groups.map((group) => ({
    ...group,
    sets: ruleSets.value.filter((item) => groupOf(item) === group.key)
  }))
);

const selectedCount = computed(() => Object.values(selected).filter(Boolean).length);

/** 右侧可选规则：默认只展示当前规则集内的规则，关闭开关则展示规则库全部。 */
const catalogRules = computed(() => {
  if (!onlySetRules.value) {
    return rules.value;
  }
  const bound = selectedSet.value?.rules;
  if (!bound || !bound.length) {
    return rules.value;
  }
  const ids = new Set(bound.map((rule) => String(rule.id)));
  return rules.value.filter((rule) => ids.has(String(rule.id)));
});

const filteredGroups = computed(() => {
  const keyword = search.value.trim().toLowerCase();
  return CATEGORY_OPTIONS.map((category) => {
    const list = catalogRules.value.filter((rule) => {
      if (!hasCategory(rule, category.value)) {
        return false;
      }
      if (keyword && !`${rule.ruleId ?? ''}${rule.name}`.toLowerCase().includes(keyword)) {
        return false;
      }
      return true;
    });
    return { ...category, rules: list, selected: list.filter((rule) => selected[String(rule.id)]).length };
  }).filter((group) => group.rules.length);
});

function groupOf(item: RuleSet): string {
  // 系统预置（含行业基线）统一归入「内置基线」；scope=SYSTEM 由后端下发
  const scope = String(item.scope ?? '').toUpperCase();
  const code = String(item.code ?? '').toUpperCase();
  if (item.builtin || scope === 'SYSTEM' || code.startsWith('RS-INDUSTRY-')
      || code === 'RS-DEFAULT-ALL' || code === 'RS-QUALITY-BASE' || code === 'RS-CWE-TOP25') {
    return 'builtin';
  }
  if ((item.name || '').includes('导入')) {
    return 'imported';
  }
  return 'custom';
}

function selectSet(set: RuleSet): void {
  selectedSetId.value = String(set.id);
  Object.keys(selected).forEach((key) => {
    delete selected[key];
  });
  const ids = new Set((set.rules ?? []).map((rule) => String(rule.id)));
  rules.value.forEach((rule) => {
    selected[String(rule.id)] = ids.size ? ids.has(String(rule.id)) : Boolean(set.builtin);
  });
}

function toggleGroup(category: string, checked: boolean): void {
  rules.value
    .filter((rule) => hasCategory(rule, category))
    .forEach((rule) => {
      selected[String(rule.id)] = checked;
    });
}

function selectAll(): void {
  const allSelected = rules.value.every((rule) => selected[String(rule.id)]);
  rules.value.forEach((rule) => {
    selected[String(rule.id)] = !allSelected;
  });
}

/** 规则库超过接口单页上限（200）时分页拉取全部规则，避免规则集里看不到 200 条之后的规则。 */
async function listAllRules(): Promise<Rule[]> {
  const first = await ruleApi.listRules({ page: 1, size: 200 });
  const all: Rule[] = [...(first.items ?? [])];
  const total = first.total ?? all.length;
  const pages = Math.ceil(total / 200);
  for (let page = 2; page <= pages; page += 1) {
    const next = await ruleApi.listRules({ page, size: 200 });
    all.push(...(next.items ?? []));
  }
  return all;
}

async function load(): Promise<void> {
  const [setResult, ruleResult] = await Promise.allSettled([
    ruleApi.listRuleSets({ page: 1, size: 100 }),
    listAllRules()
  ]);
  if (ruleResult.status === 'fulfilled') {
    rules.value = ruleResult.value ?? [];
    rules.value.forEach((rule) => {
      params[String(rule.id)] = rule.defaultParams || '';
    });
  }
  if (setResult.status === 'fulfilled') {
    ruleSets.value = setResult.value.items ?? [];
  }
  if (!ruleSets.value.length) {
    ruleSets.value = [
      {
        id: 'default',
        name: '默认规则集',
        version: 'v1.0',
        description: '内置基线规则的默认启用组合',
        builtin: 1,
        ownerName: '系统管理员',
        rules: rules.value
      }
    ];
  }
  if (!selectedSetId.value && ruleSets.value.length) {
    selectSet(ruleSets.value[0]);
  }
}

function save(): void {
  Message.success(`规则集 ${selectedSet.value?.name ?? ''} 已保存（演示）`);
}

onMounted(load);
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1>规则集</h1>
        <div class="page-head__desc">规则集是面向项目或业务线的规则启用组合与参数覆盖；保存后生成新版本快照</div>
      </div>
      <div class="page-head__actions">
        <button class="btn" type="button" @click="Message.info('试运行完成（演示）')">
          <AppIcon name="play" :size="14" />
          试运行
        </button>
        <button class="btn btn--primary" type="button" @click="save">保存规则集</button>
      </div>
    </div>

    <div class="split">
      <section class="card">
        <div class="card__head">
          <div class="card__title">规则集</div>
          <button class="btn btn--text btn--sm" type="button" @click="Message.info('新建规则集（演示）')">新建</button>
        </div>
        <div class="card__body card__body--tight">
          <div class="tree">
            <div v-for="group in treeGroups" :key="group.key" class="tree__group">
              <div class="tree__group-head is-open">
                <AppIcon name="folder" :size="14" />
                <span>{{ group.name }}</span>
                <span class="tree__meta">{{ group.sets.length }}</span>
              </div>
              <div class="tree__children">
                <div
                  v-for="set in group.sets"
                  :key="String(set.id)"
                  class="tree__item"
                  :class="{ 'is-active': String(set.id) === selectedSetId }"
                  @click="selectSet(set)"
                >
                  <AppIcon name="rule" :size="13" />
                  <span class="ellipsis" :title="set.name">{{ set.name }}</span>
                  <span class="tree__meta">{{ set.ruleCount ?? set.rules?.length ?? 0 }}</span>
                </div>
              </div>
            </div>
          </div>
        </div>
      </section>

      <section class="card">
        <div class="card__head">
          <div>
            <div class="card__title">
              {{ selectedSet?.name || '规则集' }}
              <span class="tag tag--soft">{{ selectedSet?.version || 'v1.0' }}</span>
            </div>
            <div class="card__sub" style="margin-top: 4px">
              {{ selectedSet?.description || '规则启用组合与参数覆盖' }} · 维护人 {{ selectedSet?.ownerName || '系统管理员' }}
            </div>
          </div>
          <div class="row">
            <input v-model="search" class="input" style="width: 190px" placeholder="搜索规则 ID / 名称" />
            <button class="btn btn--sm" type="button" @click="selectAll">全选当前</button>
            <label class="small muted" style="display: inline-flex; align-items: center; gap: 6px; cursor: pointer">
              <input v-model="onlySetRules" type="checkbox" />
              只看本规则集
            </label>
          </div>
        </div>
        <div class="card__body">
          <div class="row row--between mb-12">
            <span class="small muted">已选 <b class="num">{{ selectedCount }}</b> 条规则 · 本规则集 {{ catalogRules.length }} 条 / 规则库共 {{ rules.length }} 条</span>
            <span class="small muted">保存后对绑定项目下次执行生效</span>
          </div>

          <div v-for="group in filteredGroups" :key="group.value" class="mb-12">
            <div class="group-head">
              <span>▾</span>
              <span>{{ group.label }}（{{ group.value }}）</span>
              <span class="muted small" style="margin-left: auto">已选 {{ group.selected }}/{{ group.rules.length }}</span>
              <button class="btn btn--text btn--sm" type="button" @click="toggleGroup(group.value, group.selected < group.rules.length)">
                {{ group.selected < group.rules.length ? '全选' : '清空' }}
              </button>
            </div>
            <div class="group-body">
              <div v-for="rule in group.rules" :key="String(rule.id)" class="rule-row">
                <input v-model="selected[String(rule.id)]" class="checkbox" type="checkbox" />
                <div style="min-width: 0">
                  <div class="rule-row__id">{{ rule.ruleId || rule.id }}</div>
                  <div class="rule-row__name" :title="rule.name">{{ rule.name }}</div>
                </div>
                <div>
                  <span class="tag" :class="`tag--${rule.severity}`">
                    <i class="tag__dot" />{{ severityLabel(rule.severity) }}
                  </span>
                </div>
                <input v-model="params[String(rule.id)]" class="input" type="text" title="参数覆盖" />
                <div class="small muted" style="text-align: right">命中 {{ rule.hits ?? 0 }} 次</div>
              </div>
            </div>
          </div>

          <div v-if="!filteredGroups.length" class="small muted" style="padding: 20px 0; text-align: center">
            没有匹配的规则，请调整搜索关键词。
          </div>
        </div>
      </section>
    </div>
  </div>
</template>
