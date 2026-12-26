package com.codesentry.api.gate;

import com.codesentry.api.gate.dto.GateConfigRequest;
import com.codesentry.api.gate.dto.GateEvaluateRequest;
import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageResult;
import com.codesentry.dao.entity.GateResult;
import com.codesentry.service.gate.GateConfigCommand;
import com.codesentry.service.gate.GateConfigView;
import com.codesentry.service.gate.GateEvaluateCommand;
import com.codesentry.service.gate.GateEvaluation;
import com.codesentry.service.gate.GateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 门禁接口：配置读写、判定执行与判定历史查询。
 */
@RestController
@RequestMapping("/api/codesentry/v1")
@RequiredArgsConstructor
public class GateController {

    private final GateService gateService;

    /** 查询项目门禁配置。 */
    @GetMapping("/gate/config")
    public ApiResponse<GateConfigView> config(@RequestParam(required = false) Long projectId) {
        return ApiResponse.ok(gateService.config(projectId));
    }

    /** 保存门禁配置。 */
    @PutMapping("/gate/config")
    public ApiResponse<GateConfigView> saveConfig(@Valid @RequestBody GateConfigRequest request) {
        GateConfigCommand command = new GateConfigCommand();
        command.setProjectId(request.getProjectId());
        command.setName(request.getName());
        command.setMaxCritical(request.getMaxCritical());
        command.setMaxHigh(request.getMaxHigh());
        command.setBlockCritical(request.getBlockCritical());
        command.setBlockHigh(request.getBlockHigh());
        command.setEnableHighWarn(request.getEnableHighWarn());
        command.setWarnMedium(request.getWarnMedium());
        command.setBaselineIgnore(request.getBaselineIgnore());
        command.setTimeoutSeconds(request.getTimeoutSeconds());
        command.setFailStrategy(request.getFailStrategy());
        return ApiResponse.ok(gateService.saveConfig(command));
    }

    /** 执行门禁判定。 */
    @PostMapping("/gate/evaluate")
    public ApiResponse<GateEvaluation> evaluate(@Valid @RequestBody GateEvaluateRequest request) {
        GateEvaluateCommand command = new GateEvaluateCommand();
        command.setProjectId(request.getProjectId());
        command.setRunId(request.getRunId());
        command.setBranch(request.getBranch());
        command.setCommitId(request.getCommitId());
        return ApiResponse.ok(gateService.evaluate(command));
    }

    /** 分页查询门禁判定历史。 */
    @GetMapping("/gate/results")
    public ApiResponse<PageResult<GateResult>> results(@RequestParam(required = false) Long projectId,
                                                       @RequestParam(required = false) Long runId,
                                                       @RequestParam(required = false) String result,
                                                       @RequestParam(defaultValue = "1") int page,
                                                       @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(gateService.results(projectId, runId, result, page, size));
    }
}
