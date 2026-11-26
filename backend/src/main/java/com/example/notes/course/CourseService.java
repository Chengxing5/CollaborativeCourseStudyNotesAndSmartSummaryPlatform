package com.example.notes.course;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.notes.common.AppProperties;
import com.example.notes.common.BizException;
import com.example.notes.common.ErrorCode;
import com.example.notes.common.MinioService;
import com.example.notes.course.entity.Chapter;
import com.example.notes.course.entity.Course;
import com.example.notes.course.entity.CourseMember;
import com.example.notes.course.entity.Material;
import com.example.notes.course.mapper.ChapterMapper;
import com.example.notes.course.mapper.CourseMapper;
import com.example.notes.course.mapper.CourseMemberMapper;
import com.example.notes.course.mapper.MaterialMapper;
import com.example.notes.security.PermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CourseService {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final CourseMapper courseMapper;
    private final CourseMemberMapper memberMapper;
    private final ChapterMapper chapterMapper;
    private final MaterialMapper materialMapper;
    private final PermissionService permissionService;
    private final MinioService minioService;
    private final com.example.notes.auth.mapper.UserMapper userMapper;
    private final AppProperties props;

    public record CourseView(Long id, String name, String description, Long ownerId, String inviteCode,
                             String myRole, long memberCount, LocalDateTime createdAt) {
    }

    public record MemberView(Long userId, String nickname, String email, String role, LocalDateTime joinedAt) {
    }

    public record ChapterView(Long id, Long parentId, String title, String sortPath) {
    }

    public record MaterialView(Long id, String name, Long size, String mime, Long uploaderId,
                               LocalDateTime createdAt, String downloadUrl) {
    }

    @Transactional
    public CourseView create(Long userId, String name, String description) {
        Course course = new Course();
        course.setOwnerId(userId);
        course.setName(name.trim());
        course.setDescription(description);
        course.setInviteCode(randomCode());
        course.setInviteMaxUses(0);
        course.setInviteUsed(0);
        course.setJoinMode("CODE");
        course.setCreatedAt(LocalDateTime.now());
        course.setUpdatedAt(LocalDateTime.now());
        course.setDeleted(0);
        courseMapper.insert(course);

        CourseMember member = new CourseMember();
        member.setCourseId(course.getId());
        member.setUserId(userId);
        member.setRole("OWNER");
        member.setJoinedAt(LocalDateTime.now());
        memberMapper.insert(member);
        return view(course, "OWNER", 1);
    }

    public List<CourseView> listMine(Long userId) {
        List<CourseMember> memberships = memberMapper.selectList(
                new LambdaQueryWrapper<CourseMember>().eq(CourseMember::getUserId, userId));
        return memberships.stream().map(m -> {
            Course course = courseMapper.selectById(m.getCourseId());
            if (course == null || (course.getDeleted() != null && course.getDeleted() == 1)) {
                return null;
            }
            long count = memberMapper.selectCount(
                    new LambdaQueryWrapper<CourseMember>().eq(CourseMember::getCourseId, course.getId()));
            return view(course, m.getRole(), count);
        }).filter(v -> v != null).collect(Collectors.toList());
    }

    public CourseView detail(Long userId, Long courseId) {
        Course course = permissionService.requireCourseMember(userId, courseId);
        CourseMember member = permissionService.member(userId, courseId);
        long count = memberMapper.selectCount(
                new LambdaQueryWrapper<CourseMember>().eq(CourseMember::getCourseId, courseId));
        return view(course, member.getRole(), count);
    }

    @Transactional
    public CourseView join(Long userId, String inviteCode) {
        Course course = courseMapper.selectOne(new LambdaQueryWrapper<Course>()
                .eq(Course::getInviteCode, inviteCode).last("LIMIT 1"));
        if (course == null || (course.getDeleted() != null && course.getDeleted() == 1)) {
            throw BizException.of(ErrorCode.COURSE_INVITE_INVALID);
        }
        if (course.getInviteExpireAt() != null && course.getInviteExpireAt().isBefore(LocalDateTime.now())) {
            throw BizException.of(ErrorCode.COURSE_INVITE_INVALID, "邀请码已过期");
        }
        int max = course.getInviteMaxUses() == null ? 0 : course.getInviteMaxUses();
        int used = course.getInviteUsed() == null ? 0 : course.getInviteUsed();
        if (max > 0 && used >= max) {
            throw BizException.of(ErrorCode.COURSE_INVITE_INVALID, "邀请码使用次数已达上限");
        }
        if (!"CLOSED".equals(course.getJoinMode()) && permissionService.member(userId, course.getId()) == null) {
            CourseMember member = new CourseMember();
            member.setCourseId(course.getId());
            member.setUserId(userId);
            member.setRole("EDITOR");
            member.setJoinedAt(LocalDateTime.now());
            memberMapper.insert(member);
            course.setInviteUsed(used + 1);
            courseMapper.updateById(course);
        }
        CourseMember member = permissionService.member(userId, course.getId());
        return view(course, member == null ? "VIEWER" : member.getRole(),
                memberMapper.selectCount(new LambdaQueryWrapper<CourseMember>()
                        .eq(CourseMember::getCourseId, course.getId())));
    }

    public List<MemberView> members(Long userId, Long courseId) {
        permissionService.requireCourseMember(userId, courseId);
        List<CourseMember> members = memberMapper.selectList(
                new LambdaQueryWrapper<CourseMember>().eq(CourseMember::getCourseId, courseId));
        return members.stream().map(m -> {
            var user = userLookup(m.getUserId());
            return new MemberView(m.getUserId(), user == null ? null : user.getNickname(),
                    user == null ? null : user.getEmail(), m.getRole(), m.getJoinedAt());
        }).collect(Collectors.toList());
    }

    private com.example.notes.auth.entity.User userLookup(Long userId) {
        return userMapper.selectById(userId);
    }

    @Transactional
    public void updateMemberRole(Long operatorId, Long courseId, Long targetUserId, String role) {
        permissionService.requireCourseRole(operatorId, courseId, "OWNER");
        if (!List.of("OWNER", "EDITOR", "VIEWER").contains(role)) {
            throw BizException.of(ErrorCode.BAD_REQUEST, "非法角色");
        }
        CourseMember member = permissionService.member(targetUserId, courseId);
        if (member == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "该用户不是课程成员");
        }
        member.setRole(role);
        memberMapper.update(member, new LambdaQueryWrapper<CourseMember>()
                .eq(CourseMember::getCourseId, courseId).eq(CourseMember::getUserId, targetUserId));
    }

    @Transactional
    public void removeMember(Long operatorId, Long courseId, Long targetUserId) {
        permissionService.requireCourseRole(operatorId, courseId, "OWNER");
        memberMapper.delete(new LambdaQueryWrapper<CourseMember>()
                .eq(CourseMember::getCourseId, courseId).eq(CourseMember::getUserId, targetUserId));
    }

    // ---------- 章节 ----------

    public List<ChapterView> chapters(Long userId, Long courseId) {
        permissionService.requireCourseMember(userId, courseId);
        return chapterMapper.selectList(new LambdaQueryWrapper<Chapter>()
                        .eq(Chapter::getCourseId, courseId).orderByAsc(Chapter::getSortPath))
                .stream().map(c -> new ChapterView(c.getId(), c.getParentId(), c.getTitle(), c.getSortPath()))
                .collect(Collectors.toList());
    }

    @Transactional
    public ChapterView createChapter(Long userId, Long courseId, Long parentId, String title) {
        permissionService.requireCourseRole(userId, courseId, "OWNER", "EDITOR");
        long siblings = chapterMapper.selectCount(new LambdaQueryWrapper<Chapter>()
                .eq(Chapter::getCourseId, courseId)
                .eq(Chapter::getParentId, parentId == null ? 0L : parentId));
        String parentPath = "/";
        if (parentId != null && parentId > 0) {
            Chapter parent = chapterMapper.selectById(parentId);
            if (parent == null || !parent.getCourseId().equals(courseId)) {
                throw BizException.of(ErrorCode.NOT_FOUND, "父章节不存在");
            }
            parentPath = parent.getSortPath();
        }
        Chapter chapter = new Chapter();
        chapter.setCourseId(courseId);
        chapter.setParentId(parentId == null ? 0L : parentId);
        chapter.setTitle(title.trim());
        chapter.setSortPath(parentPath + String.format("%04d", siblings + 1) + "/");
        chapter.setCreatedAt(LocalDateTime.now());
        chapterMapper.insert(chapter);
        return new ChapterView(chapter.getId(), chapter.getParentId(), chapter.getTitle(), chapter.getSortPath());
    }

    @Transactional
    public void renameChapter(Long userId, Long chapterId, String title) {
        Chapter chapter = chapterMapper.selectById(chapterId);
        if (chapter == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "章节不存在");
        }
        permissionService.requireCourseRole(userId, chapter.getCourseId(), "OWNER", "EDITOR");
        chapter.setTitle(title.trim());
        chapterMapper.updateById(chapter);
    }

    @Transactional
    public void reorderChapters(Long userId, Long courseId, Long parentId, List<Long> ids) {
        permissionService.requireCourseRole(userId, courseId, "OWNER", "EDITOR");
        String parentPath = "/";
        if (parentId != null && parentId > 0) {
            Chapter parent = chapterMapper.selectById(parentId);
            if (parent == null || !parent.getCourseId().equals(courseId)) {
                throw BizException.of(ErrorCode.NOT_FOUND, "父章节不存在");
            }
            parentPath = parent.getSortPath();
        }
        Map<Long, String> updated = new HashMap<>();
        int index = 1;
        for (Long id : ids) {
            Chapter chapter = chapterMapper.selectById(id);
            if (chapter == null || !chapter.getCourseId().equals(courseId)) {
                continue;
            }
            String sortPath = parentPath + String.format("%04d", index++) + "/";
            chapter.setSortPath(sortPath);
            chapterMapper.updateById(chapter);
            updated.put(id, sortPath);
        }
    }

    @Transactional
    public void deleteChapter(Long userId, Long chapterId) {
        Chapter chapter = chapterMapper.selectById(chapterId);
        if (chapter == null) {
            return;
        }
        permissionService.requireCourseRole(userId, chapter.getCourseId(), "OWNER", "EDITOR");
        long children = chapterMapper.selectCount(
                new LambdaQueryWrapper<Chapter>().eq(Chapter::getParentId, chapterId));
        if (children > 0) {
            throw BizException.of(ErrorCode.CONFLICT, "请先删除子章节");
        }
        chapterMapper.deleteById(chapterId);
    }

    // ---------- 课程资料 ----------

    public Map<String, String> presignMaterial(Long userId, Long courseId, String fileName) {
        permissionService.requireCourseRole(userId, courseId, "OWNER", "EDITOR");
        String objectKey = "c" + courseId + "/" + UUID.randomUUID() + "-" + sanitize(fileName);
        Map<String, String> ticket = new HashMap<>(minioService.uploadTicket(
                props.getMinio().getBucketMaterials(), objectKey));
        ticket.put("name", fileName);
        return ticket;
    }

    @Transactional
    public MaterialView confirmMaterial(Long userId, Long courseId, String name, String objectKey,
                                        Long size, String mime, String checksum) {
        permissionService.requireCourseRole(userId, courseId, "OWNER", "EDITOR");
        if (mime != null && !allowedMaterialMime(mime)) {
            throw BizException.of(ErrorCode.BAD_REQUEST, "不支持的文件类型");
        }
        Material material = new Material();
        material.setCourseId(courseId);
        material.setUploaderId(userId);
        material.setName(name);
        material.setBucket(props.getMinio().getBucketMaterials());
        material.setObjectKey(objectKey);
        material.setSize(size == null ? 0L : size);
        material.setMime(mime);
        material.setChecksum(checksum);
        material.setCreatedAt(LocalDateTime.now());
        materialMapper.insert(material);
        return toView(material);
    }

    public List<MaterialView> materials(Long userId, Long courseId) {
        permissionService.requireCourseMember(userId, courseId);
        return materialMapper.selectList(new LambdaQueryWrapper<Material>()
                        .eq(Material::getCourseId, courseId).orderByDesc(Material::getCreatedAt))
                .stream().map(this::toView).collect(Collectors.toList());
    }

    public String materialDownloadUrl(Long userId, Long materialId) {
        Material material = materialMapper.selectById(materialId);
        if (material == null) {
            throw BizException.of(ErrorCode.NOT_FOUND);
        }
        permissionService.requireCourseMember(userId, material.getCourseId());
        return minioService.presignGet(material.getBucket(), material.getObjectKey());
    }

    private MaterialView toView(Material material) {
        return new MaterialView(material.getId(), material.getName(), material.getSize(), material.getMime(),
                material.getUploaderId(), material.getCreatedAt(),
                minioService.presignGet(material.getBucket(), material.getObjectKey()));
    }

    private boolean allowedMaterialMime(String mime) {
        return mime.startsWith("image/") || mime.startsWith("text/") || mime.equals("application/pdf")
                || mime.contains("officedocument") || mime.contains("msword") || mime.contains("zip")
                || mime.contains("presentation") || mime.contains("spreadsheet");
    }

    private String sanitize(String name) {
        String cleaned = name == null ? "file" : name.replaceAll("[^\\w.\\-\\u4e00-\\u9fa5]", "_");
        return cleaned.length() > 80 ? cleaned.substring(cleaned.length() - 80) : cleaned;
    }

    private CourseView view(Course course, String myRole, long memberCount) {
        return new CourseView(course.getId(), course.getName(), course.getDescription(), course.getOwnerId(),
                course.getInviteCode(), myRole, memberCount, course.getCreatedAt());
    }

    private String randomCode() {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
