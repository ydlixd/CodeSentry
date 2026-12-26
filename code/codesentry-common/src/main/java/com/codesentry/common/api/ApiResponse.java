package com.codesentry.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 统一响应体：{ code, message, data, traceId }。
 * code 为字符串，"0" 表示成功，其余为 CS-XXX-nnnn 形式的错误码。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public class ApiResponse<T> {

    private String code;
    private String message;
    private T data;
    private String traceId;

    public ApiResponse() {
    }

    public ApiResponse(String code, String message, T data, String traceId) {
        this.code = code;
        this.message = message;
        this.data = data;
        this.traceId = traceId;
    }

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>("0", "ok", data, TraceIds.current());
    }

    public static ApiResponse<Void> ok() {
        return new ApiResponse<>("0", "ok", null, TraceIds.current());
    }

    public static <T> ApiResponse<T> fail(String code, String message) {
        return new ApiResponse<>(code, message, null, TraceIds.current());
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public T getData() {
        return data;
    }

    public void setData(T data) {
        this.data = data;
    }

    public String getTraceId() {
        return traceId;
    }

    public void setTraceId(String traceId) {
        this.traceId = traceId;
    }
}
