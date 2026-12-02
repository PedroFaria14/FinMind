package com.lumora.application.finance;

import java.util.List;
import java.util.function.Function;

public record PageResult<T>(List<T> items, Pagination pagination) {
    public PageResult { items = List.copyOf(items); }
    public static <T> PageResult<T> of(List<T> items, long total, PageRequest request) {
        long pages = total / request.size() + (total % request.size() == 0 ? 0 : 1);
        return new PageResult<>(items, new Pagination(request.page(), request.size(), total, pages));
    }
    public <R> PageResult<R> map(Function<T, R> mapper) {
        return new PageResult<>(items.stream().map(mapper).toList(), pagination);
    }
    public record Pagination(int page, int size, long totalItems, long totalPages) {}
}
