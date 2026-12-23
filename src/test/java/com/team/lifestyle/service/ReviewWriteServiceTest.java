package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;
import com.team.lifestyle.dto.ReviewCreateRequest;
import com.team.lifestyle.dto.ReviewDto;
import com.team.lifestyle.dto.ReviewUpdateRequest;
import com.team.lifestyle.entity.OrderEntity;
import com.team.lifestyle.entity.OrderItemEntity;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductOptionEntity;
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
import com.team.lifestyle.support.TestEntities;

// 회원 여러 명 상황을 DB 없이 확인한다. 로그인한 회원은 memberId 인자로 바꿔 가며 넣는다
//   2번 회원(ME): 주문 상품 7번(상품 13, 배송 완료)의 주인
//   3번 회원(OTHER): 남
@ExtendWith(MockitoExtension.class)
class ReviewWriteServiceTest {

    private static final Long ME = 2L;
    private static final Long OTHER = 3L;
    private static final Long PRODUCT_ID = 13L;
    private static final Long ORDER_ITEM_ID = 7L;
    private static final String CONTENT = "사이즈가 딱 맞고 원단이 좋아요";

    @Mock private ProductRepository productRepository;
    @Mock private ProductOptionRepository productOptionRepository;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private ReviewRepository reviewRepository;
    @Mock private ReviewImageRepository reviewImageRepository;
    @Mock private ImageStorageService imageStorageService;
    @Mock private ReviewService reviewService;

    @InjectMocks
    private ReviewWriteService reviewWriteService;

    // ---- 테스트 데이터 ----

    private MockMultipartFile image(String name) {
        return new MockMultipartFile("images", name, "image/jpeg", new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF });
    }

    private ReviewCreateRequest createRequest(int rating, String content, MultipartFile... images) {
        ReviewCreateRequest request = new ReviewCreateRequest();
        request.setOrderItemId(ORDER_ITEM_ID);
        request.setRating(rating);
        request.setContent(content);
        request.setImages(List.of(images));
        return request;
    }

    // 상품 13 (판매 중) / 주문 상품 7 → 옵션 70 (상품 productOfOption) / 주문 5 (owner, status)
    private void givenOrder(Long owner, OrderStatus status, Long productOfOption) {
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(
                TestEntities.create(ProductEntity.class, "productId", PRODUCT_ID, "saleStatus", ProductSaleStatus.ON_SALE)));
        when(orderItemRepository.findById(ORDER_ITEM_ID)).thenReturn(Optional.of(
                TestEntities.create(OrderItemEntity.class, "orderItemId", ORDER_ITEM_ID, "orderId", 5L, "productOptionId", 70L)));
        when(orderRepository.findById(5L)).thenReturn(Optional.of(
                TestEntities.create(OrderEntity.class, "orderId", 5L, "memberId", owner, "orderStatus", status)));
        if (owner.equals(ME)) {
            when(productOptionRepository.findById(70L)).thenReturn(Optional.of(
                    TestEntities.create(ProductOptionEntity.class, "productOptionId", 70L, "productId", productOfOption)));
        }
    }

    private ReviewEntity reviewOf(Long writer) {
        return TestEntities.create(ReviewEntity.class, "reviewId", 100L, "memberId", writer, "rating", 3, "content", CONTENT);
    }

    private ReviewImageEntity reviewImage(Long id, int sortOrder) {
        return TestEntities.create(ReviewImageEntity.class,
                "reviewImageId", id, "reviewId", 100L, "imagePath", "reviews/100/" + id + ".jpg", "sortOrder", sortOrder);
    }

    // ---- 작성 ----

    @Test
    @DisplayName("작성: 내 배송 완료 주문이면 저장하고, 상품·회원 번호는 서버 값으로 채우고, 사진은 1번부터 순서대로")
    void createSuccess() {
        givenOrder(ME, OrderStatus.DELIVERED, PRODUCT_ID);
        when(reviewRepository.saveAndFlush(any())).thenAnswer(invocation -> {
            ReviewEntity review = invocation.getArgument(0);
            ReflectionTestUtils.setField(review, "reviewId", 100L);
            return review;
        });
        when(imageStorageService.save(any(), eq("reviews/100"))).thenReturn("reviews/100/a.jpg", "reviews/100/b.jpg");
        ReviewDto expected = mock(ReviewDto.class);
        when(reviewService.getReview(100L, ME)).thenReturn(expected);

        ReviewDto result = reviewWriteService.create(PRODUCT_ID, ME,
                createRequest(5, "  " + CONTENT + "  ", image("a.jpg"), image("b.jpg")));

        ArgumentCaptor<ReviewEntity> saved = ArgumentCaptor.forClass(ReviewEntity.class);
        verify(reviewRepository).saveAndFlush(saved.capture());
        assertEquals(PRODUCT_ID, saved.getValue().getProductId());
        assertEquals(ME, saved.getValue().getMemberId());
        assertEquals(CONTENT, saved.getValue().getContent()); // 앞뒤 공백 제거

        ArgumentCaptor<ReviewImageEntity> images = ArgumentCaptor.forClass(ReviewImageEntity.class);
        verify(reviewImageRepository, org.mockito.Mockito.times(2)).save(images.capture());
        assertEquals(List.of(1, 2), images.getAllValues().stream().map(ReviewImageEntity::getSortOrder).toList());
        assertSame(expected, result);
    }

    @Test
    @DisplayName("작성: 남의 주문 상품이면 403이고 저장하지 않는다")
    void createRejectsOthersOrder() {
        givenOrder(OTHER, OrderStatus.DELIVERED, PRODUCT_ID);

        BusinessException e = assertThrows(BusinessException.class,
                () -> reviewWriteService.create(PRODUCT_ID, ME, createRequest(5, CONTENT)));

        assertEquals(ErrorCode.FORBIDDEN, e.getErrorCode());
        verify(reviewRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("작성: 배송 완료 전(배송 중) 주문이면 409")
    void createRejectsNotDelivered() {
        givenOrder(ME, OrderStatus.SHIPPING, PRODUCT_ID);

        BusinessException e = assertThrows(BusinessException.class,
                () -> reviewWriteService.create(PRODUCT_ID, ME, createRequest(5, CONTENT)));

        assertEquals(ErrorCode.REVIEW_NOT_ALLOWED, e.getErrorCode());
    }

    @Test
    @DisplayName("작성: 경로의 상품과 주문 상품의 상품이 다르면 400")
    void createRejectsProductMismatch() {
        givenOrder(ME, OrderStatus.DELIVERED, 99L);

        BusinessException e = assertThrows(BusinessException.class,
                () -> reviewWriteService.create(PRODUCT_ID, ME, createRequest(5, CONTENT)));

        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals("orderItemId", e.getErrors().get(0).field());
    }

    @Test
    @DisplayName("작성: 이미 리뷰를 쓴 주문 상품이면 409")
    void createRejectsDuplicate() {
        givenOrder(ME, OrderStatus.DELIVERED, PRODUCT_ID);
        when(reviewRepository.existsByOrderItemId(ORDER_ITEM_ID)).thenReturn(true);

        BusinessException e = assertThrows(BusinessException.class,
                () -> reviewWriteService.create(PRODUCT_ID, ME, createRequest(5, CONTENT)));

        assertEquals(ErrorCode.REVIEW_ALREADY_EXISTS, e.getErrorCode());
    }

    @Test
    @DisplayName("작성: 평점·내용·사진 수가 모두 틀리면 세 칸의 오류를 한 번에 알려 준다")
    void createRejectsInvalidInput() {
        ReviewCreateRequest request = createRequest(6, "짧아요",
                image("1.jpg"), image("2.jpg"), image("3.jpg"), image("4.jpg"));

        BusinessException e = assertThrows(BusinessException.class,
                () -> reviewWriteService.create(PRODUCT_ID, ME, request));

        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals(List.of("rating", "content", "images"),
                e.getErrors().stream().map(FieldErrorDto::field).toList());
    }

    @Test
    @DisplayName("작성: 이미지가 아닌 파일은 400")
    void createRejectsNonImage() {
        MockMultipartFile pdf = new MockMultipartFile("images", "a.pdf", "application/pdf", new byte[] { 1 });

        BusinessException e = assertThrows(BusinessException.class,
                () -> reviewWriteService.create(PRODUCT_ID, ME, createRequest(5, CONTENT, pdf)));

        assertEquals("jpg, png, webp 이미지만 올릴 수 있습니다.", e.getErrors().get(0).message());
    }

    // ---- 수정 ----

    @Test
    @DisplayName("수정: 작성자가 아니면 403")
    void updateRejectsNonWriter() {
        when(reviewRepository.findForUpdate(100L)).thenReturn(Optional.of(reviewOf(OTHER)));

        BusinessException e = assertThrows(BusinessException.class,
                () -> reviewWriteService.update(100L, ME, new ReviewUpdateRequest()));

        assertEquals(ErrorCode.FORBIDDEN, e.getErrorCode());
    }

    @Test
    @DisplayName("수정: 빠진 사진은 지우고(파일은 커밋 뒤), 새 사진은 남은 사진 뒤 순서로, 평점·내용은 바꾼다")
    void updateSuccess() {
        ReviewEntity review = reviewOf(ME);
        when(reviewRepository.findForUpdate(100L)).thenReturn(Optional.of(review));
        when(reviewImageRepository.findByReviewIdOrderBySortOrderAsc(100L))
                .thenReturn(List.of(reviewImage(1L, 1), reviewImage(2L, 2)));
        when(imageStorageService.save(any(), anyString())).thenReturn("reviews/100/new.jpg");

        ReviewUpdateRequest request = new ReviewUpdateRequest();
        request.setRating(4);
        request.setContent(CONTENT + " 다시 보니 더 좋네요");
        request.setKeepImageIds(List.of(2L));            // 1번 사진은 뺌
        request.setImages(List.of(image("new.jpg")));

        reviewWriteService.update(100L, ME, request);

        ArgumentCaptor<List<ReviewImageEntity>> removed = ArgumentCaptor.captor();
        verify(reviewImageRepository).deleteAll(removed.capture());
        assertEquals(List.of(1L), removed.getValue().stream().map(ReviewImageEntity::getReviewImageId).toList());
        verify(imageStorageService).deleteAfterCommit(List.of("reviews/100/1.jpg"));

        ArgumentCaptor<ReviewImageEntity> added = ArgumentCaptor.forClass(ReviewImageEntity.class);
        verify(reviewImageRepository).save(added.capture());
        assertEquals(3, added.getValue().getSortOrder()); // 남은 사진(2번 순서) 다음

        assertEquals(4, review.getRating());
    }

    @Test
    @DisplayName("수정: 남길 사진 + 새 사진이 3장을 넘거나, 남의 리뷰 사진 번호를 보내면 400")
    void updateRejectsImageProblems() {
        when(reviewRepository.findForUpdate(100L)).thenReturn(Optional.of(reviewOf(ME)));
        when(reviewImageRepository.findByReviewIdOrderBySortOrderAsc(100L))
                .thenReturn(List.of(reviewImage(1L, 1), reviewImage(2L, 2)));

        ReviewUpdateRequest request = new ReviewUpdateRequest();
        request.setRating(4);
        request.setContent(CONTENT);
        request.setKeepImageIds(List.of(1L, 2L, 999L));  // 999번은 이 리뷰의 사진이 아님
        request.setImages(List.of(image("a.jpg")));

        BusinessException e = assertThrows(BusinessException.class,
                () -> reviewWriteService.update(100L, ME, request));

        assertEquals(List.of("keepImageIds", "images"),
                e.getErrors().stream().map(FieldErrorDto::field).toList());
        verify(reviewImageRepository, never()).deleteAll(any());
    }

    // ---- 삭제 ----

    @Test
    @DisplayName("삭제: 작성자면 사진 → 리뷰 순서로 지우고, 파일은 커밋 뒤에 지운다")
    void deleteSuccess() {
        ReviewEntity review = reviewOf(ME);
        List<ReviewImageEntity> images = List.of(reviewImage(1L, 1));
        when(reviewRepository.findForUpdate(100L)).thenReturn(Optional.of(review));
        when(reviewImageRepository.findByReviewIdOrderBySortOrderAsc(100L)).thenReturn(images);

        reviewWriteService.delete(100L, ME);

        InOrder order = inOrder(reviewImageRepository, reviewRepository);
        order.verify(reviewImageRepository).deleteAll(images);
        order.verify(reviewRepository).delete(review);
        verify(imageStorageService).deleteAfterCommit(List.of("reviews/100/1.jpg"));
    }

    @Test
    @DisplayName("삭제: 작성자가 아니면 403, 없는 리뷰면 404")
    void deleteRejects() {
        when(reviewRepository.findForUpdate(100L)).thenReturn(Optional.of(reviewOf(OTHER)));
        when(reviewRepository.findForUpdate(404L)).thenReturn(Optional.empty());

        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BusinessException.class,
                () -> reviewWriteService.delete(100L, ME)).getErrorCode());
        assertEquals(ErrorCode.REVIEW_NOT_FOUND, assertThrows(BusinessException.class,
                () -> reviewWriteService.delete(404L, ME)).getErrorCode());
        verify(reviewRepository, never()).delete(any());
    }
}
