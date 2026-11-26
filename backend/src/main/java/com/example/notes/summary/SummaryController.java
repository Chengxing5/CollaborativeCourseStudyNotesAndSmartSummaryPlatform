package com.example.notes.summary;

import com.example.notes.aigate.AiGateway;
import com.example.notes.aigate.AiTaskService;
import com.example.notes.common.ApiResponse;
import com.example.notes.common.AppProperties;
import com.example.notes.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SummaryController {

    private final SummaryService summaryService;
    private final AiGateway aiGateway;
    private final AppProperties props;

    public record StyleReq(String style, String length) {
    }

    public record AdoptReq(@NotBlank String kind, @NotBlank String content) {
    }

    @PostMapping("/notes/{id}/summary")
    public ApiResponse<SummaryService.RequestResult> summary(@PathVariable Long id,
                                                             @RequestBody(required = false) StyleReq req) {
        var user = SecurityUtils.current();
        StyleReq body = req == null ? new StyleReq(null, null) : req;
        return ApiResponse.ok(summaryService.requestNoteTask(user.id(), user.role(), id, "SUMMARY",
                body.style(), body.length()));
    }

    @PostMapping("/notes/{id}/keywords")
    public ApiResponse<SummaryService.RequestResult> keywords(@PathVariable Long id) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(summaryService.requestNoteTask(user.id(), user.role(), id, "KEYWORDS", null, null));
    }

    @PostMapping("/notes/{id}/mindmap")
    public ApiResponse<SummaryService.RequestResult> mindmap(@PathVariable Long id) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(summaryService.requestNoteTask(user.id(), user.role(), id, "MINDMAP", null, null));
    }

    @PostMapping("/notes/{id}/cards")
    public ApiResponse<SummaryService.RequestResult> cards(@PathVariable Long id) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(summaryService.requestNoteTask(user.id(), user.role(), id, "CARDS", null, null));
    }

    @PostMapping("/courses/{id}/synthesis")
    public ApiResponse<SummaryService.RequestResult> synthesis(@PathVariable Long id) {
        var user = SecurityUtils.current();
        return ApiResponse.ok(summaryService.requestSynthesis(user.id(), user.role(), id));
    }

    @PostMapping("/notes/{id}/summary/adopt")
    public ApiResponse<Map<String, String>> adopt(@PathVariable Long id, @Valid @RequestBody AdoptReq req) {
        var user = SecurityUtils.current();
        String content = summaryService.adopt(user.id(), user.role(), id, req.kind(), req.content());
        return ApiResponse.ok(Map.of("contentText", content));
    }

    @GetMapping("/ai/quota")
    public ApiResponse<Map<String, Object>> quota() {
        Long userId = SecurityUtils.userId();
        return ApiResponse.ok(Map.of(
                "summaryUsed", aiGateway.quotaUsed(userId, "SUMMARY"),
                "summaryLimit", props.getQuotas().getDailySummary(),
                "qaUsed", aiGateway.quotaUsed(userId, "QA"),
                "qaLimit", props.getQuotas().getDailyQa(),
                "todayTokens", aiGateway.dailyUsage(userId)));
    }
}
