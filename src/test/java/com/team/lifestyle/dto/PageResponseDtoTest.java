package com.team.lifestyle.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;

class PageResponseDtoTest {

    @Test
    @DisplayName("JPA의 0부터 시작하는 페이지를 1부터 시작하는 응답으로 바꾼다")
    void fromConvertsToOneBasedPage() {
        // given: 전체 5개 중 첫 페이지(0번)에 2개가 담긴 Page
        Page<String> page = new PageImpl<>(List.of("a", "b"), PageRequest.of(0, 2), 5);

        // when: 각 항목을 대문자로 바꾸면서 변환
        PageResponseDto<String> result = PageResponseDto.from(page, s -> s.toUpperCase());

        // then
        assertEquals(List.of("A", "B"), result.getItems());
        assertEquals(1, result.getPage());
        assertEquals(2, result.getSize());
        assertEquals(5, result.getTotalElements());
        assertEquals(3, result.getTotalPages());
    }

    @Test
    @DisplayName("요청 page 1은 JPA 페이지 0으로 바뀐다")
    void toPageRequestConvertsToZeroBased() {
        PageRequest pageRequest = PageResponseDto.toPageRequest(1, 20, Sort.unsorted());

        assertEquals(0, pageRequest.getPageNumber());
        assertEquals(20, pageRequest.getPageSize());
    }

    @Test
    @DisplayName("page가 1보다 작으면 INVALID_INPUT 오류가 난다")
    void toPageRequestRejectsPageZero() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> PageResponseDto.toPageRequest(0, 20, Sort.unsorted()));

        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals("page", e.getErrors().get(0).field());
    }

    @Test
    @DisplayName("size가 100을 넘으면 INVALID_INPUT 오류가 난다")
    void toPageRequestRejectsTooLargeSize() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> PageResponseDto.toPageRequest(1, 101, Sort.unsorted()));

        assertEquals("size", e.getErrors().get(0).field());
    }

    @Test
    @DisplayName("JPA가 셀 수 없을 만큼 큰 page는 INVALID_INPUT (500이 아니라 400)")
    void toPageRequestRejectsHugePage() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> PageResponseDto.toPageRequest(Integer.MAX_VALUE, 20, Sort.unsorted()));

        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals("page", e.getErrors().get(0).field());
    }
}
