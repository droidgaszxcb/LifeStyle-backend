package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.team.lifestyle.dto.AddressCreateRequest;
import com.team.lifestyle.dto.AddressDto;
import com.team.lifestyle.dto.CartItemDto;
import com.team.lifestyle.dto.OrderLineRequest;
import com.team.lifestyle.entity.OrderEntity;
import com.team.lifestyle.entity.OrderItemEntity;
import com.team.lifestyle.entity.OrderStatusHistoryEntity;
import com.team.lifestyle.entity.PaymentEntity;
import com.team.lifestyle.enums.CartItemStatus;
import com.team.lifestyle.enums.OrderPath;
import com.team.lifestyle.enums.OrderStatus;
import com.team.lifestyle.enums.PaymentMethod;
import com.team.lifestyle.enums.PaymentStatus;
import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.CartItemRepository;
import com.team.lifestyle.repository.OrderItemRepository;
import com.team.lifestyle.repository.OrderRepository;
import com.team.lifestyle.repository.OrderStatusHistoryRepository;
import com.team.lifestyle.repository.PaymentRepository;
import com.team.lifestyle.repository.ProductOptionRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.support.TestEntities;

@ExtendWith(MockitoExtension.class)
class OrderPlacerTest {

    private static final Long ME = 2L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 11, 10, 0);

    @Mock private OrderRepository orderRepository;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Mock private ProductOptionRepository productOptionRepository;
    @Mock private ProductRepository productRepository;
    @Mock private CartItemRepository cartItemRepository;
    @Mock private AddressService addressService;
    @Mock private MemberService memberService;

    @InjectMocks
    private OrderPlacer orderPlacer;

    private OrderCreateService.Command command(OrderPath path, boolean saveAddress, boolean setDefault) {
        return new OrderCreateService.Command("req-1", "hash-1", path, List.of(), "김민준", "010-1234-5678", "04524",
                "서울 중구 세종대로 110", "101호", "문 앞에 놓아 주세요", PaymentMethod.KAKAO_PAY, saveAddress, setDefault,
                saveAddress ? "주문 배송지" : null);
    }

    private CartItemDto item(Long cartItemId, Long productId, Long optionId, Long unitPrice, int quantity) {
        return new CartItemDto(cartItemId, productId, "상품" + optionId, "브랜드", null, optionId, "블랙 / L", "블랙", "L",
                unitPrice, 0L, unitPrice, quantity, 10, CartItemStatus.AVAILABLE, true);
    }

    private void orderSaved() {
        when(orderRepository.saveAndFlush(any())).thenReturn(TestEntities.create(OrderEntity.class, "orderId", 100L));
    }

    @Test
    @DisplayName("주문을 먼저 저장 → 재고 차감(옵션 번호 순) → 품절 처리 → 주문 상품 스냅샷 → 결제 → 기록 → 장바구니 삭제")
    void place() {
        orderSaved();
        when(productOptionRepository.deductStock(anyLong(), anyInt(), any(), any(), any())).thenReturn(1);
        // 요청 순서: 107 → 51 (재고는 51 → 107 순으로 빼야 한다)
        List<CartItemDto> items = List.of(item(31L, 14L, 107L, 59000L, 1), item(30L, 7L, 51L, 45000L, 2));

        Long orderId = orderPlacer.place(ME, command(OrderPath.CART, false, false), items, NOW);

        assertEquals(100L, orderId);
        InOrder order = inOrder(memberService, orderRepository, productOptionRepository, productRepository);
        order.verify(memberService).lockActive(ME); // 탈퇴와 동시에 오면 한쪽만
        order.verify(orderRepository).saveAndFlush(any());
        order.verify(productOptionRepository).deductStock(51L, 2, ProductOptionStatus.ON_SALE, ProductOptionStatus.SOLD_OUT, ProductSaleStatus.ON_SALE);
        order.verify(productOptionRepository).deductStock(107L, 1, ProductOptionStatus.ON_SALE, ProductOptionStatus.SOLD_OUT, ProductSaleStatus.ON_SALE);
        order.verify(productRepository).lockAll(List.of(14L, 7L)); // 잠근 다음에 품절을 판단한다
        order.verify(productRepository).closeSoldOut(List.of(14L, 7L), ProductSaleStatus.ON_SALE, ProductSaleStatus.SOLD_OUT,
                ProductOptionStatus.ON_SALE, NOW);

        ArgumentCaptor<OrderEntity> savedOrder = ArgumentCaptor.forClass(OrderEntity.class);
        verify(orderRepository).saveAndFlush(savedOrder.capture());
        assertEquals(149000L, savedOrder.getValue().getTotalAmount()); // 59000 + 45000 × 2
        assertEquals(OrderStatus.ORDERED, savedOrder.getValue().getOrderStatus());
        assertEquals("req-1", savedOrder.getValue().getRequestKey());
        assertEquals("문 앞에 놓아 주세요", savedOrder.getValue().getDeliveryRequest());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<OrderItemEntity>> savedItems = ArgumentCaptor.forClass(List.class);
        verify(orderItemRepository).saveAll(savedItems.capture());
        assertEquals(List.of("상품107", "상품51"), savedItems.getValue().stream().map(OrderItemEntity::getProductName).toList());
        assertEquals(45000L, savedItems.getValue().get(1).getUnitPrice());
        assertEquals(100L, savedItems.getValue().get(1).getOrderId());

        ArgumentCaptor<PaymentEntity> payment = ArgumentCaptor.forClass(PaymentEntity.class);
        verify(paymentRepository).save(payment.capture());
        assertEquals(149000L, payment.getValue().getPaymentAmount());
        assertEquals(PaymentStatus.PAID, payment.getValue().getPaymentStatus());
        assertEquals(PaymentMethod.KAKAO_PAY, payment.getValue().getPaymentMethod());

        ArgumentCaptor<OrderStatusHistoryEntity> history = ArgumentCaptor.forClass(OrderStatusHistoryEntity.class);
        verify(orderStatusHistoryRepository).save(history.capture());
        assertEquals(null, history.getValue().getBeforeStatus());
        assertEquals(OrderStatus.ORDERED, history.getValue().getAfterStatus());

        verify(cartItemRepository).deleteMine(ME, List.of(31L, 30L));
        verifyNoInteractions(addressService);
    }

    @Test
    @DisplayName("재고를 뺄 수 없으면(동시에 누가 먼저 삼) 409, 주문 상품·결제는 저장하지 않는다 (트랜잭션이 전부 되돌린다)")
    void placeOutOfStock() {
        orderSaved();
        when(productOptionRepository.deductStock(eq(51L), anyInt(), any(), any(), any())).thenReturn(1);
        when(productOptionRepository.deductStock(eq(107L), anyInt(), any(), any(), any())).thenReturn(0);

        BusinessException e = assertThrows(BusinessException.class, () -> orderPlacer.place(ME,
                command(OrderPath.DIRECT, false, false),
                List.of(item(null, 14L, 107L, 59000L, 1), item(null, 7L, 51L, 45000L, 1)), NOW));

        assertEquals(ErrorCode.OUT_OF_STOCK, e.getErrorCode());
        assertEquals("items[0].quantity", e.getErrors().get(0).field());
        verifyNoInteractions(orderItemRepository, paymentRepository, orderStatusHistoryRepository, cartItemRepository);
    }

    @Test
    @DisplayName("바로 구매는 장바구니를 지우지 않는다")
    void placeDirectKeepsCart() {
        orderSaved();
        when(productOptionRepository.deductStock(anyLong(), anyInt(), any(), any(), any())).thenReturn(1);

        orderPlacer.place(ME, command(OrderPath.DIRECT, false, false), List.of(item(null, 7L, 51L, 45000L, 1)), NOW);

        verify(cartItemRepository, never()).deleteMine(any(), any());
    }

    @Test
    @DisplayName("배송지 저장: 같은 주소가 없으면 새로 등록 (기본 지정 포함)")
    void placeSavesNewAddress() {
        orderSaved();
        when(productOptionRepository.deductStock(anyLong(), anyInt(), any(), any(), any())).thenReturn(1);
        when(addressService.getAddresses(ME)).thenReturn(List.of());

        orderPlacer.place(ME, command(OrderPath.DIRECT, true, true), List.of(item(null, 7L, 51L, 45000L, 1)), NOW);

        verify(addressService).create(ME, new AddressCreateRequest("주문 배송지", "김민준", "010-1234-5678", "04524",
                "서울 중구 세종대로 110", "101호", true));
    }

    @Test
    @DisplayName("배송지 저장: 똑같은 주소가 이미 있으면 새로 만들지 않고, 기본 지정만")
    void placeReusesSameAddress() {
        orderSaved();
        when(productOptionRepository.deductStock(anyLong(), anyInt(), any(), any(), any())).thenReturn(1);
        when(addressService.getAddresses(ME)).thenReturn(List.of(
                new AddressDto(5L, "회사", "김민준", "010-1234-5678", "04524", "서울 중구 세종대로 110", "101호", false)));

        orderPlacer.place(ME, command(OrderPath.DIRECT, true, true), List.of(item(null, 7L, 51L, 45000L, 1)), NOW);

        verify(addressService).setDefault(ME, 5L);
        verify(addressService, never()).create(any(), any());
    }

    @Test
    @DisplayName("그사이 탈퇴했으면 404, 아무것도 저장하지 않는다")
    void placeWithdrawnMember() {
        org.mockito.Mockito.doThrow(new BusinessException(ErrorCode.MEMBER_NOT_FOUND)).when(memberService).lockActive(ME);

        BusinessException e = assertThrows(BusinessException.class, () -> orderPlacer.place(ME,
                command(OrderPath.DIRECT, false, false), List.of(item(null, 7L, 51L, 45000L, 1)), NOW));

        assertEquals(ErrorCode.MEMBER_NOT_FOUND, e.getErrorCode());
        verifyNoInteractions(orderRepository, productOptionRepository, paymentRepository);
    }
}
