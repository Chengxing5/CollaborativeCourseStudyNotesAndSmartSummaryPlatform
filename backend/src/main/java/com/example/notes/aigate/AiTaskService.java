package com.example.notes.aigate;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.notes.aigate.entity.AiTask;
import com.example.notes.aigate.mapper.AiTaskMapper;
import com.example.notes.common.BizException;
import com.example.notes.common.ErrorCode;
import com.example.notes.common.RedisService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** AI 任务：入队、状态机、SSE 订阅与推送。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiTaskService {

    public static final String STREAM = "ai:tasks";
    public static final String GROUP = "workers";

    private final AiTaskMapper taskMapper;
    private final RedisService redisService;
    private final ObjectMapper objectMapper;

    private final Map<Long, CopyOnWriteArrayList<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public AiTask create(Long userId, String type, Long noteId, Long courseId, Map<String, Object> params) {
        AiTask task = new AiTask();
        task.setUserId(userId);
        task.setNoteId(noteId);
        task.setCourseId(courseId);
        task.setType(type);
        task.setParams(writeJson(params));
        task.setStatus("PENDING");
        task.setProgress(0);
        task.setCreatedAt(LocalDateTime.now());
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.insert(task);
        redisService.addToStream(STREAM, RedisService.payload("taskId", String.valueOf(task.getId())));
        emit(task);
        return task;
    }

    public AiTask get(Long userId, String role, Long taskId) {
        AiTask task = load(taskId);
        if (!task.getUserId().equals(userId) && !"ADMIN".equals(role)) {
            throw BizException.of(ErrorCode.FORBIDDEN);
        }
        return task;
    }

    public AiTask load(Long taskId) {
        AiTask task = taskMapper.selectById(taskId);
        if (task == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "任务不存在");
        }
        return task;
    }
    public List<AiTask> listMine(Long userId, int limit) {
        return taskMapper.selectList(new LambdaQueryWrapper<AiTask>()
                .eq(AiTask::getUserId, userId)
                .orderByDesc(AiTask::getCreatedAt)
                .last("LIMIT " + Math.min(limit, 100)));
    }

    public void progress(AiTask task, int progress) {
        task.setStatus("RUNNING");
        task.setProgress(progress);
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        emit(task);
    }

    public void success(AiTask task, String result, String resultRef) {
        task.setStatus("SUCCESS");
        task.setProgress(100);
        task.setResult(result);
        task.setResultRef(resultRef);
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        emit(task);
    }

    public void fail(AiTask task, String errorCode, String message) {
        task.setStatus("FAILED");
        task.setErrorCode(errorCode);
        task.setResult(message);
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        emit(task);
    }

    public void cancel(Long userId, Long taskId) {
        AiTask task = get(userId, "USER", taskId);
        if ("PENDING".equals(task.getStatus()) || "RUNNING".equals(task.getStatus())) {
            task.setStatus("CANCELLED");
            task.setUpdatedAt(LocalDateTime.now());
            taskMapper.updateById(task);
            emit(task);
        }
    }

    public SseEmitter subscribe(Long userId, Long taskId) {
        AiTask task = get(userId, "USER", taskId);
        SseEmitter emitter = new SseEmitter(30 * 60 * 1000L);
        emitter.onCompletion(() -> remove(taskId, emitter));
        emitter.onTimeout(() -> remove(taskId, emitter));
        emitter.onError(e -> remove(taskId, emitter));
        send(emitter, task);
        if (isTerminal(task)) {
            emitter.complete();
            return emitter;
        }
        emitters.computeIfAbsent(taskId, id -> new CopyOnWriteArrayList<>()).add(emitter);
        return emitter;
    }

    public void emit(AiTask task) {
        CopyOnWriteArrayList<SseEmitter> list = emitters.get(task.getId());
        if (list == null) {
            return;
        }
        for (SseEmitter emitter : list) {
            send(emitter, task);
            if (isTerminal(task)) {
                emitter.complete();
                remove(task.getId(), emitter);
            }
        }
    }

    public Map<String, Object> view(AiTask task) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", task.getId());
        map.put("type", task.getType());
        map.put("status", task.getStatus());
        map.put("progress", task.getProgress());
        map.put("result", task.getResult());
        map.put("errorCode", task.getErrorCode());
        map.put("noteId", task.getNoteId());
        map.put("courseId", task.getCourseId());
        map.put("createdAt", task.getCreatedAt());
        return map;
    }

    private void send(SseEmitter emitter, AiTask task) {
        try {
            emitter.send(SseEmitter.event().name("task").data(view(task), org.springframework.http.MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            remove(task.getId(), emitter);
        }
    }

    private void remove(Long taskId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = emitters.get(taskId);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                emitters.remove(taskId);
            }
        }
    }

    private boolean isTerminal(AiTask task) {
        return List.of("SUCCESS", "FAILED", "CANCELLED").contains(task.getStatus());
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }
}
