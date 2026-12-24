package com.team.lifestyle.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.AddressDto;
import com.team.lifestyle.dto.CartItemDto;
import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;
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

import lombok.RequiredArgsConstructor;

// 주문 만들기: 주문서 작성(F-ORD-01), 결제하기(F-ORD-03)
// 화면이 보낸 가격은 믿지 않는다. 옵션 번호와 수량만 받아서 서버가 지금 가격·판매 상태로 다시 계산한다
// 다른 서비스와 달리 클래스에 @Transactional을 붙이지 않는다 (이유는 create()의 설명)
@Service
@RequiredArgsConstructor
public class OrderCreateService {

    // 한 주문에 담을 수 있는 옵션 수 (장바구니 한 번에 지우기와 같은 기준)
    private static final int MAX_LINES = 100;
    // 배송비 (명세: 0원)
    private static final long SHIPPING_FEE = 0L;
    // 배송지 저장을 골랐는데 이름을 안 적었을 때
    private static final String DEFAULT_ADDRESS_NAME = "주문 배송지";

    private final CartService cartService;
    private final CartItemRepository cartItemRepository;
    private final AddressService addressService;
    private final OrderRepository orderRepository;
    private final OrderPlacer orderPlacer;
    private final OrderService orderService;

    // 주문서 작성. 저장하지 않고 계산 결과 + 저장된 배송지 + 요청 ID만 돌려준다
    @Transactional(readOnly = true)
    public OrderPreviewDto preview(Long memberId, OrderPreviewRequest request) {
        // 1) 입력 검사: 경로, 옵션 번호, 수량, 중복
        OrderPath path = parsePath(request == null ? null : request.path());
        List<OrderLineRequest> lines = validateLines(request == null ? null : request.items());

        // 2) 장바구니에서 왔으면 정말 내 장바구니에 있는 옵션인지 (장바구니 번호도 같이 찾아 둔다)
        Map<Long, Long> cartItemIdByOption = path == OrderPath.CART ? findInCart(memberId, lines) : Map.of();

        // 3) 지금 가격·판매 상태 계산 (장바구니 화면과 같은 코드)
        List<CartItemDto> items = cartService.describe(lines.stream()
                .map(line -> new CartService.Line(cartItemIdByOption.get(line.optionId()), line.optionId(), line.quantity()))
                .toList());

        // 4) 합계는 지금 살 수 있는(AVAILABLE) 상품만 더한다
        //    품절·삭제 상품까지 더하면 낼 수 없는 금액이 보이므로. 그런 상품이 하나라도 있으면 orderable = false
        List<CartItemDto> purchasable = items.stream().filter(CartItemDto::purchasable).toList();
        long productAmount = purchasable.stream().mapToLong(item -> item.unitPrice() * item.quantity()).sum();
        int totalQuantity = purchasable.stream().mapToInt(CartItemDto::quantity).sum();
        boolean orderable = purchasable.size() == items.size();

        return new OrderPreviewDto(
                UUID.randomUUID().toString(),
                path,
                items,
                totalQuantity,
                productAmount,
                SHIPPING_FEE,
                productAmount + SHIPPING_FEE,
                orderable,
                addressService.getAddresses(memberId),
                List.of(PaymentMethod.values()));
    }

    // ===== 결제하기 =====

    // 검사를 통과한 결제 요청 (정리된 값 + 요청 내용의 해시). OrderPlacer로 넘긴다
    public record Command(
            String requestKey,
            String requestHash,
            OrderPath path,
            List<OrderLineRequest> lines,
            String recipientName,
            String recipientPhone,
            String postalCode,
            String address,
            String detailAddress,
            String deliveryRequest,
            PaymentMethod paymentMethod,
            boolean saveAddress,
            boolean setDefault,
            String addressName) {
    }

    // 결제하기 (모의 결제). 결과는 주문 상세와 같은 모양
    // 이 메서드에는 @Transactional을 붙이지 않는다 (NOT_SUPPORTED도 안 된다)
    //   → 저장은 OrderPlacer.place()의 트랜잭션에서 하고, 그게 실패하면 여기서 잡아 기존 주문을 다시 조회할 수 있다
    //   → 붙이면 2)의 조회가 DB 연결을 끝까지 쥔 채 place()가 하나를 더 쓴다. 연결은 10개라서
    //     10명이 동시에 결제하면 서로 연결을 기다리다 30초 뒤 모두 실패한다
    public OrderDetailDto create(Long memberId, OrderCreateRequest request) {
        // 1) 입력 검사 → 정리된 값 + 해시
        Command command = validate(request);

        // 2) 같은 요청 ID로 이미 주문했나? (결제 버튼 두 번, 응답을 못 받고 다시 보냄 등)
        Optional<OrderEntity> existing = orderRepository.findByMemberIdAndRequestKey(memberId, command.requestKey());
        if (existing.isPresent()) {
            return replay(memberId, existing.get(), command);
        }

        // 3) 지금 살 수 있는지·가격이 그대로인지 다시 확인
        List<CartItemDto> items;
        try {
            items = recheck(memberId, command, request.expectedTotalAmount());
        } catch (BusinessException e) {
            // 2)와 3) 사이에 같은 요청 ID의 주문이 끝났으면, 그 주문 때문에 품절·장바구니 비움이 된 것이다 → 오류 대신 그 주문으로 응답
            OrderEntity first = orderRepository.findByMemberIdAndRequestKey(memberId, command.requestKey())
                    .orElseThrow(() -> e);
            return replay(memberId, first, command);
        }

        // 4) 배송지를 저장하려는데 주소록이 꽉 찼으면 주문 전에 알려 준다 (주문까지 실패하지 않게)
        if (command.saveAddress()) {
            List<AddressDto> addresses = addressService.getAddresses(memberId);
            if (findSameAddress(addresses, command) == null && addresses.size() >= AddressService.MAX_ADDRESSES) {
                throw new BusinessException(ErrorCode.ADDRESS_LIMIT_EXCEEDED, "saveAddress",
                        "배송지는 최대 " + AddressService.MAX_ADDRESSES + "개까지 저장할 수 있습니다. 저장하지 않고 주문하려면 배송지 저장을 해제해 주세요.");
            }
        }

        // 5) 저장 (한 트랜잭션)
        Long orderId;
        try {
            orderId = orderPlacer.place(memberId, command, items, LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        } catch (DataIntegrityViolationException e) {
            // 같은 요청 ID가 거의 동시에 와서 다른 요청이 먼저 주문을 만들었다 → 그 주문으로 응답
            OrderEntity first = orderRepository.findByMemberIdAndRequestKey(memberId, command.requestKey())
                    .orElseThrow(() -> e);
            return replay(memberId, first, command);
        }

        // 6) 주문 결과 화면 = 주문 상세
        return orderService.getOrder(memberId, orderId);
    }

    // 장바구니 주문이면 장바구니 번호를 찾고(없으면 404), 지금 가격·판매 상태를 다시 계산해서 확인한다 (못 사거나 가격이 바뀌었으면 409)
    private List<CartItemDto> recheck(Long memberId, Command command, Long expectedTotalAmount) {
        Map<Long, Long> cartItemIdByOption = command.path() == OrderPath.CART
                ? findInCart(memberId, command.lines()) : Map.of();
        List<CartItemDto> items = cartService.describe(command.lines().stream()
                .map(line -> new CartService.Line(cartItemIdByOption.get(line.optionId()), line.optionId(), line.quantity()))
                .toList());
        checkPurchasable(items);
        checkPrice(expectedTotalAmount, items);
        return items;
    }

    // 이미 만든 주문: 내용이 같으면 그 주문을 그대로 돌려주고(새로 만들지 않음), 다르면 409
    private OrderDetailDto replay(Long memberId, OrderEntity order, Command command) {
        if (!order.getRequestHash().equals(command.requestHash())) {
            throw new BusinessException(ErrorCode.DUPLICATE_ORDER_REQUEST);
        }
        return orderService.getOrder(memberId, order.getOrderId());
    }

    // 주문서를 연 뒤 가격이 바뀌었으면 주문을 만들지 않고 409 (명세 F-ORD-03). 화면은 주문서를 다시 열어 새 금액을 보여 준다
    private void checkPrice(Long expectedTotalAmount, List<CartItemDto> items) {
        long totalAmount = items.stream().mapToLong(item -> item.unitPrice() * item.quantity()).sum() + SHIPPING_FEE;
        if (expectedTotalAmount != null && expectedTotalAmount != totalAmount) {
            throw new BusinessException(ErrorCode.PRICE_CHANGED, "expectedTotalAmount",
                    "결제 금액이 " + String.format("%,d", expectedTotalAmount) + "원에서 "
                            + String.format("%,d", totalAmount) + "원으로 바뀌었습니다.");
        }
    }

    // 결제 직전 다시 확인: 하나라도 못 사면 409, 어떤 줄이 왜 안 되는지 모두 알려 준다
    private void checkPurchasable(List<CartItemDto> items) {
        List<FieldErrorDto> errors = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            CartItemDto item = items.get(i);
            if (item.status() == CartItemStatus.NOT_ENOUGH_STOCK) {
                errors.add(new FieldErrorDto("items[" + i + "].quantity", "남은 재고는 " + item.stock() + "개입니다."));
            } else if (!item.purchasable()) {
                errors.add(new FieldErrorDto("items[" + i + "].optionId", item.status().getMessage()));
            }
        }
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_PURCHASABLE, errors);
        }
    }

    // 결제 요청 검사. 경로·상품은 주문서와 같은 검사, 배송지는 배송지 API와 같은 규칙
    private Command validate(OrderCreateRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "requestId", "주문서를 다시 열어 주세요.");
        }
        OrderPath path = parsePath(request.path());
        List<OrderLineRequest> lines = validateLines(request.items());

        List<FieldErrorDto> errors = new ArrayList<>();
        String requestKey = AddressService.required(request.requestId(), "requestId", "요청 ID", 100, errors);
        String recipientName = AddressService.required(request.recipientName(), "recipientName", "수령인", 100, errors);
        String recipientPhone = AddressService.phone(request.recipientPhone(), errors);
        String postalCode = AddressService.postalCode(request.postalCode(), errors);
        String address = AddressService.required(request.address(), "address", "주소", 500, errors);
        String detailAddress = AddressService.optional(request.detailAddress(), "detailAddress", "상세 주소", 500, errors);
        String deliveryRequest = AddressService.optional(request.deliveryRequest(), "deliveryRequest", "배송 요청사항", 500, errors);
        PaymentMethod paymentMethod = parsePaymentMethod(request.paymentMethod(), errors);
        boolean saveAddress = Boolean.TRUE.equals(request.saveAddress());
        String addressName = saveAddress
                ? AddressService.optional(request.addressName(), "addressName", "배송지명", 80, errors)
                : null;
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, errors);
        }
        if (saveAddress && addressName == null) {
            addressName = DEFAULT_ADDRESS_NAME;
        }
        boolean setDefault = saveAddress && Boolean.TRUE.equals(request.setDefault());

        String hash = hash(path, lines, recipientName, recipientPhone, postalCode, address, detailAddress,
                deliveryRequest, paymentMethod, saveAddress, setDefault, addressName);
        return new Command(requestKey, hash, path, lines, recipientName, recipientPhone, postalCode, address,
                detailAddress, deliveryRequest, paymentMethod, saveAddress, setDefault, addressName);
    }

    private PaymentMethod parsePaymentMethod(String value, List<FieldErrorDto> errors) {
        if (value == null || value.isBlank()) {
            errors.add(new FieldErrorDto("paymentMethod", "결제 수단을 골라 주세요."));
            return null;
        }
        try {
            return PaymentMethod.valueOf(value.strip().toUpperCase());
        } catch (IllegalArgumentException e) {
            errors.add(new FieldErrorDto("paymentMethod", "CARD, BANK_TRANSFER, KAKAO_PAY, NAVER_PAY 중 하나여야 합니다."));
            return null;
        }
    }

    // 요청 내용의 지문(SHA-256). 정리된 값으로 만들어서, 공백·대소문자·상품 순서만 다른 요청은 같은 내용으로 본다
    // 같은 requestId로 다시 온 요청이 "정말 같은 주문인지" 비교하는 데 쓴다 (tblOrder.requestHash)
    private static String hash(OrderPath path, List<OrderLineRequest> lines, Object... fields) {
        StringBuilder text = new StringBuilder(path.name());
        lines.stream()
                .sorted((a, b) -> a.optionId().compareTo(b.optionId()))
                .forEach(line -> text.append('|').append(line.optionId()).append('x').append(line.quantity()));
        for (Object field : fields) {
            text.append('\n').append(field == null ? "" : field);
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // 주소록에서 받는 분·연락처·주소가 똑같은 배송지 (배송지명은 비교하지 않음)
    static AddressDto findSameAddress(List<AddressDto> addresses, Command command) {
        return addresses.stream()
                .filter(a -> Objects.equals(a.recipientName(), command.recipientName())
                        && Objects.equals(a.recipientPhone(), command.recipientPhone())
                        && Objects.equals(a.postalCode(), command.postalCode())
                        && Objects.equals(a.address(), command.address())
                        && Objects.equals(a.detailAddress(), command.detailAddress()))
                .findFirst()
                .orElse(null);
    }

    // "CART" / "DIRECT" → OrderPath. 없거나 다른 값이면 400
    private OrderPath parsePath(String path) {
        if (path == null || path.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "path", "주문 경로(CART 또는 DIRECT)가 필요합니다.");
        }
        try {
            return OrderPath.valueOf(path.strip().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "path", "CART 또는 DIRECT여야 합니다.");
        }
    }

    // 주문할 줄들 검사. 문제가 있는 칸을 모두 모아서 한 번에 400으로 알려 준다
    private List<OrderLineRequest> validateLines(List<OrderLineRequest> items) {
        if (items == null || items.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "items", "주문할 상품을 선택해 주세요.");
        }
        if (items.size() > MAX_LINES) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "items", "한 번에 " + MAX_LINES + "개까지 주문할 수 있습니다.");
        }
        List<FieldErrorDto> errors = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < items.size(); i++) {
            OrderLineRequest line = items.get(i);
            String field = "items[" + i + "]";
            if (line == null || line.optionId() == null) {
                errors.add(new FieldErrorDto(field + ".optionId", "옵션을 선택해 주세요."));
            } else if (!seen.add(line.optionId())) {
                // 같은 옵션을 두 줄로 보내면 수량이 헷갈리므로 거부 (화면에서 한 줄로 합쳐서 보낸다)
                errors.add(new FieldErrorDto(field + ".optionId", "같은 옵션이 두 번 들어 있습니다."));
            }
            Integer quantity = line == null ? null : line.quantity();
            if (quantity == null || quantity < 1 || quantity > CartService.MAX_QUANTITY) {
                errors.add(new FieldErrorDto(field + ".quantity", "수량은 1~" + CartService.MAX_QUANTITY + "개여야 합니다."));
            }
        }
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, errors);
        }
        return items;
    }

    // 장바구니 주문: 옵션마다 내 장바구니 번호를 찾는다. 없는 옵션이 있으면 404 (다른 창에서 지웠을 수 있음)
    private Map<Long, Long> findInCart(Long memberId, List<OrderLineRequest> lines) {
        Map<Long, Long> cartItemIdByOption = cartItemRepository.findByMemberIdOrderByCreatedAtDescCartItemIdDesc(memberId)
                .stream()
                .collect(Collectors.toMap(CartItemEntity::getProductOptionId, CartItemEntity::getCartItemId));
        List<FieldErrorDto> missing = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (!cartItemIdByOption.containsKey(lines.get(i).optionId())) {
                missing.add(new FieldErrorDto("items[" + i + "].optionId",
                        "장바구니에 없는 상품입니다. 장바구니를 새로고침해 주세요."));
            }
        }
        if (!missing.isEmpty()) {
            throw new BusinessException(ErrorCode.CART_ITEM_NOT_FOUND, missing);
        }
        return cartItemIdByOption;
    }
}
