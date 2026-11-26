package com.example.notes.admin;

import com.example.notes.admin.entity.AppSetting;
import com.example.notes.admin.entity.AuditLog;
import com.example.notes.common.ApiResponse;
import com.example.notes.common.PageResult;
import com.example.notes.security.RequireRole;
import com.example.notes.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;

    public record StatusReq(@NotNull @Min(0) @Max(1) Integer status) {
    }

    public record TakedownReq(String reason) {
    }

    public record SettingsReq(Map<String, String> values) {
    }

    @GetMapping("/users")
    @RequireRole("ADMIN")
    public ApiResponse<PageResult<AdminService.UserView>> users(@RequestParam(defaultValue = "1") int page,
                                                                @RequestParam(defaultValue = "20") int size,
                                                                @RequestParam(required = false) String q) {
        return ApiResponse.ok(adminService.users(page, Math.min(size, 100), q));
    }

    @PatchMapping("/users/{id}/status")
    @RequireRole("ADMIN")
    public ApiResponse<Void> setStatus(@PathVariable Long id, @Valid @RequestBody StatusReq req) {
        adminService.setUserStatus(SecurityUtils.userId(), id, req.status());
        return ApiResponse.ok();
    }

    @GetMapping("/notes")
    @RequireRole("ADMIN")
    public ApiResponse<PageResult<AdminService.NoteAdminView>> notes(@RequestParam(defaultValue = "1") int page,
                                                                     @RequestParam(defaultValue = "20") int size,
                                                                     @RequestParam(required = false) String q,
                                                                     @RequestParam(defaultValue = "false") boolean includeDeleted) {
        return ApiResponse.ok(adminService.notes(page, Math.min(size, 100), q, includeDeleted));
    }

    @PostMapping("/notes/{id}/takedown")
    @RequireRole("ADMIN")
    public ApiResponse<Void> takedown(@PathVariable Long id, @RequestBody(required = false) TakedownReq req) {
        adminService.takedown(SecurityUtils.userId(), id, req == null ? "" : req.reason());
        return ApiResponse.ok();
    }

    @GetMapping("/settings")
    @RequireRole("ADMIN")
    public ApiResponse<Map<String, String>> settings() {
        return ApiResponse.ok(adminService.settings());
    }

    @PutMapping("/settings")
    @RequireRole("ADMIN")
    public ApiResponse<Void> updateSettings(@RequestBody SettingsReq req) {
        adminService.updateSettings(SecurityUtils.userId(), req.values());
        return ApiResponse.ok();
    }

    @GetMapping("/ai/usage")
    @RequireRole("ADMIN")
    public ApiResponse<List<Map<String, Object>>> aiUsage(@RequestParam(defaultValue = "7") int days) {
        return ApiResponse.ok(adminService.aiUsage(days));
    }

    @GetMapping("/audit-logs")
    @RequireRole("ADMIN")
    public ApiResponse<PageResult<AuditLog>> auditLogs(@RequestParam(defaultValue = "1") int page,
                                                       @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(adminService.auditLogs(page, Math.min(size, 100)));
    }
}
