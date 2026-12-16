package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import com.team.lifestyle.dto.AdminOrderDetailDto;
import com.team.lifestyle.dto.AdminOrderHistoryDto;
import com.team.lifestyle.dto.AdminOrderStatusRequest;
import com.team.lifestyle.dto.AdminOrderSummaryDto;
import com.team.lifestyle.dto.OrderCancelRequest;
import com.team.lifestyle.dto.OrderItemDto;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.entity.OrderEntity;
import com.team.lifestyle.entity.OrderStatusHistoryEntity;
import com.team.lifestyle.entity.PaymentEntity;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.enums.OrderStatus;
import com.team.lifestyle.enums.PaymentMethod;
import com.team.lifestyle.enums.PaymentStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.AdminOrderQueryRepository;
import com.team.lifestyle.repository.MemberRepository;
import com.team.lifestyle.repository.OrderRepository;
import com.team.lifestyle.repository.OrderStatusHistoryRepository;
import com.team.lifestyle.repository.PaymentRepository;
import com.team.lifestyle.support.TestEntities;

@ExtendWith(MockitoExtension.class)
class AdminOrderServiceTest {

    private static final Long ADMIN = 1L;
    private static final Long ORDER = 14L;

    @Mock private AdminOrderQueryRepository adminOrderQueryRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Mock private OrderService orderService;

    @InjectMocks
    private AdminOrderService adminOrderService;

    private OrderEntity order(Long orderId, OrderStatus status) {
        return TestEntities.create(OrderEntity.class, "orderId", orderId, "memberId", 2L, "orderStatus", status,
                "totalAmount", 100000L, "createdAt", LocalDateTime.of(2026, 12, 1, 10, 0));
    }

    private MemberEntity member(Long memberId, String nickname) {
        return TestEntities.create(MemberEntity.class, "memberId", memberId, "nickname", nickname,
                "name", "김민준", "email", "user01@example.com", "status", MemberStatus.ACTIVE);
    }

    private OrderItemDto item(Long orderItemId) {
        return new OrderItemDto(orderItemId, 7L, 51L, "니트", "블랙 / M", 50000L, 2, "/images/7.jpg");
    }

    // 상세를 돌려줄 때 필요한 조회들 (변경·취소 뒤 getOrder)
    private void stubDetail(OrderEntity after) {
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(after));
        when(orderService.itemsByOrder(List.of(ORDER))).thenReturn(Map.of(ORDER, List.of(item(20L))));
        when(memberRepository.findById(2L)).thenReturn(Optional.of(member(2L, "도시남자")));
        when(paymentRepository.findByOrderId(ORDER)).thenReturn(Optional.empty());
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtAscOrderStatusHistoryIdAsc(ORDER)).thenReturn(List.of());
    }

    private String fieldMessage(BusinessException e) {
        return e.getErrors().get(0).message();
    }

    // ── 목록 ──

    @Test
    @DisplayName("목록: 종료일은 다음 날 0시 미만으로 넘기고, 주문마다 상품·주문자를 붙인다")
    void getOrders() {
        PageRequest firstPage = PageRequest.of(0, 20);
        when(adminOrderQueryRepository.search(OrderStatus.ORDERED, LocalDateTime.of(2026, 12, 1, 0, 0),
                LocalDateTime.of(2026, 12, 9, 0, 0), "도시", null, firstPage))
                .thenReturn(new PageImpl<>(List.of(order(ORDER, OrderStatus.ORDERED), order(2L, OrderStatus.ORDERED)), firstPage, 2));
        when(orderService.itemsByOrder(List.of(ORDER, 2L))).thenReturn(Map.of(ORDER, List.of(item(20L), item(21L))));
        when(memberRepository.findAllById(List.of(2L))).thenReturn(List.of(member(2L, "도시남자")));

        PageResponseDto<AdminOrderSummaryDto> result =
                adminOrderService.getOrders("ordered", "2026-12-01", "2026-12-08", "  도시 ", null, 1, 20);

        assertEquals(2, result.getTotalElements());
        AdminOrderSummaryDto first = result.getItems().get(0);
        assertEquals(2, first.itemCount());
        assertEquals("도시남자", first.orderer().nickname());
        assertEquals(0, result.getItems().get(1).itemCount());
    }

    @Test
    @DisplayName("목록: 날짜 형식 오류·시작일이 더 늦음·없는 상태는 DB 조회 없이 400")
    void getOrdersInvalidInput() {
        BusinessException badDate = assertThrows(BusinessException.class,
                () -> adminOrderService.getOrders(null, "2026/12/01", null, null, null, 1, 20));
        assertEquals("from", badDate.getErrors().get(0).field());
        // LocalDate는 읽지만 DB가 다루지 못하는 연도
        BusinessException hugeYear = assertThrows(BusinessException.class,
                () -> adminOrderService.getOrders(null, null, "+999999999-12-31", null, null, 1, 20));
        assertEquals("to", hugeYear.getErrors().get(0).field());

        BusinessException reversed = assertThrows(BusinessException.class,
                () -> adminOrderService.getOrders(null, "2026-12-09", "2026-12-01", null, null, 1, 20));
        assertEquals(ErrorCode.INVALID_INPUT, reversed.getErrorCode());

        assertThrows(BusinessException.class, () -> adminOrderService.getOrders("SHIPPED", null, null, null, null, 1, 20));
        assertThrows(BusinessException.class, () -> adminOrderService.getOrders(null, null, null, "가".repeat(101), null, 1, 20));

        verifyNoInteractions(adminOrderQueryRepository, orderService, memberRepository);
    }

    // ── 상세 ──

    @Test
    @DisplayName("상세: 배송 준비면 다음 단계 SHIPPING, 취소 가능 / 배송 완료면 다음 없음, 취소 불가")
    void getOrderButtons() {
        stubDetail(order(ORDER, OrderStatus.PREPARING));
        AdminOrderDetailDto preparing = adminOrderService.getOrder(ORDER);
        assertEquals(OrderStatus.SHIPPING, preparing.nextStatus());
        assertTrue(preparing.cancelable());
        assertEquals("도시남자", preparing.orderer().nickname());
        assertEquals(1, preparing.items().size());

        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(ORDER, OrderStatus.DELIVERED)));
        AdminOrderDetailDto delivered = adminOrderService.getOrder(ORDER);
        assertNull(delivered.nextStatus());
        assertFalse(delivered.cancelable());
    }

    @Test
    @DisplayName("상세·이력: 없는 주문 404")
    void notFound() {
        when(orderRepository.findById(999L)).thenReturn(Optional.empty());

        assertEquals(ErrorCode.ORDER_NOT_FOUND,
                assertThrows(BusinessException.class, () -> adminOrderService.getOrder(999L)).getErrorCode());
        assertEquals(ErrorCode.ORDER_NOT_FOUND,
                assertThrows(BusinessException.class, () -> adminOrderService.getHistory(999L)).getErrorCode());
    }

    @Test
    @DisplayName("이력: 처리한 사람 닉네임을 붙이고, 탈퇴해서 닉네임이 없으면 null")
    void getHistory() {
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(ORDER, OrderStatus.CANCELED)));
        LocalDateTime t = LocalDateTime.of(2026, 12, 2, 10, 0);
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDescOrderStatusHistoryIdDesc(ORDER)).thenReturn(List.of(
                OrderStatusHistoryEntity.of(ORDER, ADMIN, MemberRole.ADMIN, OrderStatus.PREPARING, OrderStatus.CANCELED,
                        "OUT_OF_STOCK", null, t.plusHours(2)),
                OrderStatusHistoryEntity.of(ORDER, 2L, MemberRole.USER, null, OrderStatus.ORDERED, null, null, t)));
        MemberEntity withdrawn = TestEntities.create(MemberEntity.class, "memberId", 2L, "status", MemberStatus.WITHDRAWN);
        when(memberRepository.findAllById(List.of(ADMIN, 2L))).thenReturn(List.of(member(ADMIN, "관리자"), withdrawn));

        List<AdminOrderHistoryDto> history = adminOrderService.getHistory(ORDER);

        assertEquals("관리자", history.get(0).actorNickname());
        assertEquals("OUT_OF_STOCK", history.get(0).cancelReason());
        assertNull(history.get(1).actorNickname());
        assertNull(history.get(1).beforeStatus());
    }

    // ── 배송 상태 변경 ──

    @Test
    @DisplayName("상태 변경: 주문 완료 → 배송 준비, 처리한 관리자를 기록")
    void changeStatus() {
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(ORDER, OrderStatus.ORDERED)),
                Optional.of(order(ORDER, OrderStatus.PREPARING)));
        when(orderRepository.changeStatusIf(ORDER, OrderStatus.ORDERED, OrderStatus.PREPARING)).thenReturn(1);
        when(orderService.itemsByOrder(List.of(ORDER))).thenReturn(Map.of());
        when(memberRepository.findById(2L)).thenReturn(Optional.empty());
        when(paymentRepository.findByOrderId(ORDER)).thenReturn(Optional.empty());

        AdminOrderDetailDto result = adminOrderService.changeStatus(ADMIN, ORDER, new AdminOrderStatusRequest("preparing"));

        assertEquals(OrderStatus.PREPARING, result.orderStatus());
        assertEquals(OrderStatus.SHIPPING, result.nextStatus());
        ArgumentCaptor<OrderStatusHistoryEntity> saved = ArgumentCaptor.forClass(OrderStatusHistoryEntity.class);
        verify(orderStatusHistoryRepository).save(saved.capture());
        assertEquals(ADMIN, saved.getValue().getActorId());
        assertEquals(MemberRole.ADMIN, saved.getValue().getActorRole());
        assertEquals(OrderStatus.ORDERED, saved.getValue().getBeforeStatus());
        assertEquals(OrderStatus.PREPARING, saved.getValue().getAfterStatus());
        assertNull(saved.getValue().getCancelReason());
    }

    @Test
    @DisplayName("상태 변경: 건너뛰기·되돌리기·같은 상태(두 번 클릭)·취소된 주문·배송 완료는 409, DB는 그대로")
    void changeStatusNotAllowed() {
        assertEquals("단계를 건너뛸 수 없습니다. 다음 단계는 '배송 준비'입니다.",
                changeStatusError(OrderStatus.ORDERED, "SHIPPING"));
        assertEquals("이전 단계로 되돌릴 수 없습니다. 지금은 '배송 중' 상태입니다.",
                changeStatusError(OrderStatus.SHIPPING, "PREPARING"));
        assertEquals("이전 단계로 되돌릴 수 없습니다. 지금은 '배송 준비' 상태입니다.",
                changeStatusError(OrderStatus.PREPARING, "ORDERED"));
        assertEquals("이미 '배송 준비' 상태입니다.", changeStatusError(OrderStatus.PREPARING, "PREPARING"));
        assertEquals("취소된 주문은 상태를 바꿀 수 없습니다.", changeStatusError(OrderStatus.CANCELED, "PREPARING"));
        assertEquals("배송이 완료된 주문입니다.", changeStatusError(OrderStatus.DELIVERED, "DELIVERED"));

        verify(orderRepository, never()).changeStatusIf(any(), any(), any());
        verifyNoInteractions(orderStatusHistoryRepository);
    }

    private String changeStatusError(OrderStatus current, String target) {
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(ORDER, current)));
        BusinessException e = assertThrows(BusinessException.class,
                () -> adminOrderService.changeStatus(ADMIN, ORDER, new AdminOrderStatusRequest(target)));
        assertEquals(ErrorCode.ORDER_STATUS_NOT_CHANGEABLE, e.getErrorCode());
        return fieldMessage(e);
    }

    @Test
    @DisplayName("상태 변경: 확인한 뒤 그 사이 회원이 취소했으면(0줄) 409, 기록 없음")
    void changeStatusRace() {
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(ORDER, OrderStatus.ORDERED)),
                Optional.of(order(ORDER, OrderStatus.CANCELED)));
        when(orderRepository.changeStatusIf(ORDER, OrderStatus.ORDERED, OrderStatus.PREPARING)).thenReturn(0);

        BusinessException e = assertThrows(BusinessException.class,
                () -> adminOrderService.changeStatus(ADMIN, ORDER, new AdminOrderStatusRequest("PREPARING")));

        assertEquals("취소된 주문은 상태를 바꿀 수 없습니다.", fieldMessage(e));
        verifyNoInteractions(orderStatusHistoryRepository);
    }

    @Test
    @DisplayName("상태 변경: 본문 없음·CANCELED·없는 값은 DB 조회 없이 400")
    void changeStatusInvalidTarget() {
        assertThrows(BusinessException.class, () -> adminOrderService.changeStatus(ADMIN, ORDER, null));
        assertThrows(BusinessException.class,
                () -> adminOrderService.changeStatus(ADMIN, ORDER, new AdminOrderStatusRequest(" ")));
        assertThrows(BusinessException.class,
                () -> adminOrderService.changeStatus(ADMIN, ORDER, new AdminOrderStatusRequest("CANCELED")));
        assertThrows(BusinessException.class,
                () -> adminOrderService.changeStatus(ADMIN, ORDER, new AdminOrderStatusRequest("DONE")));

        verifyNoInteractions(orderRepository, orderStatusHistoryRepository);
    }

    // ── 관리자 취소 ──

    @Test
    @DisplayName("취소: 배송 준비 주문을 취소 → 상태 변경, 재고 복구, 결제 취소, 이전 상태(배송 준비)와 사유 기록 순서대로")
    void cancelPreparing() {
        PaymentEntity payment = PaymentEntity.paid(ORDER, 100000L, PaymentMethod.CARD, LocalDateTime.of(2026, 12, 1, 10, 0));
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(ORDER, OrderStatus.PREPARING)),
                Optional.of(order(ORDER, OrderStatus.CANCELED)));
        when(orderRepository.cancelIfStatusIn(eq(ORDER), eq(List.of(OrderStatus.PREPARING)), eq(OrderStatus.CANCELED), any()))
                .thenReturn(1);
        when(paymentRepository.findByOrderId(ORDER)).thenReturn(Optional.of(payment));
        when(orderService.itemsByOrder(List.of(ORDER))).thenReturn(Map.of());
        when(memberRepository.findById(2L)).thenReturn(Optional.empty());
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtAscOrderStatusHistoryIdAsc(ORDER)).thenReturn(List.of());

        AdminOrderDetailDto result = adminOrderService.cancel(ADMIN, ORDER,
                new OrderCancelRequest("out_of_stock", "  창고 재고 확인 결과 없음 "));

        assertEquals(OrderStatus.CANCELED, result.orderStatus());
        assertFalse(result.cancelable());
        assertEquals(PaymentStatus.CANCELED, payment.getPaymentStatus());
        InOrder order = inOrder(orderRepository, orderService, orderStatusHistoryRepository);
        order.verify(orderRepository).cancelIfStatusIn(eq(ORDER), anyList(), eq(OrderStatus.CANCELED), any());
        order.verify(orderService).restoreStock(eq(ORDER), any());
        ArgumentCaptor<OrderStatusHistoryEntity> saved = ArgumentCaptor.forClass(OrderStatusHistoryEntity.class);
        order.verify(orderStatusHistoryRepository).save(saved.capture());
        assertEquals(OrderStatus.PREPARING, saved.getValue().getBeforeStatus());
        assertEquals(MemberRole.ADMIN, saved.getValue().getActorRole());
        assertEquals("OUT_OF_STOCK", saved.getValue().getCancelReason());
        assertEquals("창고 재고 확인 결과 없음", saved.getValue().getReasonDetail());
    }

    @Test
    @DisplayName("취소: 배송 중이면 409, 재고·결제·기록 모두 그대로")
    void cancelShipping() {
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(ORDER, OrderStatus.SHIPPING)));

        BusinessException e = assertThrows(BusinessException.class,
                () -> adminOrderService.cancel(ADMIN, ORDER, new OrderCancelRequest("CUSTOMER_REQUEST", null)));

        assertEquals("배송이 시작된 주문은 취소할 수 없습니다.", fieldMessage(e));
        verify(orderRepository, never()).cancelIfStatusIn(any(), any(), any(), any());
        verify(orderService, never()).restoreStock(any(), any());
        verifyNoInteractions(paymentRepository, orderStatusHistoryRepository);
    }

    @Test
    @DisplayName("취소: 확인한 뒤 그 사이 배송이 시작됐으면(0줄) 409, 재고를 되돌리지 않는다")
    void cancelRace() {
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(ORDER, OrderStatus.PREPARING)),
                Optional.of(order(ORDER, OrderStatus.SHIPPING)));
        when(orderRepository.cancelIfStatusIn(eq(ORDER), eq(List.of(OrderStatus.PREPARING)), eq(OrderStatus.CANCELED), any()))
                .thenReturn(0);

        BusinessException e = assertThrows(BusinessException.class,
                () -> adminOrderService.cancel(ADMIN, ORDER, new OrderCancelRequest("PRODUCT_ERROR", null)));

        assertEquals("배송이 시작된 주문은 취소할 수 없습니다.", fieldMessage(e));
        verify(orderService, never()).restoreStock(any(), any());
        verifyNoInteractions(paymentRepository, orderStatusHistoryRepository);
    }

    @Test
    @DisplayName("취소: 사유 없음·회원용 사유·기타인데 내용 없음은 DB 조회 없이 400")
    void cancelInvalidReason() {
        assertEquals("cancelReason", assertThrows(BusinessException.class,
                () -> adminOrderService.cancel(ADMIN, ORDER, null)).getErrors().get(0).field());
        assertEquals("cancelReason", assertThrows(BusinessException.class,
                () -> adminOrderService.cancel(ADMIN, ORDER, new OrderCancelRequest("CHANGE_OF_MIND", null)))
                .getErrors().get(0).field());
        assertEquals("reasonDetail", assertThrows(BusinessException.class,
                () -> adminOrderService.cancel(ADMIN, ORDER, new OrderCancelRequest("OTHER", "  ")))
                .getErrors().get(0).field());

        verifyNoInteractions(orderRepository, orderService, paymentRepository, orderStatusHistoryRepository);
    }
}
