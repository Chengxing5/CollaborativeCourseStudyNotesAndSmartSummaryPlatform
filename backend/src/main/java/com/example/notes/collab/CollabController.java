package com.example.notes.collab;

import com.example.notes.common.ApiResponse;
import com.example.notes.common.AppProperties;
import com.example.notes.common.BizException;
import com.example.notes.common.ErrorCode;
import com.example.notes.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CollabController {

    private final CollabService collabService;
    private final AppProperties props;

    public record SnapshotReq(String state, String contentText, String title, Long userId,
                              boolean forceVersion) {
    }

    @PostMapping("/notes/{noteId}/collab-token")
    public ApiResponse<CollabService.CollabTicket> token(@PathVariable Long noteId) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(collabService.issueToken(user.id(), user.role(), noteId));
    }

    // ---------- 协同服务内部接口（共享密钥校验） ----------

    @GetMapping("/collab/internal/notes/{noteId}/doc")
    public ApiResponse<Map<String, Object>> doc(@PathVariable Long noteId,
                                                @RequestHeader(value = "X-Internal-Token", required = false) String token) {
        check(token);
        return ApiResponse.ok(collabService.initialDoc(noteId));
    }

    @GetMapping("/collab/internal/notes/{noteId}/permission")
    public ApiResponse<Map<String, Object>> permission(@PathVariable Long noteId, @RequestParam Long userId,
                                                       @RequestHeader(value = "X-Internal-Token", required = false) String token) {
        check(token);
        return ApiResponse.ok(collabService.permission(noteId, userId));
    }

    @PostMapping("/collab/internal/notes/{noteId}/snapshot")
    public ApiResponse<Map<String, Object>> snapshot(@PathVariable Long noteId,
                                                     @RequestBody SnapshotReq req,
                                                     @RequestHeader(value = "X-Internal-Token", required = false) String token) {
        check(token);
        return ApiResponse.ok(collabService.snapshot(noteId, req.userId(), req.state(),
                req.contentText(), req.title(), req.forceVersion()));
    }

    private void check(String token) {
        if (token == null || !token.equals(props.getCollab().getInternalToken())) {
            throw BizException.of(ErrorCode.UNAUTHORIZED, "内部令牌无效");
        }
    }
}
