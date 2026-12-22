package com.team.lifestyle.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;
import com.team.lifestyle.dto.ReviewCreateRequest;
import com.team.lifestyle.dto.ReviewDto;
import com.team.lifestyle.dto.ReviewUpdateRequest;
import com.team.lifestyle.entity.OrderEntity;
import com.team.lifestyle.entity.OrderItemEntity;
import com.team.lifestyle.entity.ReviewEntity;
import com.team.lifestyle.entity.ReviewImageEntity;
import com.team.lifestyle.enums.OrderStatus;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.OrderItemRepository;
import com.team.lifestyle.repository.OrderRepository;
import com.team.lifestyle.repository.ProductOptionRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.repository.ReviewImageRepository;
import com.team.lifestyle.repository.ReviewRepository;

import lombok.RequiredArgsConstructor;

// 리뷰 작성·수정·삭제 (명세 F-REV-02~04). 조회는 ReviewService
@Service
@RequiredArgsConstructor
public class ReviewWriteService {

    private static final int MIN_RATING = 1;
    private static final int MAX_RATING = 5;
    private static final int MIN_CONTENT = 10;
    private static final int MAX_CONTENT = 1000;
    private static final int MAX_IMAGES = 3;

    private final ProductRepository productRepository;
    private final ProductOptionRepository productOptionRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderRepository orderRepository;
    private final ReviewRepository reviewRepository;
    private final ReviewImageRepository reviewImageRepository;
    private final ImageStorageService imageStorageService;
    private final ReviewService reviewService;

    @Transactional
    public ReviewDto create(Long productId, Long memberId, ReviewCreateRequest request) {
        // 1. 입력값 확인 (틀린 칸을 한 번에 모두 알려 준다)
        List<MultipartFile> images = nonEmpty(request.getImages());
        List<FieldErrorDto> errors = new ArrayList<>();
        if (request.getOrderItemId() == null) {
            errors.add(new FieldErrorDto("orderItemId", "주문 상품을 선택해 주세요."));
        }
        checkRatingAndContent(request.getRating(), request.getContent(), errors);
        checkImages(images, images.size(), errors);
        throwIfAny(errors);

        // 2. 상품: 없거나 삭제된 상품이면 404
        productRepository.findById(productId)
                .filter(product -> product.getSaleStatus() != ProductSaleStatus.DELETED)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));

        // 3. 주문 상품: 내 주문인지 → 이 상품인지 → 배송 완료인지 → 이미 썼는지
        OrderItemEntity orderItem = orderItemRepository.findById(request.getOrderItemId())
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_ITEM_NOT_FOUND));
        OrderEntity order = orderRepository.findById(orderItem.getOrderId())
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_ITEM_NOT_FOUND));

        if (!order.getMemberId().equals(memberId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN); // 남의 주문
        }
        Long orderedProductId = productOptionRepository.findById(orderItem.getProductOptionId())
                .map(option -> option.getProductId())
                .orElse(null);
        if (!productId.equals(orderedProductId)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "orderItemId", "이 상품의 주문 상품이 아닙니다.");
        }
        if (order.getOrderStatus() != OrderStatus.DELIVERED) {
            throw new BusinessException(ErrorCode.REVIEW_NOT_ALLOWED);
        }
        if (reviewRepository.existsByOrderItemId(orderItem.getOrderItemId())) {
            throw new BusinessException(ErrorCode.REVIEW_ALREADY_EXISTS);
        }

        // 4. 저장. 동시에 두 번 눌러서 위 확인을 둘 다 통과해도 DB의 UNIQUE(orderItemId)가 막는다
        ReviewEntity review = ReviewEntity.create(productId, memberId, orderItem.getOrderItemId(),
                request.getRating(), request.getContent().strip());
        try {
            reviewRepository.saveAndFlush(review);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.REVIEW_ALREADY_EXISTS);
        }
        saveImages(review.getReviewId(), images, 1);

        return reviewService.getReview(review.getReviewId(), memberId);
    }

    @Transactional
    public ReviewDto update(Long reviewId, Long memberId, ReviewUpdateRequest request) {
        ReviewEntity review = findMyReview(reviewId, memberId);

        List<ReviewImageEntity> currentImages = reviewImageRepository.findByReviewIdOrderBySortOrderAsc(reviewId);
        Set<Long> keepIds = request.getKeepImageIds() == null ? Set.of() : new HashSet<>(request.getKeepImageIds());
        List<MultipartFile> newImages = nonEmpty(request.getImages());

        List<FieldErrorDto> errors = new ArrayList<>();
        checkRatingAndContent(request.getRating(), request.getContent(), errors);
        Set<Long> currentIds = new HashSet<>();
        currentImages.forEach(image -> currentIds.add(image.getReviewImageId()));
        if (!currentIds.containsAll(keepIds)) {
            errors.add(new FieldErrorDto("keepImageIds", "이 리뷰의 사진이 아닙니다."));
        }
        checkImages(newImages, keepIds.size() + newImages.size(), errors);
        throwIfAny(errors);

        // 빠진 사진: DB에서 먼저 지우고(flush) 파일은 커밋 뒤에 지운다
        List<ReviewImageEntity> removed = currentImages.stream()
                .filter(image -> !keepIds.contains(image.getReviewImageId()))
                .toList();
        reviewImageRepository.deleteAll(removed);
        reviewImageRepository.flush();
        imageStorageService.deleteAfterCommit(removed.stream().map(ReviewImageEntity::getImagePath).toList());

        // 새 사진은 남은 사진 뒤 순서로. 남은 사진의 순서 번호는 바꾸지 않는다 (UNIQUE(reviewId, sortOrder) 충돌 방지)
        int nextSortOrder = currentImages.stream()
                .filter(image -> keepIds.contains(image.getReviewImageId()))
                .mapToInt(ReviewImageEntity::getSortOrder)
                .max()
                .orElse(0) + 1;
        saveImages(reviewId, newImages, nextSortOrder);

        review.update(request.getRating(), request.getContent().strip());
        return reviewService.getReview(reviewId, memberId);
    }

    @Transactional
    public void delete(Long reviewId, Long memberId) {
        ReviewEntity review = findMyReview(reviewId, memberId);

        // 사진(자식) → 리뷰(부모) 순서로 실제 삭제. 삭제 후 같은 주문 상품에 다시 쓸 수 있다
        List<ReviewImageEntity> images = reviewImageRepository.findByReviewIdOrderBySortOrderAsc(reviewId);
        reviewImageRepository.deleteAll(images);
        reviewImageRepository.flush();
        reviewRepository.delete(review);

        imageStorageService.deleteAfterCommit(images.stream().map(ReviewImageEntity::getImagePath).toList());
    }

    // 리뷰가 없으면 404, 작성자가 아니면 403
    private ReviewEntity findMyReview(Long reviewId, Long memberId) {
        ReviewEntity review = reviewRepository.findForUpdate(reviewId)
                .orElseThrow(() -> new BusinessException(ErrorCode.REVIEW_NOT_FOUND));
        if (!review.getMemberId().equals(memberId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return review;
    }

    private void saveImages(Long reviewId, List<MultipartFile> images, int firstSortOrder) {
        int sortOrder = firstSortOrder;
        for (MultipartFile file : images) {
            String path = imageStorageService.save(file, "reviews/" + reviewId);
            reviewImageRepository.save(ReviewImageEntity.create(reviewId, path, sortOrder++));
        }
    }

    // 평점 1~5, 본문 10~1,000자 (앞뒤 공백 제외)
    private void checkRatingAndContent(Integer rating, String content, List<FieldErrorDto> errors) {
        if (rating == null || rating < MIN_RATING || rating > MAX_RATING) {
            errors.add(new FieldErrorDto("rating", "평점은 1~5점이어야 합니다."));
        }
        int length = content == null ? 0 : content.strip().length();
        if (length < MIN_CONTENT || length > MAX_CONTENT) {
            errors.add(new FieldErrorDto("content", "내용은 10~1,000자로 입력해 주세요."));
        }
    }

    // 사진은 최대 3장(수정은 남길 사진 포함), jpg·png·webp만
    private void checkImages(List<MultipartFile> newImages, int totalCount, List<FieldErrorDto> errors) {
        if (totalCount > MAX_IMAGES) {
            errors.add(new FieldErrorDto("images", "사진은 최대 3장까지 올릴 수 있습니다."));
        }
        if (newImages.stream().anyMatch(file -> !ImageStorageService.isAllowedImage(file))) {
            errors.add(new FieldErrorDto("images", "jpg, png, webp 이미지만 올릴 수 있습니다."));
        }
    }

    // 브라우저가 파일을 고르지 않은 빈 칸을 보내는 경우가 있어서 빈 파일은 뺀다
    private List<MultipartFile> nonEmpty(List<MultipartFile> files) {
        if (files == null) {
            return List.of();
        }
        return files.stream().filter(file -> file != null && !file.isEmpty()).toList();
    }

    private void throwIfAny(List<FieldErrorDto> errors) {
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, errors);
        }
    }
}
