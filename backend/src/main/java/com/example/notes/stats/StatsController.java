package com.example.notes.stats;

import com.example.notes.common.ApiResponse;
import com.example.notes.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class StatsController {

    private final StatsService statsService;

    @GetMapping("/stats/me")
    public ApiResponse<StatsService.PersonalStats> personal() {
        return ApiResponse.ok(statsService.personal(SecurityUtils.userId()));
    }

    @GetMapping("/courses/{id}/stats")
    public ApiResponse<StatsService.CourseStats> course(@PathVariable Long id) {
        return ApiResponse.ok(statsService.course(SecurityUtils.userId(), id));
    }

    @GetMapping("/stats/history")
    public ApiResponse<?> history(@RequestParam String scope, @RequestParam Long targetId,
                                  @RequestParam(defaultValue = "7") int days) {
        return ApiResponse.ok(statsService.history(scope, targetId, Math.min(days, 90)));
    }
}
