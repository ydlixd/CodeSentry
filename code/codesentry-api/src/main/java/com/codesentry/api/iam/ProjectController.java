package com.codesentry.api.iam;

import com.codesentry.api.iam.dto.MemberCreateRequest;
import com.codesentry.api.iam.dto.ProjectCreateRequest;
import com.codesentry.api.iam.dto.ProjectUpdateRequest;
import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.service.iam.ProjectService;
import com.codesentry.service.iam.view.ProjectMemberView;
import com.codesentry.service.iam.view.ProjectView;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 项目接口：项目增删改查与项目成员维护。
 */
@Tag(name = "项目")
@RestController
@RequestMapping("/api/codesentry/v1/projects")
@RequiredArgsConstructor
public class ProjectController {

    private final ProjectService projectService;

    /**
     * 分页查询当前用户可见的项目。
     */
    @GetMapping
    public ApiResponse<PageResult<ProjectView>> list(PageQuery query) {
        return ApiResponse.ok(projectService.list(query));
    }

    /**
     * 新建项目。
     */
    @PostMapping
    public ApiResponse<ProjectView> create(@Valid @RequestBody ProjectCreateRequest request) {
        return ApiResponse.ok(projectService.create(request.toEntity()));
    }

    /**
     * 项目详情。
     */
    @GetMapping("/{id}")
    public ApiResponse<ProjectView> get(@PathVariable Long id) {
        return ApiResponse.ok(projectService.get(id));
    }

    /**
     * 修改项目。
     */
    @PutMapping("/{id}")
    public ApiResponse<ProjectView> update(@PathVariable Long id,
                                          @Valid @RequestBody ProjectUpdateRequest request) {
        return ApiResponse.ok(projectService.update(id, request.toEntity()));
    }

    /**
     * 删除项目。
     */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        projectService.delete(id);
        return ApiResponse.ok();
    }

    /**
     * 分页查询项目成员。
     */
    @GetMapping("/{id}/members")
    public ApiResponse<PageResult<ProjectMemberView>> members(@PathVariable Long id, PageQuery query) {
        return ApiResponse.ok(projectService.members(id, query));
    }

    /**
     * 新增项目成员。
     */
    @PostMapping("/{id}/members")
    public ApiResponse<ProjectMemberView> addMember(@PathVariable Long id,
                                                    @Valid @RequestBody MemberCreateRequest request) {
        return ApiResponse.ok(projectService.addMember(id, request.getUserId(), request.getRoleCode(),
                request.getDataScope()));
    }

    /**
     * 移除项目成员。
     */
    @DeleteMapping("/{id}/members/{userId}")
    public ApiResponse<Void> removeMember(@PathVariable Long id, @PathVariable Long userId) {
        projectService.removeMember(id, userId);
        return ApiResponse.ok();
    }
}
