package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import com.team.lifestyle.dto.OrderDetailDto;
import com.team.lifestyle.dto.OrderCancelRequest;
import com.team.lifestyle.dto.OrderSummaryDto;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.entity.OrderEntity;
import com.team.lifestyle.entity.OrderItemEntity;
import com.team.lifestyle.entity.OrderStatusHistoryEntity;
import com.team.lifestyle.entity.PaymentEntity;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductOptionEntity;
import com.team.lifestyle.entity.ReviewEntity;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.OrderStatus;
import com.team.lifestyle.enums.PaymentMethod;
import com.team.lifestyle.enums.PaymentStatus;
import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.OrderItemRepository;
import com.team.lifestyle.repository.OrderRepository;
import com.team.lifestyle.repository.OrderStatusHistoryRepository;
import com.team.lifestyle.repository.PaymentRepository;
import com.team.lifestyle.repository.ProductOptionRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.repository.ReviewRepository;
import com.team.lifestyle.support.TestEntities;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final Long ME = 2L;
    private static final PageRequest FIRST_PAGE = PageRequest.of(0, 10);

    @Mock private OrderRepository orderRepository;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private ProductOptionRepository productOptionRepository;
    @Mock private ProductService productService;
    @Mock private ProductRepository productRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Mock private ReviewRepository reviewRepository;

    @InjectMocks
    private OrderService orderService;

    private OrderEntity order(Long orderId, OrderStatus status) {
        return TestEntities.create(OrderEntity.class, "orderId", orderId, "memberId", ME, "orderStatus", status,
                "totalAmount", 100000L, "createdAt", LocalDateTime.of(2026, 12, 1, 10, 0));
    }

    private OrderItemEntity item(Long orderItemId, Long orderId, Long optionId, String name) {
        return TestEntities.create(OrderItemEntity.class, "orderItemId", orderItemId, "orderId", orderId,
                "productOptionId", optionId, "productName", name, "optionName", "블랙 / M", "unitPrice", 50000L, "quantity", 1);
    }

    @Test
    @DisplayName("status가 없으면 전체, 주문마다 자기 상품만 붙고, 주문 완료만 취소 가능")
    void getOrdersGroupsItemsByOrder() {
        when(orderRepository.findByMemberIdOrderByCreatedAtDescOrderIdDesc(ME, FIRST_PAGE)).thenReturn(
                new PageImpl<>(List.of(order(14L, OrderStatus.ORDERED), order(2L, OrderStatus.DELIVERED)), FIRST_PAGE, 2));
        when(orderItemRepository.findByOrderIdInOrderByOrderItemIdAsc(List.of(14L, 2L))).thenReturn(List.of(
                item(3L, 2L, 51L, "니트"), item(20L, 14L, 51L, "니트"), item(21L, 14L, 107L, "슬랙스")));
        when(productOptionRepository.findAllById(List.of(51L, 107L))).thenReturn(List.of(
                TestEntities.create(ProductOptionEntity.class, "productOptionId", 51L, "productId", 7L),
                TestEntities.create(ProductOptionEntity.class, "productOptionId", 107L, "productId", 14L)));
        when(productService.findMainImageUrls(List.of(7L, 14L))).thenReturn(Map.of(7L, "/images/p7.jpg"));

        PageResponseDto<OrderSummaryDto> result = orderService.getOrders(ME, null, 1, 10);

        OrderSummaryDto ordered = result.getItems().get(0);
        assertEquals(14L, ordered.orderId());
        assertEquals(2, ordered.itemCount());
        assertEquals(List.of("니트", "슬랙스"), ordered.items().stream().map(i -> i.productName()).toList());
        assertEquals(7L, ordered.items().get(0).productId());
        assertEquals("/images/p7.jpg", ordered.items().get(0).imageUrl());
        assertNull(ordered.items().get(1).imageUrl());
        assertTrue(ordered.cancelable());

        OrderSummaryDto delivered = result.getItems().get(1);
        assertEquals(1, delivered.itemCount());
        assertFalse(delivered.cancelable());
    }

    @Test
    @DisplayName("status를 주면 그 상태로 거른다 (소문자·공백도 허용)")
    void getOrdersByStatus() {
        when(orderRepository.findByMemberIdAndOrderStatusOrderByCreatedAtDescOrderIdDesc(ME, OrderStatus.DELIVERED, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(), FIRST_PAGE, 0));

        PageResponseDto<OrderSummaryDto> result = orderService.getOrders(ME, " delivered ", 1, 10);

        assertEquals(0, result.getTotalElements());
        verify(orderRepository).findByMemberIdAndOrderStatusOrderByCreatedAtDescOrderIdDesc(ME, OrderStatus.DELIVERED, FIRST_PAGE);
        verifyNoInteractions(orderItemRepository);
    }

    @Test
    @DisplayName("없는 상태 값이면 400이고 조회하지 않는다")
    void rejectsUnknownStatus() {
        BusinessException e = assertThrows(BusinessException.class, () -> orderService.getOrders(ME, "ABC", 1, 10));

        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals("status", e.getErrors().get(0).field());
        verifyNoInteractions(orderRepository);
    }

    @Test
    @DisplayName("옵션이 DB에서 사라진 주문 상품도 주문 당시 이름·단가로 보여 준다 (상품 링크·사진만 없음)")
    void itemWithMissingOption() {
        when(orderRepository.findByMemberIdOrderByCreatedAtDescOrderIdDesc(any(), any())).thenReturn(
                new PageImpl<>(List.of(order(1L, OrderStatus.DELIVERED)), FIRST_PAGE, 1));
        when(orderItemRepository.findByOrderIdInOrderByOrderItemIdAsc(List.of(1L)))
                .thenReturn(List.of(item(1L, 1L, 999L, "단종된 셔츠")));
        when(productOptionRepository.findAllById(List.of(999L))).thenReturn(List.of());

        OrderSummaryDto order = orderService.getOrders(ME, null, 1, 10).getItems().get(0);

        assertEquals("단종된 셔츠", order.items().get(0).productName());
        assertEquals(50000L, order.items().get(0).unitPrice());
        assertNull(order.items().get(0).productId());
    }

    // ===== 주문 상세 =====

    private OrderStatusHistoryEntity history(OrderStatus before, OrderStatus after, MemberRole role, int day,
            String reason, String detail) {
        return TestEntities.create(OrderStatusHistoryEntity.class, "orderId", 2L, "beforeStatus", before,
                "afterStatus", after, "actorRole", role, "changedAt", LocalDateTime.of(2026, 11, day, 10, 0),
                "cancelReason", reason, "reasonDetail", detail);
    }

    private ProductOptionEntity option(Long optionId, Long productId) {
        return TestEntities.create(ProductOptionEntity.class, "productOptionId", optionId, "productId", productId);
    }

    private ProductEntity product(Long productId, ProductSaleStatus status) {
        return TestEntities.create(ProductEntity.class, "productId", productId, "saleStatus", status);
    }

    @Test
    @DisplayName("없는 주문이면 404")
    void detailNotFound() {
        when(orderRepository.findById(99L)).thenReturn(Optional.empty());

        BusinessException e = assertThrows(BusinessException.class, () -> orderService.getOrder(ME, 99L));

        assertEquals(ErrorCode.ORDER_NOT_FOUND, e.getErrorCode());
    }

    @Test
    @DisplayName("남의 주문이면 403이고 상품·결제는 조회하지 않는다")
    void detailOfOthersOrder() {
        OrderEntity others = TestEntities.create(OrderEntity.class, "orderId", 16L, "memberId", 3L,
                "orderStatus", OrderStatus.CANCELED);
        when(orderRepository.findById(16L)).thenReturn(Optional.of(others));

        BusinessException e = assertThrows(BusinessException.class, () -> orderService.getOrder(ME, 16L));

        assertEquals(ErrorCode.FORBIDDEN, e.getErrorCode());
        verifyNoInteractions(orderItemRepository, paymentRepository, orderStatusHistoryRepository);
    }

    @Test
    @DisplayName("배송 완료: 리뷰 없으면 리뷰 쓰기, 있으면 리뷰 수정, 삭제된 상품은 둘 다 아님 + 결제·배송지·기록")
    void detailDelivered() {
        OrderEntity order = TestEntities.create(OrderEntity.class, "orderId", 2L, "memberId", ME,
                "orderStatus", OrderStatus.DELIVERED, "totalAmount", 150000L,
                "recipientName", "김민준", "recipientPhone", "010-1234-5678", "postalCode", "04524",
                "address", "서울 중구 세종대로 110", "detailAddress", "101호", "deliveryRequest", "문 앞에 놓아 주세요");
        when(orderRepository.findById(2L)).thenReturn(Optional.of(order));
        when(orderItemRepository.findByOrderIdInOrderByOrderItemIdAsc(List.of(2L))).thenReturn(List.of(
                item(3L, 2L, 51L, "셔츠"), item(4L, 2L, 107L, "슬랙스"), item(5L, 2L, 200L, "단종 니트")));
        when(productOptionRepository.findAllById(List.of(51L, 107L, 200L)))
                .thenReturn(List.of(option(51L, 7L), option(107L, 14L), option(200L, 30L)));
        when(productService.findMainImageUrls(List.of(7L, 14L, 30L))).thenReturn(Map.of());
        when(reviewRepository.findByOrderItemIdIn(List.of(3L, 4L, 5L))).thenReturn(List.of(
                TestEntities.create(ReviewEntity.class, "reviewId", 77L, "orderItemId", 4L, "rating", 4)));
        when(productRepository.findAllById(List.of(7L, 14L, 30L))).thenReturn(List.of(
                product(7L, ProductSaleStatus.ON_SALE), product(14L, ProductSaleStatus.ON_SALE),
                product(30L, ProductSaleStatus.DELETED)));
        when(paymentRepository.findByOrderId(2L)).thenReturn(Optional.of(TestEntities.create(PaymentEntity.class,
                "orderId", 2L, "paymentAmount", 150000L, "paymentStatus", PaymentStatus.PAID,
                "paymentMethod", PaymentMethod.KAKAO_PAY)));
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtAscOrderStatusHistoryIdAsc(2L)).thenReturn(List.of(
                history(null, OrderStatus.ORDERED, MemberRole.USER, 19, null, null),
                history(OrderStatus.ORDERED, OrderStatus.DELIVERED, MemberRole.ADMIN, 25, null, null)));

        OrderDetailDto detail = orderService.getOrder(ME, 2L);

        // 셔츠: 리뷰 없음 → 쓰기 가능
        assertTrue(detail.items().get(0).reviewable());
        assertNull(detail.items().get(0).reviewId());
        // 슬랙스: 이미 리뷰 → 수정 (별점 4)
        assertFalse(detail.items().get(1).reviewable());
        assertEquals(77L, detail.items().get(1).reviewId());
        assertEquals(4, detail.items().get(1).reviewRating());
        // 삭제된 상품: 리뷰 쓰기 불가
        assertFalse(detail.items().get(2).reviewable());

        assertFalse(detail.cancelable());
        assertEquals("문 앞에 놓아 주세요", detail.shipping().deliveryRequest());
        assertEquals(PaymentMethod.KAKAO_PAY, detail.payment().paymentMethod());
        assertEquals(2, detail.histories().size());
        assertNull(detail.histories().get(0).beforeStatus());
        assertNull(detail.cancel());
    }

    @Test
    @DisplayName("취소된 주문: 마지막 취소 기록에서 누가·왜 취소했는지, 리뷰는 못 쓴다")
    void detailCanceled() {
        OrderEntity order = TestEntities.create(OrderEntity.class, "orderId", 2L, "memberId", ME,
                "orderStatus", OrderStatus.CANCELED, "cancelledAt", LocalDateTime.of(2026, 11, 21, 10, 0));
        when(orderRepository.findById(2L)).thenReturn(Optional.of(order));
        when(orderItemRepository.findByOrderIdInOrderByOrderItemIdAsc(List.of(2L)))
                .thenReturn(List.of(item(3L, 2L, 51L, "셔츠")));
        when(productOptionRepository.findAllById(List.of(51L))).thenReturn(List.of(option(51L, 7L)));
        when(productService.findMainImageUrls(List.of(7L))).thenReturn(Map.of());
        when(reviewRepository.findByOrderItemIdIn(List.of(3L))).thenReturn(List.of());
        when(productRepository.findAllById(List.of(7L))).thenReturn(List.of(product(7L, ProductSaleStatus.ON_SALE)));
        when(paymentRepository.findByOrderId(2L)).thenReturn(Optional.empty());
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtAscOrderStatusHistoryIdAsc(2L)).thenReturn(List.of(
                history(null, OrderStatus.ORDERED, MemberRole.USER, 19, null, null),
                history(OrderStatus.ORDERED, OrderStatus.PREPARING, MemberRole.ADMIN, 20, null, null),
                history(OrderStatus.PREPARING, OrderStatus.CANCELED, MemberRole.ADMIN, 21, "OUT_OF_STOCK", "입고 지연")));

        OrderDetailDto detail = orderService.getOrder(ME, 2L);

        assertEquals(MemberRole.ADMIN, detail.cancel().canceledBy());
        assertEquals("OUT_OF_STOCK", detail.cancel().cancelReason());
        assertEquals("입고 지연", detail.cancel().reasonDetail());
        assertEquals(LocalDateTime.of(2026, 11, 21, 10, 0), detail.cancel().cancelledAt());
        assertFalse(detail.items().get(0).reviewable());
        assertFalse(detail.cancelable());
        assertNull(detail.payment());
    }

    // ===== 주문 취소 =====

    private OrderEntity myOrder(OrderStatus status) {
        return TestEntities.create(OrderEntity.class, "orderId", 14L, "memberId", ME, "orderStatus", status,
                "totalAmount", 150000L);
    }

    private ProductOptionEntity option(Long optionId, Long productId, String enabled) {
        return TestEntities.create(ProductOptionEntity.class, "productOptionId", optionId, "productId", productId,
                "enabled", enabled);
    }

    @Test
    @DisplayName("취소 성공: 주문 상태 → 재고 복구(옵션 번호 순, 같은 옵션 합산) → 품절 해제 → 결제 취소 → 기록")
    void cancelOrder() {
        when(orderRepository.findById(14L)).thenReturn(Optional.of(myOrder(OrderStatus.ORDERED)));
        when(orderRepository.cancelIfStatusIn(eq(14L), eq(List.of(OrderStatus.ORDERED)), eq(OrderStatus.CANCELED), any()))
                .thenReturn(1);
        // 옵션 107이 51보다 먼저 들어 있고, 51은 두 줄 (1개 + 2개)
        when(orderItemRepository.findByOrderIdInOrderByOrderItemIdAsc(List.of(14L))).thenReturn(List.of(
                item(20L, 14L, 107L, "슬랙스"), item(21L, 14L, 51L, "니트"),
                TestEntities.create(OrderItemEntity.class, "orderItemId", 22L, "orderId", 14L, "productOptionId", 51L,
                        "productName", "니트", "optionName", "블랙 / L", "unitPrice", 50000L, "quantity", 2)));
        // 옵션 107은 삭제된 옵션(enabled = N) → 그 상품은 품절 해제하지 않는다
        when(productOptionRepository.findAllById(any())).thenReturn(List.of(option(51L, 7L, "Y"), option(107L, 14L, "N")));
        PaymentEntity payment = TestEntities.create(PaymentEntity.class, "orderId", 14L, "paymentStatus", PaymentStatus.PAID,
                "paymentMethod", PaymentMethod.CARD, "paymentAmount", 150000L);
        when(paymentRepository.findByOrderId(14L)).thenReturn(Optional.of(payment));
        // 마지막에 상세를 다시 조회할 때 쓰는 것들
        when(productService.findMainImageUrls(any())).thenReturn(Map.of());
        when(reviewRepository.findByOrderItemIdIn(any())).thenReturn(List.of());
        when(productRepository.findAllById(any())).thenReturn(List.of());
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtAscOrderStatusHistoryIdAsc(14L)).thenReturn(List.of());

        orderService.cancel(ME, 14L, new OrderCancelRequest(" change_of_mind ", "   "));

        // 재고: 옵션 번호 순서(51 → 107), 51은 1 + 2 = 3개
        InOrder stockOrder = inOrder(productOptionRepository);
        stockOrder.verify(productOptionRepository).restoreStock(51L, 3, ProductOptionStatus.SOLD_OUT, ProductOptionStatus.ON_SALE);
        stockOrder.verify(productOptionRepository).restoreStock(107L, 1, ProductOptionStatus.SOLD_OUT, ProductOptionStatus.ON_SALE);
        InOrder reopen = inOrder(productRepository);
        reopen.verify(productRepository).lockAll(List.of(7L));
        reopen.verify(productRepository).reopenSoldOut(eq(List.of(7L)), eq(ProductSaleStatus.SOLD_OUT), eq(ProductSaleStatus.ON_SALE),
                eq(ProductOptionStatus.ON_SALE), any());

        assertEquals(PaymentStatus.CANCELED, payment.getPaymentStatus());
        assertNotNull(payment.getCancelledAt());

        ArgumentCaptor<OrderStatusHistoryEntity> saved = ArgumentCaptor.forClass(OrderStatusHistoryEntity.class);
        verify(orderStatusHistoryRepository).save(saved.capture());
        assertEquals(ME, saved.getValue().getActorId());
        assertEquals(MemberRole.USER, saved.getValue().getActorRole());
        assertEquals(OrderStatus.ORDERED, saved.getValue().getBeforeStatus());
        assertEquals(OrderStatus.CANCELED, saved.getValue().getAfterStatus());
        assertEquals("CHANGE_OF_MIND", saved.getValue().getCancelReason());
        assertNull(saved.getValue().getReasonDetail()); // 공백만 보내면 null
        assertEquals(payment.getCancelledAt(), saved.getValue().getChangedAt());
    }

    @Test
    @DisplayName("이미 취소됐거나 동시에 다른 요청이 먼저 취소했으면 409, 재고·결제·기록은 건드리지 않는다")
    void cancelAlreadyCanceled() {
        // 처음 읽을 땐 ORDERED였지만, 조건부 UPDATE에서 0줄 → 다시 읽으니 CANCELED (다른 요청이 먼저 취소)
        when(orderRepository.findById(14L)).thenReturn(
                Optional.of(myOrder(OrderStatus.ORDERED)), Optional.of(myOrder(OrderStatus.CANCELED)));
        when(orderRepository.cancelIfStatusIn(any(), any(), any(), any())).thenReturn(0);

        BusinessException e = assertThrows(BusinessException.class,
                () -> orderService.cancel(ME, 14L, new OrderCancelRequest("REORDER", null)));

        assertEquals(ErrorCode.ORDER_NOT_CANCELABLE, e.getErrorCode());
        assertEquals("이미 취소된 주문입니다.", e.getErrors().get(0).message());
        verify(productOptionRepository, never()).restoreStock(anyLong(), anyInt(), any(), any());
        verifyNoInteractions(paymentRepository, orderStatusHistoryRepository);
    }

    @Test
    @DisplayName("배송 준비가 시작된 주문은 409 (안내 문구가 상태에 맞게)")
    void cancelPreparing() {
        when(orderRepository.findById(14L)).thenReturn(Optional.of(myOrder(OrderStatus.PREPARING)));
        when(orderRepository.cancelIfStatusIn(any(), any(), any(), any())).thenReturn(0);

        BusinessException e = assertThrows(BusinessException.class,
                () -> orderService.cancel(ME, 14L, new OrderCancelRequest("ORDER_MISTAKE", null)));

        assertEquals("배송 준비가 시작되어 취소할 수 없습니다.", e.getErrors().get(0).message());
    }

    @Test
    @DisplayName("남의 주문이면 403, 상태를 바꾸지 않는다")
    void cancelOthersOrder() {
        when(orderRepository.findById(16L)).thenReturn(Optional.of(
                TestEntities.create(OrderEntity.class, "orderId", 16L, "memberId", 3L, "orderStatus", OrderStatus.ORDERED)));

        BusinessException e = assertThrows(BusinessException.class,
                () -> orderService.cancel(ME, 16L, new OrderCancelRequest("CHANGE_OF_MIND", null)));

        assertEquals(ErrorCode.FORBIDDEN, e.getErrorCode());
        verify(orderRepository, never()).cancelIfStatusIn(any(), any(), any(), any());
    }

    @Test
    @DisplayName("사유 검사: 없음·모르는 코드·기타인데 내용 없음·500자 초과 → 400, DB는 조회하지 않는다")
    void cancelValidation() {
        assertEquals("cancelReason", assertThrows(BusinessException.class,
                () -> orderService.cancel(ME, 14L, null)).getErrors().get(0).field());
        assertEquals("cancelReason", assertThrows(BusinessException.class,
                () -> orderService.cancel(ME, 14L, new OrderCancelRequest("ABC", null))).getErrors().get(0).field());
        assertEquals("기타 사유를 입력해 주세요.", assertThrows(BusinessException.class,
                () -> orderService.cancel(ME, 14L, new OrderCancelRequest("OTHER", "  "))).getErrors().get(0).message());
        assertEquals("reasonDetail", assertThrows(BusinessException.class,
                () -> orderService.cancel(ME, 14L, new OrderCancelRequest("OTHER", "가".repeat(501)))).getErrors().get(0).field());

        verifyNoInteractions(orderRepository);
    }
}
