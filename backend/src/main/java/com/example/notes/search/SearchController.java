package com.example.notes.search;

import com.example.notes.common.ApiResponse;
import com.example.notes.common.BizException;
import com.example.notes.common.ErrorCode;
import com.example.notes.common.PageResult;
import com.example.notes.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/search")
@RequiredArgsConstructor
public class SearchController {

    private final SearchPort searchPort;

    @GetMapping
    public ApiResponse<PageResult<SearchPort.Item>> search(
            @RequestParam String q,
            @RequestParam(required = false) Long courseId,
            @RequestParam(required = false) Long chapterId,
            @RequestParam(required = false) Long tagId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (q == null || q.isBlank()) {
            throw BizException.of(ErrorCode.BAD_REQUEST, "搜索关键词不能为空");
        }
        return ApiResponse.ok(searchPort.search(q.trim(), SecurityUtils.userId(),
                courseId, chapterId, tagId, page, size));
    }
}
