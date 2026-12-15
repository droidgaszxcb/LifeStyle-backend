package com.team.lifestyle.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.AdminProductCreatedDto;
import com.team.lifestyle.dto.AdminProductRequest;
import com.team.lifestyle.entity.FurnitureSpecEntity;
import com.team.lifestyle.entity.MeasureEntity;
import com.team.lifestyle.entity.ProductColorEntity;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductMaterialEntity;
import com.team.lifestyle.entity.ProductOptionEntity;
import com.team.lifestyle.entity.ProductTagEntity;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.repository.FurnitureSpecRepository;
import com.team.lifestyle.repository.MeasureRepository;
import com.team.lifestyle.repository.ProductColorRepository;
import com.team.lifestyle.repository.ProductMaterialRepository;
import com.team.lifestyle.repository.ProductOptionRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.repository.ProductTagRepository;

import lombok.RequiredArgsConstructor;

// 관리자 상품 등록 (명세 F-ADM-03)
@Service
@RequiredArgsConstructor
public class AdminProductWriteService {

    private final AdminProductFormChecker formChecker;
    private final ProductRepository productRepository;
    private final ProductColorRepository productColorRepository;
    private final ProductOptionRepository productOptionRepository;
    private final FurnitureSpecRepository furnitureSpecRepository;
    private final MeasureRepository measureRepository;
    private final ProductMaterialRepository productMaterialRepository;
    private final ProductTagRepository productTagRepository;
    private final VectorSyncMarker vectorSyncMarker;

    // 여러 테이블에 나눠 저장하지만 트랜잭션은 하나: 중간에 실패하면 전부 취소된다 (옵션 없는 상품이 남지 않는다)
    @Transactional
    public AdminProductCreatedDto create(AdminProductRequest request) {
        AdminProductForm form = formChecker.check(request);
        LocalDateTime now = LocalDateTime.now();

        // 1) 상품. 재고가 있는 옵션이 하나도 없으면 품절로 시작한다 (재고를 채우면 자동으로 판매중)
        boolean inStock = form.options().stream().anyMatch(option -> option.stock() > 0);
        ProductSaleStatus saleStatus = inStock ? ProductSaleStatus.ON_SALE : ProductSaleStatus.SOLD_OUT;
        Long productId = productRepository.save(ProductEntity.create(form.categoryId(), form.brand(), form.productName(),
                form.description(), form.basePrice(), saleStatus, now)).getProductId();

        // 2) 색상 → 옵션 순서. 옵션이 색상 번호를 쓰기 때문
        List<ProductColorEntity> colors = productColorRepository.saveAll(
                form.colors().stream().map(name -> ProductColorEntity.create(productId, name)).toList());
        Map<String, Long> colorIds = colors.stream()
                .collect(Collectors.toMap(ProductColorEntity::getColorName, ProductColorEntity::getProductColorId));
        List<AdminProductCreatedDto.Option> options = form.options().stream()
                .map(option -> saveOption(productId, option, colorIds)).toList();

        // 3) 소재·태그·실측
        productMaterialRepository.saveAll(form.materials().stream()
                .map(m -> ProductMaterialEntity.create(productId, m.materialId(), m.ratio())).toList());
        productTagRepository.saveAll(form.tagIds().stream()
                .map(tagId -> ProductTagEntity.create(productId, tagId)).toList());
        measureRepository.saveAll(form.measures().stream()
                .map(m -> MeasureEntity.create(productId, m.sizeId(), m.measureCode(), m.measureValue())).toList());

        // 4) AI 검색에 넣을 차례라고 표시만 한다 (실제 임베딩은 벡터 동기화 기능이 나중에 처리)
        vectorSyncMarker.markCreated(productId, now);

        return new AdminProductCreatedDto(productId, saleStatus,
                colors.stream().map(c -> new AdminProductCreatedDto.Color(c.getProductColorId(), c.getColorName())).toList(),
                options);
    }

    private AdminProductCreatedDto.Option saveOption(Long productId, AdminProductForm.Option option, Map<String, Long> colorIds) {
        Long colorId = option.color() == null ? null : colorIds.get(option.color());
        Long optionId = productOptionRepository.save(ProductOptionEntity.create(productId, colorId, option.sizeId(),
                option.optionName(), option.priceAdjustment(), option.stock())).getProductOptionId();
        if (option.spec() != null) {
            furnitureSpecRepository.save(FurnitureSpecEntity.create(optionId, option.spec().widthMm(),
                    option.spec().depthMm(), option.spec().heightMm()));
        }
        return new AdminProductCreatedDto.Option(optionId, option.optionName());
    }
}
