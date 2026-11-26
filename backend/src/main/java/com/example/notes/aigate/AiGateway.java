package com.example.notes.aigate;

import com.example.notes.common.AppProperties;
import com.example.notes.common.BizException;
import com.example.notes.common.ErrorCode;
import com.example.notes.common.RedisService;
import com.example.notes.aigate.entity.AiCache;
import com.example.notes.aigate.entity.AiUsage;
import com.example.notes.aigate.mapper.AiCacheMapper;
import com.example.notes.aigate.mapper.AiUsageMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * 统一 AI 网关（ADR-009/010）：OpenAI 兼容协议、重试与熔断、配额、缓存、用量记账。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiGateway {

    private final AppProperties props;
    private final ObjectMapper objectMapper;
    private final AiCacheMapper cacheMapper;
    private final AiUsageMapper usageMapper;
    private final RedisService redisService;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private final AtomicInteger consecutiveFailures = new AtomicInteger();
    private final AtomicLong circuitOpenUntil = new AtomicLong();

    public record Message(String role, String content) {
    }

    public record ChatResult(String content, int promptTokens, int completionTokens) {
    }

    public record Usage(int promptTokens, int completionTokens) {
    }

    // ---------- 对话 ----------

    public ChatResult chat(List<Message> messages, String model, boolean jsonMode) {
        guardCircuit();
        Map<String, Object> body = baseBody(messages, model, jsonMode, false);
        RuntimeException last = null;
        for (int attempt = 1; attempt <= Math.max(1, props.getAi().getMaxRetries()); attempt++) {
            try {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(trimSlash(props.getAi().getBaseUrl()) + "/chat/completions"))
                        .timeout(Duration.ofSeconds(props.getAi().getTimeoutSeconds()))
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer " + props.getAi().getApiKey())
                        .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                        .build();
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() / 100 != 2) {
                    throw new IllegalStateException("模型服务返回 " + response.statusCode() + ": " + response.body());
                }
                JsonNode root = objectMapper.readTree(response.body());
                String content = root.path("choices").path(0).path("message").path("content").asText("");
                int promptTokens = root.path("usage").path("prompt_tokens").asInt(0);
                int completionTokens = root.path("usage").path("completion_tokens").asInt(0);
                consecutiveFailures.set(0);
                return new ChatResult(content, promptTokens, completionTokens);
            } catch (Exception e) {
                last = new IllegalStateException(e.getMessage(), e);
                log.warn("AI 调用失败（第 {} 次）：{}", attempt, e.getMessage());
                sleepQuietly(300L * attempt);
            }
        }
        openCircuit();
        throw BizException.of(ErrorCode.AI_UNAVAILABLE,
                last == null ? "AI 调用失败" : last.getMessage());
    }

    public void streamChat(List<Message> messages, String model, Consumer<String> onDelta) {
        guardCircuit();
        try {
            Map<String, Object> body = baseBody(messages, model, false, true);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(trimSlash(props.getAi().getBaseUrl()) + "/chat/completions"))
                    .timeout(Duration.ofSeconds(props.getAi().getTimeoutSeconds()))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + props.getAi().getApiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();
            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() / 100 != 2) {
                throw new IllegalStateException("模型服务返回 " + response.statusCode());
            }
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.startsWith("data:")) {
                        continue;
                    }
                    String data = line.substring(5).trim();
                    if (data.isEmpty() || "[DONE]".equals(data)) {
                        continue;
                    }
                    JsonNode node = objectMapper.readTree(data);
                    String delta = node.path("choices").path(0).path("delta").path("content").asText("");
                    if (!delta.isEmpty()) {
                        onDelta.accept(delta);
                    }
                }
            }
            consecutiveFailures.set(0);
        } catch (Exception e) {
            openCircuit();
            throw BizException.of(ErrorCode.AI_UNAVAILABLE, "流式生成失败: " + e.getMessage());
        }
    }

    public List<float[]> embed(List<String> inputs) {
        guardCircuit();
        try {
            Map<String, Object> body = Map.of(
                    "model", props.getAi().getEmbeddingModel(),
                    "input", inputs);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(trimSlash(props.getAi().getBaseUrl()) + "/embeddings"))
                    .timeout(Duration.ofSeconds(props.getAi().getTimeoutSeconds()))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + props.getAi().getApiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new IllegalStateException("embedding 返回 " + response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            List<float[]> vectors = new ArrayList<>();
            for (JsonNode item : root.path("data")) {
                JsonNode embedding = item.path("embedding");
                float[] vector = new float[embedding.size()];
                for (int i = 0; i < embedding.size(); i++) {
                    vector[i] = (float) embedding.get(i).asDouble();
                }
                vectors.add(vector);
            }
            consecutiveFailures.set(0);
            return vectors;
        } catch (Exception e) {
            openCircuit();
            throw BizException.of(ErrorCode.AI_UNAVAILABLE, "向量化失败: " + e.getMessage());
        }
    }

    // ---------- 缓存 ----------

    public static String cacheKey(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            sb.append(part == null ? "" : part).append('\u0001');
        }
        return com.example.notes.version.VersionService.sha256(sb.toString());
    }

    public Optional<AiCache> cached(String key) {
        AiCache cache = cacheMapper.selectById(key);
        if (cache == null || cache.getExpireAt() == null || cache.getExpireAt().isBefore(LocalDateTime.now())) {
            return Optional.empty();
        }
        return Optional.of(cache);
    }

    public void putCache(String key, String result, String model) {
        AiCache cache = new AiCache();
        cache.setCacheKey(key);
        cache.setResult(result);
        cache.setModel(model);
        cache.setPromptVersion(props.getAi().getPromptVersion());
        cache.setExpireAt(LocalDateTime.now().plusDays(props.getAi().getSummaryCacheDays()));
        cache.setCreatedAt(LocalDateTime.now());
        AiCache existing = cacheMapper.selectById(key);
        if (existing == null) {
            cacheMapper.insert(cache);
        } else {
            cacheMapper.updateById(cache);
        }
    }

    // ---------- 配额 ----------

    public void consumeQuota(Long userId, String type, int limit) {
        String key = "ai:quota:" + userId + ":" + LocalDate.now() + ":" + type;
        long used = redisService.increment(key, Duration.ofHours(26));
        if (used > limit) {
            throw BizException.of(ErrorCode.QUOTA_EXCEEDED);
        }
    }

    public long quotaUsed(Long userId, String type) {
        return redisService.getCounter("ai:quota:" + userId + ":" + LocalDate.now() + ":" + type);
    }

    // ---------- 用量 ----------

    public void recordUsage(Long userId, String type, String model, int promptTokens, int completionTokens) {
        AiUsage usage = new AiUsage();
        usage.setUserId(userId);
        usage.setDay(LocalDate.now());
        usage.setModel(model);
        usage.setTaskType(type);
        usage.setPromptTokens(promptTokens);
        usage.setCompletionTokens(completionTokens);
        usage.setCost(BigDecimal.valueOf((promptTokens + completionTokens) * 0.000001));
        usage.setCreatedAt(LocalDateTime.now());
        AiUsage existing = usageMapper.selectOne(new LambdaQueryWrapper<AiUsage>()
                .eq(AiUsage::getUserId, userId).eq(AiUsage::getDay, LocalDate.now())
                .eq(AiUsage::getModel, model).eq(AiUsage::getTaskType, type));
        if (existing == null) {
            usageMapper.insert(usage);
        } else {
            existing.setPromptTokens(existing.getPromptTokens() + promptTokens);
            existing.setCompletionTokens(existing.getCompletionTokens() + completionTokens);
            existing.setCost(existing.getCost().add(usage.getCost()));
            usageMapper.updateById(existing);
        }
    }

    public Usage dailyUsage(Long userId) {
        List<AiUsage> rows = usageMapper.selectList(new LambdaQueryWrapper<AiUsage>()
                .eq(AiUsage::getUserId, userId).eq(AiUsage::getDay, LocalDate.now()));
        int prompt = rows.stream().mapToInt(u -> u.getPromptTokens() == null ? 0 : u.getPromptTokens()).sum();
        int completion = rows.stream().mapToInt(u -> u.getCompletionTokens() == null ? 0 : u.getCompletionTokens()).sum();
        return new Usage(prompt, completion);
    }

    // ---------- 内部 ----------

    private Map<String, Object> baseBody(List<Message> messages, String model, boolean jsonMode, boolean stream) {
        List<Map<String, String>> payload = new ArrayList<>();
        for (Message message : messages) {
            Map<String, String> item = new LinkedHashMap<>();
            item.put("role", message.role());
            item.put("content", message.content());
            payload.add(item);
        }
        Map<String, Object> body = new HashMap<>();
        body.put("model", model == null ? props.getAi().getChatModel() : model);
        body.put("messages", payload);
        body.put("temperature", 0.2);
        body.put("stream", stream);
        if (jsonMode) {
            body.put("response_format", Map.of("type", "json_object"));
        }
        return body;
    }

    private void guardCircuit() {
        if (System.currentTimeMillis() < circuitOpenUntil.get()) {
            throw BizException.of(ErrorCode.AI_UNAVAILABLE);
        }
    }

    private void openCircuit() {
        if (consecutiveFailures.incrementAndGet() >= 5) {
            circuitOpenUntil.set(System.currentTimeMillis() + 60_000L);
            log.error("AI 服务连续失败，熔断 60 秒");
            consecutiveFailures.set(0);
        }
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private String trimSlash(String url) {
        return url != null && url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    public String chatModel() {
        return props.getAi().getChatModel();
    }

    public String promptVersion() {
        return props.getAi().getPromptVersion();
    }
}
