package com.team.lifestyle.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.team.lifestyle.dto.ReviewDto.ImageInfo;
import com.team.lifestyle.entity.ReviewEntity;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.repository.ReviewQueryRepository.ReviewRow;
import com.team.lifestyle.support.TestEntities;

class ReviewDtoTest {

    private static final LocalDateTime CREATED = LocalDateTime.of(2026, 12, 1, 10, 0);

    private ReviewEntity review(LocalDateTime updatedAt) {
        return TestEntities.create(ReviewEntity.class,
                "reviewId", 1L, "memberId", 2L, "rating", 5, "content", "좋아요",
                "createdAt", CREATED, "updatedAt", updatedAt);
    }

    @Test
    @DisplayName("일반 회원은 닉네임과 옵션명이 그대로 나온다")
    void activeMemberShowsNickname() {
        ReviewRow row = new ReviewRow(review(CREATED), "블랙 / L", "민수", MemberStatus.ACTIVE);

        List<ImageInfo> images = List.of(new ImageInfo(7L, "/images/a.jpg"));

        ReviewDto dto = ReviewDto.from(row, images, null);

        assertEquals("민수", dto.getWriterNickname());
        assertEquals("블랙 / L", dto.getOptionName());
        assertEquals(5, dto.getRating());
        assertEquals(images, dto.getImages());
    }

    @Test
    @DisplayName("로그인한 회원이 쓴 리뷰만 mine=true (비로그인은 항상 false)")
    void mineOnlyForWriter() {
        // review()의 작성자는 2번 회원
        ReviewRow row = new ReviewRow(review(CREATED), "M", "민수", MemberStatus.ACTIVE);

        assertTrue(ReviewDto.from(row, List.of(), 2L).isMine());
        assertFalse(ReviewDto.from(row, List.of(), 3L).isMine());
        assertFalse(ReviewDto.from(row, List.of(), null).isMine());
    }

    @Test
    @DisplayName("탈퇴 회원은 작성자를 '탈퇴한 회원'으로 가린다")
    void withdrawnMemberIsHidden() {
        ReviewRow row = new ReviewRow(review(CREATED), "블랙 / L", "민수", MemberStatus.WITHDRAWN);

        assertEquals("탈퇴한 회원", ReviewDto.from(row, List.of(), null).getWriterNickname());
    }

    @Test
    @DisplayName("닉네임이 비어 있으면(탈퇴 시 삭제) 작성자를 가린다")
    void nullNicknameIsHidden() {
        ReviewRow row = new ReviewRow(review(CREATED), "블랙 / L", null, MemberStatus.ACTIVE);

        assertEquals("탈퇴한 회원", ReviewDto.from(row, List.of(), null).getWriterNickname());
    }

    @Test
    @DisplayName("수정일이 작성일보다 뒤면 edited=true, 같거나 없으면 false")
    void editedWhenUpdatedAfterCreated() {
        assertTrue(dto(CREATED.plusHours(1)).isEdited());
        assertFalse(dto(CREATED).isEdited());
        assertFalse(dto(null).isEdited());
    }

    private ReviewDto dto(LocalDateTime updatedAt) {
        return ReviewDto.from(new ReviewRow(review(updatedAt), "M", "민수", MemberStatus.ACTIVE), List.of(), null);
    }
}
