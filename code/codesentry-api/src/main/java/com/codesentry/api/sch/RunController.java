package com.codesentry.api.sch;

import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.service.sch.RunService;
import com.codesentry.service.sch.view.RunFileView;
import com.codesentry.service.sch.view.RunLogView;
import com.codesentry.service.sch.view.RunStageView;
import com.codesentry.service.sch.view.RunView;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 执行记录接口：列表、详情、阶段、文件明细、日志与取消。
 */
@Tag(name = "扫描执行")
@RestController
@RequestMapping("/api/codesentry/v1/runs")
@RequiredArgsConstructor
public class RunController {

    private final RunService runService;

    /**
     * 分页查询执行记录，支持 projectId/repoId/taskId/status 过滤。
     */
    @GetMapping
    public ApiResponse<PageResult<RunView>> list(PageQuery query,
                                                 @RequestParam(required = false) Long projectId,
                                                 @RequestParam(required = false) Long repoId,
                                                 @RequestParam(required = false) Long taskId,
                                                 @RequestParam(required = false) String status) {
        return ApiResponse.ok(runService.list(query, projectId, repoId, taskId, status));
    }

    /**
     * 执行记录详情。
     */
    @GetMapping("/{id}")
    public ApiResponse<RunView> get(@PathVariable Long id) {
        return ApiResponse.ok(runService.get(id));
    }

    /**
     * 取消执行。
     */
    @PostMapping("/{id}/cancel")
    public ApiResponse<RunView> cancel(@PathVariable Long id) {
        return ApiResponse.ok(runService.cancel(id));
    }

    /**
     * 分页查询执行阶段。
     */
    @GetMapping("/{id}/stages")
    public ApiResponse<PageResult<RunStageView>> stages(@PathVariable Long id, PageQuery query) {
        return ApiResponse.ok(runService.stages(id, query));
    }

    /**
     * 分页查询执行文件明细。
     */
    @GetMapping("/{id}/files")
    public ApiResponse<PageResult<RunFileView>> files(@PathVariable Long id, PageQuery query,
                                                      @RequestParam(required = false) String status) {
        return ApiResponse.ok(runService.files(id, query, status));
    }

    /**
     * 读取执行日志，当前按契约返回空数组。
     */
    @GetMapping("/{id}/logs")
    public ApiResponse<List<RunLogView>> logs(@PathVariable Long id) {
        return ApiResponse.ok(runService.logs(id));
    }
}
