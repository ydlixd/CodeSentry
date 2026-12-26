package com.codesentry.api.off;

import com.codesentry.api.off.dto.ActivateLicenseRequest;
import com.codesentry.api.off.dto.ImportPackageRequest;
import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.service.off.OffViews;
import com.codesentry.service.off.OfflineLicenseService;
import com.codesentry.service.off.OfflinePackageService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 离线能力接口：许可查询与激活、升级包（占位）、离线包分页与导入。
 */
@RestController
@RequestMapping("/api/codesentry/v1/offline")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SYS_ADMIN')")
public class OfflineController {

    private final OfflineLicenseService licenseService;
    private final OfflinePackageService packageService;

    /** 查询当前离线许可，无记录返回 UNLICENSED。 */
    @GetMapping("/license")
    public ApiResponse<OffViews.LicenseView> license() {
        return ApiResponse.ok(licenseService.current());
    }

    /** 激活离线许可：校验 HMAC-SHA256 签名后落库。 */
    @PostMapping("/license/activate")
    public ApiResponse<OffViews.LicenseView> activate(@Valid @RequestBody ActivateLicenseRequest request) {
        return ApiResponse.ok(licenseService.activate(request.licenseText(), request.signature()));
    }

    /** 可用升级包列表：本期固定返回空列表，保持接口形状。 */
    @GetMapping("/upgrades")
    public ApiResponse<List<OffViews.UpgradeView>> upgrades() {
        return ApiResponse.ok(licenseService.upgrades());
    }

    /** 离线包分页列表，可按包类型过滤。 */
    @GetMapping("/packages")
    public ApiResponse<PageResult<OffViews.PackageView>> packages(@ModelAttribute PageQuery pageQuery, // codesentry:ignore CS-SKILL-107 —— PageQuery 只含分页与关键词字段，绑定范围受限，不涉及敏感属性
                                                                  @RequestParam(required = false) String packageType) {
        return ApiResponse.ok(packageService.list(pageQuery, packageType));
    }

    /** 导入离线包：校验摘要与签名后入库，并登记导入记录与审计日志。 */
    @PostMapping("/packages/import")
    public ApiResponse<OffViews.PackageView> importPackage(@Valid @RequestBody ImportPackageRequest request) {
        return ApiResponse.ok(packageService.importPackage(request.packageType(), request.fileName(),
                request.version(), request.contentBase64(), request.sha256(), request.signature()));
    }
}
