package com.codesentry.service.off;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 离线能力的对外视图集合：许可详情、离线包列表项与升级包（占位）项。
 */
public final class OffViews {

    private OffViews() {
    }

    /**
     * 离线许可详情：无记录时 {@code status=UNLICENSED} 且其余字段为空。
     *
     * @param status        UNLICENSED/ACTIVE/EXPIRED
     * @param subject       授权主体
     * @param repoLimit     仓库数上限
     * @param features      特性清单
     * @param notBefore     生效时间
     * @param notAfter      到期时间
     * @param remainingDays 剩余天数，到期后为 0
     * @param fingerprint   部署指纹
     * @param activatedAt   激活时间
     */
    public record LicenseView(String status, String subject, Integer repoLimit, List<String> features,
                              LocalDateTime notBefore, LocalDateTime notAfter, Integer remainingDays,
                              String fingerprint, LocalDateTime activatedAt) {

        /** 未授权视图：状态 UNLICENSED，其余字段为空。 */
        public static LicenseView unlicensed() {
            return new LicenseView("UNLICENSED", null, null, List.of(), null, null, null, null, null);
        }
    }

    /**
     * 离线包列表项。
     *
     * @param id         包 ID
     * @param packageNo  包编号
     * @param packageType 包类型 RULE/VULN
     * @param version    版本号
     * @param fileName   原始文件名
     * @param size       字节数
     * @param sha256     内容 SHA-256
     * @param status     状态 ACTIVE/SUPERSEDED
     * @param importedAt 导入时间
     * @param importedBy 导入人
     */
    public record PackageView(Long id, String packageNo, String packageType, String version, String fileName,
                              Long size, String sha256, String status, LocalDateTime importedAt, Long importedBy) {
    }

    /**
     * 升级包（占位）：本期不支持在线升级，仅保持接口形状。
     *
     * @param upgradeNo  升级包编号
     * @param version    目标版本
     * @param packageType 包类型
     * @param releasedAt 发布时间
     */
    public record UpgradeView(String upgradeNo, String version, String packageType, LocalDateTime releasedAt) {
    }
}
