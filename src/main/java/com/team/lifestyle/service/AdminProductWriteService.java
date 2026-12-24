package com.team.lifestyle.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.AdminProductRequest;
import com.team.lifestyle.dto.AdminProductSavedDto;
import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;
import com.team.lifestyle.entity.FurnitureSpecEntity;
import com.team.lifestyle.entity.MeasureEntity;
import com.team.lifestyle.entity.ProductColorEntity;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductImageEntity;
import com.team.lifestyle.entity.ProductMaterialEntity;
import com.team.lifestyle.entity.ProductOptionEntity;
import com.team.lifestyle.entity.ProductTagEntity;
import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.CategoryRepository;
import com.team.lifestyle.repository.FurnitureSpecRepository;
import com.team.lifestyle.repository.MeasureRepository;
import com.team.lifestyle.repository.ProductColorRepository;
import com.team.lifestyle.repository.ProductImageRepository;
import com.team.lifestyle.repository.ProductMaterialRepository;
import com.team.lifestyle.repository.ProductOptionRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.repository.ProductTagRepository;

import lombok.RequiredArgsConstructor;

// 관리자 상품 등록 (명세 F-ADM-03)·수정 (F-ADM-05)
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
    private final ProductImageRepository productImageRepository;
    private final CategoryRepository categoryRepository;
    private final VectorSyncMarker vectorSyncMarker;

    // ── 등록 ──

    // 여러 테이블에 나눠 저장하지만 트랜잭션은 하나: 중간에 실패하면 전부 취소된다 (옵션 없는 상품이 남지 않는다)
    @Transactional
    public AdminProductSavedDto create(AdminProductRequest request) {
        AdminProductForm form = formChecker.check(request, false);
        LocalDateTime now = LocalDateTime.now();

        // 1) 상품. 살 수 있는 옵션(판매 + 재고 있음)이 하나도 없으면 품절로 시작한다 (재고를 채우면 자동으로 판매중)
        boolean purchasable = form.options().stream()
                .anyMatch(o -> o.status() != ProductOptionStatus.STOPPED && o.stock() > 0);
        ProductSaleStatus saleStatus = purchasable ? ProductSaleStatus.ON_SALE : ProductSaleStatus.SOLD_OUT;
        Long productId = productRepository.save(ProductEntity.create(form.categoryId(), form.brand(), form.productName(),
                form.description(), form.basePrice(), saleStatus, now)).getProductId();

        // 2) 색상 → 옵션 순서. 옵션이 색상 번호를 쓰기 때문
        List<ProductColorEntity> colors = productColorRepository.saveAll(
                form.colors().stream().map(name -> ProductColorEntity.create(productId, name)).toList());
        Map<String, Long> colorIds = colors.stream()
                .collect(Collectors.toMap(ProductColorEntity::getColorName, ProductColorEntity::getProductColorId));
        List<ProductOptionEntity> options = new ArrayList<>();
        for (AdminProductForm.Option o : form.options()) {
            ProductOptionEntity option = productOptionRepository.save(ProductOptionEntity.create(productId,
                    colorId(o, colorIds), o.sizeId(), o.optionName(), o.priceAdjustment(), o.stock(), o.status()));
            saveSpec(option.getProductOptionId(), o.spec(), Map.of());
            options.add(option);
        }

        // 3) 소재·태그·실측
        productMaterialRepository.saveAll(form.materials().stream()
                .map(m -> ProductMaterialEntity.create(productId, m.materialId(), m.ratio())).toList());
        productTagRepository.saveAll(form.tagIds().stream()
                .map(tagId -> ProductTagEntity.create(productId, tagId)).toList());
        measureRepository.saveAll(form.measures().stream()
                .map(m -> MeasureEntity.create(productId, m.sizeId(), m.measureCode(), m.measureValue())).toList());

        // 4) AI 검색에 넣을 차례라고 표시만 한다 (실제 임베딩은 벡터 동기화 기능이 나중에 처리)
        vectorSyncMarker.markCreated(productId, now);
        return saved(productId, saleStatus, colors, options);
    }

    // ── 수정 ──

    // 등록과 같은 모양을 받아 지금 상품을 그 모양으로 맞춘다
    //   색상·소재·태그·실측: 보낸 목록으로 전체 교체 (실측은 안 보내면 그대로)
    //   옵션: optionId가 있으면 그 옵션을 고치고, 없으면 새로 만든다. 빠진 옵션은 enabled='N' (주문·장바구니 기록 보존)
    //   판매 상태: 살 수 있는 옵션이 "있음 → 없음"이면 품절, "없음 → 있음"이면 품절 해제 (재고 수정과 같은 규칙)
    @Transactional
    public AdminProductSavedDto update(Long productId, AdminProductRequest request) {
        AdminProductForm form = formChecker.check(request, true);

        // 1) 잠그는 순서는 항상 옵션 → 상품 (결제·재고 수정·판매 상태 변경과 같은 순서). 없거나 삭제된 상품 404
        List<ProductOptionEntity> enabledOptions = productOptionRepository.findAllForUpdate(productId);
        ProductEntity product = productRepository.findForUpdate(productId)
                .filter(p -> p.getSaleStatus() != ProductSaleStatus.DELETED)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        Long groupId = categoryRepository.findById(product.getCategoryId())
                .map(category -> category.getParentCategoryId()).orElse(null);
        if (!Objects.equals(groupId, form.groupId())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "categoryId", "의류와 가구 사이로는 카테고리를 바꿀 수 없습니다.");
        }

        List<ProductOptionEntity> allOptions = productOptionRepository.findByProductIdOrderByProductOptionIdAsc(productId);
        List<ProductColorEntity> colors = productColorRepository.findByProductIdOrderByProductColorIdAsc(productId);
        List<ProductImageEntity> images = productImageRepository.findByProductIdOrderBySortOrderAscProductImageIdAsc(productId);
        Map<Long, String> colorNames = colors.stream()
                .collect(Collectors.toMap(ProductColorEntity::getProductColorId, ProductColorEntity::getColorName));

        // 2) 옵션 짝 맞추기 (아직 아무것도 바꾸지 않는다). 틀린 곳은 모아서 400
        OptionPlan plan = planOptions(form, enabledOptions, allOptions, colorNames, images);
        List<ProductColorEntity> removedColors = colors.stream()
                .filter(color -> !form.colors().contains(color.getColorName())).toList();
        for (ProductColorEntity color : removedColors) {
            if (images.stream().anyMatch(image -> color.getProductColorId().equals(image.getProductColorId()))) {
                plan.errors().add(new FieldErrorDto("colors", "'" + color.getColorName()
                        + "' 색상에 올린 사진이 있습니다. 사진을 먼저 삭제한 뒤 색상을 빼 주세요."));
            }
        }
        if (!plan.errors().isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, plan.errors());
        }

        // 3) 바꾸기 전 모습 (판매 상태·벡터 동기화 판단용)
        boolean wasPurchasable = enabledOptions.stream().anyMatch(ProductOptionEntity::isPurchasable);
        // 사용 중지된 태그는 수정 화면에 나오지 않아 본문에도 없다. 관리자가 뺀 것이 아니므로 비교·삭제에서 제외한다
        Set<Long> disabledTagIds = productTagRepository.findDisabledTagIds(productId);
        boolean searchTextChanged = searchTextChanged(product, form, disabledTagIds);
        LocalDateTime now = LocalDateTime.now();

        // 4) 색상: 새 이름은 추가. 빠진 색상은 그 색상을 쓰는 옵션(삭제된 옵션 포함)이 없을 때만 행을 지운다
        Map<String, ProductColorEntity> colorByName = new HashMap<>();
        colors.forEach(color -> colorByName.put(color.getColorName(), color));
        form.colors().forEach(name -> colorByName.computeIfAbsent(name,
                n -> productColorRepository.save(ProductColorEntity.create(productId, n))));
        Map<String, Long> colorIds = new HashMap<>();
        colorByName.forEach((name, color) -> colorIds.put(name, color.getProductColorId()));

        // 5) 옵션 고치기·만들기·끄기 + 가구 치수
        Map<Long, FurnitureSpecEntity> specs = furnitureSpecRepository.findByProductOptionIdIn(
                        allOptions.stream().map(ProductOptionEntity::getProductOptionId).toList()).stream()
                .collect(Collectors.toMap(FurnitureSpecEntity::getProductOptionId, Function.identity()));
        // 이름이 바뀌는 옵션은 임시 이름("#옵션번호")으로 먼저 바꿔 DB에 반영한다
        // DB는 UPDATE를 한 줄씩 UNIQUE(productId, optionName)로 검사해서, A↔B처럼 이름을 맞바꾸면 중간에 겹친다
        List<ProductOptionEntity> renamed = plan.rows().entrySet().stream()
                .filter(e -> e.getValue() != null && e.getKey().optionName() != null
                        && !e.getKey().optionName().equals(e.getValue().getOptionName()))
                .map(Map.Entry::getValue).toList();
        if (!renamed.isEmpty()) {
            renamed.forEach(option -> option.rename("#" + option.getProductOptionId()));
            productOptionRepository.flush();
        }

        // 이미 있는 행을 먼저 고치고 DB에 반영(flush)한 뒤 새 행을 넣는다
        // (Hibernate는 INSERT를 UPDATE보다 먼저 보내서, 바꾼 이름을 새 옵션이 쓰면 UNIQUE에 걸린다)
        plan.rows().forEach((o, option) -> {
            if (option != null) {
                // 상태를 안 보내면 지금 상태 그대로 (판매 중지였으면 중지, 아니면 재고로 판매·품절)
                ProductOptionStatus wanted = o.status() != null ? o.status()
                        : option.isEnabled() && option.getOptionStatus() == ProductOptionStatus.STOPPED
                                ? ProductOptionStatus.STOPPED : ProductOptionStatus.ON_SALE;
                option.edit(colorId(o, colorIds), o.sizeId(), o.optionName() == null ? option.getOptionName() : o.optionName(),
                        o.priceAdjustment(), o.stock() == null ? option.getStock() : o.stock(), wanted);
                saveSpec(option.getProductOptionId(), o.spec(), specs);
            }
        });
        Set<ProductOptionEntity> keptRows = new HashSet<>(plan.rows().values());
        enabledOptions.stream().filter(option -> !keptRows.contains(option)).forEach(ProductOptionEntity::disable);
        productOptionRepository.flush();

        List<ProductOptionEntity> kept = new ArrayList<>();
        plan.rows().forEach((o, row) -> {
            ProductOptionEntity option = row;
            if (option == null) {
                option = productOptionRepository.save(ProductOptionEntity.create(productId, colorId(o, colorIds),
                        o.sizeId(), o.optionName(), o.priceAdjustment(), o.stock(), o.status()));
                saveSpec(option.getProductOptionId(), o.spec(), specs);
            }
            kept.add(option);
        });

        Set<Long> colorsInUse = allOptions.stream().map(ProductOptionEntity::getProductColorId).collect(Collectors.toSet());
        kept.forEach(option -> colorsInUse.add(option.getProductColorId()));
        productColorRepository.deleteAll(removedColors.stream()
                .filter(color -> !colorsInUse.contains(color.getProductColorId())).toList());

        // 6) 소재·태그·실측: 같은 것은 두고, 바뀐 것만 고치고, 빠진 것은 지우고, 새것은 넣는다
        //    (모두 지우고 다시 넣으면 Hibernate가 INSERT를 DELETE보다 먼저 보내 UNIQUE에 걸린다)
        replaceMaterials(productId, form.materials());
        replaceTags(productId, form.tagIds(), disabledTagIds);
        replaceMeasures(productId, form.measures(), kept);

        // 7) 상품 정보와 판매 상태
        product.edit(form.categoryId(), form.brand(), form.productName(), form.description(), form.basePrice(), now);
        boolean nowPurchasable = kept.stream().anyMatch(ProductOptionEntity::isPurchasable);
        if (!wasPurchasable && nowPurchasable && product.getSaleStatus() == ProductSaleStatus.SOLD_OUT) {
            product.changeSaleStatus(ProductSaleStatus.ON_SALE, now);
        } else if (wasPurchasable && !nowPurchasable && product.getSaleStatus() == ProductSaleStatus.ON_SALE) {
            product.changeSaleStatus(ProductSaleStatus.SOLD_OUT, now);
        }

        // 8) AI 검색 문서에 들어가는 내용(이름·설명·카테고리·브랜드·소재·태그)이 바뀌었으면 벡터를 다시 만들도록 표시
        //    가격·재고·옵션만 바뀌면 다시 만들지 않는다 (명세 F-DAT-06)
        if (searchTextChanged) {
            vectorSyncMarker.markUpdated(productId, now);
        }
        return saved(productId, product.getSaleStatus(), form.colors().stream().map(colorByName::get).toList(), kept);
    }

    // 요청의 옵션 한 줄 → DB의 옵션 행 (새로 만들 옵션은 null). 순서는 요청 순서
    private record OptionPlan(Map<AdminProductForm.Option, ProductOptionEntity> rows, List<FieldErrorDto> errors) {
    }

    private OptionPlan planOptions(AdminProductForm form, List<ProductOptionEntity> enabledOptions,
            List<ProductOptionEntity> allOptions, Map<Long, String> colorNames, List<ProductImageEntity> images) {
        Map<Long, ProductOptionEntity> enabledById = enabledOptions.stream()
                .collect(Collectors.toMap(ProductOptionEntity::getProductOptionId, Function.identity()));
        Set<Long> claimed = form.options().stream().map(AdminProductForm.Option::optionId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<AdminProductForm.Option, ProductOptionEntity> rows = new LinkedHashMap<>();
        List<FieldErrorDto> errors = new ArrayList<>();

        for (int i = 0; i < form.options().size(); i++) {
            AdminProductForm.Option o = form.options().get(i);
            String field = "options[" + i + "]";
            if (o.optionId() != null) {
                ProductOptionEntity option = enabledById.get(o.optionId());
                if (option == null) {
                    errors.add(new FieldErrorDto(field + ".optionId", "이 상품의 옵션이 아니거나 이미 삭제된 옵션입니다: " + o.optionId()));
                    continue;
                }
                if (!Objects.equals(colorNames.get(option.getProductColorId()), o.color())
                        || !Objects.equals(option.getSizeId(), o.sizeId())) {
                    errors.add(new FieldErrorDto(field, "이미 있는 옵션의 색상·사이즈는 바꿀 수 없습니다. 옵션을 지우고 새로 추가해 주세요."));
                }
                if (o.expectedStock() != null && !o.expectedStock().equals(option.getStock())) {
                    throw new BusinessException(ErrorCode.STOCK_CHANGED, field + ".stock",
                            "'" + option.getOptionName() + "'의 지금 재고는 " + option.getStock() + "개입니다. 새로고침 후 다시 저장해 주세요.");
                }
                rows.put(o, option);
            } else {
                // 같은 이름의 옵션이 이미 있으면(지운 옵션 포함) 그 행을 다시 쓴다. 새로 넣으면 UNIQUE(productId, optionName)에 걸린다
                ProductOptionEntity sameName = allOptions.stream()
                        .filter(option -> option.getOptionName().equals(o.optionName()))
                        .filter(option -> !claimed.contains(option.getProductOptionId()))
                        .findFirst().orElse(null);
                rows.put(o, sameName);
            }
        }

        // 저장 후 이름이 겹치지 않는지: 남는 옵션끼리, 그리고 남지 않는 옵션(지운 옵션 포함)과 (DB의 UNIQUE(productId, optionName))
        Set<ProductOptionEntity> used = new HashSet<>(rows.values());
        Set<String> finalNames = new HashSet<>();
        rows.forEach((o, option) -> {
            String name = o.optionName() != null ? o.optionName() : option == null ? null : option.getOptionName();
            if (name != null && !finalNames.add(name)) {
                errors.add(new FieldErrorDto("options", "옵션 이름이 겹칩니다: " + name));
            } else if (name != null && allOptions.stream()
                    .anyMatch(other -> !used.contains(other) && other.getOptionName().equals(name))) {
                errors.add(new FieldErrorDto("options", "삭제된 옵션과 이름이 겹칩니다: " + name));
            }
        });
        // 빠지는 옵션에 배치 사진이 있으면 막는다 (지운 옵션의 사진이 상세 화면에 남지 않게)
        for (ProductOptionEntity option : enabledOptions) {
            if (!used.contains(option) && images.stream().anyMatch(image -> option.getProductOptionId().equals(image.getProductOptionId()))) {
                errors.add(new FieldErrorDto("options", "'" + option.getOptionName()
                        + "' 옵션에 올린 배치 사진이 있습니다. 사진을 먼저 삭제한 뒤 옵션을 빼 주세요."));
            }
        }
        return new OptionPlan(rows, errors);
    }

    // 이름·설명·카테고리·브랜드·소재(비율 포함)·태그(사용 중인 것만) 중 하나라도 바뀌었는지
    private boolean searchTextChanged(ProductEntity product, AdminProductForm form, Set<Long> disabledTagIds) {
        Long brandId = product.getBrand() == null ? null : product.getBrand().getBrandId();
        Long newBrandId = form.brand() == null ? null : form.brand().getBrandId();
        Map<Long, BigDecimal> materials = new HashMap<>();
        productMaterialRepository.findByProductId(product.getProductId())
                .forEach(m -> materials.put(m.getMaterialId(), strip(m.getMaterialRatio())));
        Map<Long, BigDecimal> newMaterials = new HashMap<>();
        form.materials().forEach(m -> newMaterials.put(m.materialId(), strip(m.ratio())));
        Set<Long> tags = productTagRepository.findByProductId(product.getProductId()).stream()
                .map(ProductTagEntity::getTagId).filter(tagId -> !disabledTagIds.contains(tagId)).collect(Collectors.toSet());
        return !product.getProductName().equals(form.productName())
                || !product.getDescription().equals(form.description())
                || !product.getCategoryId().equals(form.categoryId())
                || !Objects.equals(brandId, newBrandId)
                || !materials.equals(newMaterials)
                || !tags.equals(new HashSet<>(form.tagIds()));
    }

    private void replaceMaterials(Long productId, List<AdminProductForm.Material> materials) {
        Map<Long, AdminProductForm.Material> wanted = materials.stream()
                .collect(Collectors.toMap(AdminProductForm.Material::materialId, Function.identity()));
        List<ProductMaterialEntity> current = productMaterialRepository.findByProductId(productId);
        Set<Long> existing = new HashSet<>();
        for (ProductMaterialEntity row : current) {
            AdminProductForm.Material m = wanted.get(row.getMaterialId());
            if (m == null) {
                productMaterialRepository.delete(row);
            } else {
                row.changeRatio(m.ratio());
                existing.add(row.getMaterialId());
            }
        }
        productMaterialRepository.saveAll(materials.stream().filter(m -> !existing.contains(m.materialId()))
                .map(m -> ProductMaterialEntity.create(productId, m.materialId(), m.ratio())).toList());
    }

    // 보낸 목록에 없는 태그의 연결을 지우되, 사용 중지된 태그의 연결은 남긴다 (다시 사용하면 그대로 보이게)
    private void replaceTags(Long productId, List<Long> tagIds, Set<Long> disabledTagIds) {
        List<ProductTagEntity> current = productTagRepository.findByProductId(productId);
        productTagRepository.deleteAll(current.stream()
                .filter(row -> !tagIds.contains(row.getTagId()) && !disabledTagIds.contains(row.getTagId())).toList());
        Set<Long> existing = current.stream().map(ProductTagEntity::getTagId).collect(Collectors.toSet());
        productTagRepository.saveAll(tagIds.stream().filter(tagId -> !existing.contains(tagId))
                .map(tagId -> ProductTagEntity.create(productId, tagId)).toList());
    }

    // measures가 null이면 그대로 두되, 남은 옵션에 없는 사이즈의 실측은 지운다
    private void replaceMeasures(Long productId, List<AdminProductForm.Measure> measures, List<ProductOptionEntity> kept) {
        List<MeasureEntity> current = measureRepository.findByProductIdOrderBySizeIdAscMeasureIdAsc(productId);
        if (measures == null) {
            Set<Long> sizes = kept.stream().map(ProductOptionEntity::getSizeId).filter(Objects::nonNull).collect(Collectors.toSet());
            measureRepository.deleteAll(current.stream().filter(row -> !sizes.contains(row.getSizeId())).toList());
            return;
        }
        Map<String, AdminProductForm.Measure> wanted = measures.stream()
                .collect(Collectors.toMap(m -> m.sizeId() + ":" + m.measureCode(), Function.identity()));
        Set<String> existing = new HashSet<>();
        for (MeasureEntity row : current) {
            AdminProductForm.Measure m = wanted.get(row.getSizeId() + ":" + row.getMeasureCode());
            if (m == null) {
                measureRepository.delete(row);
            } else {
                row.changeValue(m.measureValue());
                existing.add(row.getSizeId() + ":" + row.getMeasureCode());
            }
        }
        measureRepository.saveAll(measures.stream().filter(m -> !existing.contains(m.sizeId() + ":" + m.measureCode()))
                .map(m -> MeasureEntity.create(productId, m.sizeId(), m.measureCode(), m.measureValue())).toList());
    }

    // ── 공통 ──

    private Long colorId(AdminProductForm.Option option, Map<String, Long> colorIds) {
        return option.color() == null ? null : colorIds.get(option.color());
    }

    // 가구 치수: 있으면 고치고 없으면 넣는다 (옵션당 1개)
    private void saveSpec(Long optionId, AdminProductForm.Spec spec, Map<Long, FurnitureSpecEntity> specs) {
        if (spec == null) {
            return;
        }
        FurnitureSpecEntity current = specs.get(optionId);
        if (current == null) {
            furnitureSpecRepository.save(FurnitureSpecEntity.create(optionId, spec.widthMm(), spec.depthMm(), spec.heightMm()));
        } else {
            current.change(spec.widthMm(), spec.depthMm(), spec.heightMm());
        }
    }

    private BigDecimal strip(BigDecimal value) {
        return value == null ? null : value.stripTrailingZeros();
    }

    private AdminProductSavedDto saved(Long productId, ProductSaleStatus saleStatus, List<ProductColorEntity> colors,
            List<ProductOptionEntity> options) {
        return new AdminProductSavedDto(productId, saleStatus,
                colors.stream().map(c -> new AdminProductSavedDto.Color(c.getProductColorId(), c.getColorName())).toList(),
                options.stream().map(o -> new AdminProductSavedDto.Option(o.getProductOptionId(), o.getOptionName(),
                        o.getStock(), o.getOptionStatus())).toList());
    }
}
