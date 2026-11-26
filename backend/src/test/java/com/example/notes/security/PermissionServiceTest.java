package com.example.notes.security;

import com.example.notes.course.entity.CourseMember;
import com.example.notes.course.mapper.CourseMapper;
import com.example.notes.course.mapper.CourseMemberMapper;
import com.example.notes.note.entity.Note;
import com.example.notes.note.entity.NotePermission;
import com.example.notes.note.mapper.NoteMapper;
import com.example.notes.note.mapper.NotePermissionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PermissionServiceTest {

    private PermissionService service;
    private NoteMapper noteMapper;
    private NotePermissionMapper permissionMapper;
    private CourseMapper courseMapper;
    private CourseMemberMapper memberMapper;

    @BeforeEach
    void setUp() {
        noteMapper = mock(NoteMapper.class);
        permissionMapper = mock(NotePermissionMapper.class);
        courseMapper = mock(CourseMapper.class);
        memberMapper = mock(CourseMemberMapper.class);
        service = new PermissionService(noteMapper, permissionMapper, courseMapper, memberMapper);
    }

    private Note note(String visibility, long authorId, long courseId) {
        Note note = new Note();
        note.setId(100L);
        note.setAuthorId(authorId);
        note.setCourseId(courseId);
        note.setVisibility(visibility);
        return note;
    }

    private NotePermission permission(long userId, String level) {
        NotePermission permission = new NotePermission();
        permission.setNoteId(100L);
        permission.setUserId(userId);
        permission.setLevel(level);
        return permission;
    }

    @Test
    void authorCanReadAndWritePrivateNote() {
        Note note = note(PermissionService.VIS_PRIVATE, 1L, 10L);
        assertTrue(service.canRead(1L, "USER", note));
        assertTrue(service.canWrite(1L, "USER", note));
    }

    @Test
    void privateNoteInvisibleToOthers() {
        Note note = note(PermissionService.VIS_PRIVATE, 1L, 10L);
        assertFalse(service.canRead(2L, "USER", note));
        assertFalse(service.canWrite(2L, "USER", note));
    }

    @Test
    void publicNoteReadableButNotWritable() {
        Note note = note(PermissionService.VIS_PUBLIC, 1L, 10L);
        assertTrue(service.canRead(2L, "USER", note));
        assertFalse(service.canWrite(2L, "USER", note));
    }

    @Test
    void courseVisibilityRequiresMembership() {
        Note note = note(PermissionService.VIS_COURSE, 1L, 10L);
        when(memberMapper.selectOne(any())).thenReturn(null);
        assertFalse(service.canRead(2L, "USER", note));

        CourseMember member = new CourseMember();
        member.setCourseId(10L);
        member.setUserId(2L);
        member.setRole("VIEWER");
        when(memberMapper.selectOne(any())).thenReturn(member);
        assertTrue(service.canRead(2L, "USER", note));
        assertFalse(service.canWrite(2L, "USER", note));
    }

    @Test
    void editorRoleCanWriteCourseNote() {
        Note note = note(PermissionService.VIS_COURSE, 1L, 10L);
        CourseMember member = new CourseMember();
        member.setCourseId(10L);
        member.setUserId(2L);
        member.setRole("EDITOR");
        when(memberMapper.selectOne(any())).thenReturn(member);
        assertTrue(service.canWrite(2L, "USER", note));
    }

    @Test
    void selectedVisibilityRequiresExplicitGrant() {
        Note note = note(PermissionService.VIS_SELECTED, 1L, 10L);
        when(permissionMapper.selectOne(any())).thenReturn(null);
        assertFalse(service.canRead(2L, "USER", note));

        when(permissionMapper.selectOne(any())).thenReturn(permission(2L, "WRITE"));
        assertTrue(service.canRead(2L, "USER", note));
        assertTrue(service.canWrite(2L, "USER", note));
    }

    @Test
    void unknownVisibilityDeniedByDefault() {
        Note note = note("WHATEVER", 1L, 10L);
        assertFalse(service.canRead(2L, "USER", note));
    }

    @Test
    void adminCanReadPrivateNoteForModeration() {
        Note note = note(PermissionService.VIS_PRIVATE, 1L, 10L);
        assertTrue(service.canRead(9L, "ADMIN", note));
        assertFalse(service.canWrite(9L, "ADMIN", note));
    }
}
