package com.codesentry.common.error;

/** 业务异常：携带错误码，由全局异常处理器转换为统一响应。 */
public class BizException extends RuntimeException {

    private final String code;
    private final transient Object[] args;

    public BizException(String code, String message) {
        super(message);
        this.code = code;
        this.args = new Object[0];
    }

    public BizException(String code, String message, Object... args) {
        super(message);
        this.code = code;
        this.args = args;
    }

    public BizException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
        this.args = new Object[0];
    }

    public String getCode() {
        return code;
    }

    public Object[] getArgs() {
        return args;
    }

    public static BizException of(String code, String message) {
        return new BizException(code, message);
    }

    public static BizException notFound(String what) {
        return new BizException(ErrorCodes.SYS_NOT_FOUND, what + "不存在");
    }

    public static BizException forbidden(String message) {
        return new BizException(ErrorCodes.SYS_FORBIDDEN, message);
    }

    public static BizException invalid(String message) {
        return new BizException(ErrorCodes.SYS_PARAM_INVALID, message);
    }
}
