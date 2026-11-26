package com.example.notes.version;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.notes.auth.entity.User;
import com.example.notes.auth.mapper.UserMapper;
import com.example.notes.common.BizException;
import com.example.notes.common.ErrorCode;
import com.example.notes.note.entity.Note;
import com.example.notes.search.NotificationService;
import com.example.notes.security.PermissionService;
import com.example.notes.version.entity.Comment;
import com.example.notes.version.mapper.CommentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class CommentService {

    private static final Pattern MENTION = Pattern.compile("@([\\p{L}\\p{N}_\\-]{1,32})");

    private final CommentMapper commentMapper;
    private final UserMapper userMapper;
    private final PermissionService permissionService;
    private final NotificationService notificationService;

    public record CommentView(Long id, Long noteId, Long authorId, String authorName, Long parentId,
                              String content, Integer anchorStart, Integer anchorEnd, String status,
                              String createdAt) {
    }

    @Transactional
    public CommentView add(Long userId, String role, Long noteId, Long parentId, String content,
                           Integer anchorStart, Integer anchorEnd, String anchorText) {
        Note note = permissionService.requireRead(userId, role, noteId);
        Comment comment = new Comment();
        comment.setNoteId(noteId);
        comment.setAuthorId(userId);
        comment.setParentId(parentId == null ? 0L : parentId);
        comment.setContent(content.trim());
        comment.setAnchorStart(anchorStart);
        comment.setAnchorEnd(anchorEnd);
        comment.setAnchorText(anchorText);
        comment.setAnchorHash(anchorText == null ? null : VersionService.sha256(anchorText));
        comment.setStatus("OPEN");
        comment.setDeleted(0);
        comment.setCreatedAt(LocalDateTime.now());
        comment.setUpdatedAt(LocalDateTime.now());
        commentMapper.insert(comment);

        if (!note.getAuthorId().equals(userId)) {
            notificationService.notify(note.getAuthorId(), "COMMENT",
                    "你的笔记《" + note.getTitle() + "》有新评论", "{\"noteId\":" + noteId + "}");
        }
        notifyMentions(content, note, userId);
        return view(comment, userId);
    }

    public List<CommentView> list(Long userId, String role, Long noteId) {
        permissionService.requireRead(userId, role, noteId);
        return commentMapper.selectList(new LambdaQueryWrapper<Comment>()
                        .eq(Comment::getNoteId, noteId).eq(Comment::getDeleted, 0)
                        .orderByAsc(Comment::getCreatedAt))
                .stream().map(c -> view(c, userId)).toList();
    }

    @Transactional
    public void resolve(Long userId, String role, Long commentId) {
        Comment comment = requireComment(commentId);
        Note note = permissionService.requireRead(userId, role, comment.getNoteId());
        if (!comment.getAuthorId().equals(userId) && !note.getAuthorId().equals(userId)) {
            throw BizException.of(ErrorCode.FORBIDDEN, "只有评论人或笔记作者可以标记已解决");
        }
        comment.setStatus("RESOLVED");
        comment.setUpdatedAt(LocalDateTime.now());
        commentMapper.updateById(comment);
    }

    @Transactional
    public void delete(Long userId, String role, Long commentId) {
        Comment comment = requireComment(commentId);
        Note note = permissionService.requireRead(userId, role, comment.getNoteId());
        if (!comment.getAuthorId().equals(userId) && !note.getAuthorId().equals(userId) && !"ADMIN".equals(role)) {
            throw BizException.of(ErrorCode.FORBIDDEN);
        }
        comment.setDeleted(1);
        comment.setUpdatedAt(LocalDateTime.now());
        commentMapper.updateById(comment);
    }

    /**
     * 文档内容变更后重定位批注锚点：能就近找到原文则更新偏移，否则标记 DETACHED（降级为引用原文）。
     */
    @Transactional
    public void relocateAnchors(Long noteId, String content) {
        if (content == null) {
            return;
        }
        List<Comment> comments = commentMapper.selectList(new LambdaQueryWrapper<Comment>()
                .eq(Comment::getNoteId, noteId).eq(Comment::getDeleted, 0)
                .isNotNull(Comment::getAnchorText).ne(Comment::getStatus, "DETACHED"));
        for (Comment comment : comments) {
            String text = comment.getAnchorText();
            if (text == null || text.isBlank()) {
                continue;
            }
            int found = content.indexOf(text);
            if (found >= 0) {
                comment.setAnchorStart(found);
                comment.setAnchorEnd(found + text.length());
                if ("DETACHED".equals(comment.getStatus())) {
                    comment.setStatus("OPEN");
                }
            } else {
                comment.setStatus("DETACHED");
            }
            comment.setUpdatedAt(LocalDateTime.now());
            commentMapper.updateById(comment);
        }
    }

    private void notifyMentions(String content, Note note, Long actorId) {
        List<Long> notified = new ArrayList<>();
        Matcher matcher = MENTION.matcher(content);
        while (matcher.find()) {
            String nickname = matcher.group(1);
            List<User> users = userMapper.selectList(new LambdaQueryWrapper<User>()
                    .eq(User::getNickname, nickname).last("LIMIT 5"));
            for (User user : users) {
                if (user.getId().equals(actorId) || notified.contains(user.getId())) {
                    continue;
                }
                notified.add(user.getId());
                notificationService.notify(user.getId(), "MENTION",
                        "你在《" + note.getTitle() + "》中被提及", "{\"noteId\":" + note.getId() + "}");
            }
        }
    }

    private Comment requireComment(Long commentId) {
        Comment comment = commentMapper.selectById(commentId);
        if (comment == null || (comment.getDeleted() != null && comment.getDeleted() == 1)) {
            throw BizException.of(ErrorCode.NOT_FOUND, "评论不存在");
        }
        return comment;
    }

    private CommentView view(Comment comment, Long viewerId) {
        User author = userMapper.selectById(comment.getAuthorId());
        return new CommentView(comment.getId(), comment.getNoteId(), comment.getAuthorId(),
                author == null ? null : author.getNickname(), comment.getParentId(), comment.getContent(),
                comment.getAnchorStart(), comment.getAnchorEnd(), comment.getStatus(),
                comment.getCreatedAt() == null ? null : comment.getCreatedAt().toString());
    }
}
