package com.codesentry.service.contract;

import com.codesentry.common.enums.Enums;

/**
 * 跨域协作契约：由 aud / res 模块实现，供 iss / gate 模块调用，避免直接依赖实现类。
 */
public final class ContractTypes {

    private ContractTypes() {
    }

    /** 名单匹配结果：黑名单优先于白名单。 */
    public enum ExclusionVerdict {
        NONE, WHITE, BLACK
    }

    /** 审计事件记录器：所有问题状态变更必须经此入口写链。 */
    public interface AuditRecorder {

        void record(Long projectId,
                    Long runId,
                    Long issueId,
                    Enums.AuditAction action,
                    String reason,
                    Object before,
                    Object after);
    }

    /** 结果级名单匹配器。 */
    public interface ExclusionMatcher {

        ExclusionVerdict match(Long projectId, Long issueId, String fingerprint, String filePath, String ruleId);

        /** 统计某条问题被名单命中的次数（用于 UI 标记）。 */
        long countByProject(Long projectId, Enums.ExclusionType type);
    }
}
