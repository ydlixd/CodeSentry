package com.codesentry.service.off;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.security.UserContext;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.OffPackage;
import com.codesentry.dao.entity.OffPackageApply;
import com.codesentry.dao.mapper.OffPackageApplyMapper;
import com.codesentry.dao.mapper.OffPackageMapper;
import com.codesentry.service.iam.support.AuditLogWriter;
import com.codesentry.service.security.SecurityKeyService;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 离线包服务：分页查询与导入（规则包/漏洞库包）。
 * <p>导入校验顺序为"摘要 → 签名"：先比对 {@code sha256} 与内容摘要（不符 CS-SYS-1001），
 * 再校验 HMAC-SHA256 签名（不符 CS-RUL-6004）；成功后同类型旧包置 SUPERSEDED，
 * 并写一条 {@code off_package_apply} 导入记录与 OFFLINE 审计日志。</p>
 */
@Slf4j
@Service
public class OfflinePackageService {

    /** 支持的包类型。 */
    private static final Set<String> PACKAGE_TYPES = Set.of("RULE", "VULN");

    /** 包状态：生效。 */
    private static final String STATUS_ACTIVE = "ACTIVE";

    /** 包状态：被同类新包取代。 */
    private static final String STATUS_SUPERSEDED = "SUPERSEDED";

    /** 导入记录状态：成功。 */
    private static final String APPLY_SUCCESS = "SUCCESS";

    /** 包编号时间戳格式。 */
    private static final DateTimeFormatter NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final OffPackageMapper packageMapper;
    private final OffPackageApplyMapper applyMapper;
    private final AuditLogWriter auditLogWriter;
    private final String credentialKey;

    public OfflinePackageService(OffPackageMapper packageMapper, OffPackageApplyMapper applyMapper,
                                 AuditLogWriter auditLogWriter,
                                 SecurityKeyService securityKeys) {
        this.packageMapper = packageMapper;
        this.applyMapper = applyMapper;
        this.auditLogWriter = auditLogWriter;
        this.credentialKey = securityKeys.credentialKey();
    }

    /**
     * 分页查询离线包，支持按包类型过滤与文件名关键字搜索。
     *
     * @param query       分页参数
     * @param packageType 包类型 RULE/VULN，可为空
     * @return 分页结果，按导入时间倒序
     */
    public PageResult<OffViews.PackageView> list(PageQuery query, String packageType) {
        String type = StringUtils.hasText(packageType) ? packageType.trim().toUpperCase(Locale.ROOT) : null;
        Page<OffPackage> page = new Page<>(query.getPage(), query.getSize());
        LambdaQueryWrapper<OffPackage> wrapper = Wrappers.lambdaQuery(OffPackage.class)
                .eq(type != null, OffPackage::getPackageType, type)
                .like(StringUtils.hasText(query.getKeyword()), OffPackage::getFileName, query.getKeyword())
                .orderByDesc(OffPackage::getImportedAt)
                .orderByDesc(OffPackage::getId);
        Page<OffPackage> result = packageMapper.selectPage(page, wrapper);
        List<OffViews.PackageView> items = result.getRecords().stream().map(this::toView).toList();
        return PageResult.of(result.getTotal(), query.getPage(), query.getSize(), items);
    }

    /**
     * 导入离线包：校验摘要与签名后落库，并登记导入记录。
     *
     * @param packageType   包类型 RULE/VULN
     * @param fileName      原始文件名
     * @param version       包版本
     * @param contentBase64 Base64 编码的包内容
     * @param sha256        调用方声明的 SHA-256 十六进制摘要
     * @param signature     Base64 编码的 HMAC-SHA256 签名
     * @return 导入后的包视图
     */
    @Transactional(rollbackFor = Exception.class)
    public OffViews.PackageView importPackage(String packageType, String fileName, String version,
                                              String contentBase64, String sha256, String signature) {
        String type = StringUtils.hasText(packageType)
                ? packageType.trim().toUpperCase(Locale.ROOT) : null;
        if (type == null || !PACKAGE_TYPES.contains(type)) {
            throw BizException.invalid("离线包类型仅支持 RULE/VULN");
        }
        if (!StringUtils.hasText(fileName)) {
            throw BizException.invalid("文件名不能为空");
        }
        if (!StringUtils.hasText(version)) {
            throw BizException.invalid("包版本不能为空");
        }
        byte[] content = OffCrypto.decodeBase64(contentBase64);
        String actualSha = OffCrypto.sha256Hex(content);
        if (!StringUtils.hasText(sha256) || !actualSha.equalsIgnoreCase(sha256.trim())) {
            throw BizException.invalid("离线包摘要校验失败：声明 " + sha256 + "，实际 " + actualSha);
        }
        if (!OffCrypto.hmacMatches(credentialKey, content, signature)) {
            throw new BizException(ErrorCodes.RUL_PACK_SIGNATURE, "离线包签名校验失败");
        }

        String targetVersion = truncate(version.trim(), 32);
        OffPackage previous = latestActive(type);
        String beforeVersion = previous == null ? null : previous.getVersion();
        packageMapper.update(null, Wrappers.lambdaUpdate(OffPackage.class)
                .eq(OffPackage::getPackageType, type)
                .eq(OffPackage::getStatus, STATUS_ACTIVE)
                .set(OffPackage::getStatus, STATUS_SUPERSEDED));

        LocalDateTime now = LocalDateTime.now();
        long id = IdGen.nextId();
        // 包编号 = PKG-{类型}-{yyyyMMddHHmmss}-{ID 后 6 位}，保证同一秒多次导入也不撞唯一键
        String packageNo = "PKG-" + type + "-" + NO_FORMAT.format(now) + "-"
                + String.format("%06d", Math.abs(id % 1_000_000L));

        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("packageNo", packageNo);
        manifest.put("packageType", type);
        manifest.put("fileName", fileName);
        manifest.put("version", targetVersion);
        manifest.put("sha256", actualSha);
        manifest.put("size", content.length);

        OffPackage entity = new OffPackage();
        entity.setId(id);
        entity.setPackageNo(packageNo);
        entity.setPackageType(type);
        entity.setFileName(truncate(fileName.trim(), 256));
        entity.setFileSize((long) content.length);
        entity.setVersion(targetVersion);
        entity.setSignatureAlg(OffCrypto.HMAC_ALGORITHM);
        entity.setSignature(signature);
        entity.setManifestJson(JsonUtil.toJson(manifest));
        entity.setItemCount(0);
        entity.setStatus(STATUS_ACTIVE);
        entity.setImportedBy(UserContext.currentUserId());
        entity.setImportedAt(now);
        packageMapper.insert(entity);

        OffPackageApply apply = new OffPackageApply();
        apply.setId(IdGen.nextId());
        apply.setPackageId(entity.getId());
        apply.setPackageNo(packageNo);
        apply.setApplyType("IMPORT");
        apply.setTargetVersion(targetVersion);
        apply.setBeforeVersion(beforeVersion);
        apply.setStatus(APPLY_SUCCESS);
        apply.setOperatorId(UserContext.currentUserId());
        apply.setAppliedAt(now);
        apply.setResultMsg("导入成功，包大小 " + content.length + " 字节");
        applyMapper.insert(apply);

        log.info("离线包已导入 packageNo={} type={} version={} size={}", packageNo, type, targetVersion,
                content.length);
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("packageNo", packageNo);
        snapshot.put("packageType", type);
        snapshot.put("version", targetVersion);
        snapshot.put("beforeVersion", beforeVersion);
        snapshot.put("sha256", actualSha);
        snapshot.put("size", content.length);
        auditLogWriter.record("OFFLINE", "PACKAGE_IMPORT", "OFF_PACKAGE", packageNo, "SUCCESS", snapshot);
        return toView(entity);
    }

    /** 查询同类型当前生效的包，用于记录"操作前生效版本"。 */
    private OffPackage latestActive(String packageType) {
        return packageMapper.selectOne(Wrappers.lambdaQuery(OffPackage.class)
                .eq(OffPackage::getPackageType, packageType)
                .eq(OffPackage::getStatus, STATUS_ACTIVE)
                .orderByDesc(OffPackage::getId)
                .last("LIMIT 1"));
    }

    /** 实体转视图：sha256 从 manifest_json 快照中读取（off_package 无独立摘要列）。 */
    private OffViews.PackageView toView(OffPackage entity) {
        return new OffViews.PackageView(entity.getId(), entity.getPackageNo(), entity.getPackageType(),
                entity.getVersion(), entity.getFileName(), entity.getFileSize(), manifestSha(entity.getManifestJson()),
                entity.getStatus(), entity.getImportedAt(), entity.getImportedBy());
    }

    /** 从清单快照中读取 sha256，解析失败返回 null。 */
    private String manifestSha(String manifestJson) {
        if (!StringUtils.hasText(manifestJson)) {
            return null;
        }
        try {
            JsonNode node = JsonUtil.mapper().readTree(manifestJson);
            JsonNode sha = node == null ? null : node.get("sha256");
            return sha == null || sha.isNull() ? null : sha.asText();
        } catch (Exception e) {
            log.warn("离线包清单解析失败：{}", e.getMessage());
            return null;
        }
    }

    /** 超长文本截断，避免超出列宽。 */
    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
