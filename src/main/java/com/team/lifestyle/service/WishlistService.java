package com.team.lifestyle.service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.dto.ProductListDto;
import com.team.lifestyle.dto.WishlistItemDto;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.WishlistEntity;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.ProductQueryRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.repository.WishlistRepository;

import lombok.RequiredArgsConstructor;

// 찜 등록·해제·목록 (명세 F-WIS-01~03). memberId는 항상 로그인 세션에서 받는다
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WishlistService {

    private final WishlistRepository wishlistRepository;
    private final ProductRepository productRepository;
    private final ProductQueryRepository productQueryRepository;
    private final ProductService productService;

    // 찜 등록. 이미 찜했으면 그대로 성공 (명세: 고유키로 중복 방지)
    // 삭제된 상품은 404. 판매 중지·품절 상품은 찜할 수 있다 (상세 화면이 보이는 상품)
    @Transactional
    public void add(Long memberId, Long productId) {
        productRepository.findById(productId)
                .filter(product -> product.getSaleStatus() != ProductSaleStatus.DELETED)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        wishlistRepository.insertIfAbsent(memberId, productId, LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
    }

    // 찜 해제. 찜하지 않았거나 삭제된 상품이어도 그대로 성공 (결과가 "찜 안 한 상태"로 같으므로)
    @Transactional
    public void remove(Long memberId, Long productId) {
        wishlistRepository.deleteByMemberIdAndProductId(memberId, productId);
    }

    // 내 찜 목록 (최신순, 페이지). 삭제된 상품은 빼고, 판매 중지·품절은 saleStatus로 표시
    public PageResponseDto<WishlistItemDto> getWishlist(Long memberId, int page, int size) {
        PageRequest pageRequest = PageResponseDto.toPageRequest(page, size, Sort.unsorted());
        Page<WishlistEntity> wishes = wishlistRepository.findVisibleByMemberId(
                memberId, ProductSaleStatus.DELETED, pageRequest);

        List<Long> productIds = wishes.getContent().stream().map(WishlistEntity::getProductId).toList();
        List<ProductEntity> products = productQueryRepository.findAllWithBrand(productIds);
        Map<Long, ProductEntity> productById = products.stream()
                .collect(Collectors.toMap(ProductEntity::getProductId, Function.identity()));
        // 카드(대표 이미지·평점·찜 여부)는 상품 목록과 같은 방법으로 만든다
        Map<Long, ProductListDto> cardById = productService.toCards(products, memberId).stream()
                .collect(Collectors.toMap(ProductListDto::getProductId, Function.identity()));

        return PageResponseDto.from(wishes, wish -> new WishlistItemDto(
                cardById.get(wish.getProductId()),
                productById.get(wish.getProductId()).getSaleStatus(),
                wish.getCreatedAt()));
    }
}
