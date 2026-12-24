package com.team.lifestyle.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.AdminOrderDetailDto;
import com.team.lifestyle.dto.AdminOrderHistoryDto;
import com.team.lifestyle.dto.AdminOrderStatusRequest;
import com.team.lifestyle.dto.AdminOrderSummaryDto;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OrderCancelRequest;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.service.AdminOrderService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 관리자 주문 관리. /api/admin/** 는 SecurityConfig에서 ADMIN만 (아니면 403, 비로그인 401)
@RestController
@RequestMapping("/api/admin/orders")
@RequiredArgsConstructor
@Tag(name = "관리자 - 주문", description = "주문 목록·상세·상태 이력, 배송 상태 변경, 관리자 취소 (ADMIN만)")
public class AdminOrderController {

    private final AdminOrderService adminOrderService;

    @Operation(summary = "주문 목록",
            description = "전체 회원의 주문을 최신순으로. status = ORDERED / PREPARING / SHIPPING / DELIVERED / CANCELED, "
                    + "from·to = 주문일(2026-12-01, 종료일 포함), keyword = 주문번호 또는 주문자 닉네임·이름·이메일 일부, memberId = 한 회원의 주문만(회원 상세 화면). 모두 선택")
    @GetMapping
    public PageResponseDto<AdminOrderSummaryDto> getOrders(
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "from", required = false) String from,
            @RequestParam(name = "to", required = false) String to,
            @RequestParam(name = "keyword", required = false) String keyword,
            @RequestParam(name = "memberId", required = false) Long memberId,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return adminOrderService.getOrders(status, from, to, keyword, memberId, page, size);
    }

    @Operation(summary = "주문 상세",
            description = "주문자·상품·배송지·결제·취소 정보. nextStatus = 다음 단계 버튼(배송 완료·취소면 null), "
                    + "cancelable = 주문 완료·배송 준비일 때 true. 없는 주문 404")
    @GetMapping("/{orderId}")
    public AdminOrderDetailDto getOrder(@PathVariable("orderId") Long orderId) {
        return adminOrderService.getOrder(orderId);
    }

    @Operation(summary = "주문 상태 이력",
            description = "최신순. 이전·이후 상태, 처리자(actorId·actorRole·actorNickname), 취소 사유. 없는 주문 404")
    @GetMapping("/{orderId}/history")
    public List<AdminOrderHistoryDto> getHistory(@PathVariable("orderId") Long orderId) {
        return adminOrderService.getHistory(orderId);
    }

    @Operation(summary = "배송 상태 변경",
            description = "{ orderStatus } = 지금 상태의 바로 다음 단계 (ORDERED → PREPARING → SHIPPING → DELIVERED). "
                    + "건너뛰기·되돌리기·같은 상태(두 번 클릭)·취소된 주문·배송 완료는 409. 바뀐 주문 상세를 돌려준다")
    @PatchMapping("/{orderId}/status")
    public AdminOrderDetailDto changeStatus(@PathVariable("orderId") Long orderId,
            @RequestBody(required = false) AdminOrderStatusRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return adminOrderService.changeStatus(user.getMemberId(), orderId, request);
    }

    @Operation(summary = "관리자 주문 취소",
            description = "주문 완료·배송 준비만. cancelReason = OUT_OF_STOCK / PRODUCT_ERROR / CUSTOMER_REQUEST / OTHER "
                    + "(OTHER면 reasonDetail 필수, 500자까지). 재고 복구·결제 취소·상태 기록을 한 번에. 배송 중 이후·이미 취소 409")
    @PostMapping("/{orderId}/cancel")
    public AdminOrderDetailDto cancel(@PathVariable("orderId") Long orderId,
            @RequestBody(required = false) OrderCancelRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return adminOrderService.cancel(user.getMemberId(), orderId, request);
    }
}
