package com.example.notes.version;

import com.example.notes.common.ApiResponse;
import com.example.notes.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CommentController {

    private final CommentService commentService;

    public record CreateCommentReq(@Size(max = 5000) @NotBlank String content, Long parentId,
                                   Integer anchorStart, Integer anchorEnd, String anchorText) {
    }

    @GetMapping("/notes/{noteId}/comments")
    public ApiResponse<List<CommentService.CommentView>> list(@PathVariable Long noteId) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(commentService.list(user.id(), user.role(), noteId));
    }

    @PostMapping("/notes/{noteId}/comments")
    public ApiResponse<CommentService.CommentView> add(@PathVariable Long noteId,
                                                       @Valid @RequestBody CreateCommentReq req) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(commentService.add(user.id(), user.role(), noteId, req.parentId(), req.content(),
                req.anchorStart(), req.anchorEnd(), req.anchorText()));
    }

    @PostMapping("/comments/{commentId}/resolve")
    public ApiResponse<Void> resolve(@PathVariable Long commentId) {
        var user = SecurityUtils.current();
        commentService.resolve(user.id(), user.role(), commentId);
        return ApiResponse.ok();
    }

    @DeleteMapping("/comments/{commentId}")
    public ApiResponse<Void> delete(@PathVariable Long commentId) {
        var user = SecurityUtils.current();
        commentService.delete(user.id(), user.role(), commentId);
        return ApiResponse.ok();
    }
}
