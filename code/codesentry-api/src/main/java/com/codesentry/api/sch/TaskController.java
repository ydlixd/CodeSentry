package com.codesentry.api.sch;

import com.codesentry.api.sch.dto.TaskCreateRequest;
import com.codesentry.api.sch.dto.TaskUpdateRequest;
import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.service.sch.RunService;
import com.codesentry.service.sch.TaskService;
import com.codesentry.service.sch.view.RunTriggerView;
import com.codesentry.service.sch.view.TaskView;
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
 * 扫描任务接口：任务增删改查与手动触发。
 */
@Tag(name = "扫描任务")
@RestController
@RequestMapping("/api/codesentry/v1/tasks")
@RequiredArgsConstructor
public class TaskController {

    private final TaskService taskService;
    private final RunService runService;

    /**
     * 分页查询任务，支持 projectId/repoId/status 过滤。
     */
    @GetMapping
    public ApiResponse<PageResult<TaskView>> list(PageQuery query,
                                                  @RequestParam(required = false) Long projectId,
                                                  @RequestParam(required = false) Long repoId,
                                                  @RequestParam(required = false) String status) {
        return ApiResponse.ok(taskService.list(query, projectId, repoId, status));
    }

    /**
     * 任务详情。
     */
    @GetMapping("/{id}")
    public ApiResponse<TaskView> get(@PathVariable Long id) {
        return ApiResponse.ok(taskService.get(id));
    }

    /**
     * 新建任务。
     */
    @PostMapping
    public ApiResponse<TaskView> create(@Valid @RequestBody TaskCreateRequest request) {
        return ApiResponse.ok(taskService.create(request.toEntity()));
    }

    /**
     * 修改任务。
     */
    @PutMapping("/{id}")
    public ApiResponse<TaskView> update(@PathVariable Long id, @Valid @RequestBody TaskUpdateRequest request) {
        return ApiResponse.ok(taskService.update(id, request.toEntity()));
    }

    /**
     * 删除任务。
     */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        taskService.delete(id);
        return ApiResponse.ok();
    }

    /**
     * 手动触发扫描：创建 QUEUED 执行记录并立即返回 runId。
     */
    @PostMapping("/{id}/run")
    public ApiResponse<RunTriggerView> run(@PathVariable Long id) {
        return ApiResponse.ok(runService.trigger(id));
    }
}
