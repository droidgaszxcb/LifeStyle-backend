package com.team.lifestyle.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.dto.WishlistItemDto;
import com.team.lifestyle.service.WishlistService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 회원 전용 (SecurityConfig: /api/** 나머지는 USER·ADMIN). 비로그인 401, 소셜만 가입(GUEST) 403
@RestController
@RequestMapping("/api/wishlist")
@RequiredArgsConstructor
@Tag(name = "찜", description = "찜 등록·해제·목록 API")
public class WishlistController {

    private final WishlistService wishlistService;

    @Operation(summary = "찜 목록",
            description = "내가 찜한 상품을 최신순으로 페이지 조회. 삭제된 상품은 제외, "
                    + "판매 중지·품절 상품은 saleStatus(STOPPED·SOLD_OUT)로 표시. 카드마다 태그 이름 tags")
    @GetMapping
    public PageResponseDto<WishlistItemDto> getWishlist(
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return wishlistService.getWishlist(user.getMemberId(), page, size);
    }

    @Operation(summary = "찜 등록",
            description = "이미 찜한 상품이면 그대로 성공(204). 없거나 삭제된 상품은 404 PRODUCT_NOT_FOUND")
    @PostMapping("/{productId}")
    public ResponseEntity<Void> add(@PathVariable("productId") Long productId,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        wishlistService.add(user.getMemberId(), productId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "찜 해제", description = "찜하지 않은 상품이어도 그대로 성공(204)")
    @DeleteMapping("/{productId}")
    public ResponseEntity<Void> remove(@PathVariable("productId") Long productId,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        wishlistService.remove(user.getMemberId(), productId);
        return ResponseEntity.noContent().build();
    }
}
