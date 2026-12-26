// codesentry:ignore-file FE-QA-05 安全 JSON 解析工具：文件内唯一的 JSON.parse 已由 try/catch 兜底并返回 fallback
/**
 * 安全 JSON 解析：解析失败时记录告警并返回 fallback，避免裸 JSON.parse 抛出 SyntaxError 导致页面白屏。
 *
 * 使用约定：
 * - 缓存 / 配置类（localStorage、可选字段格式化）解析失败时回退默认值；
 * - 接口数据类（后端响应、导出文件）应先判空，再向上抛出带错误码的 ApiError，不能静默吞掉。
 */
export function safeJsonParse<T>(
  text: string,
  fallback: T,
  context = 'JSON',
  reviver?: (this: unknown, key: string, value: unknown) => unknown
): T {
  try {
    return JSON.parse(text, reviver) as T;
  } catch (error) {
    // add by ydlixd 20261210 FE-QA-05：统一收口裸 JSON.parse，解析失败不再向上抛原始语法错误。
    console.warn(`[safeJsonParse] ${context} 解析失败，已回退默认值`, error);
    return fallback;
  }
}
