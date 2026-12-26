package com.codesentry.service.acc;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.IntWebhookEvent;
import com.codesentry.dao.entity.RepoRepository;
import com.codesentry.dao.mapper.IntWebhookEventMapper;
import com.codesentry.dao.mapper.RepoRepositoryMapper;
import com.codesentry.service.acc.view.WebhookAckView;
import com.codesentry.service.iam.support.AuditLogWriter;
import com.codesentry.service.sch.RunService;
import com.codesentry.service.sch.view.RunTriggerView;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Git Webhook 接收服务：解析 GitLab/Gitea/GitHub 风格的推送事件，落 int_webhook_event，
 * 必要时按仓库配置创建 COMMIT 触发的扫描执行记录。
 * <p>接口总是返回 202：事件是否触发扫描由 process_status 区分
 * （TRIGGERED/IGNORED/FAILED），便于 Webhook 提供方不做重试。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WebhookService {

    /** 事件类型：推送。 */
    private static final String EVENT_PUSH = "PUSH";

    /** 事件类型：合并请求。 */
    private static final String EVENT_MERGE_REQUEST = "MERGE_REQUEST";

    /** 事件类型：Tag 推送。 */
    private static final String EVENT_TAG_PUSH = "TAG_PUSH";

    /** 载荷快照最大长度（64 KB）。 */
    private static final int MAX_PAYLOAD_LENGTH = 64 * 1024;

    private final RepoRepositoryMapper repoMapper;
    private final IntWebhookEventMapper webhookMapper;
    private final WebhookEventStore eventStore;
    private final RepoService repoService;
    private final RunService runService;
    private final AuditLogWriter auditLogWriter;

    /**
     * 接收 Git 推送事件。
     *
     * @param repoId  路径中的仓库 ID
     * @param headers 请求头，用于识别平台、投递 ID 与验签令牌
     * @param payload 原始 JSON 报文
     */
    public WebhookAckView receive(Long repoId, HttpHeaders headers, String payload) { // codesentry:ignore CS-JAVA-METRIC-015 —— Webhook 接收需完成验签、去重、解析与投递登记，过程内聚
        RepoRepository repo = repoId == null ? null : repoMapper.selectById(repoId);
        if (repo == null) {
            throw new BizException(ErrorCodes.SYS_NOT_FOUND, "仓库不存在");
        }
        String provider = providerOf(headers);
        String deliveryId = deliveryIdOf(headers);
        String eventType = eventTypeOf(headers);
        // 幂等：同一投递 ID 重复到达时直接返回已记录事件，不重复触发扫描
        if (deliveryId != null && !deliveryId.isBlank()) {
            IntWebhookEvent exist = webhookMapper.selectOne(new LambdaQueryWrapper<IntWebhookEvent>()
                    .eq(IntWebhookEvent::getRepoId, repoId)
                    .eq(IntWebhookEvent::getDeliveryId, deliveryId)
                    .last("limit 1"));
            if (exist != null) {
                return WebhookAckView.of(exist.getId(), exist.getProvider(), exist.getEventType(),
                        exist.getProcessStatus(), exist.getScanRunId(), "重复投递，已忽略");
            }
        }
        Map<String, Object> body = parsePayload(payload);
        String ref = body == null ? null : text(body.get("ref"));
        String before = body == null ? null : text(body.get("before"));
        String after = body == null ? null : text(body.get("after"));
        int commitCount = body == null ? 0 : commitCount(body);
        String branch = branchOf(ref);

        IntWebhookEvent event = new IntWebhookEvent();
        event.setId(IdGen.nextId());
        event.setProjectId(repo.getProjectId());
        event.setRepoId(repoId);
        event.setProvider(provider);
        event.setDeliveryId(cut(deliveryId, 64));
        event.setEventType(eventType);
        event.setRefName(cut(ref, 256));
        event.setBeforeCommit(cut(before, 64));
        event.setAfterCommit(cut(after, 64));
        event.setPayloadJson(payloadSnapshot(payload));
        event.setSignatureValid(verifySignature(repo, headers) ? 1 : 0);
        event.setProcessStatus("RECEIVED");
        event.setReceivedAt(LocalDateTime.now());
        eventStore.insert(event);

        String status;
        String message;
        Long runId = null;
        if (event.getSignatureValid() == 0) {
            status = "FAILED";
            message = "Webhook 验签失败";
        } else if (body == null) {
            status = "FAILED";
            message = "Webhook 载荷不是合法 JSON";
        } else if (!EVENT_PUSH.equals(eventType)) {
            status = "IGNORED";
            message = "仅处理分支推送事件，当前类型：" + eventType;
        } else if (branch == null) {
            status = "IGNORED";
            message = "推送引用不是分支：" + ref;
        } else if (repo.getAutoScan() == null || repo.getAutoScan() == 0) {
            status = "IGNORED";
            message = "仓库未开启提交触发自动扫描";
        } else {
            try {
                RunTriggerView trigger = runService.triggerCommit(repo.getProjectId(), repoId, repo.getName(),
                        branch, before, after);
                runId = trigger.getRunId();
                status = "TRIGGERED";
                message = "已创建提交触发扫描 " + trigger.getRunNo() + "（提交数 " + commitCount + "）";
            } catch (BizException e) {
                // 并发上限或同仓库串行等调度拒绝场景：事件保留为 IGNORED，不向 Git 平台返回失败
                status = "IGNORED";
                message = e.getMessage();
            }
        }
        event.setProcessStatus(status);
        event.setScanRunId(runId);
        eventStore.finish(event.getId(), status, runId, "TRIGGERED".equals(status) ? null : cut(message, 500));
        auditLogWriter.record("ACC", "WEBHOOK_RECEIVE", "INT_WEBHOOK_EVENT", String.valueOf(event.getId()),
                "FAILED".equals(status) ? "FAILED" : "SUCCESS",
                Map.of("provider", provider, "eventType", eventType, "status", status,
                        "runId", String.valueOf(runId)));
        log.info("接收 Webhook repoId={} provider={} event={} branch={} status={} runId={}",
                repoId, provider, eventType, branch, status, runId);
        return WebhookAckView.of(event.getId(), provider, eventType, status, runId, message);
    }

    /** 识别来源平台。 */
    private String providerOf(HttpHeaders headers) {
        if (headers.getFirst("X-Gitlab-Event") != null || headers.getFirst("X-Gitlab-Token") != null) {
            return "GITLAB";
        }
        if (headers.getFirst("X-Gitea-Event") != null) {
            return "GITEA";
        }
        if (headers.getFirst("X-GitHub-Event") != null) {
            return "GITHUB";
        }
        return "GENERIC";
    }

    /** 识别事件类型，缺省按推送处理。 */
    private String eventTypeOf(HttpHeaders headers) {
        String hook = firstNonBlank(headers.getFirst("X-Gitlab-Event"), headers.getFirst("X-Gitea-Event"),
                headers.getFirst("X-GitHub-Event"));
        if (hook == null) {
            return EVENT_PUSH;
        }
        String lower = hook.toLowerCase();
        if (lower.contains("merge")) {
            return EVENT_MERGE_REQUEST;
        }
        if (lower.contains("tag")) {
            return EVENT_TAG_PUSH;
        }
        return EVENT_PUSH;
    }

    /** 提取投递 ID，用于幂等去重。 */
    private String deliveryIdOf(HttpHeaders headers) {
        return firstNonBlank(headers.getFirst("X-Gitlab-Event-UUID"), headers.getFirst("X-Gitea-Delivery"),
                headers.getFirst("X-GitHub-Delivery"), headers.getFirst("X-Request-Id"));
    }

    /**
     * 验签：仓库配置了 webhook 密钥时，比对 GitLab 风格的 X-Gitlab-Token 明文令牌。
     * <p>Gitea/GitHub 的 HMAC 签名校验需要与投递方一致的原始报文，本次范围内按令牌比对降级处理，
     * 未配置密钥的仓库视为无需验签。</p>
     */
    private boolean verifySignature(RepoRepository repo, HttpHeaders headers) {
        String secret = repoService.webhookSecretOf(repo);
        if (secret == null || secret.isBlank()) {
            return true;
        }
        String token = firstNonBlank(headers.getFirst("X-Gitlab-Token"), headers.getFirst("X-Webhook-Token"));
        return secret.equals(token);
    }

    /** 解析 JSON 载荷，非法 JSON 返回 null。 */
    private Map<String, Object> parsePayload(String payload) {
        if (payload == null || payload.isBlank()) {
            return Map.of();
        }
        try {
            return JsonUtil.mapper().readValue(payload, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            log.warn("Webhook 载荷解析失败：{}", e.getMessage());
            return null;
        }
    }

    /** 统计提交数量：优先 commits 数组长度，其次 total_commits_count。 */
    private int commitCount(Map<String, Object> body) {
        Object commits = body.get("commits");
        if (commits instanceof List<?> list) {
            return list.size();
        }
        Object total = body.get("total_commits_count");
        if (total instanceof Number number) {
            return number.intValue();
        }
        return 0;
    }

    /** 从 refs/heads/xxx 提取分支名，非分支引用返回 null。 */
    private String branchOf(String ref) {
        if (ref == null || ref.isBlank()) {
            return null;
        }
        String prefix = "refs/heads/";
        if (!ref.startsWith(prefix) || ref.length() <= prefix.length()) {
            return null;
        }
        return ref.substring(prefix.length());
    }

    /** 取第一个非空字符串。 */
    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    /** 对象转字符串。 */
    private String text(Object value) {
        return value == null ? null : Objects.toString(value, null);
    }

    /**
     * 生成可安全写入 JSON 列的载荷快照：合法且未超限时原样保存；
     * 超限或非法 JSON 时包一层对象，避免截断产生非法 JSON（MySQL 3140 错误）。
     */
    private String payloadSnapshot(String payload) {
        if (payload == null || payload.isBlank()) {
            return null;
        }
        boolean valid = isValidJson(payload);
        if (valid && payload.length() <= MAX_PAYLOAD_LENGTH) {
            return payload;
        }
        Map<String, Object> wrapper = new LinkedHashMap<>();
        wrapper.put("truncated", payload.length() > MAX_PAYLOAD_LENGTH);
        wrapper.put("validJson", valid);
        wrapper.put("raw", payload.substring(0, Math.min(payload.length(), MAX_PAYLOAD_LENGTH - 1024)));
        return JsonUtil.toJson(wrapper);
    }

    /** 判断字符串是否为合法 JSON。 */
    private boolean isValidJson(String payload) {
        try {
            JsonUtil.mapper().readTree(payload);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 字符串截断。 */
    private String cut(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
