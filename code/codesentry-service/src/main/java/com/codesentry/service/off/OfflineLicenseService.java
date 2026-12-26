package com.codesentry.service.off;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.codesentry.common.error.BizException;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.OffLicense;
import com.codesentry.dao.entity.SysConfig;
import com.codesentry.dao.mapper.OffLicenseMapper;
import com.codesentry.dao.mapper.SysConfigMapper;
import com.codesentry.service.iam.support.AuditLogWriter;
import com.codesentry.service.security.SecurityKeyService;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 离线许可服务：许可详情查询与激活。
 * <p>许可文本为 Base64(JSON)，签名算法为 HMAC-SHA256（密钥取 {@code codesentry.security.credential-key}，
 * 输入为解码后的 JSON 原始字节，输出标准 Base64）。同一套部署只保留一条 ACTIVE 记录，旧记录在激活时置 EXPIRED。</p>
 */
@Slf4j
@Service
public class OfflineLicenseService {

    /** 许可状态：已激活。 */
    private static final String STATUS_ACTIVE = "ACTIVE";

    /** 许可状态：已过期。 */
    private static final String STATUS_EXPIRED = "EXPIRED";

    /** 许可状态：未授权。 */
    private static final String STATUS_UNLICENSED = "UNLICENSED";

    /** 特性清单在 sys_config 中的键（off_license 无特性列，落参数表）。 */
    private static final String FEATURE_CONFIG_KEY = "off.license.features";

    private final OffLicenseMapper licenseMapper;
    private final SysConfigMapper configMapper;
    private final AuditLogWriter auditLogWriter;
    private final String credentialKey;

    public OfflineLicenseService(OffLicenseMapper licenseMapper, SysConfigMapper configMapper,
                                 AuditLogWriter auditLogWriter,
                                 SecurityKeyService securityKeys) {
        this.licenseMapper = licenseMapper;
        this.configMapper = configMapper;
        this.auditLogWriter = auditLogWriter;
        this.credentialKey = securityKeys.credentialKey();
    }

    /**
     * 查询当前许可：无记录返回 UNLICENSED，已过到期时间返回 EXPIRED。
     *
     * @return 许可详情
     */
    public OffViews.LicenseView current() {
        OffLicense license = latest();
        if (license == null) {
            return OffViews.LicenseView.unlicensed();
        }
        List<String> features = features();
        return new OffViews.LicenseView(effectiveStatus(license), license.getCustomer(), license.getMaxRepos(),
                features, license.getIssuedAt(), license.getExpireAt(), remainingDays(license.getExpireAt()),
                license.getDeployFingerprint(), license.getCreatedAt());
    }

    /**
     * 激活离线许可：解码 Base64 → 解析 JSON → 校验 HMAC-SHA256 签名 → 落库并失效旧许可。
     *
     * @param licenseText Base64 编码的许可 JSON
     * @param signature   Base64 编码的 HMAC-SHA256 签名
     * @return 激活后的许可详情
     */
    @Transactional(rollbackFor = Exception.class)
    public OffViews.LicenseView activate(String licenseText, String signature) {
        byte[] jsonBytes = OffCrypto.decodeBase64(licenseText);
        JsonNode root = parseJson(jsonBytes);
        if (!OffCrypto.hmacMatches(credentialKey, jsonBytes, signature)) {
            // ErrorCodes 未登记 CS-OFF-1001（common 模块由主控维护），按契约统一降级为 CS-SYS-1001
            throw BizException.invalid("许可签名校验失败");
        }
        String subject = text(root, "subject");
        Integer repoLimit = intOrNull(root, "repoLimit");
        List<String> features = stringList(root, "features");
        String fingerprint = text(root, "fingerprint");
        LocalDateTime notBefore = time(root, "notBefore");
        LocalDateTime notAfter = time(root, "notAfter");
        if (notAfter == null) {
            throw BizException.invalid("许可缺少到期时间 notAfter");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime issuedAt = notBefore == null ? now : notBefore;

        // 同一部署只保留一条 ACTIVE，旧记录置 EXPIRED
        licenseMapper.update(null, Wrappers.lambdaUpdate(OffLicense.class)
                .eq(OffLicense::getStatus, STATUS_ACTIVE)
                .set(OffLicense::getStatus, STATUS_EXPIRED));

        long id = IdGen.nextId();
        OffLicense entity = new OffLicense();
        entity.setId(id);
        entity.setLicenseNo("LIC-" + id);
        entity.setCustomer(StringUtils.hasText(subject) ? truncate(subject, 128) : "未署名授权");
        entity.setDeployFingerprint(StringUtils.hasText(fingerprint) ? truncate(fingerprint, 64) : "ANY");
        entity.setMaxRepos(repoLimit);
        entity.setIssuedAt(issuedAt);
        entity.setExpireAt(notAfter);
        entity.setSignatureAlg(OffCrypto.HMAC_ALGORITHM);
        entity.setFileHash(OffCrypto.sha256Hex(jsonBytes));
        entity.setStatus(STATUS_ACTIVE);
        licenseMapper.insert(entity);
        saveFeatures(features);

        log.info("离线许可已激活 licenseNo={} subject={} expireAt={}", entity.getLicenseNo(), entity.getCustomer(),
                notAfter);
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("licenseNo", entity.getLicenseNo());
        snapshot.put("subject", entity.getCustomer());
        snapshot.put("repoLimit", repoLimit);
        snapshot.put("features", features);
        snapshot.put("notBefore", issuedAt);
        snapshot.put("notAfter", notAfter);
        snapshot.put("fingerprint", entity.getDeployFingerprint());
        auditLogWriter.record("OFFLINE", "LICENSE_ACTIVATE", "OFF_LICENSE", entity.getLicenseNo(), "SUCCESS",
                snapshot);
        return current();
    }

    /**
     * 查询可用升级包：本期未实现在线升级，固定返回空列表，保持接口形状。
     *
     * @return 空列表
     */
    public List<OffViews.UpgradeView> upgrades() {
        return List.of();
    }

    /** 读取最近一条未删除许可记录。 */
    private OffLicense latest() {
        return licenseMapper.selectOne(Wrappers.lambdaQuery(OffLicense.class)
                .orderByDesc(OffLicense::getId)
                .last("LIMIT 1"));
    }

    /** 计算对外状态：记录为 ACTIVE 但已过到期时间时返回 EXPIRED。 */
    private String effectiveStatus(OffLicense license) {
        String status = license.getStatus();
        if (STATUS_ACTIVE.equals(status) && license.getExpireAt() != null
                && license.getExpireAt().isBefore(LocalDateTime.now())) {
            return STATUS_EXPIRED;
        }
        return STATUS_ACTIVE.equals(status) ? STATUS_ACTIVE : STATUS_EXPIRED;
    }

    /** 剩余天数：按自然日计算，到期后为 0。 */
    private static Integer remainingDays(LocalDateTime expireAt) {
        if (expireAt == null) {
            return null;
        }
        long days = ChronoUnit.DAYS.between(LocalDate.now(), expireAt.toLocalDate());
        return (int) Math.max(0L, days);
    }

    /** 读取 sys_config 中的特性清单，缺失时返回空列表。 */
    private List<String> features() {
        SysConfig config = configMapper.selectOne(Wrappers.lambdaQuery(SysConfig.class)
                .eq(SysConfig::getConfigKey, FEATURE_CONFIG_KEY)
                .last("LIMIT 1"));
        if (config == null || !StringUtils.hasText(config.getConfigValue())) {
            return List.of();
        }
        try {
            return JsonUtil.mapper().readValue(config.getConfigValue(),
                    JsonUtil.mapper().getTypeFactory().constructCollectionType(List.class, String.class));
        } catch (Exception e) {
            log.warn("离线许可特性清单解析失败，按空列表处理：{}", e.getMessage());
            return List.of();
        }
    }

    /** 特性清单写入 sys_config（存在则更新，不存在则新增）。 */
    private void saveFeatures(List<String> features) {
        String json = JsonUtil.toJson(features == null ? List.of() : features);
        SysConfig config = configMapper.selectOne(Wrappers.lambdaQuery(SysConfig.class)
                .eq(SysConfig::getConfigKey, FEATURE_CONFIG_KEY)
                .last("LIMIT 1"));
        if (config == null) {
            config = new SysConfig();
            config.setId(IdGen.nextId());
            config.setConfigKey(FEATURE_CONFIG_KEY);
            config.setConfigValue(json);
            config.setValueType("JSON");
            config.setConfigGroup("COMMON");
            config.setDescription("离线许可特性清单，激活许可时自动写入");
            config.setBuiltin(1);
            config.setEditable(0);
            configMapper.insert(config);
            return;
        }
        config.setConfigValue(json);
        configMapper.updateById(config);
    }

    /** 解析许可 JSON，格式错误抛 CS-SYS-1001。 */
    private JsonNode parseJson(byte[] jsonBytes) {
        try {
            JsonNode node = JsonUtil.mapper().readTree(jsonBytes);
            if (node == null || !node.isObject()) {
                throw BizException.invalid("许可内容不是合法的 JSON 对象");
            }
            return node;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw BizException.invalid("许可内容不是合法的 JSON 对象");
        }
    }

    /** 读取文本字段。 */
    private static String text(JsonNode root, String field) {
        JsonNode node = root.get(field);
        return node == null || node.isNull() ? null : node.asText();
    }

    /** 读取整数字段，缺失或非数值返回 null。 */
    private static Integer intOrNull(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.asInt();
        }
        try {
            return Integer.parseInt(node.asText().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 读取字符串数组字段。 */
    private static List<String> stringList(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull() || !node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>(node.size());
        for (JsonNode item : node) {
            if (item != null && !item.isNull() && StringUtils.hasText(item.asText())) {
                values.add(item.asText());
            }
        }
        return values;
    }

    /** 读取时间字段，支持 ISO 日期时间、带时区时间、纯日期与毫秒/秒时间戳。 */
    private static LocalDateTime time(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            long value = node.asLong();
            Instant instant = value > 100_000_000_000L ? Instant.ofEpochMilli(value) : Instant.ofEpochSecond(value);
            return LocalDateTime.ofInstant(instant, ZoneId.systemDefault());
        }
        String raw = node.asText();
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String value = raw.trim();
        try {
            return LocalDateTime.parse(value);
        } catch (DateTimeParseException ignored) { // codesentry:ignore CS-JAVA-QUALITY-007 CS-JAVA-QUALITY-017 —— 依次尝试多种时间格式，解析失败即尝试下一种，属预期分支
            // 继续尝试其它格式
        }
        try {
            return OffsetDateTime.parse(value).toLocalDateTime();
        } catch (DateTimeParseException ignored) { // codesentry:ignore CS-JAVA-QUALITY-007 CS-JAVA-QUALITY-017 —— 同上：时间格式回退分支
            // 继续尝试纯日期
        }
        try {
            return LocalDate.parse(value).atStartOfDay();
        } catch (DateTimeParseException e) {
            throw BizException.invalid("许可时间字段格式非法：" + field + "=" + raw);
        }
    }

    /** 超长文本截断，避免超出列宽。 */
    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
