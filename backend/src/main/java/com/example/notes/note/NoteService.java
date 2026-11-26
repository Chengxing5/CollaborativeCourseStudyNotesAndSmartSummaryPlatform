package com.example.notes.note;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.notes.common.BizException;
import com.example.notes.common.ErrorCode;
import com.example.notes.common.PageResult;
import com.example.notes.note.entity.Favorite;
import com.example.notes.note.entity.Note;
import com.example.notes.note.entity.NoteDraft;
import com.example.notes.note.entity.NotePermission;
import com.example.notes.note.entity.NoteTag;
import com.example.notes.note.entity.Tag;
import com.example.notes.note.mapper.FavoriteMapper;
import com.example.notes.note.mapper.NoteDraftMapper;
import com.example.notes.note.mapper.NoteMapper;
import com.example.notes.note.mapper.NotePermissionMapper;
import com.example.notes.note.mapper.NoteTagMapper;
import com.example.notes.note.mapper.TagMapper;
import com.example.notes.search.NotificationService;
import com.example.notes.security.PermissionService;
import com.example.notes.version.CommentService;
import com.example.notes.version.VersionService;
import com.example.notes.qa.VectorIndexer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class NoteService {

    private final NoteMapper noteMapper;
    private final NotePermissionMapper permissionMapper;
    private final NoteDraftMapper draftMapper;
    private final TagMapper tagMapper;
    private final NoteTagMapper noteTagMapper;
    private final FavoriteMapper favoriteMapper;
    private final PermissionService permissionService;
    private final VersionService versionService;
    private final CommentService commentService;
    private final NotificationService notificationService;
    private final VectorIndexer vectorIndexer;

    public record NoteSummary(Long id, String title, String snippet, String visibility, Long authorId,
                              Long courseId, Long chapterId, String updatedAt, boolean favorited) {
    }

    public record NoteDetail(Long id, String title, String contentText, String visibility, Long authorId,
                             Long courseId, Long chapterId, Integer version, String updatedAt,
                             List<Tag> tags, List<NotePermission> permissions, boolean favorited,
                             boolean canWrite) {
    }

    public record CreateNoteReq(Long chapterId, String title, String contentText, String visibility) {
    }

    @Transactional
    public NoteDetail create(Long userId, String role, Long courseId, CreateNoteReq req) {
        permissionService.requireCourseMember(userId, courseId);
        Note note = new Note();
        note.setCourseId(courseId);
        note.setChapterId(req.chapterId() == null ? 0L : req.chapterId());
        note.setAuthorId(userId);
        note.setTitle(req.title() == null ? "未命名笔记" : req.title().trim());
        note.setContentText(req.contentText() == null ? "" : req.contentText());
        note.setVisibility(normalizeVisibility(req.visibility()));
        note.setVersion(0);
        note.setCreatedAt(LocalDateTime.now());
        note.setUpdatedAt(LocalDateTime.now());
        noteMapper.insert(note);
        versionService.createSnapshot(note, "FULL", userId);
        vectorIndexer.indexAsync(note);
        return detail(userId, role, note.getId());
    }

    public PageResult<NoteSummary> list(Long userId, Long courseId, Long chapterId, Long tagId,
                                        String keyword, int page, int size) {
        permissionService.requireCourseMember(userId, courseId);
        LambdaQueryWrapper<Note> wrapper = new LambdaQueryWrapper<Note>()
                .eq(Note::getCourseId, courseId)
                .isNull(Note::getDeletedAt)
                .and(w -> w.eq(Note::getAuthorId, userId)
                        .or().eq(Note::getVisibility, PermissionService.VIS_PUBLIC)
                        .or(x -> x.eq(Note::getVisibility, PermissionService.VIS_COURSE))
                        .or(x -> x.eq(Note::getVisibility, PermissionService.VIS_SELECTED)
                                .inSql(Note::getId, "SELECT note_id FROM note_permission WHERE user_id = " + userId)))
                .eq(chapterId != null && chapterId > 0, Note::getChapterId, chapterId)
                .like(keyword != null && !keyword.isBlank(), Note::getTitle, keyword)
                .orderByDesc(Note::getUpdatedAt);
        if (tagId != null && tagId > 0) {
            wrapper.inSql(Note::getId, "SELECT note_id FROM note_tag WHERE tag_id = " + tagId);
        }
        Page<Note> result = noteMapper.selectPage(Page.of(page, size), wrapper);
        List<Favorite> favorites = favoriteMapper.selectList(new LambdaQueryWrapper<Favorite>()
                .eq(Favorite::getUserId, userId));
        Map<Long, Boolean> favoriteMap = favorites.stream()
                .collect(Collectors.toMap(Favorite::getNoteId, f -> true, (a, b) -> a));
        List<NoteSummary> items = result.getRecords().stream()
                .map(n -> new NoteSummary(n.getId(), n.getTitle(), snippet(n.getContentText()), n.getVisibility(),
                        n.getAuthorId(), n.getCourseId(), n.getChapterId(),
                        n.getUpdatedAt() == null ? null : n.getUpdatedAt().toString(),
                        favoriteMap.getOrDefault(n.getId(), false)))
                .collect(Collectors.toList());
        return PageResult.of(result.getCurrent(), result.getSize(), result.getTotal(), items);
    }

    public NoteDetail detail(Long userId, String role, Long noteId) {
        Note note = permissionService.requireRead(userId, role, noteId);
        List<NoteTag> links = noteTagMapper.selectList(
                new LambdaQueryWrapper<NoteTag>().eq(NoteTag::getNoteId, noteId));
        List<Tag> tags = links.isEmpty() ? List.of()
                : tagMapper.selectBatchIds(links.stream().map(NoteTag::getTagId).toList());
        List<NotePermission> permissions = note.getAuthorId().equals(userId)
                ? permissionService.permissions(noteId) : List.of();
        boolean favorited = favoriteMapper.selectCount(new LambdaQueryWrapper<Favorite>()
                .eq(Favorite::getUserId, userId).eq(Favorite::getNoteId, noteId)) > 0;
        return new NoteDetail(note.getId(), note.getTitle(), note.getContentText(), note.getVisibility(),
                note.getAuthorId(), note.getCourseId(), note.getChapterId(), note.getVersion(),
                note.getUpdatedAt() == null ? null : note.getUpdatedAt().toString(),
                tags, permissions, favorited, permissionService.canWrite(userId, role, note));
    }

    @Transactional
    public NoteDetail update(Long userId, String role, Long noteId, String title, String contentText,
                             String visibility, Long chapterId, Integer expectedVersion) {
        Note note = permissionService.requireWrite(userId, role, noteId);
        if (expectedVersion != null && note.getVersion() != null && !expectedVersion.equals(note.getVersion())) {
            throw BizException.of(ErrorCode.NOTE_VERSION_CONFLICT);
        }
        boolean contentChanged = contentText != null && !contentText.equals(note.getContentText());
        if (title != null && !title.isBlank()) {
            note.setTitle(title.trim());
        }
        if (contentText != null) {
            note.setContentText(contentText);
        }
        if (visibility != null) {
            note.setVisibility(normalizeVisibility(visibility));
        }
        if (chapterId != null) {
            note.setChapterId(chapterId);
        }
        note.setVersion(note.getVersion() == null ? 1 : note.getVersion() + 1);
        note.setUpdatedAt(LocalDateTime.now());
        noteMapper.updateById(note);
        if (contentChanged) {
            if (versionService.shouldSnapshot(noteId, 5)) {
                versionService.createSnapshot(note, "AUTO", userId);
            }
            commentService.relocateAnchors(noteId, note.getContentText());
            vectorIndexer.indexAsync(note);
        }
        return detail(userId, role, noteId);
    }

    @Transactional
    public void softDelete(Long userId, String role, Long noteId) {
        Note note = permissionService.requireWrite(userId, role, noteId);
        note.setDeletedAt(LocalDateTime.now());
        noteMapper.updateById(note);
    }

    @Transactional
    public void restore(Long userId, String role, Long noteId) {
        Note note = noteMapper.selectById(noteId);
        if (note == null) {
            throw BizException.of(ErrorCode.NOTE_NOT_FOUND);
        }
        if (!permissionService.canWrite(userId, role, note)) {
            throw BizException.of(ErrorCode.NOTE_FORBIDDEN);
        }
        note.setDeletedAt(null);
        noteMapper.updateById(note);
    }

    public List<NoteSummary> recycleBin(Long userId) {
        return noteMapper.selectList(new LambdaQueryWrapper<Note>()
                        .eq(Note::getAuthorId, userId).isNotNull(Note::getDeletedAt)
                        .orderByDesc(Note::getDeletedAt))
                .stream().map(n -> new NoteSummary(n.getId(), n.getTitle(), snippet(n.getContentText()),
                        n.getVisibility(), n.getAuthorId(), n.getCourseId(), n.getChapterId(),
                        n.getDeletedAt().toString(), false))
                .collect(Collectors.toList());
    }

    // ---------- 草稿 ----------

    @Transactional
    public void saveDraft(Long userId, Long noteId, String content) {
        permissionService.requireWrite(userId, com.example.notes.security.SecurityUtils.current().role(), noteId);
        NoteDraft draft = draftMapper.selectOne(new LambdaQueryWrapper<NoteDraft>()
                .eq(NoteDraft::getNoteId, noteId).eq(NoteDraft::getUserId, userId));
        if (draft == null) {
            draft = new NoteDraft();
            draft.setNoteId(noteId);
            draft.setUserId(userId);
            draft.setContent(content);
            draft.setUpdatedAt(LocalDateTime.now());
            draftMapper.insert(draft);
        } else {
            draft.setContent(content);
            draft.setUpdatedAt(LocalDateTime.now());
            draftMapper.update(draft, new LambdaQueryWrapper<NoteDraft>()
                    .eq(NoteDraft::getNoteId, noteId).eq(NoteDraft::getUserId, userId));
        }
    }

    public NoteDraft draft(Long userId, Long noteId) {
        return draftMapper.selectOne(new LambdaQueryWrapper<NoteDraft>()
                .eq(NoteDraft::getNoteId, noteId).eq(NoteDraft::getUserId, userId));
    }

    // ---------- 标签 ----------

    @Transactional
    public Tag createTag(Long userId, Long courseId, String name) {
        permissionService.requireCourseMember(userId, courseId);
        Tag exists = tagMapper.selectOne(new LambdaQueryWrapper<Tag>()
                .eq(Tag::getCourseId, courseId).eq(Tag::getName, name.trim()));
        if (exists != null) {
            return exists;
        }
        Tag tag = new Tag();
        tag.setCourseId(courseId);
        tag.setName(name.trim());
        tag.setCreatedBy(userId);
        tag.setCreatedAt(LocalDateTime.now());
        tagMapper.insert(tag);
        return tag;
    }

    public List<Tag> tags(Long userId, Long courseId) {
        permissionService.requireCourseMember(userId, courseId);
        return tagMapper.selectList(new LambdaQueryWrapper<Tag>()
                .eq(Tag::getCourseId, courseId).orderByAsc(Tag::getName));
    }

    @Transactional
    public void assignTags(Long userId, String role, Long noteId, List<Long> tagIds) {
        permissionService.requireWrite(userId, role, noteId);
        noteTagMapper.delete(new LambdaQueryWrapper<NoteTag>().eq(NoteTag::getNoteId, noteId));
        if (tagIds != null) {
            for (Long tagId : tagIds) {
                NoteTag link = new NoteTag();
                link.setNoteId(noteId);
                link.setTagId(tagId);
                noteTagMapper.insert(link);
            }
        }
    }

    // ---------- 收藏 ----------

    @Transactional
    public void favorite(Long userId, String role, Long noteId) {
        permissionService.requireRead(userId, role, noteId);
        if (favoriteMapper.selectCount(new LambdaQueryWrapper<Favorite>()
                .eq(Favorite::getUserId, userId).eq(Favorite::getNoteId, noteId)) > 0) {
            return;
        }
        Favorite favorite = new Favorite();
        favorite.setUserId(userId);
        favorite.setNoteId(noteId);
        favorite.setCreatedAt(LocalDateTime.now());
        favoriteMapper.insert(favorite);
    }

    @Transactional
    public void unfavorite(Long userId, Long noteId) {
        favoriteMapper.delete(new LambdaQueryWrapper<Favorite>()
                .eq(Favorite::getUserId, userId).eq(Favorite::getNoteId, noteId));
    }

    public List<NoteSummary> favorites(Long userId, String role) {
        List<Favorite> favorites = favoriteMapper.selectList(new LambdaQueryWrapper<Favorite>()
                .eq(Favorite::getUserId, userId).orderByDesc(Favorite::getCreatedAt));
        List<NoteSummary> result = new ArrayList<>();
        for (Favorite favorite : favorites) {
            Note note = noteMapper.selectById(favorite.getNoteId());
            if (note == null || note.getDeletedAt() != null || !permissionService.canRead(userId, role, note)) {
                continue;
            }
            result.add(new NoteSummary(note.getId(), note.getTitle(), snippet(note.getContentText()),
                    note.getVisibility(), note.getAuthorId(), note.getCourseId(), note.getChapterId(),
                    note.getUpdatedAt() == null ? null : note.getUpdatedAt().toString(), true));
        }
        return result;
    }

    // ---------- 授权 ----------

    @Transactional
    public void replacePermissions(Long userId, String role, Long noteId, List<NotePermission> entries) {
        Note note = permissionService.requireWrite(userId, role, noteId);
        if (!note.getAuthorId().equals(userId) && !"ADMIN".equals(role)) {
            throw BizException.of(ErrorCode.FORBIDDEN, "仅笔记作者可调整授权");
        }
        permissionMapper.delete(new LambdaQueryWrapper<NotePermission>().eq(NotePermission::getNoteId, noteId));
        if (entries != null) {
            for (NotePermission entry : entries) {
                NotePermission permission = new NotePermission();
                permission.setNoteId(noteId);
                permission.setUserId(entry.getUserId());
                permission.setLevel("WRITE".equals(entry.getLevel()) ? "WRITE" : "READ");
                permission.setCreatedAt(LocalDateTime.now());
                permissionMapper.insert(permission);
                notificationService.notify(entry.getUserId(), "INVITE",
                        "你被授权访问笔记《" + note.getTitle() + "》",
                        "{\"noteId\":" + noteId + "}");
            }
        }
    }

    public List<NotePermission> permissions(Long userId, String role, Long noteId) {
        permissionService.requireRead(userId, role, noteId);
        return permissionService.permissions(noteId);
    }

    private String normalizeVisibility(String visibility) {
        String value = visibility == null ? PermissionService.VIS_PRIVATE : visibility.toUpperCase();
        if (!List.of(PermissionService.VIS_PRIVATE, PermissionService.VIS_COURSE,
                PermissionService.VIS_SELECTED, PermissionService.VIS_PUBLIC).contains(value)) {
            throw BizException.of(ErrorCode.BAD_REQUEST, "非法的可见性");
        }
        return value;
    }

    private String snippet(String text) {
        if (text == null) {
            return "";
        }
        String plain = text.replaceAll("<[^>]+>", "").replaceAll("\\s+", " ").trim();
        return plain.length() > 120 ? plain.substring(0, 120) + "…" : plain;
    }
}
