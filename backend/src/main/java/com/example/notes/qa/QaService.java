package com.example.notes.qa;

import com.example.notes.aigate.AiGateway;
import com.example.notes.common.AppProperties;
import com.example.notes.common.BizException;
import com.example.notes.common.ErrorCode;
import com.example.notes.note.entity.Note;
import com.example.notes.note.mapper.NoteMapper;
import com.example.notes.security.PermissionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

/** 基于课程笔记的 RAG 问答：混合召回 + 流式回答 + 来源追溯。 */
@Slf4j
@Service
public class QaService {

    private final AiGateway aiGateway;
    private final PermissionService permissionService;
    private final NoteMapper noteMapper;
    private final VectorStore vectorStore;
    private final AppProperties props;
    private final Executor executor;

    public QaService(AiGateway aiGateway, PermissionService permissionService, NoteMapper noteMapper,
                     VectorStore vectorStore, AppProperties props, @Qualifier("aiExecutor") Executor executor) {
        this.aiGateway = aiGateway;
        this.permissionService = permissionService;
        this.noteMapper = noteMapper;
        this.vectorStore = vectorStore;
        this.props = props;
        this.executor = executor;
    }

    public SseEmitter ask(Long userId, String role, Long courseId, String question) {
        SseEmitter emitter = new SseEmitter(5 * 60 * 1000L);
        executor.execute(() -> run(userId, role, courseId, question, emitter));
        return emitter;
    }

    private void run(Long userId, String role, Long courseId, String question, SseEmitter emitter) {
        try {
            permissionService.requireCourseMember(userId, courseId);
            aiGateway.consumeQuota(userId, "QA", props.getQuotas().getDailyQa());

            List<Note> visible = noteMapper.listVisible(courseId, userId, 50);
            Map<Long, Note> noteIndex = new LinkedHashMap<>();
            for (Note note : visible) {
                noteIndex.put(note.getId(), note);
            }
            List<VectorStore.Chunk> chunks = retrieve(courseId, userId, question,
                    new ArrayList<>(noteIndex.keySet()), noteIndex);
            if (chunks.isEmpty()) {
                send(emitter, "done", Map.of("answer", "未在课程笔记中找到相关依据，建议换个问法或补充笔记内容。",
                        "sources", List.of(), "degraded", false));
                emitter.complete();
                return;
            }

            StringBuilder context = new StringBuilder();
            int index = 1;
            List<Map<String, Object>> sources = new ArrayList<>();
            for (VectorStore.Chunk chunk : chunks) {
                Note note = noteIndex.get(chunk.noteId());
                context.append('[').append(index).append("] 笔记《")
                        .append(note == null ? "未知" : note.getTitle()).append("》片段：\n")
                        .append(chunk.content()).append("\n\n");
                Map<String, Object> source = new LinkedHashMap<>();
                source.put("index", index);
                source.put("noteId", chunk.noteId());
                source.put("title", note == null ? null : note.getTitle());
                source.put("excerpt", chunk.content().length() > 160
                        ? chunk.content().substring(0, 160) + "…" : chunk.content());
                sources.add(source);
                index++;
            }

            List<AiGateway.Message> messages = List.of(
                    new AiGateway.Message("system",
                            "你是课程学习助教。只能依据提供的笔记片段回答，回答中用 [1][2] 标注引用编号；"
                                    + "若片段不足以回答，直接说明「未在课程笔记中找到依据」，不要编造。"),
                    new AiGateway.Message("user",
                            "问题：" + question + "\n\n笔记片段：\n" + context));

            AtomicInteger deltas = new AtomicInteger();
            aiGateway.streamChat(messages, null, delta -> {
                deltas.incrementAndGet();
                send(emitter, "delta", Map.of("text", delta));
            });
            send(emitter, "done", Map.of("sources", sources, "degraded", false));
            emitter.complete();
            log.info("问答完成 user={} course={} deltas={}", userId, courseId, deltas.get());
        } catch (BizException e) {
            sendError(emitter, e.getErrorCode().getCode(), e.getMessage());
        } catch (Exception e) {
            log.error("问答失败", e);
            sendError(emitter, ErrorCode.AI_UNAVAILABLE.getCode(), "问答服务暂不可用，请稍后重试");
        }
    }

    private List<VectorStore.Chunk> retrieve(Long courseId, Long userId, String question,
                                            List<Long> allowedNoteIds, Map<Long, Note> noteIndex) {
        List<VectorStore.Chunk> chunks = new ArrayList<>();
        if (vectorStore.available() && !allowedNoteIds.isEmpty()) {
            try {
                List<float[]> vectors = aiGateway.embed(List.of(question));
                if (!vectors.isEmpty()) {
                    chunks = vectorStore.search(courseId, vectors.get(0), allowedNoteIds, props.getVector().getTopK());
                }
            } catch (Exception e) {
                log.warn("向量召回失败，降级关键词召回: {}", e.getMessage());
            }
        }
        if (chunks.isEmpty()) {
            List<Note> notes = noteMapper.search(question, userId, courseId, null, null, 0, 5);
            for (Note note : notes) {
                String content = note.getContentText() == null ? "" : note.getContentText();
                if (content.isBlank()) {
                    continue;
                }
                noteIndex.putIfAbsent(note.getId(), note);
                chunks.add(new VectorStore.Chunk(note.getId(), courseId, 0,
                        content.length() > 800 ? content.substring(0, 800) : content, 0));
            }
        }
        return chunks;
    }

    private void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            // 客户端已断开
        }
    }

    private void sendError(SseEmitter emitter, int code, String message) {
        send(emitter, "error", Map.of("code", code, "message", message));
        emitter.complete();
    }
}
