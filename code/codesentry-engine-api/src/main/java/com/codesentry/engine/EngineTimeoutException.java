package com.codesentry.engine;

/**
 * 引擎超时异常：单引擎分析超过 ScanContext.timeoutSeconds 时抛出，由执行器转换为 TIMEOUT 状态。
 */
public class EngineTimeoutException extends RuntimeException {

    public EngineTimeoutException(String message) {
        super(message);
    }
}
