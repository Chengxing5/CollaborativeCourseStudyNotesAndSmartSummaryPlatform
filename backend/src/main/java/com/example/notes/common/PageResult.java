package com.example.notes.common;

import java.util.List;

public record PageResult<T>(long page, long size, long total, List<T> items) {

    public static <T> PageResult<T> of(long page, long size, long total, List<T> items) {
        return new PageResult<>(page, size, total, items);
    }

    public static <T> PageResult<T> empty(long page, long size) {
        return new PageResult<>(page, size, 0, List.of());
    }
}
