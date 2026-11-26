package com.example.notes.course;

import com.example.notes.common.ApiResponse;
import com.example.notes.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CourseController {

    private final CourseService courseService;

    public record CreateCourseReq(@NotBlank @Size(max = 64) String name, @Size(max = 2000) String description) {
    }

    public record JoinReq(@NotBlank String inviteCode) {
    }

    public record RoleReq(@NotBlank String role) {
    }

    public record ChapterReq(@Size(max = 64) String title, Long parentId) {
    }

    public record RenameChapterReq(@NotBlank @Size(max = 64) String title) {
    }

    public record ReorderReq(Long parentId, @NotNull List<Long> ids) {
    }

    public record PresignMaterialReq(@NotBlank String name) {
    }

    public record ConfirmMaterialReq(@NotBlank String name, @NotBlank String objectKey,
                                     Long size, String mime, String checksum) {
    }

    @PostMapping("/courses")
    public ApiResponse<CourseService.CourseView> create(@Valid @RequestBody CreateCourseReq req) {
        return ApiResponse.ok(courseService.create(SecurityUtils.userId(), req.name(), req.description()));
    }

    @GetMapping("/courses")
    public ApiResponse<List<CourseService.CourseView>> list() {
        return ApiResponse.ok(courseService.listMine(SecurityUtils.userId()));
    }

    @GetMapping("/courses/{id}")
    public ApiResponse<CourseService.CourseView> detail(@PathVariable Long id) {
        return ApiResponse.ok(courseService.detail(SecurityUtils.userId(), id));
    }

    @PostMapping("/courses/join")
    public ApiResponse<CourseService.CourseView> join(@Valid @RequestBody JoinReq req) {
        return ApiResponse.ok(courseService.join(SecurityUtils.userId(), req.inviteCode().trim().toUpperCase()));
    }

    @GetMapping("/courses/{id}/members")
    public ApiResponse<List<CourseService.MemberView>> members(@PathVariable Long id) {
        return ApiResponse.ok(courseService.members(SecurityUtils.userId(), id));
    }

    @PatchMapping("/courses/{id}/members/{userId}")
    public ApiResponse<Void> updateRole(@PathVariable Long id, @PathVariable Long userId,
                                        @Valid @RequestBody RoleReq req) {
        courseService.updateMemberRole(SecurityUtils.userId(), id, userId, req.role());
        return ApiResponse.ok();
    }

    @DeleteMapping("/courses/{id}/members/{userId}")
    public ApiResponse<Void> removeMember(@PathVariable Long id, @PathVariable Long userId) {
        courseService.removeMember(SecurityUtils.userId(), id, userId);
        return ApiResponse.ok();
    }

    @GetMapping("/courses/{id}/chapters")
    public ApiResponse<List<CourseService.ChapterView>> chapters(@PathVariable Long id) {
        return ApiResponse.ok(courseService.chapters(SecurityUtils.userId(), id));
    }

    @PostMapping("/courses/{id}/chapters")
    public ApiResponse<CourseService.ChapterView> createChapter(@PathVariable Long id,
                                                                @Valid @RequestBody ChapterReq req) {
        return ApiResponse.ok(courseService.createChapter(SecurityUtils.userId(), id, req.parentId(), req.title()));
    }

    @PatchMapping("/chapters/{chapterId}")
    public ApiResponse<Void> renameChapter(@PathVariable Long chapterId, @Valid @RequestBody RenameChapterReq req) {
        courseService.renameChapter(SecurityUtils.userId(), chapterId, req.title());
        return ApiResponse.ok();
    }

    @PostMapping("/courses/{id}/chapters/reorder")
    public ApiResponse<Void> reorder(@PathVariable Long id, @Valid @RequestBody ReorderReq req) {
        courseService.reorderChapters(SecurityUtils.userId(), id, req.parentId(), req.ids());
        return ApiResponse.ok();
    }

    @DeleteMapping("/chapters/{chapterId}")
    public ApiResponse<Void> deleteChapter(@PathVariable Long chapterId) {
        courseService.deleteChapter(SecurityUtils.userId(), chapterId);
        return ApiResponse.ok();
    }

    @PostMapping("/courses/{id}/materials/presign")
    public ApiResponse<Map<String, String>> presignMaterial(@PathVariable Long id,
                                                            @Valid @RequestBody PresignMaterialReq req) {
        return ApiResponse.ok(courseService.presignMaterial(SecurityUtils.userId(), id, req.name()));
    }

    @PostMapping("/courses/{id}/materials")
    public ApiResponse<CourseService.MaterialView> confirmMaterial(@PathVariable Long id,
                                                                   @Valid @RequestBody ConfirmMaterialReq req) {
        return ApiResponse.ok(courseService.confirmMaterial(SecurityUtils.userId(), id, req.name(),
                req.objectKey(), req.size(), req.mime(), req.checksum()));
    }

    @GetMapping("/courses/{id}/materials")
    public ApiResponse<List<CourseService.MaterialView>> materials(@PathVariable Long id) {
        return ApiResponse.ok(courseService.materials(SecurityUtils.userId(), id));
    }

    @GetMapping("/materials/{materialId}/download")
    public ApiResponse<Map<String, String>> download(@PathVariable Long materialId) {
        return ApiResponse.ok(Map.of("url", courseService.materialDownloadUrl(SecurityUtils.userId(), materialId)));
    }
}
