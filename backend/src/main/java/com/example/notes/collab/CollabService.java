package com.example.notes.collab;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.notes.common.AppProperties;
import com.example.notes.common.BizException;
import com.example.notes.common.ErrorCode;
import com.example.notes.common.RedisService;
import com.example.notes.auth.entity.User;
import com.example.notes.auth.mapper.UserMapper;
import com.example.notes.note.entity.Note;
import com.example.notes.note.entity.NoteDoc;
import com.example.notes.note.mapper.NoteDocMapper;
import com.example.notes.note.mapper.NoteMapper;
import com.example.notes.qa.VectorIndexer;
import com.example.notes.security.JwtService;
import com.example.notes.security.PermissionService;
import com.example.notes.version.VersionService;
import com.example.notes.version.entity.NoteVersion;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/** 协同会话编排：签发令牌、提供初始状态、接收快照并落版本（ADR-002/003）。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CollabService {

    private final JwtService jwtService;
    private final PermissionService permissionService;
    private final UserMapper userMapper;
    private final NoteMapper noteMapper;
    private final NoteDocMapper noteDocMapper;
    private final VersionService versionService;
    private final VectorIndexer vectorIndexer;
    private final RedisService redisService;
    private final AppProperties props;

    public record CollabTicket(String token, Long noteId, String permission, String nickname, String wsUrl,
                               int maxParticipants) {
    }

    public CollabTicket issueToken(Long userId, String role, Long noteId) {
        Note note = permissionService.requireRead(userId, role, noteId);
        String permission = permissionService.canWrite(userId, role, note) ? "WRITE" : "READ";
        User user = userMapper.selectById(userId);
        String nickname = user == null ? "匿名" : user.getNickname();
        String token = jwtService.createCollabToken(userId, nickname, noteId, permission);
        return new CollabTicket(token, noteId, permission, nickname,
                "/ws/collab/" + noteId, props.getCollab().getMaxParticipants());
    }

    public Map<String, Object> initialDoc(Long noteId) {
        Note note = noteMapper.selectById(noteId);
        if (note == null) {
            throw BizException.of(ErrorCode.NOTE_NOT_FOUND);
        }
        NoteDoc doc = noteDocMapper.selectById(noteId);
        Map<String, Object> payload = new HashMap<>();
        payload.put("noteId", noteId);
        payload.put("title", note.getTitle());
        payload.put("contentText", note.getContentText() == null ? "" : note.getContentText());
        payload.put("state", doc == null ? null : doc.getState());
        payload.put("version", note.getVersion());
        return payload;
    }

    public Map<String, Object> permission(Long noteId, Long userId) {
        Note note = permissionService.loadNote(noteId);
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED);
        }
        boolean readable = permissionService.canRead(userId, user.getRole(), note);
        boolean writable = readable && permissionService.canWrite(userId, user.getRole(), note);
        return Map.of("read", readable, "write", writable);
    }

    /**
     * 协同服务回写快照：state 为 base64 的 Yjs 文档状态。
     * forceVersion 时无论时间间隔都会生成新版本（手动快照 / 回滚）。
     */
    @Transactional
    public Map<String, Object> snapshot(Long noteId, Long actorId, String state, String contentText,
                                        String title, boolean forceVersion) {
        Note note = noteMapper.selectById(noteId);
        if (note == null) {
            throw BizException.of(ErrorCode.NOTE_NOT_FOUND);
        }
        if (state != null) {
            NoteDoc doc = noteDocMapper.selectById(noteId);
            if (doc == null) {
                doc = new NoteDoc();
                doc.setNoteId(noteId);
                doc.setState(state);
                doc.setStateHash(VersionService.sha256(state));
                doc.setUpdatedAt(LocalDateTime.now());
                noteDocMapper.insert(doc);
            } else {
                doc.setState(state);
                doc.setStateHash(VersionService.sha256(state));
                doc.setUpdatedAt(LocalDateTime.now());
                noteDocMapper.updateById(doc);
            }
        }
        boolean contentChanged = contentText != null && !contentText.equals(note.getContentText());
        if (title != null && !title.isBlank() && !title.equals(note.getTitle())) {
            note.setTitle(title.trim());
            contentChanged = true;
        }
        if (contentText != null) {
            note.setContentText(contentText);
        }
        if (contentChanged) {
            note.setVersion(note.getVersion() == null ? 1 : note.getVersion() + 1);
            note.setUpdatedAt(LocalDateTime.now());
            noteMapper.updateById(note);
        }

        NoteVersion version = null;
        if (shouldSnapshot(noteId, forceVersion)) {
            version = versionService.createSnapshot(note, forceVersion ? "MANUAL" : "AUTO", actorId);
        }
        if (contentChanged) {
            vectorIndexer.indexAsync(note);
        }
        Map<String, Object> result = new HashMap<>();
        result.put("ok", true);
        result.put("contentChanged", contentChanged);
        result.put("versionNo", version == null ? null : version.getVersionNo());
        return result;
    }

    private boolean shouldSnapshot(Long noteId, boolean force) {
        if (force) {
            return true;
        }
        NoteVersion latest = versionService.latest(noteId);
        if (latest == null || latest.getCreatedAt() == null) {
            return true;
        }
        return latest.getCreatedAt().isBefore(LocalDateTime.now().minusMinutes(5));
    }

    /** 回滚后让协同房间重新加载文档。 */
    public void requestReload(Long noteId) {
        redisService.publish("collab:reload", "{\"noteId\":" + noteId + "}");
    }
}
