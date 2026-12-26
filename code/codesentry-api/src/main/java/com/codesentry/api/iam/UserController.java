package com.codesentry.api.iam;

import com.codesentry.api.iam.dto.PreferenceUpdateRequest;
import com.codesentry.api.iam.dto.RoleAssignRequest;
import com.codesentry.api.iam.dto.UserCreateRequest;
import com.codesentry.api.iam.dto.UserUpdateRequest;
import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.service.iam.UserService;
import com.codesentry.service.iam.view.PreferenceView;
import com.codesentry.service.iam.view.UserView;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户接口：用户查询与维护、启用停用、角色分配、界面偏好。
 */
@Tag(name = "用户与权限")
@RestController
@RequestMapping("/api/codesentry/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    /**
     * 分页查询用户，支持关键字与角色过滤。
     */
    @PreAuthorize("hasRole('SYS_ADMIN')")
    @GetMapping
    public ApiResponse<PageResult<UserView>> list(PageQuery query,
                                                  @RequestParam(required = false) String role) {
        return ApiResponse.ok(userService.list(query, role));
    }

    /**
     * 新建用户并绑定角色。
     */
    @PostMapping
    public ApiResponse<UserView> create(@Valid @RequestBody UserCreateRequest request) {
        return ApiResponse.ok(userService.create(request.toEntity(), request.getPassword(),
                request.getRoleCodes()));
    }

    /**
     * 修改用户基础信息。
     */
    @PutMapping("/{id}")
    public ApiResponse<UserView> update(@PathVariable Long id,
                                       @Valid @RequestBody UserUpdateRequest request) {
        return ApiResponse.ok(userService.update(id, request.toEntity()));
    }

    /**
     * 停用用户。
     */
    @PostMapping("/{id}/disable")
    public ApiResponse<UserView> disable(@PathVariable Long id) {
        return ApiResponse.ok(userService.disable(id));
    }

    /**
     * 启用用户。
     */
    @PostMapping("/{id}/enable")
    public ApiResponse<UserView> enable(@PathVariable Long id) {
        return ApiResponse.ok(userService.enable(id));
    }

    /**
     * 整体替换用户角色。
     */
    @PutMapping("/{id}/roles")
    public ApiResponse<UserView> updateRoles(@PathVariable Long id,
                                             @Valid @RequestBody RoleAssignRequest request) {
        return ApiResponse.ok(userService.updateRoles(id, request.getRoles()));
    }

    /**
     * 读取当前登录用户的界面偏好。
     */
    @GetMapping("/me/preferences")
    public ApiResponse<PreferenceView> preferences() {
        return ApiResponse.ok(userService.getPreferences());
    }

    /**
     * 保存当前登录用户的界面偏好。
     */
    @PutMapping("/me/preferences")
    public ApiResponse<PreferenceView> updatePreferences(@Valid @RequestBody PreferenceUpdateRequest request) {
        return ApiResponse.ok(userService.updatePreferences(request.toEntity()));
    }
}
