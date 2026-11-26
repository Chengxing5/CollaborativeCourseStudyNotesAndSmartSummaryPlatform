package com.example.notes.aigate;

import com.example.notes.aigate.entity.AiTask;
import com.example.notes.common.RedisService;
import com.example.notes.summary.SummaryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 消费 Redis Stream 的 AI 任务（at-least-once + task_id 幂等）。 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.worker.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class AiTaskWorker implements ApplicationRunner {

    private final RedisService redisService;
    private final AiTaskService taskService;
    private final SummaryService summaryService;

    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private volatile boolean running = true;

    @Override
    public void run(ApplicationArguments args) {
        redisService.createGroupIfAbsent(AiTaskService.STREAM, AiTaskService.GROUP);
        Thread dispatcher = new Thread(this::loop, "ai-task-dispatcher");
        dispatcher.setDaemon(true);
        dispatcher.start();
    }

    private void loop() {
        while (running) {
            try {
                List<org.springframework.data.redis.connection.stream.MapRecord<String, Object, Object>> records =
                        redisService.readGroup(AiTaskService.STREAM, AiTaskService.GROUP, "worker-1",
                                1, Duration.ofSeconds(2));
                if (records == null || records.isEmpty()) {
                    continue;
                }
                for (var record : records) {
                    String taskId = String.valueOf(record.getValue().get("taskId"));
                    var recordId = record.getId();
                    pool.submit(() -> {
                        try {
                            process(Long.parseLong(taskId));
                        } finally {
                            redisService.ack(AiTaskService.STREAM, AiTaskService.GROUP, recordId);
                        }
                    });
                }
            } catch (Exception e) {
                log.warn("AI 任务队列读取失败: {}", e.getMessage());
                sleepQuietly(1000);
            }
        }
    }

    private void process(Long taskId) {
        AiTask task;
        try {
            task = taskService.load(taskId);
        } catch (Exception e) {
            return;
        }
        if (!"PENDING".equals(task.getStatus())) {
            return;
        }
        try {
            taskService.progress(task, 5);
            summaryService.process(task);
        } catch (Exception e) {
            log.error("AI 任务 {} 处理失败", taskId, e);
            taskService.fail(task, "AI_TASK_FAILED", e.getMessage());
        }
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
