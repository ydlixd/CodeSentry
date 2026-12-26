package com.codesentry.service.aud;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.dao.entity.AudResultEvent;
import com.codesentry.dao.mapper.AudResultEventMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;

/**
 * 审计哈希链：事件哈希计算、链尾读取与整链/分段重算校验。
 * 哈希口径固定为 SHA-256(hash_prev|projectId|seqNo|action|issueId|actorId|occurredAt)，
 * 时间统一格式化为毫秒精度，保证库中 DATETIME(3) 往返后重算一致。
 */
@Component
@RequiredArgsConstructor
public class AuditChainService {

    /** 链首前置哈希：64 个 0。 */
    public static final String GENESIS_HASH = "0".repeat(64);
    private static final DateTimeFormatter HASH_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS");

    private final AudResultEventMapper eventMapper;

    /** 计算单条事件哈希。 */
    public String hash(String hashPrev, Long projectId, Long seqNo, String action, Long issueId, Long actorId,
                       LocalDateTime occurredAt) {
        String material = String.join("|", hashPrev, String.valueOf(projectId), String.valueOf(seqNo),
                String.valueOf(action), String.valueOf(issueId), String.valueOf(actorId),
                occurredAt == null ? "" : HASH_TIME.format(occurredAt));
        return sha256(material);
    }

    /** 字符串 SHA-256 十六进制小写摘要。 */
    public String sha256(String material) {
        return sha256(material.getBytes(StandardCharsets.UTF_8));
    }

    /** 字节 SHA-256 十六进制小写摘要。 */
    public String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (Exception e) {
            throw new BizException(ErrorCodes.SYS_INTERNAL, "SHA-256 计算失败", e);
        }
    }

    /** 读取项目链尾哈希：链首（无事件）返回 64 个 0。 */
    public String tailHash(Long projectId) {
        AudResultEvent tail = eventMapper.selectOne(Wrappers.lambdaQuery(AudResultEvent.class)
                .eq(AudResultEvent::getProjectId, projectId)
                .orderByDesc(AudResultEvent::getSeqNo)
                .last("LIMIT 1"));
        return tail == null || tail.getHashCur() == null ? GENESIS_HASH : tail.getHashCur();
    }

    /** 校验整个项目的链：首条必须指向链首哈希，逐条重算并校验前后衔接。 */
    public AuditViews.ChainCheck verifyProject(Long projectId) {
        List<AudResultEvent> events = eventMapper.selectList(Wrappers.lambdaQuery(AudResultEvent.class)
                .eq(AudResultEvent::getProjectId, projectId)
                .orderByAsc(AudResultEvent::getSeqNo));
        if (events.isEmpty()) {
            return new AuditViews.ChainCheck(true, 0, 0, GENESIS_HASH, GENESIS_HASH, null, null, "无审计事件");
        }
        if (!GENESIS_HASH.equals(events.get(0).getHashPrev())) {
            AudResultEvent first = events.get(0);
            return new AuditViews.ChainCheck(false, events.size(), 0, GENESIS_HASH, null,
                    first.getSeqNo(), first.getId(), "链首前置哈希不是 64 个 0，链被截断或篡改");
        }
        return verifySegment(events);
    }

    /** 校验给定事件序列（可为项目链的一段）：以首条事件的 hash_prev 作为衔接基准。 */
    public AuditViews.ChainCheck verifySegment(List<AudResultEvent> events) {
        if (events.isEmpty()) {
            return new AuditViews.ChainCheck(true, 0, 0, GENESIS_HASH, GENESIS_HASH, null, null, "无审计事件");
        }
        String expectedPrev = events.get(0).getHashPrev() == null ? GENESIS_HASH : events.get(0).getHashPrev();
        String tail = expectedPrev;
        long lastSeq = 0;
        for (AudResultEvent event : events) {
            String storedPrev = event.getHashPrev() == null ? "" : event.getHashPrev();
            String storedHash = event.getHashCur() == null ? "" : event.getHashCur();
            String calculated = hash(storedPrev, event.getProjectId(), event.getSeqNo(), event.getAction(),
                    event.getIssueId(), event.getActorId(), event.getOccurredAt());
            if (!storedPrev.equals(expectedPrev) || !storedHash.equals(calculated)) {
                return new AuditViews.ChainCheck(false, events.size(), lastSeq, GENESIS_HASH, tail,
                        event.getSeqNo(), event.getId(), "序号 " + event.getSeqNo() + " 的前序哈希或事件哈希不一致");
            }
            expectedPrev = storedHash;
            tail = storedHash;
            lastSeq = event.getSeqNo() == null ? 0 : event.getSeqNo();
        }
        return new AuditViews.ChainCheck(true, events.size(), lastSeq, GENESIS_HASH, tail, null, null, "链完整");
    }
}
