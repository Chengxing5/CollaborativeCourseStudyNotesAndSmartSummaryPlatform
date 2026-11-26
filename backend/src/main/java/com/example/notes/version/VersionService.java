package com.example.notes.version;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.notes.common.BizException;
import com.example.notes.common.ErrorCode;
import com.example.notes.common.RedisService;
import com.example.notes.note.entity.Note;
import com.example.notes.note.entity.NoteDoc;
import com.example.notes.note.mapper.NoteDocMapper;
import com.example.notes.note.mapper.NoteMapper;
import com.example.notes.security.PermissionService;
import com.example.notes.version.entity.NoteVersion;
import com.example.notes.version.mapper.NoteVersionMapper;
import com.github.difflib.DiffUtils;
import com.github.difflib.UnifiedDiffUtils;
import com.github.difflib.patch.Patch;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HexFormat;
import java.util.List;

/** 版本快照（ADR-011）：全量基线 + 增量 patch，链长 ≤ 20。 */
@Service
@RequiredArgsConstructor
public class VersionService {

    private static final int BASELINE_EVERY = 20;
    private static final int MAX_CHAIN = 20;

    private final NoteVersionMapper versionMapper;
    private final NoteMapper noteMapper;
    private final NoteDocMapper noteDocMapper;
    private final PermissionService permissionService;
    private final RedisService redisService;

    public record VersionSummary(Long id, Integer versionNo, String kind, int size, Long createdBy,
                                 String createdAt, String contentHash) {
    }

    public record RestoreResult(Integer versionNo, String content) {
    }

    /** 创建快照；内容未变化时返回 null。 */
    @Transactional
    public NoteVersion createSnapshot(Note note, String kind, Long userId) {
        String content = note.getContentText() == null ? "" : note.getContentText();
        String hash = sha256(content);
        NoteVersion latest = latest(note.getId());
        if (latest != null && hash.equals(latest.getContentHash())) {
            return null;
        }
        int versionNo = latest == null ? 1 : latest.getVersionNo() + 1;
        boolean baseline = latest == null
                || versionNo % BASELINE_EVERY == 0
                || (latest.getCreatedAt() != null && latest.getCreatedAt().isBefore(LocalDateTime.now().minusDays(7)));

        NoteVersion version = new NoteVersion();
        version.setNoteId(note.getId());
        version.setVersionNo(versionNo);
        version.setKind(kind);
        version.setContentHash(hash);
        version.setSize(content.length());
        version.setCreatedBy(userId);
        version.setCreatedAt(LocalDateTime.now());
        if (baseline) {
            version.setContent(content);
        } else {
            String baseContent = reconstruct(latest.getId());
            Patch<String> patch = DiffUtils.diff(toLines(baseContent), toLines(content));
            List<String> unified = UnifiedDiffUtils.generateUnifiedDiff(
                    "v" + latest.getVersionNo(), "v" + versionNo, toLines(baseContent), patch, 3);
            version.setBaseVersionId(latest.getId());
            version.setPatch(String.join("\n", unified));
        }
        versionMapper.insert(version);
        return version;
    }

    /** 是否应当生成新快照：无历史或距上次超过 minIntervalMinutes 分钟。 */
    public boolean shouldSnapshot(Long noteId, int minIntervalMinutes) {
        NoteVersion latest = latest(noteId);
        if (latest == null || latest.getCreatedAt() == null) {
            return true;
        }
        return latest.getCreatedAt().isBefore(LocalDateTime.now().minusMinutes(minIntervalMinutes));
    }

    public List<VersionSummary> list(Long userId, String role, Long noteId) {
        permissionService.requireRead(userId, role, noteId);
        return versionMapper.selectList(new LambdaQueryWrapper<NoteVersion>()
                        .eq(NoteVersion::getNoteId, noteId).orderByDesc(NoteVersion::getVersionNo))
                .stream().map(v -> new VersionSummary(v.getId(), v.getVersionNo(), v.getKind(),
                        v.getSize() == null ? 0 : v.getSize(), v.getCreatedBy(),
                        v.getCreatedAt() == null ? null : v.getCreatedAt().toString(), v.getContentHash()))
                .toList();
    }

    public String reconstructById(Long versionId) {
        NoteVersion version = versionMapper.selectById(versionId);
        if (version == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "版本不存在");
        }
        return reconstruct(versionId);
    }

    /** 沿 base_version_id 链还原内容并回放 patch。 */
    public String reconstruct(Long versionId) {
        Deque<NoteVersion> chain = new ArrayDeque<>();
        NoteVersion current = versionMapper.selectById(versionId);
        int guard = 0;
        while (current != null && current.getContent() == null && current.getBaseVersionId() != null) {
            chain.push(current);
            current = versionMapper.selectById(current.getBaseVersionId());
            if (++guard > MAX_CHAIN + 5) {
                throw BizException.of(ErrorCode.CONFLICT, "版本链过长，无法还原");
            }
        }
        if (current == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "版本链断裂");
        }
        List<String> lines = toLines(current.getContent());
        while (!chain.isEmpty()) {
            NoteVersion version = chain.pop();
            try {
                Patch<String> patch = UnifiedDiffUtils.parseUnifiedDiff(Arrays.asList(
                        version.getPatch().split("\n", -1)));
                lines = patch.applyTo(lines);
            } catch (Exception e) {
                throw BizException.of(ErrorCode.CONFLICT, "版本 patch 解析失败: " + e.getMessage());
            }
        }
        return String.join("\n", lines);
    }

    public String unifiedDiff(Long userId, String role, Long noteId, Integer fromVersion, Integer toVersion) {
        permissionService.requireRead(userId, role, noteId);
        NoteVersion from = byVersionNo(noteId, fromVersion);
        NoteVersion to = byVersionNo(noteId, toVersion);
        String fromContent = reconstruct(from.getId());
        String toContent = reconstruct(to.getId());
        Patch<String> patch = DiffUtils.diff(toLines(fromContent), toLines(toContent));
        return String.join("\n", UnifiedDiffUtils.generateUnifiedDiff(
                "v" + fromVersion, "v" + toVersion, toLines(fromContent), patch, 3));
    }

    @Transactional
    public RestoreResult rollback(Long userId, String role, Long noteId, Integer versionNo) {
        Note note = permissionService.requireWrite(userId, role, noteId);
        NoteVersion target = byVersionNo(noteId, versionNo);
        String content = reconstruct(target.getId());
        note.setContentText(content);
        note.setVersion(note.getVersion() == null ? 1 : note.getVersion() + 1);
        note.setUpdatedAt(LocalDateTime.now());
        noteMapper.updateById(note);

        NoteVersion version = new NoteVersion();
        version.setNoteId(noteId);
        NoteVersion latest = latest(noteId);
        version.setVersionNo(latest == null ? 1 : latest.getVersionNo() + 1);
        version.setKind("ROLLBACK");
        version.setContent(content);
        version.setContentHash(sha256(content));
        version.setSize(content.length());
        version.setCreatedBy(userId);
        version.setBaseVersionId(target.getId());
        version.setCreatedAt(LocalDateTime.now());
        versionMapper.insert(version);

        // 清空协同状态，让协同服务下次加载时以回滚后的内容为准，并通知在线成员刷新
        noteDocMapper.deleteById(noteId);
        redisService.publish("collab:reload", "{\"noteId\":" + noteId + "}");
        return new RestoreResult(version.getVersionNo(), content);
    }

    public NoteDoc docState(Long noteId) {
        return noteDocMapper.selectById(noteId);
    }

    public NoteVersion latest(Long noteId) {
        return versionMapper.selectOne(new LambdaQueryWrapper<NoteVersion>()
                .eq(NoteVersion::getNoteId, noteId)
                .orderByDesc(NoteVersion::getVersionNo)
                .last("LIMIT 1"));
    }

    private NoteVersion byVersionNo(Long noteId, Integer versionNo) {
        NoteVersion version = versionMapper.selectOne(new LambdaQueryWrapper<NoteVersion>()
                .eq(NoteVersion::getNoteId, noteId).eq(NoteVersion::getVersionNo, versionNo));
        if (version == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "版本不存在");
        }
        return version;
    }

    private List<String> toLines(String content) {
        return new ArrayList<>(Arrays.asList(content == null ? new String[]{""} : content.split("\n", -1)));
    }

    public static String sha256(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest((content == null ? "" : content)
                    .getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
