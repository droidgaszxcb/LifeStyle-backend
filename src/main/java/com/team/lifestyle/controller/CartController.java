package com.team.lifestyle.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.CartAddRequest;
import com.team.lifestyle.dto.CartDto;
import com.team.lifestyle.dto.CartItemDto;
import com.team.lifestyle.dto.CartQuantityRequest;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.service.CartService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 회원 전용 (SecurityConfig: /api/** 나머지는 USER·ADMIN). 비로그인 401, 소셜만 가입(GUEST) 403
@RestController
@RequestMapping("/api/cart")
@RequiredArgsConstructor
@Tag(name = "장바구니", description = "장바구니 담기·조회·수량 변경·삭제 API")
public class CartController {

    private final CartService cartService;

    @Operation(summary = "장바구니 조회",
            description = "최근 담은 순. 단가 = 지금 기본 가격 + 옵션 추가 금액. status = AVAILABLE / NOT_ENOUGH_STOCK / "
                    + "SOLD_OUT / STOPPED / DELETED, purchasable = 지금 살 수 있는지. totalQuantity = 담긴 수량 합(헤더 배지)")
    @GetMapping
    public CartDto getCart(@Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return cartService.getCart(user.getMemberId());
    }

    @Operation(summary = "장바구니 담기",
            description = "{ optionId, quantity(1~99) }. 같은 옵션이 있으면 수량을 합친다(합쳐서 99개·재고까지). "
                    + "품절·판매 중지·삭제된 옵션은 409 NOT_PURCHASABLE, 재고 초과는 409 OUT_OF_STOCK, 없는 옵션은 404")
    @PostMapping("/items")
    public ResponseEntity<CartItemDto> add(@RequestBody CartAddRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return ResponseEntity.status(HttpStatus.CREATED).body(cartService.add(user.getMemberId(), request));
    }

    @Operation(summary = "수량 변경",
            description = "{ quantity(1~99) }. 판매 상태·재고를 다시 확인. 남의 항목 403, 없는 항목 404")
    @PatchMapping("/items/{cartItemId}")
    public CartItemDto changeQuantity(@PathVariable("cartItemId") Long cartItemId,
            @RequestBody CartQuantityRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return cartService.changeQuantity(user.getMemberId(), cartItemId, request);
    }

    @Operation(summary = "항목 삭제", description = "?ids=1,2,3 여러 개 한 번에(최대 100). 내 항목만 지운다. 204")
    @DeleteMapping("/items")
    public ResponseEntity<Void> delete(@RequestParam(name = "ids") List<Long> ids,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        cartService.delete(user.getMemberId(), ids);
        return ResponseEntity.noContent().build();
    }
}
