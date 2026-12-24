package com.team.lifestyle.dto;

import java.util.List;
import java.util.function.Function;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class PageResponseDto<T> {

    private static final int MAX_SIZE = 100;

    private final List<T> items;
    private final int page;
    private final int size;
    private final long totalElements;
    private final int totalPages;

    // 요청: 1부터 시작하는 page → JPA용 0부터 시작하는 PageRequest
    public static PageRequest toPageRequest(int page, int size, Sort sort) {
        if (page < 1) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "page", "1 이상이어야 합니다.");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "size", "1~" + MAX_SIZE + " 사이여야 합니다.");
        }
        // JPA는 건너뛸 줄 수를 int로 받는다. 넘으면 서버 오류가 나므로 미리 막는다
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "page", "페이지 번호가 너무 큽니다.");
        }
        return PageRequest.of(page - 1, size, sort);
    }

    // 응답: JPA Page<엔티티> → 1부터 시작하는 PageResponseDto<DTO>
    public static <E, D> PageResponseDto<D> from(Page<E> page, Function<E, D> converter) {
        List<D> items = page.getContent().stream()
                .map(converter)
                .toList();
        return new PageResponseDto<>(
                items,
                page.getNumber() + 1,
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages());
    }
}