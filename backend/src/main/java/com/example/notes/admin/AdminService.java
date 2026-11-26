package com.example.notes.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.notes.admin.entity.AppSetting;
import com.example.notes.admin.entity.AuditLog;
import com.example.notes.admin.mapper.AppSettingMapper;
import com.example.notes.admin.mapper.AuditLogMapper;
import com.example.notes.aigate.entity.AiUsage;
import com.example.notes.aigate.mapper.AiUsageMapper;
import com.example.notes.auth.entity.User;
import com.example.notes.auth.mapper.UserMapper;
import com.example.notes.common.BizException;
import com.example.notes.common.ErrorCode;
import com.example.notes.common.PageResult;
import com.example.notes.common.RedisService;
import com.example.notes.note.entity.Note;
import com.example.notes.note.mapper.NoteMapper;
import com.example.notes.qa.VectorStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminService {

    private final UserMapper userMapper;
    private final NoteMapper noteMapper;
    private final AppSettingMapper settingMapper;
    private final AiUsageMapper usageMapper;
    private final AuditLogMapper auditLogMapper;
    private final RedisService redisService;
    private final AuditService auditService;
    private final VectorStore vectorStore;
    private final ObjectMapper objectMapper;

    public record UserView(Long id, String email, String nickname, String role, Integer status,
                           String createdAt) {
    }

    public record NoteAdminView(Long id, String title, Long authorId, Long courseId, String visibility,
                                String deletedAt, String updatedAt) {
    }

    public PageResult<UserView> users(int page, int size, String keyword) {
        Page<User> result = userMapper.selectPage(Page.of(page, size), new LambdaQueryWrapper<User>()
                .and(keyword != null && !keyword.isBlank(),
                        w -> w.like(User::getEmail, keyword).or().like(User::getNickname, keyword))
                .orderByDesc(User::getCreatedAt));
        return PageResult.of(result.getCurrent(), result.getSize(), result.getTotal(),
                result.getRecords().stream().map(u -> new UserView(u.getId(), u.getEmail(), u.getNickname(),
                        u.getRole(), u.getStatus(), u.getCreatedAt() == null ? null : u.getCreatedAt().toString()))
                        .toList());
    }

    @Transactional
    public void setUserStatus(Long operatorId, Long userId, int status) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "用户不存在");
        }
        String before = "status=" + user.getStatus();
        user.setStatus(status);
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(user);
        if (status == 0) {
            redisService.set("user:blocked:" + userId, "1", Duration.ofDays(365));
        } else {
            redisService.delete("user:blocked:" + userId);
        }
        auditService.record(operatorId, status == 0 ? "USER_DISABLE" : "USER_ENABLE",
                "user", String.valueOf(userId), before, "status=" + status);
    }

    public PageResult<NoteAdminView> notes(int page, int size, String keyword, boolean includeDeleted) {
        Page<Note> result = noteMapper.selectPage(Page.of(page, size), new LambdaQueryWrapper<Note>()
                .like(keyword != null && !keyword.isBlank(), Note::getTitle, keyword)
                .isNull(!includeDeleted, Note::getDeletedAt)
                .orderByDesc(Note::getUpdatedAt));
        return PageResult.of(result.getCurrent(), result.getSize(), result.getTotal(),
                result.getRecords().stream().map(n -> new NoteAdminView(n.getId(), n.getTitle(), n.getAuthorId(),
                        n.getCourseId(), n.getVisibility(),
                        n.getDeletedAt() == null ? null : n.getDeletedAt().toString(),
                        n.getUpdatedAt() == null ? null : n.getUpdatedAt().toString())).toList());
    }

    @Transactional
    public void takedown(Long operatorId, Long noteId, String reason) {
        Note note = noteMapper.selectById(noteId);
        if (note == null) {
            throw BizException.of(ErrorCode.NOTE_NOT_FOUND);
        }
        note.setDeletedAt(LocalDateTime.now());
        noteMapper.updateById(note);
        try {
            vectorStore.deleteNote(noteId);
        } catch (Exception e) {
            log.warn("下架后清理向量失败: {}", e.getMessage());
        }
        auditService.record(operatorId, "CONTENT_TAKEDOWN", "note", String.valueOf(noteId),
                objectMapper.valueToTree(note).toString(), "reason=" + reason);
    }

    public Map<String, String> settings() {
        Map<String, String> map = new LinkedHashMap<>();
        settingMapper.selectList(null).forEach(s -> map.put(s.getSettingKey(), s.getSettingValue()));
        return map;
    }

    @Transactional
    public void updateSettings(Long operatorId, Map<String, String> updates) {
        if (updates == null) {
            return;
        }
        updates.forEach((key, value) -> {
            AppSetting setting = settingMapper.selectById(key);
            if (setting == null) {
                setting = new AppSetting();
                setting.setSettingKey(key);
                setting.setSettingValue(value);
                setting.setUpdatedAt(LocalDateTime.now());
                settingMapper.insert(setting);
            } else {
                setting.setSettingValue(value);
                setting.setUpdatedAt(LocalDateTime.now());
                settingMapper.updateById(setting);
            }
        });
        auditService.record(operatorId, "SETTINGS_UPDATE", "app_setting", null, null, updates.toString());
    }

    public List<Map<String, Object>> aiUsage(int days) {
        LocalDate from = LocalDate.now().minusDays(Math.min(Math.max(days, 1), 90));
        List<AiUsage> rows = usageMapper.selectList(new LambdaQueryWrapper<AiUsage>()
                .ge(AiUsage::getDay, from));
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<>();
        for (AiUsage row : rows) {
            String key = row.getDay() + "|" + row.getModel();
            Map<String, Object> item = grouped.computeIfAbsent(key, k -> {
                Map<String, Object> map = new LinkedHashMap<>();
                map.put("day", row.getDay().toString());
                map.put("model", row.getModel());
                map.put("promptTokens", 0L);
                map.put("completionTokens", 0L);
                map.put("cost", java.math.BigDecimal.ZERO);
                return map;
            });
            item.put("promptTokens", (Long) item.get("promptTokens") + row.getPromptTokens());
            item.put("completionTokens", (Long) item.get("completionTokens") + row.getCompletionTokens());
            item.put("cost", ((java.math.BigDecimal) item.get("cost")).add(row.getCost()));
        }
        return List.copyOf(grouped.values());
    }

    public PageResult<AuditLog> auditLogs(int page, int size) {
        Page<AuditLog> result = auditLogMapper.selectPage(Page.of(page, size),
                new LambdaQueryWrapper<AuditLog>().orderByDesc(AuditLog::getCreatedAt));
        return PageResult.of(result.getCurrent(), result.getSize(), result.getTotal(), result.getRecords());
    }
}
