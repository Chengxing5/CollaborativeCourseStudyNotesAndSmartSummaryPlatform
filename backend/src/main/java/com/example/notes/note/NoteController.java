package com.example.notes.note;

import com.example.notes.common.ApiResponse;
import com.example.notes.common.PageResult;
import com.example.notes.note.entity.NoteDraft;
import com.example.notes.note.entity.NotePermission;
import com.example.notes.note.entity.Tag;
import com.example.notes.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class NoteController {

    private final NoteService noteService;

    public record CreateReq(Long chapterId, @Size(max = 255) String title,
                            String contentText, String visibility) {
    }

    public record UpdateReq(@Size(max = 255) String title, String contentText, String visibility,
                            Long chapterId, Integer expectedVersion) {
    }

    public record DraftReq(String content) {
    }

    public record TagReq(@NotBlank @Size(max = 64) String name) {
    }

    public record AssignTagsReq(List<Long> tagIds) {
    }

    public record PermissionEntry(Long userId, String level) {
    }

    public record PermissionsReq(List<PermissionEntry> entries) {
    }

    @PostMapping("/courses/{courseId}/notes")
    public ApiResponse<NoteService.NoteDetail> create(@PathVariable Long courseId,
                                                      @Valid @RequestBody CreateReq req) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(noteService.create(user.id(), user.role(), courseId,
                new NoteService.CreateNoteReq(req.chapterId(), req.title(), req.contentText(), req.visibility())));
    }

    @GetMapping("/courses/{courseId}/notes")
    public ApiResponse<PageResult<NoteService.NoteSummary>> list(
            @PathVariable Long courseId,
            @RequestParam(required = false) Long chapterId,
            @RequestParam(required = false) Long tagId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(noteService.list(SecurityUtils.userId(), courseId, chapterId, tagId, q,
                page, Math.min(size, 100)));
    }

    @GetMapping("/notes/{id}")
    public ApiResponse<NoteService.NoteDetail> detail(@PathVariable Long id) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(noteService.detail(user.id(), user.role(), id));
    }

    @PatchMapping("/notes/{id}")
    public ApiResponse<NoteService.NoteDetail> update(@PathVariable Long id, @Valid @RequestBody UpdateReq req) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(noteService.update(user.id(), user.role(), id, req.title(), req.contentText(),
                req.visibility(), req.chapterId(), req.expectedVersion()));
    }

    @DeleteMapping("/notes/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        var user = SecurityUtils.current();
        noteService.softDelete(user.id(), user.role(), id);
        return ApiResponse.ok();
    }

    @PostMapping("/notes/{id}/restore")
    public ApiResponse<Void> restore(@PathVariable Long id) {
        var user = SecurityUtils.current();
        noteService.restore(user.id(), user.role(), id);
        return ApiResponse.ok();
    }

    @GetMapping("/notes/recycle-bin")
    public ApiResponse<List<NoteService.NoteSummary>> recycleBin() {
        return ApiResponse.ok(noteService.recycleBin(SecurityUtils.userId()));
    }

    @GetMapping("/notes/{id}/draft")
    public ApiResponse<NoteDraft> draft(@PathVariable Long id) {
        return ApiResponse.ok(noteService.draft(SecurityUtils.userId(), id));
    }

    @PutMapping("/notes/{id}/draft")
    public ApiResponse<Void> saveDraft(@PathVariable Long id, @RequestBody DraftReq req) {
        noteService.saveDraft(SecurityUtils.userId(), id, req.content());
        return ApiResponse.ok();
    }

    @PostMapping("/courses/{courseId}/tags")
    public ApiResponse<Tag> createTag(@PathVariable Long courseId, @Valid @RequestBody TagReq req) {
        return ApiResponse.ok(noteService.createTag(SecurityUtils.userId(), courseId, req.name()));
    }

    @GetMapping("/courses/{courseId}/tags")
    public ApiResponse<List<Tag>> tags(@PathVariable Long courseId) {
        return ApiResponse.ok(noteService.tags(SecurityUtils.userId(), courseId));
    }

    @PostMapping("/notes/{id}/tags")
    public ApiResponse<Void> assignTags(@PathVariable Long id, @RequestBody AssignTagsReq req) {
        var user = SecurityUtils.current();
        noteService.assignTags(user.id(), user.role(), id, req.tagIds());
        return ApiResponse.ok();
    }

    @PostMapping("/notes/{id}/favorite")
    public ApiResponse<Void> favorite(@PathVariable Long id) {
        var user = SecurityUtils.current();
        noteService.favorite(user.id(), user.role(), id);
        return ApiResponse.ok();
    }

    @DeleteMapping("/notes/{id}/favorite")
    public ApiResponse<Void> unfavorite(@PathVariable Long id) {
        noteService.unfavorite(SecurityUtils.userId(), id);
        return ApiResponse.ok();
    }

    @GetMapping("/favorites")
    public ApiResponse<List<NoteService.NoteSummary>> favorites() {
        var user = SecurityUtils.current();
        return ApiResponse.ok(noteService.favorites(user.id(), user.role()));
    }

    @GetMapping("/notes/{id}/permissions")
    public ApiResponse<List<NotePermission>> permissions(@PathVariable Long id) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(noteService.permissions(user.id(), user.role(), id));
    }

    @PutMapping("/notes/{id}/permissions")
    public ApiResponse<Void> replacePermissions(@PathVariable Long id, @RequestBody PermissionsReq req) {
        var user = SecurityUtils.current();
        List<NotePermission> entries = req.entries() == null ? List.of()
                : req.entries().stream().map(e -> {
                    NotePermission permission = new NotePermission();
                    permission.setUserId(e.userId());
                    permission.setLevel(e.level());
                    return permission;
                }).toList();
        noteService.replacePermissions(user.id(), user.role(), id, entries);
        return ApiResponse.ok();
    }
}
