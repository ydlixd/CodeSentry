package com.codesentry.api.acc;

import com.codesentry.api.acc.dto.RepoCreateRequest;
import com.codesentry.api.acc.dto.RepoTestRequest;
import com.codesentry.api.acc.dto.RepoUpdateRequest;
import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.service.acc.RepoService;
import com.codesentry.service.acc.view.BranchView;
import com.codesentry.service.acc.view.RepoTestView;
import com.codesentry.service.acc.view.RepoView;
import com.codesentry.service.acc.view.SyncResultView;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 仓库接口：接入、修改、删除、连通性测试、分支同步与分支清单。
 */
@Tag(name = "仓库接入")
@RestController
@RequestMapping("/api/codesentry/v1/repos")
@RequiredArgsConstructor
public class RepoController {

    private final RepoService repoService;

    /**
     * 分页查询仓库，支持 projectId/keyword/status 过滤。
     */
    @GetMapping
    public ApiResponse<PageResult<RepoView>> list(PageQuery query,
                                                  @RequestParam(required = false) Long projectId,
                                                  @RequestParam(required = false) String status) {
        return ApiResponse.ok(repoService.list(query, projectId, status));
    }

    /**
     * 仓库详情。
     */
    @GetMapping("/{id}")
    public ApiResponse<RepoView> get(@PathVariable Long id) {
        return ApiResponse.ok(repoService.get(id));
    }

    /**
     * 接入仓库。
     */
    @PostMapping
    public ApiResponse<RepoView> create(@Valid @RequestBody RepoCreateRequest request) {
        return ApiResponse.ok(repoService.create(request.toEntity(), request.getCredentialName(),
                request.getCredentialType(), request.getCredential()));
    }

    /**
     * 修改仓库。
     */
    @PutMapping("/{id}")
    public ApiResponse<RepoView> update(@PathVariable Long id, @Valid @RequestBody RepoUpdateRequest request) {
        return ApiResponse.ok(repoService.update(id, request.toEntity(), request.getCredentialName(),
                request.getCredentialType(), request.getCredential()));
    }

    /**
     * 删除仓库。
     */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        repoService.delete(id);
        return ApiResponse.ok();
    }

    /**
     * 测试仓库连通性，不可达返回 CS-ACC-2001。
     */
    @PostMapping("/test-connection")
    public ApiResponse<RepoTestView> testConnection(@Valid @RequestBody RepoTestRequest request) {
        return ApiResponse.ok(repoService.testConnection(request.getRepoUrl(), request.getCredentialType(),
                request.getCredential()));
    }

    /**
     * 同步仓库分支清单。
     */
    @PostMapping("/{id}/sync")
    public ApiResponse<SyncResultView> sync(@PathVariable Long id) {
        return ApiResponse.ok(repoService.sync(id));
    }

    /**
     * 分页查询仓库分支。
     */
    @GetMapping("/{id}/branches")
    public ApiResponse<PageResult<BranchView>> branches(@PathVariable Long id, PageQuery query) {
        return ApiResponse.ok(repoService.branches(id, query));
    }
}
