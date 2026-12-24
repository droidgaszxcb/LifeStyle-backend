package com.team.lifestyle.controller;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.dto.ProductDetailDto;
import com.team.lifestyle.dto.ProductListDto;
import com.team.lifestyle.dto.ProductSearchCondition;
import com.team.lifestyle.service.ProductDetailService;
import com.team.lifestyle.service.ProductService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
@Tag(name = "상품", description = "카테고리·상품 조회 API")
public class ProductController {

    private final ProductService productService;
    private final ProductDetailService productDetailService;

    @Operation(summary = "상품 목록·검색·필터",
            description = "판매 중·품절 상품을 페이지로 조회. 모든 조건은 선택. "
                    + "categoryId(하위 카테고리 포함), keyword(상품명·브랜드·태그·카테고리. 띄어쓰기로 여러 단어면 모두 맞는 상품, #은 무시), "
                    + "brandId·color·sizeId·materialId(여러 개 가능, 예: color=블랙&color=화이트. 같은 조건끼리는 또는, 다른 조건끼리는 그리고), "
                    + "minPrice·maxPrice, 가구 치수 mm(minWidth~maxHeight). sort = latest(기본) / priceAsc / priceDesc / rating. "
                    + "로그인 상태이면 카드에 찜 여부(wished) 포함. 카드마다 태그 이름 tags(사용 중지 태그 제외, 없으면 [])")
    @GetMapping
    public PageResponseDto<ProductListDto> getProducts(@ParameterObject @ModelAttribute ProductSearchCondition condition,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return productService.getProducts(condition, user == null ? null : user.getMemberId());
    }

    @Operation(summary = "상품 상세",
            description = "옵션(가격·재고·선택 가능 여부)·색상·사이즈별 실측표·소재·이미지·분류별 태그·평점. "
                    + "삭제된 옵션은 제외. 로그인 상태이면 찜 여부(wished) 포함. 없거나 삭제된 상품은 404 PRODUCT_NOT_FOUND")
    @GetMapping("/{productId}")
    public ProductDetailDto getProduct(
            @PathVariable("productId") Long productId,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        // 비로그인이거나, 소셜 로그인만 하고 가입 전(GUEST)이면 회원 번호가 없다
        Long memberId = user == null ? null : user.getMemberId();
        return productDetailService.getProduct(productId, memberId);
    }
}
