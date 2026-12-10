package com.team.lifestyle.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.team.lifestyle.entity.ReviewEntity;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.repository.ReviewQueryRepository.ReviewRow;

import lombok.Getter;

// 리뷰 목록의 리뷰 하나
@Getter
public class ReviewDto {

    // 탈퇴 회원은 작성자를 가린다 (명세 F-REV-01)
    private static final String WITHDRAWN_WRITER = "탈퇴한 회원";

    private final Long reviewId;
    private final int rating;
    private final String content;
    private final String writerNickname;
    private final String optionName;
    private final List<ImageInfo> images;
    private final LocalDateTime createdAt;
    private final boolean edited;
    // 로그인한 회원이 쓴 리뷰인지 (화면에서 수정·삭제 버튼 표시용)
    private final boolean mine;

    // 사진 번호는 리뷰 수정 때 남길 사진(keepImageIds)을 고르는 데 쓴다
    public record ImageInfo(Long reviewImageId, String imageUrl) {
    }

    private ReviewDto(Long reviewId, int rating, String content, String writerNickname, String optionName,
            List<ImageInfo> images, LocalDateTime createdAt, boolean edited, boolean mine) {
        this.reviewId = reviewId;
        this.rating = rating;
        this.content = content;
        this.writerNickname = writerNickname;
        this.optionName = optionName;
        this.images = images;
        this.createdAt = createdAt;
        this.edited = edited;
        this.mine = mine;
    }

    // images는 Service가 사진 테이블에서 한 번에 찾아 넘겨준다 (사진이 없으면 빈 목록)
    // loginMemberId: 로그인한 회원 번호 (비로그인이면 null)
    public static ReviewDto from(ReviewRow row, List<ImageInfo> images, Long loginMemberId) {
        ReviewEntity review = row.review();
        String writer = row.memberStatus() == MemberStatus.WITHDRAWN || row.nickname() == null
                ? WITHDRAWN_WRITER
                : row.nickname();

        return new ReviewDto(
                review.getReviewId(),
                review.getRating(),
                review.getContent(),
                writer,
                row.optionName(),
                images,
                review.getCreatedAt(),
                // 수정한 적이 있으면 화면에 '수정됨' 표시용
                review.getUpdatedAt() != null && review.getUpdatedAt().isAfter(review.getCreatedAt()),
                loginMemberId != null && loginMemberId.equals(review.getMemberId()));
    }
}
