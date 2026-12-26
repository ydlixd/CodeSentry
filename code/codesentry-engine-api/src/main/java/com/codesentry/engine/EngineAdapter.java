package com.codesentry.engine;

import java.util.List;

/**
 * 引擎适配器 SPI：内置正则引擎与后续外部引擎（Semgrep/PMD 等）统一按此契约接入扫描执行器。
 * <p>实现方必须保证 {@link #engineCode()} 全局唯一，且 {@link #analyze(ScanContext)} 在超时预算内返回。</p>
 */
public interface EngineAdapter {

    /** 引擎编码，全局唯一，例如 builtin-regex。 */
    String engineCode();

    /** 判断引擎是否支持指定语言，取值与 com.codesentry.common.enums.Enums.Language 一致。 */
    boolean supports(String language);

    /** 对扫描上下文执行分析，返回未归一化的原始命中列表。 */
    List<Finding> analyze(ScanContext ctx);
}
