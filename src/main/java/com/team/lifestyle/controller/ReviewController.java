package com.team.lifestyle.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.dto.ReviewCreateRequest;
import com.team.lifestyle.dto.ReviewDto;
import com.team.lifestyle.dto.ReviewUpdateRequest;
import com.team.lifestyle.service.ReviewService;
import com.team.lifestyle.service.ReviewWriteService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Tag(name = "리뷰", description = "상품 리뷰 API")
public class ReviewController {

    private final ReviewService reviewService;
    private final ReviewWriteService reviewWriteService;

    @Operation(summary = "리뷰 목록",
            description = "상품의 리뷰를 페이지로 조회. sort = latest(기본) / rating(평점 높은 순). "
                    + "취소된 주문의 리뷰는 제외, 탈퇴 회원은 작성자를 '탈퇴한 회원'으로 표시. 없거나 삭제된 상품은 404. "
                    + "로그인 상태면 내가 쓴 리뷰에 mine=true")
    @GetMapping("/products/{productId}/reviews")
    public PageResponseDto<ReviewDto> getReviews(
            @PathVariable("productId") Long productId,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "10") int size,
            @RequestParam(name = "sort", defaultValue = "latest") String sort,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return reviewService.getReviews(productId, page, size, sort, memberIdOf(user));
    }

    @Operation(summary = "리뷰 작성",
            description = "multipart/form-data: orderItemId, rating(1~5), content(10~1,000자), images(최대 3장, jpg·png·webp). "
                    + "본인의 배송 완료 주문 상품만, 주문 상품당 1건. 남의 주문 403, 배송 전 409, 이미 작성 409, "
                    + "경로의 상품과 주문 상품이 다르면 400")
    @PostMapping(value = "/products/{productId}/reviews", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ReviewDto> createReview(
            @PathVariable("productId") Long productId,
            @ModelAttribute ReviewCreateRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        ReviewDto review = reviewWriteService.create(productId, user.getMemberId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(review);
    }

    @Operation(summary = "리뷰 수정",
            description = "multipart/form-data: rating, content, keepImageIds(남길 기존 사진 번호), images(새 사진). "
                    + "남길 사진 + 새 사진 최대 3장. 빠진 사진은 파일까지 삭제. 작성자만 (아니면 403)")
    @PatchMapping(value = "/reviews/{reviewId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ReviewDto updateReview(
            @PathVariable("reviewId") Long reviewId,
            @ModelAttribute ReviewUpdateRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return reviewWriteService.update(reviewId, user.getMemberId(), request);
    }

    @Operation(summary = "리뷰 삭제",
            description = "리뷰와 사진(파일 포함)을 실제로 삭제. 삭제 후 같은 주문 상품에 다시 작성 가능. 작성자만 (아니면 403)")
    @DeleteMapping("/reviews/{reviewId}")
    public ResponseEntity<Void> deleteReview(
            @PathVariable("reviewId") Long reviewId,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        reviewWriteService.delete(reviewId, user.getMemberId());
        return ResponseEntity.noContent().build();
    }

    private Long memberIdOf(CustomOAuth2User user) {
        return user == null ? null : user.getMemberId();
    }
}
