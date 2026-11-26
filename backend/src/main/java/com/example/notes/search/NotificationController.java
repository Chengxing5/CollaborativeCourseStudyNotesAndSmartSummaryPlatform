package com.example.notes.search;

import com.example.notes.common.ApiResponse;
import com.example.notes.common.PageResult;
import com.example.notes.search.entity.Notification;
import com.example.notes.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    public record ReadReq(List<Long> ids) {
    }

    @GetMapping
    public ApiResponse<PageResult<Notification>> list(@RequestParam(defaultValue = "1") int page,
                                                      @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(notificationService.list(SecurityUtils.userId(), page, Math.min(size, 100)));
    }

    @GetMapping("/unread-count")
    public ApiResponse<Map<String, Long>> unread() {
        return ApiResponse.ok(Map.of("count", notificationService.unreadCount(SecurityUtils.userId())));
    }

    @PostMapping("/read")
    public ApiResponse<Void> markRead(@RequestBody ReadReq req) {
        notificationService.markRead(SecurityUtils.userId(), req.ids());
        return ApiResponse.ok();
    }

    @PostMapping("/read-all")
    public ApiResponse<Void> markAllRead() {
        notificationService.markAllRead(SecurityUtils.userId());
        return ApiResponse.ok();
    }
}
