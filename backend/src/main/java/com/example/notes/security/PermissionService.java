package com.example.notes.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.notes.common.BizException;
import com.example.notes.common.ErrorCode;
import com.example.notes.course.entity.Course;
import com.example.notes.course.entity.CourseMember;
import com.example.notes.course.mapper.CourseMapper;
import com.example.notes.course.mapper.CourseMemberMapper;
import com.example.notes.note.entity.Note;
import com.example.notes.note.entity.NotePermission;
import com.example.notes.note.mapper.NoteMapper;
import com.example.notes.note.mapper.NotePermissionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 资源级权限判定（设计文档 ADR-005）：
 * 作者 → PUBLIC → COURSE 成员 → SELECTED 授权 → 拒绝；管理员的读权限仅用于内容审核。
 */
@Service
@RequiredArgsConstructor
public class PermissionService {

    public static final String VIS_PRIVATE = "PRIVATE";
    public static final String VIS_COURSE = "COURSE";
    public static final String VIS_SELECTED = "SELECTED";
    public static final String VIS_PUBLIC = "PUBLIC";

    private final NoteMapper noteMapper;
    private final NotePermissionMapper notePermissionMapper;
    private final CourseMapper courseMapper;
    private final CourseMemberMapper courseMemberMapper;

    // ---------- 笔记 ----------

    public Note loadNote(Long noteId) {
        Note note = noteMapper.selectById(noteId);
        if (note == null || note.getDeletedAt() != null) {
            throw BizException.of(ErrorCode.NOTE_NOT_FOUND);
        }
        return note;
    }

    public boolean canRead(Long userId, String role, Note note) {
        if (note.getAuthorId().equals(userId)) {
            return true;
        }
        if ("ADMIN".equals(role) && VIS_PRIVATE.equals(note.getVisibility())) {
            return true; // 内容审核
        }
        if (VIS_PUBLIC.equals(note.getVisibility())) {
            return true;
        }
        if (VIS_COURSE.equals(note.getVisibility())) {
            return isMember(userId, note.getCourseId());
        }
        if (VIS_SELECTED.equals(note.getVisibility())) {
            return permissionLevel(userId, note.getId()) != null;
        }
        return false;
    }

    public boolean canWrite(Long userId, String role, Note note) {
        if (note.getAuthorId().equals(userId)) {
            return true;
        }
        String level = permissionLevel(userId, note.getId());
        if ("WRITE".equals(level)) {
            return true;
        }
        CourseMember member = member(userId, note.getCourseId());
        return member != null && ("OWNER".equals(member.getRole()) || "EDITOR".equals(member.getRole()));
    }

    public Note requireRead(Long userId, String role, Long noteId) {
        Note note = loadNote(noteId);
        if (!canRead(userId, role, note)) {
            throw BizException.of(ErrorCode.NOTE_FORBIDDEN);
        }
        return note;
    }

    public Note requireWrite(Long userId, String role, Long noteId) {
        Note note = loadNote(noteId);
        if (!canWrite(userId, role, note)) {
            throw BizException.of(ErrorCode.NOTE_FORBIDDEN);
        }
        return note;
    }

    public String permissionLevel(Long userId, Long noteId) {
        NotePermission permission = notePermissionMapper.selectOne(new LambdaQueryWrapper<NotePermission>()
                .eq(NotePermission::getNoteId, noteId)
                .eq(NotePermission::getUserId, userId));
        return permission == null ? null : permission.getLevel();
    }

    public List<NotePermission> permissions(Long noteId) {
        return notePermissionMapper.selectList(new LambdaQueryWrapper<NotePermission>()
                .eq(NotePermission::getNoteId, noteId));
    }

    // ---------- 课程 ----------

    public Course loadCourse(Long courseId) {
        Course course = courseMapper.selectById(courseId);
        if (course == null || (course.getDeleted() != null && course.getDeleted() == 1)) {
            throw BizException.of(ErrorCode.COURSE_NOT_FOUND);
        }
        return course;
    }

    public CourseMember member(Long userId, Long courseId) {
        return courseMemberMapper.selectOne(new LambdaQueryWrapper<CourseMember>()
                .eq(CourseMember::getCourseId, courseId)
                .eq(CourseMember::getUserId, userId));
    }

    public boolean isMember(Long userId, Long courseId) {
        return member(userId, courseId) != null;
    }

    public Course requireCourseMember(Long userId, Long courseId) {
        Course course = loadCourse(courseId);
        if (!isMember(userId, courseId)) {
            throw BizException.of(ErrorCode.COURSE_FORBIDDEN);
        }
        return course;
    }

    /** 要求当前用户在课程中具备指定角色之一（OWNER / EDITOR / VIEWER）。 */
    public Course requireCourseRole(Long userId, Long courseId, String... roles) {
        Course course = requireCourseMember(userId, courseId);
        CourseMember member = member(userId, courseId);
        for (String role : roles) {
            if (role.equals(member.getRole())) {
                return course;
            }
        }
        throw BizException.of(ErrorCode.FORBIDDEN, "需要课程角色: " + String.join("/", roles));
    }
}
