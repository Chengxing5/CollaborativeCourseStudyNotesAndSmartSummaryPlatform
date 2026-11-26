package com.example.notes.search;

import com.example.notes.common.PageResult;

/** 检索抽象：当前为 MySQL FULLTEXT 实现，后续可替换为 Elasticsearch（ADR-007）。 */
public interface SearchPort {

    record Item(Long id, Long courseId, Long chapterId, String title, String snippet, String updatedAt) {
    }

    PageResult<Item> search(String q, Long userId, Long courseId, Long chapterId, Long tagId, int page, int size);
}
