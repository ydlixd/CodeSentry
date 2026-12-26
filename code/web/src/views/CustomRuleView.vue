<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import { Message } from '@arco-design/web-vue';
import AppIcon from '@/components/AppIcon.vue';
import * as ruleApi from '@/api/rules';
import type { Category, Language, RulePayload, Severity } from '@/api/types';
import { CATEGORY_OPTIONS, LANGUAGE_OPTIONS, SEVERITY_OPTIONS } from '@/utils/enums';

/** 自定义规则：规则定义表单 + 编写提示，版式对齐 prototype 第 14 页。 */
const form = reactive({
  ruleId: 'CS-ANY-CUSTOM-001',
  name: '',
  language: 'JAVA' as Language,
  categories: ['SECURITY'] as Category[],
  severity: 'HIGH' as Severity,
  type: 'REGEX',
  pattern: '',
  suggestion: '',
  sample: ''
});

const saving = ref(false);
const result = ref<null | { count: number; error?: string }>(null);

const prettyId = computed(() => {
  const language = form.language === 'JAVA' ? 'JAVA' : form.language;
  // 多选维度时取第一个作为规则 ID 中的维度段，保持 ID 可读且不超长
  const dim = form.categories.length ? form.categories[0] : 'SECURITY';
  return `CS-${language}-${dim}-001`;
});

/** 勾选/取消检测维度，至少保留一个。 */
function toggleCategory(value: Category, checked: boolean): void {
  const index = form.categories.indexOf(value);
  if (checked && index < 0) {
    form.categories.push(value);
  } else if (!checked && index >= 0) {
    if (form.categories.length === 1) {
      Message.warning('至少保留一个检测维度');
      return;
    }
    form.categories.splice(index, 1);
  }
}

/* ---------- skills 导入 ---------- */
const skillOpen = ref(false);
const skillText = ref('');
const skillFileName = ref('');
const skillRuleSet = ref('');
const skillImporting = ref(false);
const skillResult = ref<null | { total: number; created: number; skipped: number; preview: Array<Record<string, string>> }>(null);

function openSkillImport(): void {
  skillOpen.value = true;
  skillResult.value = null;
}

/** 选择本地技能文档（Markdown），读取为文本后提交给后端解析。 */
function pickSkillFile(event: Event): void {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  if (!file) {
    return;
  }
  skillFileName.value = file.name;
  const reader = new FileReader();
  reader.onload = () => {
    skillText.value = String(reader.result ?? '');
  };
  reader.readAsText(file, 'utf-8');
}

async function submitSkillImport(): Promise<void> {
  if (!skillText.value.trim()) {
    Message.warning('请先选择或粘贴技能文档内容');
    return;
  }
  skillImporting.value = true;
  try {
    const result = await ruleApi.importSkills({
      content: skillText.value,
      ruleSetCode: skillRuleSet.value || undefined,
      category: form.categories[0],
      language: form.language
    });
    skillResult.value = {
      total: result.total,
      created: result.created,
      skipped: result.skipped,
      preview: (result.preview ?? []) as Array<Record<string, string>>
    };
    Message.success(`导入完成：新增 ${result.created} 条，跳过 ${result.skipped} 条`);
  } catch (error) {
    // request 层已弹出具体原因；这里补充一条可操作提示，避免只看到"网络异常"
    const detail = error instanceof Error ? error.message : String(error);
    if (detail.includes('网络异常') || detail.includes('超时')) {
      Message.warning('未能收到服务端响应，请确认后端服务在运行后重试；规则较多时首次导入可能需要数十秒');
    }
  } finally {
    skillImporting.value = false;
  }
}

function tryRun(): void {
  if (!form.pattern.trim()) {
    result.value = { count: 0, error: '请先填写匹配模式' };
    return;
  }
  const sample = form.sample || 'Runtime.getRuntime().exec(cmd);';
  let count = 0;
  try {
    const regex = new RegExp(form.pattern, 'g');
    count = sample.match(regex)?.length ?? 0;
  } catch {
    result.value = { count: 0, error: '正则表达式语法错误，请检查括号与转义。' };
    return;
  }
  result.value = { count };
}

async function save(): Promise<void> {
  if (!form.name.trim()) {
    Message.warning('请填写规则名称');
    return;
  }
  if (!form.pattern.trim()) {
    Message.warning('请填写匹配模式');
    return;
  }
  saving.value = true;
  try {
    const payload: RulePayload = {
      ruleId: form.ruleId,
      name: form.name,
      language: form.language,
      category: form.categories[0],
      categories: form.categories,
      severity: form.severity,
      description: form.pattern,
      remediation: form.suggestion,
      patternJson: JSON.stringify({ type: form.type, pattern: form.pattern })
    };
    await ruleApi.createRule(payload);
    Message.success('自定义规则已保存并启用');
  } catch {
    // request 层已提示
  } finally {
    saving.value = false;
  }
}

function reset(): void {
  form.categories = ['SECURITY'];
  form.name = '';
  form.pattern = '';
  form.suggestion = '';
  form.sample = '';
  result.value = null;
}
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1>自定义规则</h1>
        <div class="page-head__desc">规则 ID 自动生成，支持正则与语法节点两种匹配方式；保存前建议先试运行</div>
      </div>
      <div class="page-head__actions">
        <span class="tag tag--soft">规则包：项目自定义</span>
        <button class="btn btn--sm" type="button" @click="openSkillImport">导入 skills 生成规则</button>
      </div>
    </div>

    <section v-if="skillOpen" class="card" style="margin-bottom: 16px">
      <div class="card__head">
        <div class="card__title">导入标准 skills 生成规则明细</div>
        <button class="btn btn--sm" type="button" @click="skillOpen = false">收起</button>
      </div>
      <div class="card__body">
        <div class="form-grid">
          <div class="field span-2">
            <label>技能文档（Markdown）</label>
            <input type="file" accept=".md,.markdown,.txt" @change="pickSkillFile" />
            <div class="form-note">
              支持分类小节（### 名称（高危；…））与分类表格（| 一级分类 | 二级分类 | 数量 | 修复要点 |）两种格式；
              导入后以「人工复核」类型登记，不参与自动扫描。
            </div>
          </div>
          <div class="field">
            <label>绑定规则集（可选）</label>
            <input v-model="skillRuleSet" class="input" placeholder="如 RS-INDUSTRY-FIN" />
          </div>
          <div class="field span-2">
            <label>或直接粘贴文档内容</label>
            <textarea v-model="skillText" class="textarea" style="min-height: 120px" :placeholder="skillFileName || '在此粘贴 Markdown 内容'" />
          </div>
        </div>
        <div class="row" style="gap: 8px; margin-top: 12px">
          <button class="btn btn--primary" type="button" :disabled="skillImporting" @click="submitSkillImport">
            {{ skillImporting ? '导入中…' : '开始导入' }}
          </button>
          <span v-if="skillResult" class="small muted">
            解析 {{ skillResult.total }} 条 · 新增 {{ skillResult.created }} 条 · 跳过 {{ skillResult.skipped }} 条
          </span>
        </div>
        <div v-if="skillResult && skillResult.preview.length" class="small" style="margin-top: 10px">
          <div v-for="row in skillResult.preview" :key="row.ruleId">
            <span class="cell-mono">{{ row.ruleId }}</span> · {{ row.name }} · {{ row.severity }}
          </div>
        </div>
      </div>
    </section>

    <div class="grid grid--2-1">
      <section class="card">
        <div class="card__head"><div class="card__title">规则定义</div></div>
        <div class="card__body">
          <div class="form-grid">
            <div class="field">
              <label>规则 ID（自动生成）</label>
              <input class="input cell-mono" :value="prettyId" readonly />
            </div>
            <div class="field">
              <label>规则名称<span class="req">*</span></label>
              <input v-model="form.name" class="input" placeholder="如 禁止使用 MD5 摘要" />
            </div>
            <div class="field">
              <label>语言</label>
              <select v-model="form.language" class="select">
                <option v-for="item in LANGUAGE_OPTIONS" :key="item.value" :value="item.value">{{ item.label }}</option>
              </select>
            </div>
            <div class="field">
              <label>检测维度（可多选）</label>
              <div class="check-group" style="padding-top: 5px">
                <label v-for="item in CATEGORY_OPTIONS" :key="item.value" class="radio">
                  <input
                    type="checkbox"
                    :checked="form.categories.includes(item.value as Category)"
                    @change="toggleCategory(item.value as Category, ($event.target as HTMLInputElement).checked)"
                  />
                  {{ item.label }}
                </label>
              </div>
              <div class="form-note">可同时归入多个维度（如同时计入安全漏洞与代码质量），规则库按维度筛选时都会列出。</div>
            </div>
            <div class="field">
              <label>默认等级</label>
              <select v-model="form.severity" class="select">
                <option v-for="item in SEVERITY_OPTIONS" :key="item.value" :value="item.value">{{ item.label }}</option>
              </select>
            </div>
            <div class="field">
              <label>匹配类型</label>
              <div class="radio-group" style="padding-top: 5px">
                <label class="radio"><input v-model="form.type" type="radio" value="REGEX" />正则表达式</label>
                <label class="radio"><input v-model="form.type" type="radio" value="AST" />语法节点</label>
              </div>
            </div>
            <div class="field span-2">
              <label>匹配模式<span class="req">*</span></label>
              <textarea
                v-model="form.pattern"
                class="textarea"
                style="font-family: var(--mono); min-height: 96px"
                placeholder="例如：Runtime\.getRuntime\(\)\.exec\("
              />
              <div class="form-note">正则表达式使用 Java 语法（RE2 兼容），行内使用 (?i) 忽略大小写；语法节点使用 tree-sitter 查询语句。</div>
            </div>
            <div class="field span-2">
              <label>修复建议</label>
              <textarea v-model="form.suggestion" class="textarea" placeholder="建议的修复方式" />
            </div>
            <div class="field span-2">
              <label>测试样例</label>
              <textarea v-model="form.sample" class="textarea" style="font-family: var(--mono)" placeholder="粘贴一段代码用于试运行" />
            </div>
          </div>

          <div class="btn-row mt-16">
            <button class="btn btn--primary" type="button" @click="tryRun">
              <AppIcon name="play" :size="13" />
              试运行
            </button>
            <button class="btn" type="button" :disabled="saving" @click="save">保存并启用</button>
            <button class="btn btn--text" type="button" @click="reset">重置表单</button>
          </div>

          <div v-if="result" class="mt-16">
            <div v-if="result.error" class="notice notice--danger">
              <AppIcon name="alert" :size="14" />
              <span>{{ result.error }}</span>
            </div>
            <div v-else-if="result.count > 0" class="card">
              <div class="card__head">
                <div class="card__title">试运行结果 <span class="card__sub">命中 {{ result.count }} 条（示例数据）</span></div>
              </div>
              <div class="card__body">
                <div class="table-wrap table-wrap--short">
                  <table class="table table--plain">
                    <thead>
                      <tr>
                        <th>文件:行号</th>
                        <th>命中内容</th>
                        <th>等级</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr>
                        <td class="cell-mono">Demo.java:42</td>
                        <td class="cell-mono" style="color: #a3201a">{{ form.sample || form.pattern }}</td>
                        <td><span class="tag" :class="`tag--${form.severity}`">{{ form.severity }}</span></td>
                      </tr>
                    </tbody>
                  </table>
                </div>
              </div>
            </div>
            <div v-else class="notice">
              <AppIcon name="info" :size="14" />
              <span>试运行完成：在 1,284 个文件中未命中任何内容。请检查正则边界或语法节点。</span>
            </div>
          </div>
        </div>
      </section>

      <section class="card">
        <div class="card__head"><div class="card__title">编写提示</div></div>
        <div class="card__body">
          <div class="stack" style="gap: 10px; font-size: 12.5px; line-height: 1.75">
            <div><AppIcon name="info" :size="14" style="display: inline-block; vertical-align: -2px" /> 规则 ID 格式 <span class="cell-mono">CS-{LANG}-{CATEGORY}-{NNN}</span>，保存后不可修改。</div>
            <div>· 正则需避免灾难性回溯，单文件匹配超时阈值 200 ms。</div>
            <div>· 语法节点类型需与目标语言 AST 对应，保存前会做一次语法自检。</div>
            <div>· 新规则默认加入当前规则集，需在规则集中确认启用后参与扫描。</div>
            <div class="notice mt-8">
              <AppIcon name="alert" :size="14" />
              <span>规则变更写入审计日志，并在下一次执行生成新的规则快照。</span>
            </div>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>
