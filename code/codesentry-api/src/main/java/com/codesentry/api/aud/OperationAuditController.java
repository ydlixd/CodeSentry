package com.codesentry.api.aud;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.dao.entity.SysAuditLog;
import com.codesentry.dao.mapper.SysAuditLogMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 操作审计查询：面向"操作留痕"视角（谁在何时对什么对象做了什么），
 * 与结果审计（问题生命周期哈希链）互补。
 */
@RestController
@RequestMapping("/api/codesentry/v1/audit")
@Tag(name = "操作审计")
public class OperationAuditController {

    private final SysAuditLogMapper auditLogMapper;

    public OperationAuditController(SysAuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    /** 操作日志分页查询：支持操作人、动作、模块、对象、结果、时间范围与关键词过滤。 */
    @GetMapping("/operations")
    @Operation(summary = "操作日志查询")
    public ApiResponse<PageResult<OperationLogView>> operations(PageQuery pageQuery,
                                                               @RequestParam(required = false) String username,
                                                               @RequestParam(required = false) String action,
                                                               @RequestParam(required = false) String module,
                                                               @RequestParam(required = false) String objectType,
                                                               @RequestParam(required = false) String result,
                                                               @RequestParam(required = false) String startTime,
                                                               @RequestParam(required = false) String endTime) {
        LambdaQueryWrapper<SysAuditLog> wrapper = new LambdaQueryWrapper<>();
        if (username != null && !username.isBlank()) {
            wrapper.like(SysAuditLog::getUsername, username.trim());
        }
        if (action != null && !action.isBlank()) {
            wrapper.eq(SysAuditLog::getAction, action.trim());
        }
        if (module != null && !module.isBlank()) {
            wrapper.eq(SysAuditLog::getModule, module.trim());
        }
        if (objectType != null && !objectType.isBlank()) {
            wrapper.eq(SysAuditLog::getObjectType, objectType.trim());
        }
        if (result != null && !result.isBlank()) {
            wrapper.eq(SysAuditLog::getResult, result.trim());
        }
        if (startTime != null && !startTime.isBlank()) {
            wrapper.ge(SysAuditLog::getCreatedAt, LocalDateTime.parse(normalize(startTime)));
        }
        if (endTime != null && !endTime.isBlank()) {
            wrapper.le(SysAuditLog::getCreatedAt, LocalDateTime.parse(normalize(endTime)));
        }
        String keyword = pageQuery.getKeyword();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(w -> w.like(SysAuditLog::getObjectId, keyword)
                    .or().like(SysAuditLog::getTraceId, keyword)
                    .or().like(SysAuditLog::getUsername, keyword));
        }
        wrapper.orderByDesc(SysAuditLog::getCreatedAt);
        Page<SysAuditLog> page = auditLogMapper.selectPage(
                Page.of(pageQuery.getPage(), pageQuery.getSize()), wrapper);
        List<OperationLogView> items = page.getRecords().stream().map(OperationLogView::of).toList();
        return ApiResponse.ok(PageResult.of(page.getTotal(), pageQuery.getPage(), pageQuery.getSize(), items));
    }

    /** 兼容 "yyyy-MM-dd HH:mm:ss" 与 ISO 两种入参。 */
    private String normalize(String text) {
        String value = text.trim().replace(' ', 'T');
        return value.length() == 16 ? value + ":00" : value;
    }

    /** 操作日志视图：只暴露审计需要的字段，避免返回整行敏感内容。 */
    @Data
    public static class OperationLogView {

        private Long id;
        private String traceId;
        private String username;
        private String module;
        private String action;
        private String objectType;
        private String objectId;
        private String result;
        private String clientIp;
        private String beforeJson;
        private String afterJson;
        private LocalDateTime createdAt;

        public static OperationLogView of(SysAuditLog log) {
            OperationLogView view = new OperationLogView();
            view.setId(log.getId());
            view.setTraceId(log.getTraceId());
            view.setUsername(log.getUsername());
            view.setModule(log.getModule());
            view.setAction(log.getAction());
            view.setObjectType(log.getObjectType());
            view.setObjectId(log.getObjectId());
            view.setResult(log.getResult());
            view.setClientIp(log.getClientIp());
            view.setBeforeJson(log.getBeforeJson());
            view.setAfterJson(log.getAfterJson());
            view.setCreatedAt(log.getCreatedAt());
            return view;
        }
    }
}
