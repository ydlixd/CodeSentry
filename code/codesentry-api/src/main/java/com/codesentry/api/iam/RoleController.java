package com.codesentry.api.iam;

import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.service.iam.UserService;
import com.codesentry.service.iam.view.RoleView;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 角色接口：返回五类内置角色及其数据范围。
 */
@Tag(name = "角色")
@RestController
@RequestMapping("/api/codesentry/v1/roles")
@RequiredArgsConstructor
public class RoleController {

    private final UserService userService;

    /**
     * 分页查询角色，按排序号升序。
     */
    @GetMapping
    public ApiResponse<PageResult<RoleView>> list(PageQuery query) {
        return ApiResponse.ok(userService.listRoles(query));
    }
}
