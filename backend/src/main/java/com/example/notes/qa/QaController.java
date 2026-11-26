package com.example.notes.qa;

import com.example.notes.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/courses/{courseId}/qa")
@RequiredArgsConstructor
public class QaController {

    private final QaService qaService;

    public record AskReq(@NotBlank String question) {
    }

    @PostMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter ask(@PathVariable Long courseId, @Valid @RequestBody AskReq req) {
        var user = SecurityUtils.current();
        return qaService.ask(user.id(), user.role(), courseId, req.question());
    }
}
