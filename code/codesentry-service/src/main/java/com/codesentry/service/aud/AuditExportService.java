package com.codesentry.service.aud;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.report.ReportModel;
import com.codesentry.common.security.UserContext;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.AudExportLog;
import com.codesentry.dao.entity.AudResultEvent;
import com.codesentry.dao.mapper.AudExportLogMapper;
import com.codesentry.dao.mapper.AudResultEventMapper;
import com.codesentry.report.ReportRenderer;
import com.codesentry.service.rpt.ReportFileStore;
import com.codesentry.service.security.SecurityKeyService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 审计证据包服务：按时间范围导出 ZIP（report.pdf + events.xlsx + manifest.json），
 * manifest 记录每个文件的 SHA-256、条数与链尾哈希，并用 HMAC-SHA256（密钥 codesentry.security.credential-key）签名，
 * 导出记录落 aud_export_log；校验时重算签名、ZIP 摘要、包内文件哈希与哈希链。
 */
@Slf4j
@Service
public class AuditExportService {

    private static final int MAX_RANGE_DAYS = 90;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final AudResultEventMapper eventMapper;
    private final AudExportLogMapper logMapper;
    private final AuditChainService chainService;
    private final AuditEvidenceWriter evidenceWriter;
    private final AuditService auditService;
    private final ReportFileStore fileStore;
    private final ReportRenderer pdfRenderer;
    private final String credentialKey;
    private final int expireHours;

    public AuditExportService(AudResultEventMapper eventMapper, AudExportLogMapper logMapper,
                              AuditChainService chainService, AuditEvidenceWriter evidenceWriter,
                              AuditService auditService, ReportFileStore fileStore, List<ReportRenderer> renderers,
                              SecurityKeyService securityKeys,
                              @Value("${codesentry.audit.export-expire-hours:24}") int expireHours) {
        this.eventMapper = eventMapper;
        this.logMapper = logMapper;
        this.chainService = chainService;
        this.evidenceWriter = evidenceWriter;
        this.auditService = auditService;
        this.fileStore = fileStore;
        this.pdfRenderer = renderers.stream().filter(renderer -> renderer.format() == Enums.ReportFormat.PDF)
                .findFirst()
                .orElseThrow(() -> new BizException(ErrorCodes.RPT_FORMAT_UNSUPPORTED, "缺少 PDF 渲染器，无法生成证据包"));
        this.credentialKey = securityKeys.credentialKey();
        this.expireHours = expireHours;
    }

    /** 生成证据包：时间跨度超 90 天返回 CS-AUD-1203，无事件直接拒绝。 */
    @Transactional(rollbackFor = Exception.class)
    public AuditViews.ExportView create(Long projectId, Long runId, LocalDateTime rangeStart, LocalDateTime rangeEnd) {
        if (rangeStart == null || rangeEnd == null) {
            throw BizException.invalid("导出时间范围不能为空");
        }
        if (rangeStart.isAfter(rangeEnd)) {
            throw BizException.invalid("时间范围起始时间不能晚于结束时间");
        }
        if (Duration.between(rangeStart, rangeEnd).toDays() > MAX_RANGE_DAYS) {
            throw new BizException(ErrorCodes.AUD_RANGE_TOO_LARGE, "审计材料导出时间跨度不能超过 90 天");
        }
        // 先把导出动作本身写入链，保证证据包内含"导出"这一事件
        auditService.record(projectId, runId, 0L, Enums.AuditAction.EXPORT,
                "导出审计证据包：" + TIME_FMT.format(rangeStart) + " ~ " + TIME_FMT.format(rangeEnd), null, null);
        List<AudResultEvent> events = queryEvents(projectId, runId, rangeStart, rangeEnd);
        if (events.isEmpty()) {
            throw BizException.invalid("时间范围内没有审计事件，无法生成证据包");
        }
        AuditViews.ChainCheck chain = verifyChain(events);
        if (!chain.valid()) {
            throw new AuditChainBrokenException(0L, chain);
        }
        String exportNo = nextExportNo();
        byte[] report = pdfRenderer.render(reportModel(exportNo, events, rangeStart, rangeEnd, chain));
        byte[] eventsXlsx = evidenceWriter.write(events);
        List<Map<String, Object>> files = new ArrayList<>();
        files.add(fileEntry("report.pdf", report, 0));
        files.add(fileEntry("events.xlsx", eventsXlsx, events.size()));
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("exportNo", exportNo);
        manifest.put("generatedAt", TIME_FMT.format(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS)));
        manifest.put("generatedBy", actorName());
        manifest.put("projectId", projectId == null ? 0L : projectId);
        manifest.put("runId", runId);
        manifest.put("rangeStart", TIME_FMT.format(rangeStart));
        manifest.put("rangeEnd", TIME_FMT.format(rangeEnd));
        manifest.put("itemCount", events.size());
        manifest.put("tailHash", chain.tailHash());
        manifest.put("signatureAlgorithm", "HMAC-SHA256");
        manifest.put("files", files);
        byte[] manifestBytes = JsonUtil.toJson(manifest).getBytes(StandardCharsets.UTF_8);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("report.pdf", report);
        entries.put("events.xlsx", eventsXlsx);
        entries.put("manifest.json", manifestBytes);
        byte[] zip = zip(entries);
        String relativePath = fileStore.store("audit", exportNo + ".zip", zip);
        AudExportLog entity = new AudExportLog();
        entity.setId(IdGen.nextId());
        entity.setExportNo(exportNo);
        entity.setProjectId(projectId == null ? 0L : projectId);
        entity.setRunId(runId);
        entity.setRangeStart(rangeStart);
        entity.setRangeEnd(rangeEnd);
        entity.setItemCount(events.size());
        entity.setFilePath(relativePath);
        entity.setFileSize((long) zip.length);
        entity.setChecksum(ReportFileStore.sha256(zip));
        entity.setTailHash(chain.tailHash());
        entity.setSignature(sign(manifestBytes));
        entity.setActorId(UserContext.currentUserId());
        entity.setExpireAt(LocalDateTime.now().plusHours(expireHours));
        logMapper.insert(entity);
        log.info("审计证据包已生成 exportNo={} items={} size={}", exportNo, events.size(), zip.length);
        return AuditViews.ExportView.of(entity);
    }

    /** 查询导出记录，不存在返回 CS-AUD-1202。 */
    public AuditViews.ExportView get(Long id) {
        AudExportLog entity = id == null ? null : logMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCodes.AUD_EXPORT_NOT_FOUND, "审计证据包不存在");
        }
        return AuditViews.ExportView.of(entity);
    }

    /** 校验证据包：重算签名、ZIP 摘要、包内文件哈希与哈希链，四项全通过才判定有效。 */
    public AuditViews.VerifyOutcome verify(Long id) {
        AudExportLog entity = id == null ? null : logMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCodes.AUD_EXPORT_NOT_FOUND, "审计证据包不存在");
        }
        if (!fileStore.exists(entity.getFilePath())) {
            throw new BizException(ErrorCodes.AUD_EXPORT_NOT_FOUND, "审计证据包文件不存在或已被清理");
        }
        byte[] zipBytes = read(fileStore.absolute(entity.getFilePath()).toString());
        boolean checksumValid = ReportFileStore.sha256(zipBytes).equals(entity.getChecksum());
        Map<String, byte[]> entries = unzip(zipBytes);
        byte[] manifestBytes = entries.get("manifest.json");
        boolean signatureValid = manifestBytes != null && sign(manifestBytes).equals(entity.getSignature());
        boolean filesValid = manifestBytes != null && filesValid(manifestBytes, entries);
        List<AudResultEvent> events = queryEvents(entity.getProjectId(), entity.getRunId(), entity.getRangeStart(),
                entity.getRangeEnd());
        AuditViews.ChainCheck chain = verifyChain(events);
        boolean chainValid = chain.valid();
        boolean contentChanged = events.size() != (entity.getItemCount() == null ? 0 : entity.getItemCount())
                || !Objects.equals(chain.tailHash(), entity.getTailHash());
        boolean valid = checksumValid && signatureValid && filesValid && chainValid;
        String message = valid
                ? (contentChanged ? "证据包校验通过；导出后范围内产生了新事件，链尾已前移" : "证据包校验通过")
                : "证据包校验未通过：签名=" + signatureValid + "，摘要=" + checksumValid + "，文件=" + filesValid
                + "，链=" + chainValid;
        return new AuditViews.VerifyOutcome(valid, signatureValid, checksumValid, chainValid, filesValid,
                contentChanged, events.size(), chain.tailHash(), chain.brokenSeqNo(), message);
    }

    private List<AudResultEvent> queryEvents(Long projectId, Long runId, LocalDateTime rangeStart,
                                             LocalDateTime rangeEnd) {
        return eventMapper.selectList(Wrappers.lambdaQuery(AudResultEvent.class)
                .eq(projectId != null && projectId > 0, AudResultEvent::getProjectId, projectId)
                .eq(runId != null, AudResultEvent::getRunId, runId)
                .ge(rangeStart != null, AudResultEvent::getOccurredAt, rangeStart)
                .le(rangeEnd != null, AudResultEvent::getOccurredAt, rangeEnd)
                .orderByAsc(AudResultEvent::getProjectId).orderByAsc(AudResultEvent::getSeqNo));
    }

    /**
     * 按项目分组校验哈希链：跨项目导出时每个项目各自成链，不能跨项目比较 hash_prev；
     * 聚合结论的链尾哈希取导出序列最后一条事件的 hash_cur。
     */
    private AuditViews.ChainCheck verifyChain(List<AudResultEvent> events) {
        Map<Long, List<AudResultEvent>> grouped = new LinkedHashMap<>();
        for (AudResultEvent event : events) {
            grouped.computeIfAbsent(event.getProjectId(), key -> new ArrayList<>()).add(event);
        }
        for (List<AudResultEvent> segment : grouped.values()) {
            AuditViews.ChainCheck check = chainService.verifySegment(segment);
            if (!check.valid()) {
                return check;
            }
            Long firstSeq = segment.get(0).getSeqNo();
            if (firstSeq != null && firstSeq == 1L
                    && !AuditChainService.GENESIS_HASH.equals(segment.get(0).getHashPrev())) {
                return new AuditViews.ChainCheck(false, events.size(), 0, AuditChainService.GENESIS_HASH, null,
                        firstSeq, segment.get(0).getId(), "链首前置哈希不是 64 个 0，链被截断或篡改");
            }
        }
        String tail = events.isEmpty() ? AuditChainService.GENESIS_HASH
                : events.get(events.size() - 1).getHashCur();
        return new AuditViews.ChainCheck(true, events.size(), events.size(), AuditChainService.GENESIS_HASH,
                tail, null, null, "链完整");
    }

    private ReportModel reportModel(String exportNo, List<AudResultEvent> events, LocalDateTime rangeStart,
                                    LocalDateTime rangeEnd, AuditViews.ChainCheck chain) {
        ReportModel model = new ReportModel();
        model.setReportNo(exportNo);
        model.setTitle("结果审计证据包");
        model.setReportType(Enums.ReportType.AUDIT.name());
        model.setProjectName(events.isEmpty() ? "全部项目" : "项目 " + events.get(0).getProjectId());
        model.setScope(TIME_FMT.format(rangeStart) + " ~ " + TIME_FMT.format(rangeEnd));
        model.setRuleVersion("哈希链 " + chain.tailHash().substring(0, 12));
        model.setGeneratedBy(actorName());
        model.setGeneratedAt(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        model.setClassification("内部公开");
        ReportModel.Summary summary = new ReportModel.Summary();
        summary.setTotal(events.size());
        model.setSummary(summary);
        List<List<String>> rows = new ArrayList<>(events.size());
        // add by ydlixd 20261210 已核对：此处的 nvl(...) 是本类私有 Java 静态方法（空值转 "-"），不是 Oracle NVL 函数，SQL 中不含该函数（扫描误报）
        for (AudResultEvent event : events) {
            rows.add(List.of(String.valueOf(event.getSeqNo()),
                    event.getOccurredAt() == null ? "-" : TIME_FMT.format(event.getOccurredAt()),
                    String.valueOf(event.getProjectId()), String.valueOf(event.getIssueId()),
                    nvl(event.getAction()), nvl(event.getActorName()), nvl(event.getHashPrev()),
                    nvl(event.getHashCur())));
        }
        ReportModel.Section detail = new ReportModel.Section("事件清单",
                List.of("序号", "发生时间", "项目", "问题", "动作", "操作人", "前置哈希", "当前哈希"), rows);
        detail.setWidths(new int[]{1, 3, 1, 1, 2, 2, 4, 4});
        List<ReportModel.Section> sections = new ArrayList<>();
        sections.add(detail);
        sections.add(new ReportModel.Section("链校验摘要", List.of("校验项", "结果"), List.of(
                List.of("事件条数", String.valueOf(events.size())),
                List.of("链尾哈希", chain.tailHash()),
                List.of("校验结论", chain.valid() ? "通过" : "断裂"))));
        model.setSections(sections);
        return model;
    }

    private Map<String, Object> fileEntry(String name, byte[] content, int rows) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("name", name);
        entry.put("size", content.length);
        entry.put("rows", rows);
        entry.put("sha256", ReportFileStore.sha256(content));
        return entry;
    }

    /** 证据包签名：HMAC-SHA256 over manifest 字节，Base64 输出。 */
    private String sign(byte[] content) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(credentialKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getEncoder().encodeToString(mac.doFinal(content));
        } catch (Exception e) {
            throw new BizException(ErrorCodes.AUD_SIGNATURE_INVALID, "证据包签名计算失败", e);
        }
    }

    private boolean filesValid(byte[] manifestBytes, Map<String, byte[]> entries) {
        Map<String, Object> manifest = JsonUtil.fromJson(new String(manifestBytes, StandardCharsets.UTF_8), Map.class);
        Object files = manifest == null ? null : manifest.get("files");
        if (!(files instanceof List<?> list) || list.isEmpty()) {
            return false;
        }
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> file)) {
                return false;
            }
            String name = String.valueOf(file.get("name"));
            String sha256 = String.valueOf(file.get("sha256"));
            byte[] content = entries.get(name);
            if (content == null || !ReportFileStore.sha256(content).equals(sha256)) {
                return false;
            }
        }
        return true;
    }

    private byte[] zip(Map<String, byte[]> entries) {
        try (ByteArrayOutputStream buffer = new ByteArrayOutputStream();
             ZipOutputStream zip = new ZipOutputStream(buffer)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
            zip.finish();
            return buffer.toByteArray();
        } catch (Exception e) {
            throw new BizException(ErrorCodes.SYS_INTERNAL, "证据包打包失败：" + e.getMessage(), e);
        }
    }

    private Map<String, byte[]> unzip(byte[] content) {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(content))) {
            ZipEntry entry;
            byte[] chunk = new byte[8192];
            while ((entry = zip.getNextEntry()) != null) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                int read;
                while ((read = zip.read(chunk)) > 0) {
                    buffer.write(chunk, 0, read);
                }
                entries.put(entry.getName(), buffer.toByteArray());
            }
        } catch (Exception e) {
            throw new BizException(ErrorCodes.AUD_EXPORT_NOT_FOUND, "证据包解压失败：" + e.getMessage(), e);
        }
        return entries;
    }

    private byte[] read(String path) {
        try {
            return Files.readAllBytes(java.nio.file.Paths.get(path));
        } catch (Exception e) {
            throw new BizException(ErrorCodes.AUD_EXPORT_NOT_FOUND, "证据包读取失败：" + e.getMessage(), e);
        }
    }

    private String nextExportNo() {
        String prefix = "E" + LocalDate.now().format(NO_DATE);
        Long count = logMapper.selectCount(Wrappers.lambdaQuery(AudExportLog.class)
                .likeRight(AudExportLog::getExportNo, prefix));
        return prefix + String.format("%06d", (count == null ? 0L : count) + 1);
    }

    private String actorName() {
        UserContext.UserPrincipal principal = UserContext.current();
        String display = principal.getDisplayName();
        return display == null || display.isBlank() ? principal.getUsername() : display;
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }
}
