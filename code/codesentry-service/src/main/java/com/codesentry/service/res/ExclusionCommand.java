package com.codesentry.service.res;

import java.time.LocalDateTime;

/**
 * 名单创建参数：由接口层校验后传入，业务层再做范围与有效期复核。
 */
public record ExclusionCommand(Long projectId, String exclusionType, String scope, String targetRef, String reason,
                               LocalDateTime validFrom, LocalDateTime validTo) {
}
