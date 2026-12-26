package com.codesentry.api.ntf;

import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.service.ntf.NotificationService;
import com.codesentry.service.ntf.NotificationView;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 站内信接口：当前用户通知分页、单条已读与全部已读。消息按接收人隔离。
 */
@RestController
@RequestMapping("/api/codesentry/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    /** 分页查询当前用户通知，可按已读标记与业务类型过滤。 */
    @GetMapping
    public ApiResponse<PageResult<NotificationView>> list(PageQuery pageQuery,
                                                          @RequestParam(required = false) Integer readFlag,
                                                          @RequestParam(required = false) String bizType) {
        return ApiResponse.ok(notificationService.list(pageQuery, readFlag, bizType));
    }

    /** 当前用户未读统计：总数与各业务类型分布，供顶栏角标与通知中心筛选使用。 */
    @GetMapping("/unread-summary")
    public ApiResponse<java.util.Map<String, Object>> unreadSummary() {
        return ApiResponse.ok(notificationService.unreadSummary());
    }

    /** 单条通知详情，同时返回该用户的未读状态。 */
    @GetMapping("/{id}")
    public ApiResponse<NotificationView> detail(@PathVariable Long id) {
        return ApiResponse.ok(notificationService.detail(id));
    }

    /** 标记单条通知已读，重复调用幂等。 */
    @PutMapping("/{id}/read")
    public ApiResponse<NotificationView> read(@PathVariable Long id) {
        return ApiResponse.ok(notificationService.markRead(id));
    }

    /** 标记当前用户全部未读通知为已读，返回受影响条数。 */
    @PutMapping("/read-all")
    public ApiResponse<Integer> readAll() {
        return ApiResponse.ok(notificationService.markAllRead());
    }
}
