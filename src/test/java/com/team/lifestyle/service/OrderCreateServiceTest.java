package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.dao.DataIntegrityViolationException;
import org.mockito.InjectMocks;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.team.lifestyle.dto.AddressDto;
import com.team.lifestyle.dto.CartItemDto;
import com.team.lifestyle.dto.OrderCreateRequest;
import com.team.lifestyle.dto.OrderDetailDto;
import com.team.lifestyle.dto.OrderLineRequest;
import com.team.lifestyle.dto.OrderPreviewDto;
import com.team.lifestyle.dto.OrderPreviewRequest;
import com.team.lifestyle.entity.CartItemEntity;
import com.team.lifestyle.entity.OrderEntity;
import com.team.lifestyle.enums.CartItemStatus;
import com.team.lifestyle.enums.OrderPath;
import com.team.lifestyle.enums.PaymentMethod;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.CartItemRepository;
import com.team.lifestyle.repository.OrderRepository;
import com.team.lifestyle.support.TestEntities;

@ExtendWith(MockitoExtension.class)
class OrderCreateServiceTest {

    @Test
    @DisplayName("결제하기는 트랜잭션 없이 돈다 (붙이면 주문 하나가 DB 연결을 2개 써서 동시에 10명이 결제할 때 멈춘다)")
    void createHasNoTransaction() throws Exception {
        Class<?> type = OrderCreateService.class;
        var transactional = org.springframework.transaction.annotation.Transactional.class;
        assertFalse(type.isAnnotationPresent(transactional));
        assertFalse(type.getMethod("create", Long.class, OrderCreateRequest.class).isAnnotationPresent(transactional));
    }

    private static final Long ME = 2L;

    @Mock private CartService cartService;
    @Mock private CartItemRepository cartItemRepository;
    @Mock private AddressService addressService;
    @Mock private OrderRepository orderRepository;
    @Mock private OrderPlacer orderPlacer;
    @Mock private OrderService orderService;

    @InjectMocks
    private OrderCreateService orderCreateService;

    private CartItemDto line(Long cartItemId, Long optionId, Long unitPrice, int quantity, CartItemStatus status) {
        return new CartItemDto(cartItemId, 1L, "상품" + optionId, "브랜드", null, optionId, "블랙 / L", "블랙", "L",
                unitPrice, 0L, unitPrice, quantity, 10, status, status == CartItemStatus.AVAILABLE);
    }

    private CartItemEntity cartItem(Long cartItemId, Long optionId) {
        return TestEntities.create(CartItemEntity.class, "cartItemId", cartItemId, "memberId", ME,
                "productOptionId", optionId, "quantity", 1);
    }

    @Test
    @DisplayName("바로 구매: 서버가 계산한 합계, 배송비 0원, 배송지·결제 수단·요청 ID를 준다")
    void previewDirect() {
        when(cartService.describe(List.of(new CartService.Line(null, 51L, 2), new CartService.Line(null, 107L, 1))))
                .thenReturn(List.of(line(null, 51L, 45000L, 2, CartItemStatus.AVAILABLE),
                        line(null, 107L, 59000L, 1, CartItemStatus.AVAILABLE)));
        AddressDto home = new AddressDto(1L, "집", "김민준", "010-1000-0001", "04524", "서울", "101호", true);
        when(addressService.getAddresses(ME)).thenReturn(List.of(home));

        OrderPreviewDto preview = orderCreateService.preview(ME, new OrderPreviewRequest(" direct ",
                List.of(new OrderLineRequest(51L, 2), new OrderLineRequest(107L, 1))));

        assertEquals(OrderPath.DIRECT, preview.path());
        assertEquals(3, preview.totalQuantity());
        assertEquals(149000L, preview.productAmount()); // 45000 × 2 + 59000
        assertEquals(0L, preview.shippingFee());
        assertEquals(149000L, preview.totalAmount());
        assertTrue(preview.orderable());
        assertEquals(List.of(home), preview.addresses());
        assertEquals(Arrays.asList(PaymentMethod.values()), preview.paymentMethods());
        UUID.fromString(preview.requestId()); // UUID 형식이 아니면 예외
        verifyNoInteractions(cartItemRepository); // 바로 구매는 장바구니를 보지 않는다
    }

    @Test
    @DisplayName("요청 ID는 주문서를 열 때마다 새로 발급된다")
    void previewIssuesNewRequestId() {
        when(cartService.describe(any())).thenReturn(List.of(line(null, 51L, 45000L, 1, CartItemStatus.AVAILABLE)));
        OrderPreviewRequest request = new OrderPreviewRequest("DIRECT", List.of(new OrderLineRequest(51L, 1)));

        assertNotEquals(orderCreateService.preview(ME, request).requestId(),
                orderCreateService.preview(ME, request).requestId());
    }

    @Test
    @DisplayName("장바구니 주문: 옵션마다 내 장바구니 번호를 붙여서 계산한다")
    void previewCart() {
        when(cartItemRepository.findByMemberIdOrderByCreatedAtDescCartItemIdDesc(ME))
                .thenReturn(List.of(cartItem(31L, 107L), cartItem(30L, 51L)));
        when(cartService.describe(List.of(new CartService.Line(30L, 51L, 1))))
                .thenReturn(List.of(line(30L, 51L, 45000L, 1, CartItemStatus.AVAILABLE)));

        OrderPreviewDto preview = orderCreateService.preview(ME,
                new OrderPreviewRequest("CART", List.of(new OrderLineRequest(51L, 1))));

        assertEquals(30L, preview.items().get(0).cartItemId());
    }

    @Test
    @DisplayName("장바구니 주문인데 장바구니에 없는 옵션이면 404 (몇 번째 줄인지 알려 준다)")
    void previewCartMissingItem() {
        when(cartItemRepository.findByMemberIdOrderByCreatedAtDescCartItemIdDesc(ME)).thenReturn(List.of(cartItem(30L, 51L)));

        BusinessException e = assertThrows(BusinessException.class, () -> orderCreateService.preview(ME,
                new OrderPreviewRequest("CART", List.of(new OrderLineRequest(51L, 1), new OrderLineRequest(999L, 1)))));

        assertEquals(ErrorCode.CART_ITEM_NOT_FOUND, e.getErrorCode());
        assertEquals("items[1].optionId", e.getErrors().get(0).field());
        verifyNoInteractions(cartService);
    }

    @Test
    @DisplayName("살 수 없는 상품이 하나라도 있으면 orderable = false, 합계·수량은 살 수 있는 상품만")
    void previewNotOrderable() {
        when(cartService.describe(any())).thenReturn(List.of(
                line(null, 51L, 45000L, 1, CartItemStatus.AVAILABLE),
                line(null, 60L, 30000L, 1, CartItemStatus.SOLD_OUT),
                line(null, 70L, null, 1, CartItemStatus.DELETED)));

        OrderPreviewDto preview = orderCreateService.preview(ME, new OrderPreviewRequest("DIRECT", List.of(
                new OrderLineRequest(51L, 1), new OrderLineRequest(60L, 1), new OrderLineRequest(70L, 1))));

        assertFalse(preview.orderable());
        assertEquals(45000L, preview.productAmount());
        assertEquals(1, preview.totalQuantity());
    }

    @Test
    @DisplayName("입력 검사: 경로·상품 없음, 모르는 경로 → 400")
    void previewValidatesPathAndItems() {
        assertEquals("path", assertThrows(BusinessException.class,
                () -> orderCreateService.preview(ME, null)).getErrors().get(0).field());
        assertEquals("path", assertThrows(BusinessException.class, () -> orderCreateService.preview(ME,
                new OrderPreviewRequest("SHOP", List.of(new OrderLineRequest(1L, 1))))).getErrors().get(0).field());
        assertEquals("items", assertThrows(BusinessException.class, () -> orderCreateService.preview(ME,
                new OrderPreviewRequest("DIRECT", List.of()))).getErrors().get(0).field());

        verifyNoInteractions(cartService, cartItemRepository, addressService);
    }

    @Test
    @DisplayName("입력 검사: 옵션 없음·같은 옵션 두 번·수량 0과 100 → 문제 칸을 모두 모아서 400")
    void previewValidatesLines() {
        BusinessException e = assertThrows(BusinessException.class, () -> orderCreateService.preview(ME,
                new OrderPreviewRequest("DIRECT", List.of(
                        new OrderLineRequest(null, 1),
                        new OrderLineRequest(51L, 0),
                        new OrderLineRequest(51L, 100)))));

        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals(List.of("items[0].optionId", "items[1].quantity", "items[2].optionId", "items[2].quantity"),
                e.getErrors().stream().map(error -> error.field()).toList());
        verifyNoInteractions(cartService);
    }

    @Test
    @DisplayName("배송지 목록은 배송지 API와 같은 것을 쓴다")
    void previewUsesAddressService() {
        when(cartService.describe(any())).thenReturn(List.of(line(null, 51L, 45000L, 1, CartItemStatus.AVAILABLE)));

        orderCreateService.preview(ME, new OrderPreviewRequest("DIRECT", List.of(new OrderLineRequest(51L, 1))));

        verify(addressService).getAddresses(ME);
    }

    // ===== 결제하기 =====

    private OrderCreateRequest pay(String requestId, String phone, List<OrderLineRequest> lines, boolean saveAddress) {
        return new OrderCreateRequest(requestId, "DIRECT", lines, " 김민준 ", phone, "04524", "서울 중구 세종대로 110",
                "101호", null, "kakao_pay", saveAddress, false, null, null);
    }

    private OrderDetailDto detail(Long orderId) {
        return new OrderDetailDto(orderId, null, null, 45000L, true, List.of(), null, null, null, List.of());
    }

    private OrderCreateService.Command placedCommand() {
        ArgumentCaptor<OrderCreateService.Command> command = ArgumentCaptor.forClass(OrderCreateService.Command.class);
        verify(orderPlacer).place(eq(ME), command.capture(), any(), any());
        return command.getValue();
    }

    @Test
    @DisplayName("결제하기: 검사·정리한 값으로 저장을 맡기고, 주문 상세를 돌려준다")
    void create() {
        when(orderRepository.findByMemberIdAndRequestKey(ME, "req-1")).thenReturn(Optional.empty());
        List<CartItemDto> items = List.of(line(null, 51L, 45000L, 1, CartItemStatus.AVAILABLE));
        when(cartService.describe(List.of(new CartService.Line(null, 51L, 1)))).thenReturn(items);
        when(orderPlacer.place(eq(ME), any(), eq(items), any())).thenReturn(100L);
        OrderDetailDto detail = detail(100L);
        when(orderService.getOrder(ME, 100L)).thenReturn(detail);

        assertSame(detail, orderCreateService.create(ME, pay("req-1", "01012345678", List.of(new OrderLineRequest(51L, 1)), false)));

        OrderCreateService.Command command = placedCommand();
        assertEquals("김민준", command.recipientName());         // 앞뒤 공백 정리
        assertEquals("010-1234-5678", command.recipientPhone()); // 배송지와 같은 전화번호 정리
        assertEquals(PaymentMethod.KAKAO_PAY, command.paymentMethod());
        assertEquals(64, command.requestHash().length());        // SHA-256 = 16진수 64자
        assertFalse(command.saveAddress());
        verifyNoInteractions(cartItemRepository, addressService);
    }

    @Test
    @DisplayName("공백·하이픈·상품 순서만 다른 요청은 같은 해시 (같은 주문으로 본다)")
    void sameContentSameHash() {
        when(orderRepository.findByMemberIdAndRequestKey(any(), any())).thenReturn(Optional.empty());
        when(cartService.describe(any())).thenReturn(List.of(
                line(null, 51L, 45000L, 1, CartItemStatus.AVAILABLE), line(null, 107L, 59000L, 1, CartItemStatus.AVAILABLE)));

        orderCreateService.create(ME, pay("a", "010-1234-5678", List.of(new OrderLineRequest(51L, 1), new OrderLineRequest(107L, 1)), false));
        orderCreateService.create(ME, pay("b", "010 1234 5678", List.of(new OrderLineRequest(107L, 1), new OrderLineRequest(51L, 1)), false));

        ArgumentCaptor<OrderCreateService.Command> commands = ArgumentCaptor.forClass(OrderCreateService.Command.class);
        verify(orderPlacer, org.mockito.Mockito.times(2)).place(eq(ME), commands.capture(), any(), any());
        assertEquals(commands.getAllValues().get(0).requestHash(), commands.getAllValues().get(1).requestHash());
    }

    @Test
    @DisplayName("같은 요청 ID·같은 내용으로 다시 오면 새로 만들지 않고 기존 주문을 돌려준다")
    void replaySameRequest() {
        // 처음 요청의 해시를 얻는다
        when(orderRepository.findByMemberIdAndRequestKey(ME, "req-1")).thenReturn(Optional.empty());
        when(cartService.describe(any())).thenReturn(List.of(line(null, 51L, 45000L, 1, CartItemStatus.AVAILABLE)));
        OrderCreateRequest request = pay("req-1", "010-1234-5678", List.of(new OrderLineRequest(51L, 1)), false);
        orderCreateService.create(ME, request);
        String hash = placedCommand().requestHash();

        // 두 번째: 이미 주문이 있다
        when(orderRepository.findByMemberIdAndRequestKey(ME, "req-1")).thenReturn(Optional.of(
                TestEntities.create(OrderEntity.class, "orderId", 100L, "requestHash", hash)));
        OrderDetailDto detail = detail(100L);
        when(orderService.getOrder(ME, 100L)).thenReturn(detail);

        assertSame(detail, orderCreateService.create(ME, request));
        verify(orderPlacer).place(any(), any(), any(), any()); // 처음 한 번만 저장
    }

    @Test
    @DisplayName("같은 요청 ID인데 내용이 다르면 409")
    void replayDifferentRequest() {
        when(orderRepository.findByMemberIdAndRequestKey(ME, "req-1")).thenReturn(Optional.of(
                TestEntities.create(OrderEntity.class, "orderId", 100L, "requestHash", "다른-해시")));

        BusinessException e = assertThrows(BusinessException.class, () -> orderCreateService.create(ME,
                pay("req-1", "010-1234-5678", List.of(new OrderLineRequest(51L, 1)), false)));

        assertEquals(ErrorCode.DUPLICATE_ORDER_REQUEST, e.getErrorCode());
        verifyNoInteractions(orderPlacer, cartService);
    }

    @Test
    @DisplayName("같은 요청이 동시에 와서 저장이 UNIQUE에 막히면, 먼저 만들어진 주문으로 응답한다")
    void concurrentSameRequest() {
        when(cartService.describe(any())).thenReturn(List.of(line(null, 51L, 45000L, 1, CartItemStatus.AVAILABLE)));
        OrderCreateRequest request = pay("req-1", "010-1234-5678", List.of(new OrderLineRequest(51L, 1)), false);
        // 해시를 먼저 얻어 둔다
        when(orderRepository.findByMemberIdAndRequestKey(ME, "req-1")).thenReturn(Optional.empty());
        orderCreateService.create(ME, request);
        String hash = placedCommand().requestHash();

        // 이번에는: 처음 조회 땐 없음 → 저장하다 UNIQUE 위반 → 다시 조회하니 있음
        when(orderRepository.findByMemberIdAndRequestKey(ME, "req-1")).thenReturn(Optional.empty(),
                Optional.of(TestEntities.create(OrderEntity.class, "orderId", 100L, "requestHash", hash)));
        when(orderPlacer.place(any(), any(), any(), any())).thenThrow(new DataIntegrityViolationException("uq11_1"));
        OrderDetailDto detail = detail(100L);
        when(orderService.getOrder(ME, 100L)).thenReturn(detail);

        assertSame(detail, orderCreateService.create(ME, request));
    }

    @Test
    @DisplayName("결제 직전에 다시 확인해서 살 수 없는 상품이 있으면 409 (어느 줄인지, 왜인지)")
    void createNotPurchasable() {
        when(orderRepository.findByMemberIdAndRequestKey(any(), any())).thenReturn(Optional.empty());
        when(cartService.describe(any())).thenReturn(List.of(
                line(null, 51L, 45000L, 9, CartItemStatus.NOT_ENOUGH_STOCK),
                line(null, 60L, 30000L, 1, CartItemStatus.SOLD_OUT)));

        BusinessException e = assertThrows(BusinessException.class, () -> orderCreateService.create(ME,
                pay("req-1", "010-1234-5678", List.of(new OrderLineRequest(51L, 9), new OrderLineRequest(60L, 1)), false)));

        assertEquals(ErrorCode.NOT_PURCHASABLE, e.getErrorCode());
        assertEquals("남은 재고는 10개입니다.", e.getErrors().get(0).message());
        assertEquals("items[1].optionId", e.getErrors().get(1).field());
        verifyNoInteractions(orderPlacer);
    }

    @Test
    @DisplayName("배송지 저장을 골랐는데 주소록이 꽉 찼으면 주문 전에 409 (똑같은 주소가 있으면 괜찮음)")
    void createAddressBookFull() {
        when(orderRepository.findByMemberIdAndRequestKey(any(), any())).thenReturn(Optional.empty());
        when(cartService.describe(any())).thenReturn(List.of(line(null, 51L, 45000L, 1, CartItemStatus.AVAILABLE)));
        List<AddressDto> full = java.util.stream.LongStream.rangeClosed(1, 10)
                .mapToObj(i -> new AddressDto(i, "주소" + i, "다른 사람", "010-0000-000" + (i % 10), "11111", "부산", null, i == 1))
                .toList();
        when(addressService.getAddresses(ME)).thenReturn(full);

        BusinessException e = assertThrows(BusinessException.class, () -> orderCreateService.create(ME,
                pay("req-1", "010-1234-5678", List.of(new OrderLineRequest(51L, 1)), true)));

        assertEquals(ErrorCode.ADDRESS_LIMIT_EXCEEDED, e.getErrorCode());
        assertEquals("saveAddress", e.getErrors().get(0).field());
        verify(orderPlacer, never()).place(any(), any(), any(), any());
    }

    @Test
    @DisplayName("결제 입력 검사: 요청 ID·수령인·연락처·우편번호·주소·결제 수단 → 문제 칸을 모아서 400, 아무것도 조회하지 않는다")
    void createValidation() {
        OrderCreateRequest bad = new OrderCreateRequest(" ", "DIRECT", List.of(new OrderLineRequest(51L, 1)),
                "", "123", "1234", "", null, "가".repeat(501), "BITCOIN", false, false, null, null);

        BusinessException e = assertThrows(BusinessException.class, () -> orderCreateService.create(ME, bad));

        assertEquals(List.of("requestId", "recipientName", "recipientPhone", "postalCode", "address", "deliveryRequest", "paymentMethod"),
                e.getErrors().stream().map(error -> error.field()).toList());
        verifyNoInteractions(orderRepository, cartService, orderPlacer);
    }

    private OrderCreateRequest payExpecting(Long expectedTotalAmount) {
        return new OrderCreateRequest("req-1", "DIRECT", List.of(new OrderLineRequest(51L, 2)), "김민준", "010-1234-5678",
                "04524", "서울 중구 세종대로 110", "101호", null, "CARD", false, false, null, expectedTotalAmount);
    }

    @Test
    @DisplayName("주문서를 연 뒤 가격이 바뀌었으면 409 PRICE_CHANGED, 저장하지 않는다 (명세 F-ORD-03)")
    void createPriceChanged() {
        when(orderRepository.findByMemberIdAndRequestKey(any(), any())).thenReturn(Optional.empty());
        when(cartService.describe(any())).thenReturn(List.of(line(null, 51L, 45000L, 2, CartItemStatus.AVAILABLE)));

        BusinessException e = assertThrows(BusinessException.class, () -> orderCreateService.create(ME, payExpecting(78000L)));

        assertEquals(ErrorCode.PRICE_CHANGED, e.getErrorCode());
        assertEquals("expectedTotalAmount", e.getErrors().get(0).field());
        assertEquals("결제 금액이 78,000원에서 90,000원으로 바뀌었습니다.", e.getErrors().get(0).message());
        verifyNoInteractions(orderPlacer);
    }

    @Test
    @DisplayName("주문서에서 본 금액이 지금과 같으면 그대로 주문한다")
    void createSamePrice() {
        when(orderRepository.findByMemberIdAndRequestKey(any(), any())).thenReturn(Optional.empty());
        when(cartService.describe(any())).thenReturn(List.of(line(null, 51L, 45000L, 2, CartItemStatus.AVAILABLE)));

        orderCreateService.create(ME, payExpecting(90000L));

        verify(orderPlacer).place(eq(ME), any(), any(), any());
    }

    @Test
    @DisplayName("같은 요청이 먼저 끝나서 품절로 보이면, 오류 대신 먼저 만들어진 주문으로 응답한다")
    void soldOutByMyOwnFirstRequest() {
        OrderCreateRequest request = pay("req-1", "010-1234-5678", List.of(new OrderLineRequest(51L, 1)), false);
        // 해시를 먼저 얻어 둔다
        when(orderRepository.findByMemberIdAndRequestKey(ME, "req-1")).thenReturn(Optional.empty());
        when(cartService.describe(any())).thenReturn(List.of(line(null, 51L, 45000L, 1, CartItemStatus.AVAILABLE)));
        orderCreateService.create(ME, request);
        String hash = placedCommand().requestHash();

        // 처음 조회 땐 없음 → 확인해 보니 품절 → 다시 조회하니 내 주문이 있음
        when(orderRepository.findByMemberIdAndRequestKey(ME, "req-1")).thenReturn(Optional.empty(),
                Optional.of(TestEntities.create(OrderEntity.class, "orderId", 100L, "requestHash", hash)));
        when(cartService.describe(any())).thenReturn(List.of(line(null, 51L, 45000L, 1, CartItemStatus.SOLD_OUT)));
        OrderDetailDto detail = detail(100L);
        when(orderService.getOrder(ME, 100L)).thenReturn(detail);

        assertSame(detail, orderCreateService.create(ME, request));
        verify(orderPlacer).place(any(), any(), any(), any()); // 처음 한 번만 저장
    }
}
