package com.cuzdan.common.web;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/**
 * Sayfalı liste yanıtı. Spring'in {@code Page} nesnesi doğrudan dönülmez: JSON yapısı Spring
 * sürümüne göre değişebilir; bu sınıf frontend ile sabit bir sözleşme sağlar.
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last) {

    public static <T> PageResponse<T> of(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.isFirst(), page.isLast());
    }

    /** Entity sayfasını DTO sayfasına çevirir: {@code PageResponse.of(page, mapper::toResponse)}. */
    public static <E, T> PageResponse<T> of(Page<E> page, Function<? super E, ? extends T> mapper) {
        return of(page.map(mapper));
    }
}
