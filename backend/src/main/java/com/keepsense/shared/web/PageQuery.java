package com.keepsense.shared.web;

import com.keepsense.shared.error.ApiException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Разбор пагинации из query-параметров: по умолчанию 25, максимум 100 (FR-ORG-5). */
public record PageQuery(int page, int size, Sort sort) {

    public static final int DEFAULT_SIZE = 25;
    public static final int MAX_SIZE = 100;

    public static PageQuery of(Integer page, Integer size, String sort) {
        int resolvedPage = page == null || page < 0 ? 0 : page;
        int resolvedSize = size == null || size <= 0 ? DEFAULT_SIZE : Math.min(size, MAX_SIZE);
        return new PageQuery(resolvedPage, resolvedSize, parseSort(sort));
    }

    public static PageQuery of(Integer page, Integer size, String sort, Sort defaultSort) {
        Sort parsed = parseSort(sort);
        return new PageQuery(
                page == null || page < 0 ? 0 : page,
                size == null || size <= 0 ? DEFAULT_SIZE : Math.min(size, MAX_SIZE),
                parsed.isSorted() ? parsed : defaultSort);
    }

    private static Sort parseSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return Sort.unsorted();
        }
        String[] parts = sort.split(",");
        String property = parts[0].trim();
        if (!property.matches("[A-Za-z][A-Za-z0-9_.]*")) {
            throw ApiException.validation("sort", "Некорректное поле сортировки");
        }
        Sort.Direction direction =
                parts.length > 1 && "desc".equalsIgnoreCase(parts[1].trim()) ? Sort.Direction.DESC : Sort.Direction.ASC;
        return Sort.by(direction, property);
    }

    public Pageable toPageable() {
        return PageRequest.of(page, size, sort);
    }
}
