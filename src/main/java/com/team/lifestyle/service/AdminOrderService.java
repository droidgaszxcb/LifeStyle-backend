package com.team.lifestyle.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.AdminOrderDetailDto;
import com.team.lifestyle.dto.AdminOrderHistoryDto;
import com.team.lifestyle.dto.AdminOrderStatusRequest;
import com.team.lifestyle.dto.AdminOrderSummaryDto;
import com.team.lifestyle.dto.AdminOrdererDto;
import com.team.lifestyle.dto.OrderCancelRequest;
import com.team.lifestyle.dto.OrderDetailDto;
import com.team.lifestyle.dto.OrderItemDto;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.entity.OrderEntity;
import com.team.lifestyle.entity.OrderStatusHistoryEntity;
import com.team.lifestyle.enums.AdminCancelReason;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.OrderStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.AdminOrderQueryRepository;
import com.team.lifestyle.repository.MemberRepository;
import com.team.lifestyle.repository.OrderRepository;
import com.team.lifestyle.repository.OrderStatusHistoryRepository;
import com.team.lifestyle.repository.PaymentRepository;

import lombok.RequiredArgsConstructor;

// 관리자 주문 관리: 목록·상세·상태 이력(F-ADM-10), 배송 상태 변경(F-ADM-11), 관리자 취소(F-ADM-12)
// /api/admin/** 는 SecurityConfig에서 ADMIN만 들어오게 막혀 있다. adminId는 로그인 세션에서 받는다
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminOrderService {

    private static final int MAX_KEYWORD = 100;
    // 관리자는 배송이 시작되기 전(주문 완료·배송 준비)까지 취소할 수 있다 (회원은 주문 완료만)
    private static final List<OrderStatus> ADMIN_CANCELABLE = List.of(OrderStatus.ORDERED, OrderStatus.PREPARING);
    private static final Map<OrderStatus, String> LABEL = Map.of(
            OrderStatus.ORDERED, "주문 완료",
            OrderStatus.PREPARING, "배송 준비",
            OrderStatus.SHIPPING, "배송 중",
            OrderStatus.DELIVERED, "배송 완료",
            OrderStatus.CANCELED, "취소");

    private final AdminOrderQueryRepository adminOrderQueryRepository;
    private final OrderRepository orderRepository;
    private final MemberRepository memberRepository;
    private final PaymentRepository paymentRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final OrderService orderService;

    // 주문 목록 (최신순). status·기간(from~to, 날짜만)·검색어(주문번호·주문자 닉네임·이름·이메일)·회원 번호 모두 선택
    public PageResponseDto<AdminOrderSummaryDto> getOrders(String status, String from, String to, String keyword,
            Long memberId, int page, int size) {
        // 1) 입력 검사 (DB 조회 전에)
        OrderStatus orderStatus = OrderService.parseStatus(status);
        LocalDate fromDate = parseDate("from", from);
        LocalDate toDate = parseDate("to", to);
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "from", "시작일이 종료일보다 늦습니다.");
        }
        String word = keyword == null || keyword.isBlank() ? null : keyword.strip();
        if (word != null && word.length() > MAX_KEYWORD) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "keyword", "검색어는 " + MAX_KEYWORD + "자까지 입력할 수 있습니다.");
        }
        PageRequest pageRequest = PageResponseDto.toPageRequest(page, size, Sort.unsorted());

        // 2) 검색. 종료일은 그날 하루 전체가 들어가도록 "다음 날 0시 미만"으로
        Page<OrderEntity> orders = adminOrderQueryRepository.search(orderStatus,
                fromDate == null ? null : fromDate.atStartOfDay(),
                toDate == null ? null : toDate.plusDays(1).atStartOfDay(),
                word, memberId, pageRequest);

        // 3) 이번 페이지 주문들의 상품·주문자를 한 번씩만 조회해서 붙인다 (주문마다 조회하면 N+1)
        List<Long> orderIds = orders.getContent().stream().map(OrderEntity::getOrderId).toList();
        Map<Long, List<OrderItemDto>> itemsByOrder = orderService.itemsByOrder(orderIds);
        Map<Long, AdminOrdererDto> orderers = orderers(orders.getContent().stream().map(OrderEntity::getMemberId).toList());

        return PageResponseDto.from(orders, order -> AdminOrderSummaryDto.of(order,
                itemsByOrder.getOrDefault(order.getOrderId(), List.of()), orderers.get(order.getMemberId())));
    }

    // 주문 상세. 관리자는 누구의 주문이든 볼 수 있다. 없으면 404
    public AdminOrderDetailDto getOrder(Long orderId) {
        OrderEntity order = find(orderId);
        List<OrderItemDto> items = orderService.itemsByOrder(List.of(orderId)).getOrDefault(orderId, List.of());
        AdminOrdererDto orderer = memberRepository.findById(order.getMemberId()).map(AdminOrdererDto::of).orElse(null);
        OrderDetailDto.Payment payment = paymentRepository.findByOrderId(orderId)
                .map(p -> new OrderDetailDto.Payment(p.getPaymentMethod(), p.getPaymentStatus(),
                        p.getPaymentAmount(), p.getPaidAt(), p.getCancelledAt()))
                .orElse(null);
        List<OrderStatusHistoryEntity> histories =
                orderStatusHistoryRepository.findByOrderIdOrderByChangedAtAscOrderStatusHistoryIdAsc(orderId);
        OrderStatus status = order.getOrderStatus();

        return new AdminOrderDetailDto(
                order.getOrderId(),
                order.getCreatedAt(),
                status,
                order.getTotalAmount(),
                status.next(),
                ADMIN_CANCELABLE.contains(status),
                orderer,
                items,
                new OrderDetailDto.Shipping(order.getRecipientName(), order.getRecipientPhone(),
                        order.getPostalCode(), order.getAddress(), order.getDetailAddress(), order.getDeliveryRequest()),
                payment,
                OrderService.toCancel(order, histories));
    }

    // 주문 상태 이력 (최신순). 처리한 사람의 닉네임과 취소 사유까지
    public List<AdminOrderHistoryDto> getHistory(Long orderId) {
        find(orderId);
        List<OrderStatusHistoryEntity> histories =
                orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDescOrderStatusHistoryIdDesc(orderId);
        Map<Long, String> nicknames = memberRepository.findAllById(histories.stream()
                        .map(OrderStatusHistoryEntity::getActorId).filter(Objects::nonNull).distinct().toList())
                .stream()
                .filter(member -> member.getNickname() != null)
                .collect(Collectors.toMap(MemberEntity::getMemberId, MemberEntity::getNickname));

        return histories.stream().map(h -> new AdminOrderHistoryDto(
                h.getOrderStatusHistoryId(), h.getBeforeStatus(), h.getAfterStatus(), h.getActorId(), h.getActorRole(),
                h.getActorId() == null ? null : nicknames.get(h.getActorId()),
                h.getCancelReason(), h.getReasonDetail(), h.getChangedAt())).toList();
    }

    // 배송 상태 변경 (F-ADM-11). 주문 완료 → 배송 준비 → 배송 중 → 배송 완료, 한 칸씩만
    @Transactional
    public AdminOrderDetailDto changeStatus(Long adminId, Long orderId, AdminOrderStatusRequest request) {
        // 1) 입력 검사
        OrderStatus target = parseTarget(request);

        // 2) 지금 상태의 바로 다음 단계인지 (건너뛰기·되돌리기·취소된 주문·배송 완료 → 409)
        OrderEntity order = find(orderId);
        OrderStatus current = order.getOrderStatus();
        if (current.next() != target) {
            throw new BusinessException(ErrorCode.ORDER_STATUS_NOT_CHANGEABLE, "orderStatus",
                    notChangeableMessage(current, target));
        }

        // 3) "지금 상태가 current일 때만" 바꾼다. 0줄이면 그 사이 다른 요청이 먼저 바꾼 것
        //    (두 번 클릭, 관리자 두 명, 회원이 그 순간 취소)
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        if (orderRepository.changeStatusIf(orderId, current, target) == 0) {
            OrderStatus latest = orderRepository.findById(orderId).map(OrderEntity::getOrderStatus).orElse(current);
            throw new BusinessException(ErrorCode.ORDER_STATUS_NOT_CHANGEABLE, "orderStatus",
                    notChangeableMessage(latest, target));
        }

        // 4) 상태 기록: 처리한 관리자
        orderStatusHistoryRepository.save(OrderStatusHistoryEntity.of(orderId, adminId, MemberRole.ADMIN,
                current, target, null, null, now));
        return getOrder(orderId);
    }

    // 관리자 주문 취소 (F-ADM-12). 주문 완료·배송 준비만. 재고 복구·결제 취소·상태 기록은 회원 취소와 같다
    @Transactional
    public AdminOrderDetailDto cancel(Long adminId, Long orderId, OrderCancelRequest request) {
        // 1) 입력 검사 (DB 조회 전에)
        AdminCancelReason reason = parseCancelReason(request);
        String detail = OrderService.cancelDetail(request.reasonDetail(), reason == AdminCancelReason.OTHER);

        // 2) 취소할 수 있는 상태인지
        OrderEntity order = find(orderId);
        OrderStatus before = order.getOrderStatus();
        if (!ADMIN_CANCELABLE.contains(before)) {
            throw new BusinessException(ErrorCode.ORDER_STATUS_NOT_CHANGEABLE, "orderStatus", notCancelableMessage(before));
        }

        // 3) "지금 상태가 before일 때만" CANCELED로. 이력에 정확한 이전 상태를 남기려고 한 상태로만 건다
        //    0줄이면 그 사이 배송이 시작됐거나 이미 취소된 것 → 재고를 두 번 되돌리지 않는다
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        if (orderRepository.cancelIfStatusIn(orderId, List.of(before), OrderStatus.CANCELED, now) == 0) {
            OrderStatus latest = orderRepository.findById(orderId).map(OrderEntity::getOrderStatus).orElse(before);
            throw new BusinessException(ErrorCode.ORDER_STATUS_NOT_CHANGEABLE, "orderStatus", notCancelableMessage(latest));
        }

        // 4) 재고 복구 + 품절 해제, 결제 취소, 상태 기록 (회원 취소와 같은 코드)
        orderService.restoreStock(orderId, now);
        paymentRepository.findByOrderId(orderId).ifPresent(payment -> payment.cancel(now));
        orderStatusHistoryRepository.save(OrderStatusHistoryEntity.of(orderId, adminId, MemberRole.ADMIN,
                before, OrderStatus.CANCELED, reason.name(), detail, now));
        return getOrder(orderId);
    }

    private OrderEntity find(Long orderId) {
        return orderRepository.findById(orderId).orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
    }

    // 회원 번호 → 주문자 정보 (한 번에 조회)
    private Map<Long, AdminOrdererDto> orderers(List<Long> memberIds) {
        if (memberIds.isEmpty()) {
            return Map.of();
        }
        return memberRepository.findAllById(memberIds.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(MemberEntity::getMemberId, AdminOrdererDto::of, (a, b) -> a));
    }

    // "2026-12-01" → LocalDate. 비었으면 조건 없음(null)
    // 연도는 1~9999만 (LocalDate는 +999999999년도 읽지만 DB가 저장·비교하지 못한다). 통계(AdminDashboardService)도 같이 쓴다
    static LocalDate parseDate(String field, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value.strip());
            if (date.getYear() < 1 || date.getYear() > 9999) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, field, "날짜를 확인해 주세요.");
            }
            return date;
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, field, "날짜는 2026-12-01 형식으로 입력해 주세요.");
        }
    }

    // 바꿀 상태. CANCELED는 사유·재고 복구가 필요해서 취소 API로 (ORDERED는 아래에서 "되돌리기" 409)
    private OrderStatus parseTarget(AdminOrderStatusRequest request) {
        String value = request == null ? null : request.orderStatus();
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "orderStatus", "바꿀 상태를 보내 주세요.");
        }
        OrderStatus target = OrderService.parseStatus(value);
        if (target == OrderStatus.CANCELED) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "orderStatus", "취소는 주문 취소로 해 주세요.");
        }
        return target;
    }

    private AdminCancelReason parseCancelReason(OrderCancelRequest request) {
        String code = request == null ? null : request.cancelReason();
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "cancelReason", "취소 사유를 골라 주세요.");
        }
        try {
            return AdminCancelReason.valueOf(code.strip().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "cancelReason",
                    "OUT_OF_STOCK, PRODUCT_ERROR, CUSTOMER_REQUEST, OTHER 중 하나여야 합니다.");
        }
    }

    // 왜 못 바꾸는지 화면에 그대로 보여 줄 문장
    private String notChangeableMessage(OrderStatus current, OrderStatus target) {
        if (current == OrderStatus.CANCELED) {
            return "취소된 주문은 상태를 바꿀 수 없습니다.";
        }
        if (current == OrderStatus.DELIVERED) {
            return "배송이 완료된 주문입니다.";
        }
        if (current == target) {
            return "이미 '" + LABEL.get(current) + "' 상태입니다.";
        }
        if (target.ordinal() < current.ordinal()) {
            return "이전 단계로 되돌릴 수 없습니다. 지금은 '" + LABEL.get(current) + "' 상태입니다.";
        }
        return "단계를 건너뛸 수 없습니다. 다음 단계는 '" + LABEL.get(current.next()) + "'입니다.";
    }

    private String notCancelableMessage(OrderStatus current) {
        return switch (current) {
            case CANCELED -> "이미 취소된 주문입니다.";
            case SHIPPING -> "배송이 시작된 주문은 취소할 수 없습니다.";
            case DELIVERED -> "배송이 완료된 주문은 취소할 수 없습니다.";
            case ORDERED, PREPARING -> "주문 상태가 바뀌어 취소하지 못했습니다. 다시 시도해 주세요.";
        };
    }
}
