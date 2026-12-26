package com.codesentry.api.acc;

import com.codesentry.common.api.ApiResponse;
import com.codesentry.service.acc.WebhookService;
import com.codesentry.service.acc.view.WebhookAckView;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Git Webhook 接口：接收 GitLab/Gitea/GitHub 风格的推送事件，固定返回 202 表示已受理。
 */
@Tag(name = "Webhook")
@RestController
@RequestMapping("/api/codesentry/v1/hooks")
@RequiredArgsConstructor
public class WebhookController {

    private final WebhookService webhookService;

    /**
     * 接收指定仓库的推送事件，落库后按仓库配置决定是否触发提交扫描。
     */
    @PostMapping("/git/{repoId}")
    public ResponseEntity<ApiResponse<WebhookAckView>> receive(@PathVariable Long repoId,
                                                               @RequestHeader HttpHeaders headers,
                                                               @RequestBody(required = false) String payload) {
        WebhookAckView view = webhookService.receive(repoId, headers, payload);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ApiResponse.ok(view));
    }
}
