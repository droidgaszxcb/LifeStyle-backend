package com.team.lifestyle.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.MainDto;
import com.team.lifestyle.repository.ProductQueryRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class MainService {

    // 신상품·인기 상품 각각 보여 줄 개수 (한 줄 4개 × 2줄)
    private static final int PRODUCT_COUNT = 8;

    private final CategoryService categoryService;
    private final ProductService productService;
    private final ProductQueryRepository productQueryRepository;

    @Transactional(readOnly = true)
    // loginMemberId: 로그인한 회원 번호 (비로그인이면 null). 카드에 찜 여부 표시용
    public MainDto getMain(Long loginMemberId) {
        return new MainDto(
                // 카테고리 바로가기: 카테고리 조회 API와 같은 트리 ("전체" 제외)
                categoryService.getCategoryTree(),
                productService.toCards(
                        productQueryRepository.findNewProducts(ProductService.VISIBLE_STATUSES, PRODUCT_COUNT),
                        loginMemberId),
                productService.toCards(
                        productQueryRepository.findPopularProducts(ProductService.VISIBLE_STATUSES, PRODUCT_COUNT),
                        loginMemberId));
    }
}
