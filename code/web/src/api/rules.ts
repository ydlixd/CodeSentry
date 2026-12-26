import { request } from './http';
import type {
  Id,
  PageQuery,
  PageResult,
  Rule,
  RuleExclusion,
  RuleExclusionPayload,
  RulePayload,
  RuleQuery,
  RuleSet
} from './types';

/** 规则分页列表。 */
export function listRules(params: RuleQuery): Promise<PageResult<Rule>> {
  return request<PageResult<Rule>>({ url: '/rules', method: 'GET', params });
}

/** 新建自定义规则。 */
export function createRule(payload: RulePayload): Promise<Rule> {
  return request<Rule>({ url: '/rules', method: 'POST', data: payload });
}

/** 更新规则（启停、等级、参数等）。 */
export function updateRule(id: Id, payload: Partial<RulePayload> & { status?: number }): Promise<Rule> {
  return request<Rule>({ url: `/rules/${encodeURIComponent(String(id))}`, method: 'PUT', data: payload });
}

/** 规则集列表。 */
export function listRuleSets(params?: PageQuery): Promise<PageResult<RuleSet>> {
  return request<PageResult<RuleSet>>({ url: '/rule-sets', method: 'GET', params }).then((page) => ({
    ...page,
    items: (page.items ?? []).map(normalizeRuleSet)
  }));
}

/**
 * 后端 /rule-sets 返回 { ruleSet, items, rules } 包装结构，这里拍平成前端直接可用的 RuleSet。
 * 之前未拍平导致界面名称空白、右侧规则列表取不到数据。
 */
function normalizeRuleSet(raw: RuleSet | Record<string, unknown>): RuleSet {
  const wrapped = raw as Record<string, unknown>;
  const inner = wrapped.ruleSet as Record<string, unknown> | undefined;
  if (!inner) {
    return raw as RuleSet;
  }
  const ruleItems = (wrapped.items as Array<Record<string, unknown>>) ?? [];
  const ruleRows = (wrapped.rules as Array<Record<string, unknown>>) ?? [];
  return {
    id: inner.id as RuleSet['id'],
    name: String(inner.name ?? ''),
    code: inner.code as string | undefined,
    scope: inner.scope as string | undefined,
    description: inner.description as string | undefined,
    version: inner.version as string | undefined,
    builtin: inner.scope === 'SYSTEM' ? 1 : 0,
    ruleCount: ruleItems.length || ruleRows.length,
    rules: ruleRows.length ? (ruleRows as unknown as RuleSet['rules']) : undefined,
    createdAt: inner.createdAt as string | undefined,
    updatedAt: inner.updatedAt as string | undefined
  };
}

/** 将规则集绑定到项目。 */
export function bindRuleSet(id: Id, payload: { projectId: Id; ruleIds?: Id[] }): Promise<RuleSet> {
  return request<RuleSet>({
    url: `/rule-sets/${encodeURIComponent(String(id))}/bind`,
    method: 'POST',
    data: payload
  });
}

/** 规则级黑白名单。 */
export function listRuleExclusions(params: PageQuery & { type?: string }): Promise<PageResult<RuleExclusion>> {
  return request<PageResult<RuleExclusion>>({ url: '/exclusions', method: 'GET', params });
}

/** 新建规则级黑白名单。 */
export function createRuleExclusion(payload: RuleExclusionPayload): Promise<RuleExclusion> {
  return request<RuleExclusion>({ url: '/exclusions', method: 'POST', data: payload });
}

/** 导入标准 skills 文档生成规则明细（后端解析 Markdown 分类与小节）。 */
export function importSkills(payload: {
  content: string;
  ruleSetCode?: string;
  category?: string;
  language?: string;
}): Promise<{ total: number; created: number; skipped: number; preview: Array<Record<string, string>> }> {
  return request({
    url: '/rules/import-skills',
    method: 'POST',
    data: payload,
    // 规则较多时后端要逐条落库，默认 30s 容易被误判为网络异常
    timeout: 120000
  });
}
