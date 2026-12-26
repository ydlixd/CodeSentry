package com.codesentry.api.support;

import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.stream.Collectors;

/** 全局异常处理：业务异常映射错误码，参数与系统异常统一为 JSON 响应。 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Void>> handleBiz(BizException e) {
        HttpStatus status = switch (e.getCode()) {
            case ErrorCodes.SYS_UNAUTHORIZED, ErrorCodes.IAM_TOKEN_INVALID -> HttpStatus.UNAUTHORIZED;
            case ErrorCodes.SYS_FORBIDDEN, ErrorCodes.IAM_NO_PROJECT_ACCESS -> HttpStatus.FORBIDDEN;
            case ErrorCodes.SYS_NOT_FOUND, ErrorCodes.SCH_TASK_NOT_FOUND, ErrorCodes.RUL_NOT_FOUND -> HttpStatus.NOT_FOUND;
            default -> HttpStatus.BAD_REQUEST;
        };
        log.debug("业务异常 code={} msg={}", e.getCode(), e.getMessage());
        return ResponseEntity.status(status).body(ApiResponse.fail(e.getCode(), e.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValid(MethodArgumentNotValidException e) {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getField).distinct()
                .collect(Collectors.joining("、"));
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail(ErrorCodes.SYS_PARAM_INVALID, "参数校验失败：" + detail));
    }

    @ExceptionHandler({ConstraintViolationException.class, MissingServletRequestParameterException.class})
    public ResponseEntity<ApiResponse<Void>> handleConstraint(Exception e) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail(ErrorCodes.SYS_PARAM_INVALID, "参数不合法：" + e.getMessage()));
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(
            org.springframework.security.access.AccessDeniedException e) {
        log.debug("权限拒绝：{}", e.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.fail(ErrorCodes.SYS_FORBIDDEN, "无权访问该资源"));
    }

    @ExceptionHandler(org.springframework.security.core.AuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> handleAuth(
            org.springframework.security.core.AuthenticationException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiResponse.fail(ErrorCodes.SYS_UNAUTHORIZED, "未登录或会话已过期"));
    }

    /** 路径/查询参数类型不匹配（如把 undefined 传给 Long）返回 400，避免落到 500。 */
    @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleTypeMismatch(
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException e) {
        String name = e.getName();
        String value = e.getValue() == null ? "" : String.valueOf(e.getValue());
        log.debug("参数类型不匹配：{}={}", name, value);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.fail(ErrorCodes.SYS_PARAM_INVALID, "参数 " + name + " 取值非法：" + value));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(NoResourceFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.fail(ErrorCodes.SYS_NOT_FOUND, "接口不存在"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleOther(Exception e) {
        log.error("未处理异常", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.fail(ErrorCodes.SYS_INTERNAL, "服务内部错误：" + e.getClass().getSimpleName()));
    }
}
