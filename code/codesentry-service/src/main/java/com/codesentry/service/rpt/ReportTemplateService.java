package com.codesentry.service.rpt;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.RptTemplate;
import com.codesentry.dao.mapper.RptTemplateMapper;
import com.codesentry.service.iam.support.AuditLogWriter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 报表模板服务：模板登记（落盘 + 校验值 + 唯一性）、停用与生成报表时的有效模板解析。
 * <p>模板文件统一落在 {@code codesentry.report.output-dir/templates/} 下，
 * 数据库只保存相对路径与 SHA-256，便于备份与迁移。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportTemplateService {

    /** 支持的报表类型。 */
    private static final Set<String> REPORT_TYPES = Set.of("PATROL", "QUALITY", "AUDIT");

    /** 支持的输出格式。 */
    private static final Set<String> FORMATS = Set.of("PDF", "EXCEL", "WORD");

    /** 模板存放子目录。 */
    private static final String TEMPLATE_FOLDER = "templates";

    /** 模板状态：有效。 */
    public static final String STATUS_ACTIVE = "ACTIVE";

    /** 模板状态：已停用。 */
    public static final String STATUS_RETIRED = "RETIRED";

    private final RptTemplateMapper templateMapper;
    private final ReportFileStore fileStore;
    private final AuditLogWriter auditLogWriter;

    /**
     * 登记报表模板：校验类型/格式、解码内容、计算 SHA-256 并落盘，
     * 同一 (reportType, format, templateVersion) 只允许一条未删除记录。
     *
     * @param reportType      报表类型 PATROL/QUALITY/AUDIT
     * @param format          输出格式 PDF/EXCEL/WORD
     * @param templateName    模板名称
     * @param templateVersion 模板版本号
     * @param contentBase64   Base64 编码的模板文件内容
     * @param remark          说明
     * @return 落库后的模板实体
     */
    @Transactional(rollbackFor = Exception.class)
    public RptTemplate create(String reportType, String format, String templateName, String templateVersion,
                              String contentBase64, String remark) {
        String type = normalizeType(reportType);
        String formatCode = normalizeFormat(format);
        if (!StringUtils.hasText(templateName)) {
            throw BizException.invalid("模板名称不能为空");
        }
        if (!StringUtils.hasText(templateVersion)) {
            throw BizException.invalid("模板版本号不能为空");
        }
        String version = templateVersion.trim();
        byte[] content = decodeContent(contentBase64);
        Long duplicated = templateMapper.selectCount(Wrappers.lambdaQuery(RptTemplate.class)
                .eq(RptTemplate::getReportType, type)
                .eq(RptTemplate::getFormat, formatCode)
                .eq(RptTemplate::getTemplateVersion, version));
        if (duplicated != null && duplicated > 0) {
            throw new BizException(ErrorCodes.SYS_IDEMPOTENT_CONFLICT,
                    "同一报表类型/格式/版本号的模板已存在：" + type + "/" + formatCode + "/" + version);
        }

        String templateCode = templateCode(type, formatCode);
        String fileName = templateCode + "-" + safeToken(version) + "." + extension(formatCode);
        String storagePath = fileStore.store(TEMPLATE_FOLDER, fileName, content);

        RptTemplate entity = new RptTemplate();
        entity.setId(IdGen.nextId());
        entity.setTemplateCode(templateCode);
        entity.setTemplateName(templateName.trim());
        entity.setReportType(type);
        entity.setFormat(formatCode);
        entity.setTemplateVersion(version);
        entity.setStoragePath(storagePath);
        entity.setChecksum(ReportFileStore.sha256(content));
        entity.setStatus(STATUS_ACTIVE);
        entity.setRemark(remark);
        try {
            templateMapper.insert(entity);
        } catch (DataIntegrityViolationException e) {
            throw new BizException(ErrorCodes.SYS_IDEMPOTENT_CONFLICT,
                    "同一报表类型/格式/版本号的模板已存在：" + type + "/" + formatCode + "/" + version);
        }
        log.info("报表模板已登记 id={} code={} version={} sha256={}", entity.getId(), templateCode, version,
                entity.getChecksum());
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("templateCode", templateCode);
        snapshot.put("reportType", type);
        snapshot.put("format", formatCode);
        snapshot.put("templateVersion", version);
        snapshot.put("checksum", entity.getChecksum());
        auditLogWriter.record("RPT", "TEMPLATE_CREATE", "RPT_TEMPLATE", String.valueOf(entity.getId()), "SUCCESS",
                snapshot);
        return entity;
    }

    /**
     * 停用模板：置为 RETIRED，已生成的报表不受影响（其 template_code 已固化在 rpt_report）。
     * 重复停用保持幂等。
     *
     * @param id 模板 ID
     * @return 停用后的模板实体
     */
    @Transactional(rollbackFor = Exception.class)
    public RptTemplate retire(Long id) {
        RptTemplate template = id == null ? null : templateMapper.selectById(id);
        if (template == null) {
            throw BizException.notFound("报表模板");
        }
        if (STATUS_RETIRED.equals(template.getStatus())) {
            return template;
        }
        template.setStatus(STATUS_RETIRED);
        templateMapper.updateById(template);
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("templateCode", template.getTemplateCode());
        snapshot.put("templateVersion", template.getTemplateVersion());
        snapshot.put("status", STATUS_RETIRED);
        auditLogWriter.record("RPT", "TEMPLATE_RETIRE", "RPT_TEMPLATE", String.valueOf(template.getId()), "SUCCESS",
                snapshot);
        return template;
    }

    /**
     * 解析指定类型与格式下当前有效的模板：取最近登记的一条 ACTIVE 模板，没有则返回 null。
     *
     * @param reportType 报表类型
     * @param format     输出格式
     * @return 有效模板，可能为空
     */
    public RptTemplate resolveActive(String reportType, String format) {
        if (reportType == null || format == null) {
            return null;
        }
        return templateMapper.selectOne(Wrappers.lambdaQuery(RptTemplate.class)
                .eq(RptTemplate::getReportType, reportType.toUpperCase(Locale.ROOT))
                .eq(RptTemplate::getFormat, format.toUpperCase(Locale.ROOT))
                .eq(RptTemplate::getStatus, STATUS_ACTIVE)
                .orderByDesc(RptTemplate::getCreatedAt)
                .orderByDesc(RptTemplate::getId)
                .last("LIMIT 1"));
    }

    /** 查询模板列表，按类型、格式、状态过滤，结果按类型/格式/版本排序。 */
    public List<RptTemplate> list(String reportType, String format, String status) {
        return templateMapper.selectList(Wrappers.lambdaQuery(RptTemplate.class)
                .eq(StringUtils.hasText(reportType), RptTemplate::getReportType, upper(reportType))
                .eq(StringUtils.hasText(format), RptTemplate::getFormat, upper(format))
                .eq(StringUtils.hasText(status), RptTemplate::getStatus, upper(status))
                .orderByAsc(RptTemplate::getReportType)
                .orderByAsc(RptTemplate::getFormat)
                .orderByDesc(RptTemplate::getCreatedAt));
    }

    /** 模板编码规则：TPL-{报表类型}-{格式}。 */
    public static String templateCode(String reportType, String format) {
        return "TPL-" + reportType + "-" + format;
    }

    /** 校验并归一化报表类型。 */
    private String normalizeType(String value) {
        String type = upper(value);
        if (type == null || !REPORT_TYPES.contains(type)) {
            throw BizException.invalid("报表类型仅支持 PATROL/QUALITY/AUDIT");
        }
        return type;
    }

    /** 校验并归一化输出格式。 */
    private String normalizeFormat(String value) {
        String format = upper(value);
        if (format == null || !FORMATS.contains(format)) {
            throw new BizException(ErrorCodes.RPT_FORMAT_UNSUPPORTED, "报表格式仅支持 PDF/EXCEL/WORD");
        }
        return format;
    }

    /** 解码 Base64 模板内容，容忍换行与 URL 安全字符集。 */
    private byte[] decodeContent(String contentBase64) {
        if (!StringUtils.hasText(contentBase64)) {
            throw BizException.invalid("模板内容不能为空");
        }
        String normalized = contentBase64.replaceAll("\\s+", "");
        try {
            byte[] content = Base64.getDecoder().decode(normalized);
            if (content.length == 0) {
                throw BizException.invalid("模板内容不能为空");
            }
            return content;
        } catch (IllegalArgumentException e) {
            try {
                byte[] content = Base64.getUrlDecoder().decode(normalized);
                if (content.length == 0) {
                    throw BizException.invalid("模板内容不能为空");
                }
                return content;
            } catch (IllegalArgumentException ignored) {
                throw BizException.invalid("模板内容不是合法的 Base64 编码");
            }
        }
    }

    /** 版本号转安全文件名片段，只保留字母数字与 ._-，空值退化为 v1。 */
    private static String safeToken(String version) {
        String token = version.replaceAll("[^\\p{L}\\p{N}._-]", "-");
        return token.isBlank() ? "v1" : token;
    }

    /** 格式到文件扩展名映射。 */
    private static String extension(String format) {
        // add by ydlixd 20261210 已核对：本 switch 已含 default 分支（未知格式按 xlsx），无需补充（扫描误报）
        return switch (format) {
            case "PDF" -> "pdf";
            case "WORD" -> "docx";
            default -> "xlsx";
        };
    }

    private static String upper(String value) {
        return value == null || value.isBlank() ? null : value.trim().toUpperCase(Locale.ROOT);
    }
}
