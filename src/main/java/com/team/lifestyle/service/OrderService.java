package com.team.lifestyle.service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.OrderCancelRequest;
import com.team.lifestyle.dto.OrderDetailDto;
import com.team.lifestyle.dto.OrderItemDto;
import com.team.lifestyle.dto.OrderSummaryDto;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.entity.OrderEntity;
import com.team.lifestyle.entity.OrderItemEntity;
import com.team.lifestyle.entity.OrderStatusHistoryEntity;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductOptionEntity;
import com.team.lifestyle.entity.ReviewEntity;
import com.team.lifestyle.enums.MemberCancelReason;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.OrderStatus;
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

import lombok.RequiredArgsConstructor;

// 주문: 주문 내역(F-MYP-03), 주문 상세(F-ORD-04, F-MYP-04), 주문 취소(F-ORD-05)
// memberId는 항상 로그인 세션에서 받는다 (URL에 회원 번호를 넣지 않음)
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderService {

    // tblOrderStatusHistory.reasonDetail VARCHAR(500)
    private static final int MAX_REASON_DETAIL = 500;

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final ProductOptionRepository productOptionRepository;
    private final ProductRepository productRepository;
    private final PaymentRepository paymentRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final ReviewRepository reviewRepository;
    private final ProductService productService;

    // 내 주문 내역 (최신순, 페이지). status를 주면 그 상태만
    public PageResponseDto<OrderSummaryDto> getOrders(Long memberId, String status, int page, int size) {
        OrderStatus orderStatus = parseStatus(status);
        PageRequest pageRequest = PageResponseDto.toPageRequest(page, size, Sort.unsorted());

        // 1) 이번 페이지의 주문들 (정렬은 메서드 이름에 들어 있다)
        Page<OrderEntity> orders = orderStatus == null
                ? orderRepository.findByMemberIdOrderByCreatedAtDescOrderIdDesc(memberId, pageRequest)
                : orderRepository.findByMemberIdAndOrderStatusOrderByCreatedAtDescOrderIdDesc(
                        memberId, orderStatus, pageRequest);

        // 2) 그 주문들의 상품을 한 번에 조회해서 주문 번호별로 묶는다
        Map<Long, List<OrderItemDto>> itemsByOrder =
                itemsByOrder(orders.getContent().stream().map(OrderEntity::getOrderId).toList());

        // 3) 주문마다 상품 목록을 붙여서 응답 모양으로
        return PageResponseDto.from(orders,
                order -> OrderSummaryDto.from(order, itemsByOrder.getOrDefault(order.getOrderId(), List.of())));
    }

    // 여러 주문의 상품을 한 번에 조회해서 주문 번호별로 묶는다 (관리자 주문 목록·상세도 같이 쓴다)
    Map<Long, List<OrderItemDto>> itemsByOrder(List<Long> orderIds) {
        List<OrderItemEntity> items = orderIds.isEmpty() ? List.of()
                : orderItemRepository.findByOrderIdInOrderByOrderItemIdAsc(orderIds);
        ItemLookup lookup = lookUp(items);
        // groupingBy: 주문 번호가 같은 상품끼리 모은다. LinkedHashMap + toList로 조회 순서(orderItemId 순)를 유지
        return items.stream().collect(Collectors.groupingBy(
                OrderItemEntity::getOrderId, LinkedHashMap::new,
                Collectors.mapping(lookup::toDto, Collectors.toList())));
    }

    // 주문 상세. 없으면 404, 남의 주문이면 403
    public OrderDetailDto getOrder(Long memberId, Long orderId) {
        OrderEntity order = findMine(memberId, orderId);

        // 1) 주문 상품 + 사진·상품 링크 (주문 내역과 같은 코드)
        List<OrderItemEntity> items = orderItemRepository.findByOrderIdInOrderByOrderItemIdAsc(List.of(orderId));
        ItemLookup lookup = lookUp(items);

        // 2) 리뷰 버튼: 이미 쓴 리뷰 + 상품 삭제 여부
        Map<Long, ReviewEntity> reviews = items.isEmpty() ? Map.of()
                : reviewRepository.findByOrderItemIdIn(items.stream().map(OrderItemEntity::getOrderItemId).toList())
                        .stream().collect(Collectors.toMap(ReviewEntity::getOrderItemId, Function.identity()));
        Map<Long, ProductSaleStatus> productStatuses = productRepository
                .findAllById(lookup.productIds()).stream()
                .collect(Collectors.toMap(ProductEntity::getProductId, ProductEntity::getSaleStatus));
        boolean delivered = order.getOrderStatus() == OrderStatus.DELIVERED;

        List<OrderDetailDto.Item> itemDtos = items.stream().map(item -> {
            OrderItemDto base = lookup.toDto(item);
            ReviewEntity review = reviews.get(item.getOrderItemId());
            // 리뷰 작성 API(ReviewWriteService)와 같은 조건: 배송 완료 + 리뷰 없음 + 삭제되지 않은 상품
            boolean productAlive = base.productId() != null
                    && productStatuses.get(base.productId()) != ProductSaleStatus.DELETED;
            boolean reviewable = delivered && review == null && productAlive;
            return OrderDetailDto.Item.of(base, reviewable,
                    review == null ? null : review.getReviewId(),
                    review == null ? null : review.getRating());
        }).toList();

        // 3) 결제·상태 기록·취소 정보
        OrderDetailDto.Payment payment = paymentRepository.findByOrderId(orderId)
                .map(p -> new OrderDetailDto.Payment(p.getPaymentMethod(), p.getPaymentStatus(),
                        p.getPaymentAmount(), p.getPaidAt(), p.getCancelledAt()))
                .orElse(null);
        List<OrderStatusHistoryEntity> histories =
                orderStatusHistoryRepository.findByOrderIdOrderByChangedAtAscOrderStatusHistoryIdAsc(orderId);

        return new OrderDetailDto(
                order.getOrderId(),
                order.getCreatedAt(),
                order.getOrderStatus(),
                order.getTotalAmount(),
                order.getOrderStatus() == OrderStatus.ORDERED,
                itemDtos,
                new OrderDetailDto.Shipping(order.getRecipientName(), order.getRecipientPhone(),
                        order.getPostalCode(), order.getAddress(), order.getDetailAddress(), order.getDeliveryRequest()),
                payment,
                toCancel(order, histories),
                histories.stream().map(h -> new OrderDetailDto.History(
                        h.getBeforeStatus(), h.getAfterStatus(), h.getActorRole(), h.getChangedAt())).toList());
    }

    // 주문 취소 (F-ORD-05). 주문 완료(ORDERED)만, 주문 전체 취소
    // 주문 상태·재고·결제·기록을 한 트랜잭션으로: 중간에 하나라도 실패하면 전부 취소 전으로 되돌아간다
    @Transactional
    public OrderDetailDto cancel(Long memberId, Long orderId, OrderCancelRequest request) {
        // 1) 입력 검사 (DB 조회 전에)
        MemberCancelReason reason = parseCancelReason(request);
        String detail = cancelDetail(request.reasonDetail(), reason == MemberCancelReason.OTHER);

        // 2) 내 주문인지 (없으면 404, 남의 주문이면 403)
        OrderEntity order = findMine(memberId, orderId);
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);

        // 3) "지금 ORDERED일 때만" CANCELED로. 0줄이면 이미 취소됐거나 배송 준비가 시작된 것
        //    동시에 두 번 눌러도 여기서 한 요청만 1줄을 얻어서, 재고가 두 번 복구되지 않는다
        int changed = orderRepository.cancelIfStatusIn(orderId, List.of(OrderStatus.ORDERED), OrderStatus.CANCELED, now);
        if (changed == 0) {
            // 그 사이에 상태가 바뀌었을 수 있으니 DB에서 다시 읽어서 안내한다
            OrderStatus current = orderRepository.findById(orderId)
                    .map(OrderEntity::getOrderStatus).orElse(order.getOrderStatus());
            throw new BusinessException(ErrorCode.ORDER_NOT_CANCELABLE, "orderStatus", notCancelableMessage(current));
        }

        // 4) 재고 복구 + 품절 해제
        restoreStock(orderId, now);

        // 5) 결제 취소 (엔티티 값만 바꾸면 트랜잭션이 끝날 때 UPDATE가 나간다)
        paymentRepository.findByOrderId(orderId).ifPresent(payment -> payment.cancel(now));

        // 6) 상태 기록 한 줄: 누가(회원 본인), 무엇에서 무엇으로, 왜
        orderStatusHistoryRepository.save(OrderStatusHistoryEntity.of(orderId, memberId, MemberRole.USER,
                OrderStatus.ORDERED, OrderStatus.CANCELED, reason.name(), detail, now));

        // 7) 취소된 상세를 돌려준다 (화면이 다시 조회하지 않아도 되게)
        return getOrder(memberId, orderId);
    }

    // 주문 상품 수량만큼 옵션 재고를 되돌리고, 품절이던 옵션·상품을 판매중으로
    // 관리자 주문 취소(AdminOrderService)도 같이 쓴다
    void restoreStock(Long orderId, LocalDateTime now) {
        List<OrderItemEntity> items = orderItemRepository.findByOrderIdInOrderByOrderItemIdAsc(List.of(orderId));
        // 같은 옵션이 여러 줄이면 합친다. TreeMap = 옵션 번호 순서로 처리
        //   → 여러 주문이 동시에 같은 옵션들을 건드려도 항상 같은 순서로 잠가서 서로 기다리다 멈추는 일(데드락)을 줄인다
        Map<Long, Integer> quantityByOption = items.stream().collect(Collectors.groupingBy(
                OrderItemEntity::getProductOptionId, TreeMap::new, Collectors.summingInt(OrderItemEntity::getQuantity)));
        quantityByOption.forEach((optionId, quantity) -> productOptionRepository.restoreStock(
                optionId, quantity, ProductOptionStatus.SOLD_OUT, ProductOptionStatus.ON_SALE));

        // 사용 중인 옵션(enabled = 'Y')의 상품만 품절 해제 (삭제된 옵션 재고로 상품을 다시 열지 않는다)
        List<Long> productIds = productOptionRepository.findAllById(quantityByOption.keySet()).stream()
                .filter(option -> "Y".equals(option.getEnabled()))
                .map(ProductOptionEntity::getProductId).distinct().toList();
        if (!productIds.isEmpty()) {
            productRepository.lockAll(productIds);
            productRepository.reopenSoldOut(productIds, ProductSaleStatus.SOLD_OUT, ProductSaleStatus.ON_SALE,
                    ProductOptionStatus.ON_SALE, now);
        }
    }

    // 취소 사유 코드 검사. 없거나 목록에 없는 값이면 400
    private MemberCancelReason parseCancelReason(OrderCancelRequest request) {
        String code = request == null ? null : request.cancelReason();
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "cancelReason", "취소 사유를 골라 주세요.");
        }
        try {
            return MemberCancelReason.valueOf(code.strip().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "cancelReason",
                    "CHANGE_OF_MIND, ORDER_MISTAKE, REORDER, OTHER 중 하나여야 합니다.");
        }
    }

    // 직접 입력한 사유: 기타(OTHER)면 필수, 최대 500자(DB 컬럼 크기). 비어 있으면 null로 저장
    // required = 기타(OTHER) 사유를 골랐는지. 관리자 취소도 같이 쓴다
    static String cancelDetail(String reasonDetail, boolean required) {
        String detail = reasonDetail == null ? null : reasonDetail.strip();
        if (detail != null && detail.isEmpty()) {
            detail = null;
        }
        if (required && detail == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "reasonDetail", "기타 사유를 입력해 주세요.");
        }
        if (detail != null && detail.length() > MAX_REASON_DETAIL) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "reasonDetail",
                    "취소 사유는 " + MAX_REASON_DETAIL + "자까지 입력할 수 있습니다.");
        }
        return detail;
    }

    private String notCancelableMessage(OrderStatus current) {
        return switch (current) {
            case CANCELED -> "이미 취소된 주문입니다.";
            case PREPARING, SHIPPING -> "배송 준비가 시작되어 취소할 수 없습니다.";
            case DELIVERED -> "배송이 완료된 주문은 취소할 수 없습니다.";
            case ORDERED -> "주문 상태가 바뀌어 취소하지 못했습니다. 다시 시도해 주세요.";
        };
    }

    // 주문을 찾고 내 주문인지 확인. 없으면 404, 남의 주문이면 403
    private OrderEntity findMine(Long memberId, Long orderId) {
        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
        if (!order.getMemberId().equals(memberId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return order;
    }

    // 취소된 주문이면 마지막 "→ CANCELED" 기록에서 누가·왜 취소했는지 꺼낸다
    static OrderDetailDto.Cancel toCancel(OrderEntity order, List<OrderStatusHistoryEntity> histories) {
        if (order.getOrderStatus() != OrderStatus.CANCELED) {
            return null;
        }
        OrderStatusHistoryEntity canceled = histories.stream()
                .filter(h -> h.getAfterStatus() == OrderStatus.CANCELED)
                .reduce((first, second) -> second)
                .orElse(null);
        return new OrderDetailDto.Cancel(
                canceled == null ? null : canceled.getActorRole(),
                canceled == null ? null : canceled.getCancelReason(),
                canceled == null ? null : canceled.getReasonDetail(),
                order.getCancelledAt());
    }

    // "DELIVERED" 같은 문자열 → OrderStatus. 비었으면 전체(null), 없는 값이면 400
    static OrderStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return OrderStatus.valueOf(status.strip().toUpperCase());
        } catch (IllegalArgumentException e) {
            // valueOf가 던지는 예외(남의 예외)를 우리 오류(400)로 바꿔서 다시 던진다
            throw new BusinessException(ErrorCode.INVALID_INPUT, "status",
                    "ORDERED, PREPARING, SHIPPING, DELIVERED, CANCELED 중 하나여야 합니다.");
        }
    }

    // 주문 상품 → 화면용으로 바꿀 때 필요한 것: 옵션 → 상품 번호, 상품 → 대표 이미지
    // 종류별로 한 번씩만 조회해 둔다 (상품마다 조회하면 N+1)
    private ItemLookup lookUp(List<OrderItemEntity> items) {
        if (items.isEmpty()) {
            return new ItemLookup(List.of(), Map.of(), Map.of());
        }
        List<Long> optionIds = items.stream().map(OrderItemEntity::getProductOptionId).distinct().toList();
        Map<Long, Long> productIdByOption = productOptionRepository.findAllById(optionIds).stream()
                .collect(Collectors.toMap(ProductOptionEntity::getProductOptionId, ProductOptionEntity::getProductId));
        // 상품 번호는 주문 상품 순서대로 (HashMap 순서는 매번 달라질 수 있어서 옵션 목록 기준으로 꺼낸다)
        List<Long> productIds = optionIds.stream().map(productIdByOption::get)
                .filter(Objects::nonNull).distinct().toList();
        Map<Long, String> imageUrls = productService.findMainImageUrls(productIds);
        return new ItemLookup(productIds, productIdByOption, imageUrls);
    }

    // 조회해 둔 결과를 담아 두는 작은 묶음 (이 클래스 안에서만 사용)
    private record ItemLookup(List<Long> productIds, Map<Long, Long> productIdByOption, Map<Long, String> imageUrls) {

        OrderItemDto toDto(OrderItemEntity item) {
            Long productId = productIdByOption.get(item.getProductOptionId());
            return OrderItemDto.from(item, productId, productId == null ? null : imageUrls.get(productId));
        }
    }
}
