package com.codesentry.api.det;

import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageResult;
import com.codesentry.dao.entity.ScanRun;
import com.codesentry.dao.entity.ScanRunFile;
import com.codesentry.dao.entity.ScanRunStage;
import com.codesentry.engine.EngineAdapter;
import com.codesentry.service.det.DetRunService;
import com.codesentry.service.det.ScanExecutor;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 检测接口：引擎清单、执行记录阶段与文件明细查询、失败执行重试。
 */
@RestController
@RequestMapping("/api/codesentry/v1")
@RequiredArgsConstructor
public class DetRunController {

    private final DetRunService detRunService;
    private final ScanExecutor scanExecutor;
    private final List<EngineAdapter> engineAdapters;

    /** 查询已注册引擎清单。 */
    @GetMapping("/det/engines")
    public ApiResponse<List<Map<String, Object>>> engines() {
        List<Map<String, Object>> engines = new ArrayList<>();
        for (EngineAdapter adapter : engineAdapters) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("engineCode", adapter.engineCode());
            item.put("runtime", "builtin");
            item.put("status", "UP");
            engines.add(item);
        }
        return ApiResponse.ok(engines);
    }

    /** 查询执行记录。 */
    @GetMapping("/det/runs/{runId}")
    public ApiResponse<ScanRun> run(@PathVariable Long runId) {
        return ApiResponse.ok(detRunService.run(runId));
    }

    /** 查询执行七阶段记录。 */
    @GetMapping("/det/runs/{runId}/stages")
    public ApiResponse<List<ScanRunStage>> stages(@PathVariable Long runId) {
        return ApiResponse.ok(detRunService.stages(runId));
    }

    /** 分页查询执行文件明细。 */
    @GetMapping("/det/runs/{runId}/files")
    public ApiResponse<PageResult<ScanRunFile>> files(@PathVariable Long runId,
                                                      @RequestParam(required = false) String status,
                                                      @RequestParam(required = false) String keyword,
                                                      @RequestParam(defaultValue = "1") int page,
                                                      @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(detRunService.files(runId, status, keyword, page, size));
    }

    /** 重试失败的执行记录。 */
    @PostMapping("/det/runs/{runId}/retry")
    public ApiResponse<Void> retry(@PathVariable Long runId) {
        scanExecutor.retry(runId);
        return ApiResponse.ok();
    }
}
