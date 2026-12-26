package com.codesentry.service.iam.support;

import com.codesentry.common.api.TraceIds;
import com.codesentry.common.security.UserContext;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.SysAuditLog;
import com.codesentry.dao.mapper.SysAuditLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;

/**
 * 轻量审计写入器：把 IAM / ACC / SCH 的关键操作写入 sys_audit_log 表。
 * <p>说明：结果审计的哈希链与证据包由 aud 模块提供（本次尚未实现），此处只写单条自洽记录，
 * prev_hash 留空、curr_hash 取本条内容的 SHA-256，待 aud 模块接入后由其负责串链。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditLogWriter {

    /** 变更快照最大长度，超出截断，避免超大 JSON 占用审计表空间。 */
    private static final int MAX_SNAPSHOT_LENGTH = 4096;

    private final SysAuditLogMapper sysAuditLogMapper;

    /**
     * 以当前登录用户身份记录一条审计日志。
     *
     * @param module     域编码 IAM/ACC/SCH
     * @param action     动作编码，如 LOGIN_SUCCESS、PROJECT_CREATE
     * @param objectType 对象类型，可为空
     * @param objectId   对象 ID（字符串），可为空
     * @param result     SUCCESS/DENIED/FAILED
     * @param after      变更后快照对象，可为空
     */
    public void record(String module, String action, String objectType, String objectId, String result, Object after) {
        record(module, action, objectType, objectId, result, after, null,
                UserContext.currentUserId(), UserContext.currentUsername());
    }

    /**
     * 记录一条审计日志，允许显式指定操作人（登录场景下暂无登录态）。
     */
    public void record(String module, String action, String objectType, String objectId, String result, Object after,
                       String detail, Long userId, String username) {
        try {
            LocalDateTime now = LocalDateTime.now();
            String traceId = TraceIds.currentOrNull();
            if (traceId == null) {
                // add by ydlixd 20261210 原问题：后台线程（@Async/@Scheduled）无请求上下文时调用 TraceIds.next() 会把 ID 写进 ThreadLocal 且无人清理，线程复用后串号；现改为：仅本地生成 nextId()，不写线程上下文
                traceId = TraceIds.nextId();
            }
            String beforeJson = null;
            String afterJson = truncate(JsonUtil.toJson(after));

            SysAuditLog row = new SysAuditLog();
            row.setId(IdGen.nextId());
            row.setTraceId(traceId);
            row.setUserId(userId);
            row.setUsername(cut(username, 64));
            row.setModule(cut(module, 32));
            row.setAction(cut(action, 64));
            row.setObjectType(cut(objectType, 32));
            row.setObjectId(cut(objectId, 64));
            row.setBeforeJson(beforeJson);
            row.setAfterJson(afterJson);
            row.setResult(result == null ? "SUCCESS" : cut(result, 16));
            row.setPrevHash(null);
            row.setCurrHash(sha256(String.join("|", traceId, String.valueOf(module), String.valueOf(action),
                    String.valueOf(objectId), String.valueOf(detail), String.valueOf(afterJson))));
            row.setCreatedBy(userId);
            row.setCreatedAt(now);
            row.setUpdatedBy(userId);
            row.setUpdatedAt(now);
            row.setDeleted(0);
            sysAuditLogMapper.insert(row);
        } catch (RuntimeException e) {
            // 审计失败不影响主流程，仅记录告警，避免登录/编排因审计表异常而中断
            log.warn("写审计日志失败 module={} action={} 原因={}", module, action, e.getMessage());
        }
    }

    /** 计算 SHA-256 十六进制摘要。 */
    public static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("计算摘要失败", e);
        }
    }

    private static String truncate(String json) {
        if (json == null || json.length() <= MAX_SNAPSHOT_LENGTH) {
            return json;
        }
        return json.substring(0, MAX_SNAPSHOT_LENGTH);
    }

    private static String cut(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
