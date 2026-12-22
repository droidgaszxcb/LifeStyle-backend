package com.team.lifestyle.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OrderCancelRequest;
import com.team.lifestyle.dto.OrderCreateRequest;
import com.team.lifestyle.dto.OrderDetailDto;
import com.team.lifestyle.dto.OrderPreviewDto;
import com.team.lifestyle.dto.OrderPreviewRequest;
import com.team.lifestyle.dto.OrderSummaryDto;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.service.OrderCreateService;
import com.team.lifestyle.service.OrderService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 회원 전용 (SecurityConfig: /api/** 나머지는 USER·ADMIN). 내 주문만 보인다 (회원 번호는 세션에서)
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
@Tag(name = "주문", description = "주문서·결제·주문 조회·취소 API")
public class OrderController {

    private final OrderService orderService;
    private final OrderCreateService orderCreateService;

    @Operation(summary = "주문 내역",
            description = "내 주문을 최신순으로 페이지 조회. status = ORDERED / PREPARING / SHIPPING / DELIVERED / CANCELED (선택). "
                    + "상품명·옵션명·단가는 주문 당시 값. cancelable = 주문 완료(ORDERED)일 때만 true")
    @GetMapping
    public PageResponseDto<OrderSummaryDto> getOrders(
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "10") int size,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return orderService.getOrders(user.getMemberId(), status, page, size);
    }

    @Operation(summary = "주문 상세",
            description = "주문 결과 화면과 마이페이지 주문 상세가 같이 쓴다. 상품(주문 당시 이름·옵션·단가)·배송지·요청사항·결제 수단·상태 기록. "
                    + "배송 완료 상품은 reviewable(리뷰 쓰기) 또는 reviewId(리뷰 수정). 취소된 주문은 cancel에 사유. "
                    + "남의 주문 403, 없는 주문 404")
    @GetMapping("/{orderId}")
    public OrderDetailDto getOrder(@PathVariable("orderId") Long orderId,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return orderService.getOrder(user.getMemberId(), orderId);
    }

    @Operation(summary = "주문 취소",
            description = "주문 완료(ORDERED)만, 주문 전체 취소. cancelReason = CHANGE_OF_MIND / ORDER_MISTAKE / REORDER / OTHER "
                    + "(OTHER면 reasonDetail 필수, 500자까지). 재고 복구(품절이던 옵션·상품은 판매중으로), 결제 취소, 상태 기록을 한 번에. "
                    + "취소된 주문 상세를 돌려준다. 이미 취소·배송 준비 이후 409, 남의 주문 403, 없는 주문 404")
    @PostMapping("/{orderId}/cancel")
    public OrderDetailDto cancel(@PathVariable("orderId") Long orderId,
            @RequestBody(required = false) OrderCancelRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return orderService.cancel(user.getMemberId(), orderId, request);
    }

    @Operation(summary = "결제하기 (모의 결제)",
            description = "주문서에서 받은 requestId + path·items + 받는 분·연락처·주소·요청사항 + paymentMethod(CARD/BANK_TRANSFER/KAKAO_PAY/NAVER_PAY) "
                    + "+ saveAddress·setDefault(·addressName). 가격은 서버가 다시 계산. 재고 차감(0이 되면 옵션 품절, 살 옵션이 없으면 상품 품절), "
                    + "주문·주문 상품·결제·상태 기록 저장, CART면 산 항목을 장바구니에서 삭제를 한 번에. 201 + 주문 상세. "
                    + "같은 requestId·같은 내용이면 기존 주문을 그대로, 다른 내용이면 409 DUPLICATE_ORDER_REQUEST. 살 수 없는 상품·재고 부족 409. "
                    + "expectedTotalAmount(선택) = 주문서에서 본 totalAmount. 지금 총액과 다르면 주문하지 않고 409 PRICE_CHANGED")
    @PostMapping
    public ResponseEntity<OrderDetailDto> create(@RequestBody(required = false) OrderCreateRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return ResponseEntity.status(HttpStatus.CREATED).body(orderCreateService.create(user.getMemberId(), request));
    }

    @Operation(summary = "주문서 작성",
            description = "저장하지 않는다. path = CART(장바구니) / DIRECT(바로 구매), items = [{ optionId, quantity }]. "
                    + "서버가 지금 가격·판매 상태로 다시 계산하고(배송비 0원), 저장된 배송지와 결제 수단, 결제하기에 보낼 requestId를 준다. "
                    + "구매할 수 없는 상품이 있으면 orderable = false (상품마다 status). CART인데 장바구니에 없는 옵션이면 404")
    @PostMapping("/preview")
    public OrderPreviewDto preview(@RequestBody(required = false) OrderPreviewRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return orderCreateService.preview(user.getMemberId(), request);
    }
}
