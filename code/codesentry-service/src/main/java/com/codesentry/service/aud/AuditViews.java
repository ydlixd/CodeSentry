package com.codesentry.service.aud;

import com.codesentry.dao.entity.AudExportLog;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 结果审计对外视图集合：链校验结果、事件视图、时间线、证据包与校验结论。
 */
public final class AuditViews {

    private AuditViews() {
    }

    /** 哈希链校验结果：broken 位置为空表示链完整。 */
    public record ChainCheck(boolean valid, long eventCount, long lastSeqNo, String headHash, String tailHash,
                             Long brokenSeqNo, Long brokenEventId, String reason) {
    }

    /** 审计事件视图：在实体字段基础上附加链状态，便于列表直接标记。 */
    public record EventView(Long id, Long seqNo, Long projectId, Long runId, Long issueId, String action,
                            Long actorId, String actorName, String source, String reason, String beforeJson,
                            String afterJson, String hashPrev, String hashCur, LocalDateTime occurredAt,
                            boolean chainValid, String chainStatus) {
    }

    /** 问题时间线：按 seq_no 升序的事件序列 + 所属项目整链校验结果。 */
    public record Timeline(Long issueId, List<EventView> events, ChainCheck chain) {
    }

    /** 证据包视图：aud_export_log 的展示字段。 */
    public record ExportView(Long id, String exportNo, Long projectId, Long runId, LocalDateTime rangeStart,
                             LocalDateTime rangeEnd, Integer itemCount, Long fileSize, String checksum,
                             String tailHash, String signature, Long actorId, LocalDateTime expireAt,
                             LocalDateTime createdAt, String storagePath) {

        /** 由导出记录实体转换视图。 */
        public static ExportView of(AudExportLog log) {
            return new ExportView(log.getId(), log.getExportNo(), log.getProjectId(), log.getRunId(),
                    log.getRangeStart(), log.getRangeEnd(), log.getItemCount(), log.getFileSize(), log.getChecksum(),
                    log.getTailHash(), log.getSignature(), log.getActorId(), log.getExpireAt(), log.getCreatedAt(),
                    log.getFilePath());
        }
    }

    /**
     * 校验结论：签名、ZIP 摘要、包内文件哈希与哈希链四项独立结论；
     * contentChanged 表示导出后范围内又产生了新事件（不视为校验失败）。
     */
    public record VerifyOutcome(boolean valid, boolean signatureValid, boolean checksumValid, boolean chainValid,
                                boolean filesValid, boolean contentChanged, int itemCount, String tailHash,
                                Long brokenSeqNo, String message) {
    }
}
