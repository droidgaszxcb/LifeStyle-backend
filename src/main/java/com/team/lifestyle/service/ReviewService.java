package com.team.lifestyle.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.dto.ReviewDto;
import com.team.lifestyle.dto.ReviewDto.ImageInfo;
import com.team.lifestyle.entity.ReviewImageEntity;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.repository.ReviewImageRepository;
import com.team.lifestyle.repository.ReviewQueryRepository;
import com.team.lifestyle.repository.ReviewQueryRepository.ReviewRow;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ReviewService {

    private final ProductRepository productRepository;
    private final ReviewQueryRepository reviewQueryRepository;
    private final ReviewImageRepository reviewImageRepository;

    // 이미지 주소 앞부분 (로컬: /images/). 공통 이미지 주소 클래스가 생기면 그쪽으로 옮긴다
    @Value("${app.image.base-url}")
    private String imageBaseUrl;

    @Transactional(readOnly = true)
    // loginMemberId: 로그인한 회원 번호 (비로그인이면 null). 내가 쓴 리뷰에 mine=true 표시
    public PageResponseDto<ReviewDto> getReviews(Long productId, int page, int size, String sort, Long loginMemberId) {
        // 상품 상세와 같이: 없거나 삭제된 상품이면 404
        boolean productExists = productRepository.findById(productId)
                .filter(product -> product.getSaleStatus() != ProductSaleStatus.DELETED)
                .isPresent();
        if (!productExists) {
            throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND);
        }

        // 정렬은 ReviewQueryRepository가 sort로 처리하므로 여기서는 페이지만
        PageRequest pageRequest = PageResponseDto.toPageRequest(page, size, Sort.unsorted());
        Page<ReviewRow> result = reviewQueryRepository.findByProduct(productId, sort, pageRequest);

        List<Long> reviewIds = result.getContent().stream()
                .map(row -> row.review().getReviewId())
                .toList();
        Map<Long, List<ImageInfo>> images = findImages(reviewIds);

        return PageResponseDto.from(result,
                row -> ReviewDto.from(row, images.getOrDefault(row.review().getReviewId(), List.of()), loginMemberId));
    }

    // 리뷰 한 건 (작성·수정 직후 응답용)
    @Transactional(readOnly = true)
    public ReviewDto getReview(Long reviewId, Long loginMemberId) {
        ReviewRow row = reviewQueryRepository.findRow(reviewId)
                .orElseThrow(() -> new BusinessException(ErrorCode.REVIEW_NOT_FOUND));
        List<ImageInfo> images = findImages(List.of(reviewId)).getOrDefault(reviewId, List.of());
        return ReviewDto.from(row, images, loginMemberId);
    }

    // 리뷰들의 사진을 한 번에 조회해서 리뷰 번호 → 사진 목록으로 정리
    private Map<Long, List<ImageInfo>> findImages(List<Long> reviewIds) {
        Map<Long, List<ImageInfo>> urls = new HashMap<>();
        if (reviewIds.isEmpty()) {
            return urls;
        }

        for (ReviewImageEntity image : reviewImageRepository.findByReviewIdInOrderBySortOrderAsc(reviewIds)) {
            urls.computeIfAbsent(image.getReviewId(), reviewId -> new ArrayList<>())
                    .add(new ImageInfo(image.getReviewImageId(), imageBaseUrl + image.getImagePath()));
        }
        return urls;
    }
}
