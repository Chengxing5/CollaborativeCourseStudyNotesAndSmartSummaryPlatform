package com.example.notes.aigate;

import com.example.notes.aigate.entity.AiTask;
import com.example.notes.common.ApiResponse;
import com.example.notes.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/tasks")
@RequiredArgsConstructor
public class AiController {

    private final AiTaskService taskService;

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> get(@PathVariable Long id) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(taskService.view(taskService.get(user.id(), user.role(), id)));
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list(@RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.ok(taskService.listMine(SecurityUtils.userId(), limit)
                .stream().map(taskService::view).toList());
    }

    @GetMapping(value = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@PathVariable Long id) {
        return taskService.subscribe(SecurityUtils.userId(), id);
    }

    @PostMapping("/{id}/cancel")
    public ApiResponse<Void> cancel(@PathVariable Long id) {
        taskService.cancel(SecurityUtils.userId(), id);
        return ApiResponse.ok();
    }

    /** 供前端展示当前任务状态快照（避免重复拉取）。 */
    @GetMapping("/{id}/status")
    public ApiResponse<Map<String, String>> status(@PathVariable Long id) {
        var user = SecurityUtils.current();
        AiTask task = taskService.get(user.id(), user.role(), id);
        return ApiResponse.ok(Map.of("status", task.getStatus(), "progress", String.valueOf(task.getProgress())));
    }
}
