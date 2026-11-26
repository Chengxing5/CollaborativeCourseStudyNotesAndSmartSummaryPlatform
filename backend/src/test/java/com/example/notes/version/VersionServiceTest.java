package com.example.notes.version;

import com.example.notes.note.mapper.NoteDocMapper;
import com.example.notes.note.mapper.NoteMapper;
import com.example.notes.common.RedisService;
import com.example.notes.security.PermissionService;
import com.example.notes.version.entity.NoteVersion;
import com.example.notes.version.mapper.NoteVersionMapper;
import com.github.difflib.DiffUtils;
import com.github.difflib.UnifiedDiffUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VersionServiceTest {

    private VersionService versionService;
    private NoteVersionMapper versionMapper;

    @BeforeEach
    void setUp() {
        versionMapper = mock(NoteVersionMapper.class);
        versionService = new VersionService(versionMapper, mock(NoteMapper.class),
                mock(NoteDocMapper.class), mock(PermissionService.class), mock(RedisService.class));
    }

    private String patch(String from, String to) {
        List<String> a = Arrays.asList(from.split("\n", -1));
        List<String> b = Arrays.asList(to.split("\n", -1));
        return String.join("\n", UnifiedDiffUtils.generateUnifiedDiff("a", "b", a, DiffUtils.diff(a, b), 3));
    }

    private NoteVersion version(long id, Long baseId, String content, String patch) {
        NoteVersion version = new NoteVersion();
        version.setId(id);
        version.setNoteId(1L);
        version.setBaseVersionId(baseId);
        version.setContent(content);
        version.setPatch(patch);
        return version;
    }

    @Test
    void reconstructsContentThroughPatchChain() {
        String v1 = "a\nb\nc";
        String v2 = "a\nB\nc";
        String v3 = "a\nB\nc\nd";
        NoteVersion v1Version = version(1L, null, v1, null);
        NoteVersion v2Version = version(2L, 1L, null, patch(v1, v2));
        NoteVersion v3Version = version(3L, 2L, null, patch(v2, v3));
        when(versionMapper.selectById(1L)).thenReturn(v1Version);
        when(versionMapper.selectById(2L)).thenReturn(v2Version);
        when(versionMapper.selectById(3L)).thenReturn(v3Version);

        assertEquals(v3, versionService.reconstruct(3L));
    }

    @Test
    void reconstructsBaselineDirectly() {
        NoteVersion v1Version = version(1L, null, "只包含基线的内容", null);
        when(versionMapper.selectById(1L)).thenReturn(v1Version);
        assertEquals("只包含基线的内容", versionService.reconstruct(1L));
    }

    @Test
    void missingVersionThrows() {
        when(versionMapper.selectById(404L)).thenReturn(null);
        assertThrows(com.example.notes.common.BizException.class, () -> versionService.reconstruct(404L));
    }
}
