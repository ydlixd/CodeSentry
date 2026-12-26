package com.codesentry.service.aud;

import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;

/**
 * 审计链断裂异常：继承业务异常以复用统一错误处理，同时携带断裂位置与问题 ID 供接口返回 broken=true。
 */
public class AuditChainBrokenException extends BizException {

    private final Long issueId;
    private final transient AuditViews.ChainCheck chain;

    public AuditChainBrokenException(Long issueId, AuditViews.ChainCheck chain) {
        super(ErrorCodes.AUD_CHAIN_BROKEN, "审计链断裂（问题 " + issueId + "，序号 " + chain.brokenSeqNo() + "）："
                + chain.reason());
        this.issueId = issueId;
        this.chain = chain;
    }

    /** 断裂事件所属问题 ID。 */
    public Long issueId() {
        return issueId;
    }

    /** 断裂详情：序号、事件 ID、条数与链尾哈希。 */
    public AuditViews.ChainCheck chain() {
        return chain;
    }
}
