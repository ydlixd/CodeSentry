import { escapeHtml } from './format';

const KEYWORDS: Record<string, string[]> = {
  JAVA: [
    'public', 'private', 'protected', 'class', 'interface', 'enum', 'extends', 'implements', 'static', 'final',
    'void', 'return', 'if', 'else', 'for', 'while', 'switch', 'case', 'break', 'continue', 'new', 'throw', 'throws',
    'try', 'catch', 'finally', 'import', 'package', 'this', 'super', 'null', 'true', 'false', 'abstract', 'synchronized'
  ],
  JAVASCRIPT: [
    'const', 'let', 'var', 'function', 'return', 'if', 'else', 'for', 'while', 'switch', 'case', 'break', 'continue',
    'new', 'throw', 'try', 'catch', 'finally', 'import', 'export', 'from', 'default', 'class', 'extends', 'async',
    'await', 'this', 'null', 'undefined', 'true', 'false', 'typeof', 'instanceof'
  ],
  TYPESCRIPT: [
    'const', 'let', 'var', 'function', 'return', 'if', 'else', 'for', 'while', 'switch', 'case', 'break', 'continue',
    'new', 'throw', 'try', 'catch', 'finally', 'import', 'export', 'from', 'default', 'class', 'extends', 'interface',
    'type', 'enum', 'implements', 'public', 'private', 'protected', 'readonly', 'async', 'await', 'this', 'null',
    'undefined', 'true', 'false', 'string', 'number', 'boolean', 'any', 'void'
  ],
  PYTHON: [
    'def', 'class', 'return', 'if', 'elif', 'else', 'for', 'while', 'break', 'continue', 'import', 'from', 'as',
    'try', 'except', 'finally', 'with', 'lambda', 'yield', 'raise', 'pass', 'in', 'not', 'and', 'or', 'is', 'None',
    'True', 'False', 'async', 'await', 'global', 'nonlocal'
  ],
  GO: [
    'func', 'package', 'import', 'return', 'if', 'else', 'for', 'range', 'switch', 'case', 'break', 'continue',
    'type', 'struct', 'interface', 'map', 'chan', 'go', 'defer', 'select', 'var', 'const', 'nil', 'true', 'false',
    'err', 'error', 'string', 'int'
  ],
  CPP: [
    'class', 'struct', 'public', 'private', 'protected', 'virtual', 'override', 'return', 'if', 'else', 'for',
    'while', 'switch', 'case', 'break', 'continue', 'new', 'delete', 'namespace', 'using', 'template', 'typename',
    'const', 'static', 'void', 'nullptr', 'true', 'false', 'include'
  ],
  SQL: [
    'select', 'from', 'where', 'join', 'left', 'right', 'inner', 'outer', 'on', 'group', 'by', 'order', 'having',
    'insert', 'into', 'values', 'update', 'set', 'delete', 'create', 'table', 'alter', 'drop', 'and', 'or', 'not',
    'null', 'as', 'union', 'all', 'distinct', 'count', 'sum', 'case', 'when', 'then', 'end'
  ],
  SHELL: [
    'if', 'then', 'else', 'elif', 'fi', 'for', 'in', 'do', 'done', 'while', 'case', 'esac', 'function', 'return',
    'echo', 'export', 'local', 'readonly', 'set', 'exit'
  ],
  OTHER: []
};

const TOKEN_PATTERN =
  /(\/\/[^\n]*|#[^\n]*|--[^\n]*|\/\*[\s\S]*?\*\/)|("(?:[^"\\]|\\.)*"|'(?:[^'\\]|\\.)*'|`(?:[^`\\]|\\.)*`)|\b(\d+(?:\.\d+)?)\b|([A-Za-z_$][\w$]*)/g;

/**
 * 单行代码高亮：按注释 → 字符串 → 数字 → 关键字顺序渲染为 span，其余内容统一转义。
 * 返回值已做 HTML 转义，可安全用于 v-html。
 */
export function highlightLine(code: string, language?: string): string {
  const keywords = new Set(KEYWORDS[String(language || 'OTHER').toUpperCase()] ?? KEYWORDS.OTHER);
  let result = '';
  let cursor = 0;
  TOKEN_PATTERN.lastIndex = 0;
  let match = TOKEN_PATTERN.exec(code);
  while (match) {
    result += escapeHtml(code.slice(cursor, match.index));
    const [raw, comment, str, num, word] = match;
    if (comment) {
      result += `<span class="tok-comment">${escapeHtml(comment)}</span>`;
    } else if (str) {
      result += `<span class="tok-string">${escapeHtml(str)}</span>`;
    } else if (num) {
      result += `<span class="tok-number">${escapeHtml(num)}</span>`;
    } else if (word) {
      if (keywords.has(word)) {
        result += `<span class="tok-keyword">${escapeHtml(word)}</span>`;
      } else {
        result += escapeHtml(word);
      }
    } else {
      result += escapeHtml(raw);
    }
    cursor = match.index + raw.length;
    match = TOKEN_PATTERN.exec(code);
  }
  result += escapeHtml(code.slice(cursor));
  return result;
}

/** 拆分代码片段并返回带行号的渲染数据。 */
export interface CodeLine {
  no: number;
  html: string;
  raw: string;
  hit: boolean;
}

export function buildCodeLines(code: string, startLine: number, hitLine: number, language?: string): CodeLine[] {
  return code.split(/\r?\n/).map((raw, index) => {
    const no = startLine + index;
    return { no, raw, html: highlightLine(raw, language), hit: no === hitLine };
  });
}
