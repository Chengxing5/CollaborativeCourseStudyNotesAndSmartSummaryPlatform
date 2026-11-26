package com.example.notes.summary;

import com.example.notes.aigate.AiGateway;
import com.example.notes.aigate.AiTaskService;
import com.example.notes.aigate.entity.AiTask;
import com.example.notes.common.AppProperties;
import com.example.notes.common.BizException;
import com.example.notes.common.ErrorCode;
import com.example.notes.note.entity.Note;
import com.example.notes.note.mapper.NoteMapper;
import com.example.notes.qa.VectorIndexer;
import com.example.notes.security.PermissionService;
import com.example.notes.version.VersionService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 智能摘要：单篇摘要、关键词、课程综述、思维导图、复习卡片（Map-Reduce）。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SummaryService {

    private static final int SINGLE_PASS_LIMIT = 6000;
    private static final int CHUNK_SIZE = 4000;

    private final AiGateway aiGateway;
    private final AiTaskService taskService;
    private final NoteMapper noteMapper;
    private final PermissionService permissionService;
    private final VersionService versionService;
    private final VectorIndexer vectorIndexer;
    private final AppProperties props;
    private final ObjectMapper objectMapper;

    public record RequestResult(boolean cached, String result, Long taskId, boolean expired) {
    }

    public RequestResult requestNoteTask(Long userId, String role, Long noteId, String type,
                                         String style, String length) {
        Note note = permissionService.requireRead(userId, role, noteId);
        String content = safe(note.getContentText());
        String key = AiGateway.cacheKey(type, content, nullToEmpty(style), nullToEmpty(length),
                aiGateway.chatModel(), aiGateway.promptVersion());
        var cache = aiGateway.cached(key);
        if (cache.isPresent()) {
            boolean expired = note.getUpdatedAt() != null && cache.get().getCreatedAt() != null
                    && note.getUpdatedAt().isAfter(cache.get().getCreatedAt());
            return new RequestResult(true, cache.get().getResult(), null, expired);
        }
        aiGateway.consumeQuota(userId, type, props.getQuotas().getDailySummary());
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("style", style);
        params.put("length", length);
        params.put("cacheKey", key);
        AiTask task = taskService.create(userId, type, noteId, note.getCourseId(), params);
        return new RequestResult(false, null, task.getId(), false);
    }

    public RequestResult requestSynthesis(Long userId, String role, Long courseId) {
        permissionService.requireCourseMember(userId, courseId);
        List<Note> notes = noteMapper.listVisible(courseId, userId, 20);
        if (notes.isEmpty()) {
            throw BizException.of(ErrorCode.BAD_REQUEST, "该课程下暂无可用的笔记");
        }
        String content = buildCorpus(notes);
        String key = AiGateway.cacheKey("SYNTHESIS", content, null, null,
                aiGateway.chatModel(), aiGateway.promptVersion());
        var cache = aiGateway.cached(key);
        if (cache.isPresent()) {
            return new RequestResult(true, cache.get().getResult(), null, false);
        }
        aiGateway.consumeQuota(userId, "SYNTHESIS", props.getQuotas().getDailySummary());
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("cacheKey", key);
        params.put("noteIds", notes.stream().map(Note::getId).toList());
        AiTask task = taskService.create(userId, "SYNTHESIS", null, courseId, params);
        return new RequestResult(false, null, task.getId(), false);
    }

    /** 由 Worker 调用：处理任务并按类型产出结果。 */
    public void process(AiTask task) {
        Map<String, Object> params = readParams(task.getParams());
        String cacheKey = stringParam(params, "cacheKey");
        String result;
        switch (task.getType()) {
            case "SUMMARY" -> result = generateSummary(task,
                    stringParam(params, "style"), stringParam(params, "length"));
            case "KEYWORDS" -> result = generateKeywords(task);
            case "SYNTHESIS" -> result = generateSynthesis(task);
            case "MINDMAP" -> result = generateMindmap(task);
            case "CARDS" -> result = generateCards(task);
            default -> throw BizException.of(ErrorCode.BAD_REQUEST, "未知任务类型: " + task.getType());
        }
        taskService.success(task, result, cacheKey);
        if (cacheKey != null) {
            aiGateway.putCache(cacheKey, result, aiGateway.chatModel());
        }
    }

    // ---------- 各类型生成 ----------

    private String generateSummary(AiTask task, String style, String length) {
        String content = contentOf(task.getNoteId());
        taskService.progress(task, 20);
        String result;
        if (content.length() <= SINGLE_PASS_LIMIT) {
            result = chatJson(task.getUserId(), "SUMMARY", summaryPrompt(content, style, length));
        } else {
            List<String> chunks = chunk(content);
            List<String> partials = new ArrayList<>();
            for (int i = 0; i < chunks.size(); i++) {
                partials.add(chatText(task.getUserId(), "SUMMARY",
                        "请用 3-5 条要点概括以下笔记片段，输出纯文本。\n\n" + chunks.get(i)));
                taskService.progress(task, 20 + (int) (40.0 * (i + 1) / chunks.size()));
            }
            String merged = String.join("\n", partials);
            result = chatJson(task.getUserId(), "SUMMARY", "以下是同一篇笔记各片段的要点，请汇总为最终摘要。"
                    + "风格：" + nullToEmpty(style) + "；长度：" + nullToEmpty(length)
                    + "。输出 JSON：{\"overview\": string, \"points\": string[], \"keywords\": string[], \"sources\": [{\"excerpt\": string}]}\n\n"
                    + merged);
        }
        validateJson(result);
        return result;
    }

    private String generateKeywords(AiTask task) {
        taskService.progress(task, 30);
        String content = contentOf(task.getNoteId());
        String result = chatJson(task.getUserId(), "KEYWORDS",
                "为以下笔记提取 5-10 个关键词，并给出 3-5 个标签建议。"
                        + "只输出 JSON：{\"keywords\": string[], \"tags\": string[]}\n\n" + content);
        validateJson(result);
        return result;
    }

    private String generateSynthesis(AiTask task) {
        Map<String, Object> params = readParams(task.getParams());
        List<Long> noteIds = longList(params.get("noteIds"));
        List<Note> notes = noteIds.stream().map(noteMapper::selectById).filter(n -> n != null).toList();
        if (notes.isEmpty()) {
            throw BizException.of(ErrorCode.AI_TASK_FAILED, "没有可汇总的笔记");
        }
        taskService.progress(task, 20);
        String corpus = buildCorpus(notes);
        String result;
        if (corpus.length() <= SINGLE_PASS_LIMIT * 2) {
            result = chatJson(task.getUserId(), "SYNTHESIS", synthesisPrompt(corpus));
        } else {
            List<String> chunks = chunk(corpus);
            List<String> partials = new ArrayList<>();
            for (int i = 0; i < chunks.size(); i++) {
                partials.add(chatText(task.getUserId(), "SYNTHESIS",
                        "概括以下课程笔记片段的核心观点，纯文本输出。\n\n" + chunks.get(i)));
                taskService.progress(task, 20 + (int) (50.0 * (i + 1) / chunks.size()));
            }
            result = chatJson(task.getUserId(), "SYNTHESIS", synthesisPrompt(String.join("\n", partials)));
        }
        validateJson(result);
        return result;
    }

    private String generateMindmap(AiTask task) {
        taskService.progress(task, 30);
        String content = contentOf(task.getNoteId());
        String result = chatText(task.getUserId(), "MINDMAP",
                "根据以下笔记生成学习大纲，使用 Markdown 嵌套列表（最多 3 层、40 行内），"
                        + "不要输出解释或其他内容。\n\n" + content);
        return result.trim();
    }

    private String generateCards(AiTask task) {
        taskService.progress(task, 30);
        String content = contentOf(task.getNoteId());
        String result = chatJson(task.getUserId(), "CARDS",
                "根据以下笔记生成 5-10 张复习卡片，覆盖关键概念。"
                        + "只输出 JSON：{\"cards\": [{\"q\": string, \"a\": string}]}\n\n" + content);
        validateJson(result);
        return result;
    }

    // ---------- 采纳 ----------

    @Transactional
    public String adopt(Long userId, String role, Long noteId, String kind, String content) {
        Note note = permissionService.requireWrite(userId, role, noteId);
        if (content == null || content.isBlank()) {
            throw BizException.of(ErrorCode.BAD_REQUEST, "内容不能为空");
        }
        String addition = "\n\n<!-- ai:" + nullToEmpty(kind) + " -->\n" + content.trim() + "\n";
        note.setContentText((note.getContentText() == null ? "" : note.getContentText()) + addition);
        note.setVersion(note.getVersion() == null ? 1 : note.getVersion() + 1);
        note.setUpdatedAt(LocalDateTime.now());
        noteMapper.updateById(note);
        versionService.createSnapshot(note, "MANUAL", userId);
        vectorIndexer.indexAsync(note);
        return note.getContentText();
    }

    // ---------- 工具 ----------

    private String summaryPrompt(String content, String style, String length) {
        return "请为下面的课程笔记生成结构化摘要。风格：" + nullToEmpty(style) + "；长度：" + nullToEmpty(length) + "。"
                + "只输出 JSON 对象：{\"overview\": string, \"points\": string[], \"keywords\": string[], "
                + "\"sources\": [{\"excerpt\": string}]}\n\n笔记内容：\n" + content;
    }

    private String synthesisPrompt(String corpus) {
        return "以下是同一门课程的多篇笔记要点。请生成课程综述，标注各来源。"
                + "只输出 JSON：{\"overview\": string, \"sections\": [{\"source\": string, \"points\": string[]}], "
                + "\"keywords\": string[]}\n\n" + corpus;
    }

    private String chatJson(Long userId, String type, String userPrompt) {
        AiGateway.ChatResult chat = aiGateway.chat(
                List.of(new AiGateway.Message("system", "你是严谨的课程学习助教，只输出 JSON，不输出解释。"),
                        new AiGateway.Message("user", userPrompt)), null, true);
        aiGateway.recordUsage(userId, type, aiGateway.chatModel(), chat.promptTokens(), chat.completionTokens());
        return chat.content();
    }

    private String chatText(Long userId, String type, String userPrompt) {
        AiGateway.ChatResult chat = aiGateway.chat(
                List.of(new AiGateway.Message("system", "你是严谨的课程学习助教。"),
                        new AiGateway.Message("user", userPrompt)), null, false);
        aiGateway.recordUsage(userId, type, aiGateway.chatModel(), chat.promptTokens(), chat.completionTokens());
        return chat.content();
    }

    private void validateJson(String result) {
        try {
            JsonNode node = objectMapper.readTree(result);
            if (!node.isObject()) {
                throw new IllegalStateException("不是 JSON 对象");
            }
        } catch (Exception e) {
            throw BizException.of(ErrorCode.AI_BAD_RESPONSE, "AI 返回内容不是合法 JSON");
        }
    }

    private String contentOf(Long noteId) {
        Note note = noteMapper.selectById(noteId);
        if (note == null) {
            throw BizException.of(ErrorCode.NOTE_NOT_FOUND);
        }
        return safe(note.getContentText());
    }

    private String buildCorpus(List<Note> notes) {
        StringBuilder sb = new StringBuilder();
        for (Note note : notes) {
            sb.append("### 笔记：").append(note.getTitle()).append("（id=").append(note.getId()).append("）\n")
                    .append(safe(note.getContentText())).append("\n\n");
        }
        return sb.toString();
    }

    private List<String> chunk(String content) {
        List<String> chunks = new ArrayList<>();
        String[] paragraphs = content.split("\n\n+");
        StringBuilder current = new StringBuilder();
        for (String paragraph : paragraphs) {
            if (current.length() + paragraph.length() > CHUNK_SIZE && current.length() > 0) {
                chunks.add(current.toString());
                current.setLength(0);
            }
            current.append(paragraph).append("\n\n");
        }
        if (current.length() > 0) {
            chunks.add(current.toString());
        }
        return chunks;
    }

    private Map<String, Object> readParams(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new com.fasterxml.jackson.core.type.TypeReference<>() {
            });
        } catch (Exception e) {
            return Map.of();
        }
    }

    private String stringParam(Map<String, Object> params, String key) {
        Object value = params.get(key);
        return value == null ? null : String.valueOf(value);
    }

    @SuppressWarnings("unchecked")
    private List<Long> longList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().map(item -> Long.parseLong(String.valueOf(item))).toList();
    }

    private String safe(String text) {
        return text == null ? "" : text;
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
