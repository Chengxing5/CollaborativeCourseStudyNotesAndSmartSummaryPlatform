package com.example.notes.version;

import com.example.notes.common.ApiResponse;
import com.example.notes.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/notes/{noteId}/versions")
@RequiredArgsConstructor
public class VersionController {

    private final VersionService versionService;

    public record RollbackReq(@NotNull Integer versionNo) {
    }

    @GetMapping
    public ApiResponse<List<VersionService.VersionSummary>> list(@PathVariable Long noteId) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(versionService.list(user.id(), user.role(), noteId));
    }

    @GetMapping("/{versionNo}")
    public ApiResponse<Map<String, Object>> content(@PathVariable Long noteId, @PathVariable Integer versionNo) {
        var user = SecurityUtils.current();
        var versions = versionService.list(user.id(), user.role(), noteId);
        Long id = versions.stream().filter(v -> v.versionNo().equals(versionNo))
                .map(VersionService.VersionSummary::id)
                .findFirst()
                .orElseThrow(() -> com.example.notes.common.BizException.of(
                        com.example.notes.common.ErrorCode.NOT_FOUND, "版本不存在"));
        return ApiResponse.ok(Map.of("versionNo", versionNo, "content", versionService.reconstructById(id)));
    }

    @GetMapping("/{versionNo}/diff")
    public ApiResponse<Map<String, String>> diff(@PathVariable Long noteId, @PathVariable Integer versionNo,
                                                 @RequestParam Integer to) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(Map.of("unifiedDiff",
                versionService.unifiedDiff(user.id(), user.role(), noteId, versionNo, to)));
    }

    @PostMapping("/rollback")
    public ApiResponse<VersionService.RestoreResult> rollback(@PathVariable Long noteId,
                                                              @Valid @RequestBody RollbackReq req) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(versionService.rollback(user.id(), user.role(), noteId, req.versionNo()));
    }
}
