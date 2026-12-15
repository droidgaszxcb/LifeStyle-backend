package com.team.lifestyle.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

import com.team.lifestyle.dto.AdminProductRequest;
import com.team.lifestyle.dto.AdminProductRequest.FurnitureSpec;
import com.team.lifestyle.dto.AdminProductRequest.MaterialItem;
import com.team.lifestyle.dto.AdminProductRequest.MeasureGroup;
import com.team.lifestyle.dto.AdminProductRequest.MeasureItem;
import com.team.lifestyle.dto.AdminProductRequest.OptionItem;
import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;
import com.team.lifestyle.entity.BrandEntity;
import com.team.lifestyle.entity.CategoryEntity;
import com.team.lifestyle.entity.CategoryTagGroupEntity;
import com.team.lifestyle.entity.MaterialEntity;
import com.team.lifestyle.entity.SizeEntity;
import com.team.lifestyle.entity.TagEntity;
import com.team.lifestyle.entity.TagGroupEntity;
import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.BrandRepository;
import com.team.lifestyle.repository.CategoryRepository;
import com.team.lifestyle.repository.CategoryTagGroupRepository;
import com.team.lifestyle.repository.MaterialRepository;
import com.team.lifestyle.repository.SizeRepository;
import com.team.lifestyle.repository.TagGroupRepository;
import com.team.lifestyle.repository.TagRepository;

import lombok.RequiredArgsConstructor;

// 관리자 상품 입력 검사 (등록 F-ADM-03, 수정 F-ADM-05). 저장은 하지 않고 읽기만 한다
// DB의 지금 상품과 비교해야 하는 검사(옵션이 이 상품의 것인지 등)는 AdminProductWriteService가 한다
// 틀린 곳을 첫 번째에서 멈추지 않고 모두 모아서 400 하나로 알려 준다 (긴 입력 화면을 여러 번 고쳐 보내지 않게)
// 예외: 카테고리가 틀리면 의류인지 가구인지 몰라 나머지를 검사할 수 없으므로 바로 400
@Component
@RequiredArgsConstructor
class AdminProductFormChecker {

    private static final String COMMON = "COMMON";
    private static final String FURNITURE = "FURNITURE";
    private static final String DEFAULT_OPTION_NAME = "기본";

    // DB 열 길이: productName 200, colorName 50, optionName 200. 설명은 화면 입력칸과 같은 2,000자
    private static final int MAX_PRODUCT_NAME = 200;
    private static final int MAX_DESCRIPTION = 2000;
    private static final int MAX_COLOR_NAME = 50;
    private static final int MAX_OPTION_NAME = 200;

    // 0을 하나 더 치는 실수 방지용 상한
    private static final BigDecimal MAX_PRICE = BigDecimal.valueOf(100_000_000);
    private static final BigDecimal MAX_STOCK = BigDecimal.valueOf(AdminProductService.MAX_STOCK);
    private static final BigDecimal MAX_MM = BigDecimal.valueOf(100_000);
    private static final BigDecimal MAX_CM = new BigDecimal("999.9");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    // 상품 상세 화면이 이름을 붙여 보여 주는 실측 항목 (상의 4개 + 하의 5개, LENGTH는 공통)
    private static final Set<String> MEASURE_CODES =
            Set.of("LENGTH", "SHOULDER", "CHEST", "SLEEVE", "WAIST", "THIGH", "RISE", "HEM");

    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final MaterialRepository materialRepository;
    private final SizeRepository sizeRepository;
    private final TagRepository tagRepository;
    private final TagGroupRepository tagGroupRepository;
    private final CategoryTagGroupRepository categoryTagGroupRepository;

    // update = 수정이면 true (옵션 1개 이상 필수, optionId 허용, 이미 있는 옵션의 재고·이름은 생략 가능)
    AdminProductForm check(AdminProductRequest request, boolean update) {
        if (request == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "categoryId", "상품 정보를 보내 주세요.");
        }
        CategoryEntity category = category(request.categoryId());
        CategoryEntity group = categoryRepository.findById(category.getParentCategoryId()).orElseThrow();
        boolean furniture = FURNITURE.equals(group.getCategoryType());

        // 이 상품군에 쓸 수 있는 소재·태그 분류의 카테고리: 상품군(의류 또는 가구) + 전체(공용)
        Set<Long> usableCategoryIds = Stream.concat(Stream.of(group),
                        categoryRepository.findByCategoryType(COMMON).stream())
                .map(CategoryEntity::getCategoryId).collect(Collectors.toSet());

        Errors errors = new Errors();
        BrandEntity brand = brand(request.brandId(), errors);
        String name = text(request.productName(), "productName", "상품명", MAX_PRODUCT_NAME, errors);
        String description = text(request.description(), "description", "설명", MAX_DESCRIPTION, errors);
        Long basePrice = integer(request.basePrice(), "basePrice", "가격", BigDecimal.ONE, MAX_PRICE, errors);
        List<String> colors = colors(request.colors(), furniture, errors);
        List<AdminProductForm.Material> materials = materials(request.materials(), furniture, usableCategoryIds, errors);
        List<Long> tagIds = tags(request.tagIds(), category.getCategoryId(), usableCategoryIds, errors);
        List<AdminProductForm.Option> options = options(request.options(), colors, furniture, update, errors);
        unusedColors(colors, options, errors);
        List<AdminProductForm.Measure> measures = request.measures() == null ? (update ? null : List.of())
                : measures(request.measures(), request.options(), furniture, errors);

        errors.throwIfAny();
        return new AdminProductForm(category.getCategoryId(), group.getCategoryId(), brand, name, description, basePrice,
                colors, materials,
                tagIds, options, measures);
    }

    // ── 기본 정보 ──

    // 상품은 하위 카테고리(티셔츠·소파 등)에만 등록한다. 의류·가구·전체(최상위)는 400
    private CategoryEntity category(Long categoryId) {
        if (categoryId == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "categoryId", "카테고리를 골라 주세요.");
        }
        CategoryEntity category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_INPUT, "categoryId", "없는 카테고리입니다."));
        if (category.getParentCategoryId() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "categoryId", "하위 카테고리(티셔츠·소파 등)를 골라 주세요.");
        }
        return category;
    }

    private BrandEntity brand(Long brandId, Errors errors) {
        if (brandId == null) {
            return null;
        }
        BrandEntity brand = brandRepository.findById(brandId).orElse(null);
        if (brand == null) {
            errors.add("brandId", "없는 브랜드입니다.");
        }
        return brand;
    }

    // ── 색상 ──

    // 색상 이름은 자유롭게 적는다 ("라이트 블루"처럼). 필터는 이름에 기본색이 들어간 상품을 찾는다 (ProductColor 참고)
    private List<String> colors(List<String> raw, boolean furniture, Errors errors) {
        if (size(raw) == 0 && !furniture) {
            errors.add("colors", "색상을 1개 이상 골라 주세요."); // 의류는 피팅 이미지를 색상마다 올리므로 꼭 필요하다
        }
        List<String> colors = new ArrayList<>();
        for (int i = 0; i < size(raw); i++) {
            String field = "colors[" + i + "]";
            String color = text(raw.get(i), field, "색상", MAX_COLOR_NAME, errors);
            if (color != null && colors.contains(color)) {
                errors.add(field, "같은 색상이 두 번 들어 있습니다.");
            } else if (color != null) {
                colors.add(color);
            }
        }
        return colors;
    }

    // ── 소재 ──

    private List<AdminProductForm.Material> materials(List<MaterialItem> raw, boolean furniture,
            Set<Long> usableCategoryIds, Errors errors) {
        if (size(raw) == 0) {
            errors.add("materials", "소재를 1개 이상 골라 주세요.");
            return List.of();
        }
        Map<Long, MaterialEntity> found = findAll(raw, MaterialItem::materialId, materialRepository::findAllById,
                MaterialEntity::getMaterialId);

        List<AdminProductForm.Material> materials = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        BigDecimal total = BigDecimal.ZERO;
        boolean ratiosOk = true;
        for (int i = 0; i < raw.size(); i++) {
            MaterialItem item = raw.get(i);
            String field = "materials[" + i + "]";
            Long materialId = item == null ? null : item.materialId();
            MaterialEntity material = materialId == null ? null : found.get(materialId);
            if (materialId == null) {
                errors.add(field + ".materialId", "소재를 골라 주세요.");
            } else if (material == null) {
                errors.add(field + ".materialId", "없는 소재입니다: " + materialId);
            } else if (!usableCategoryIds.contains(material.getCategoryId())) {
                errors.add(field + ".materialId", "이 상품군에 쓸 수 없는 소재입니다: " + material.getMaterialName());
            } else if (!seen.add(materialId)) {
                errors.add(field + ".materialId", "같은 소재가 두 번 들어 있습니다.");
            }

            BigDecimal ratio = item == null ? null : item.ratio();
            if (furniture) {
                if (ratio != null) {
                    errors.add(field + ".ratio", "가구는 혼용률을 입력하지 않습니다.");
                }
            } else if (ratio == null || ratio.signum() <= 0 || ratio.compareTo(HUNDRED) > 0 || decimals(ratio) > 2) {
                errors.add(field + ".ratio", "혼용률은 0보다 크고 100 이하인 숫자(소수 둘째 자리까지)로 입력해 주세요.");
                ratiosOk = false;
            } else {
                total = total.add(ratio);
            }
            materials.add(new AdminProductForm.Material(materialId, ratio));
        }
        if (!furniture && ratiosOk && total.compareTo(HUNDRED) != 0) {
            errors.add("materials", "혼용률 합계가 100%여야 합니다. 지금은 " + total.stripTrailingZeros().toPlainString() + "%입니다.");
        }
        return materials;
    }

    // ── 태그 ──

    private List<Long> tags(List<Long> raw, Long categoryId, Set<Long> usableCategoryIds, Errors errors) {
        Map<Long, TagEntity> tags = findAll(raw, Function.identity(), tagRepository::findAllById, TagEntity::getTagId);
        // 카테고리에 지정된 필수 분류 (관리자가 F-ADM-15에서 정한다. 지정한 게 없으면 검사하지 않는다)
        Set<Long> requiredGroupIds = categoryTagGroupRepository.findByCategoryIdOrderByCategoryTagGroupIdAsc(categoryId).stream()
                .filter(link -> "Y".equals(link.getIsRequired()))
                .map(CategoryTagGroupEntity::getTagGroupId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<Long> groupIds = tags.values().stream().map(TagEntity::getTagGroupId).collect(Collectors.toSet());
        groupIds.addAll(requiredGroupIds);
        Map<Long, TagGroupEntity> groups = groupIds.isEmpty() ? Map.of()
                : tagGroupRepository.findAllById(groupIds).stream()
                        .collect(Collectors.toMap(TagGroupEntity::getTagGroupId, Function.identity()));

        Set<Long> tagIds = new LinkedHashSet<>();
        Set<Long> usedGroupIds = new HashSet<>();
        for (int i = 0; i < size(raw); i++) {
            String field = "tagIds[" + i + "]";
            Long tagId = raw.get(i);
            TagEntity tag = tagId == null ? null : tags.get(tagId);
            if (tag == null) {
                errors.add(field, "없는 태그입니다: " + tagId);
            } else if (!"Y".equals(tag.getEnabled())) {
                errors.add(field, "사용 중지된 태그입니다: " + tag.getTagName());
            } else if (!usableCategoryIds.contains(groups.get(tag.getTagGroupId()).getCategoryId())) {
                errors.add(field, "이 상품군에 쓸 수 없는 태그입니다: " + tag.getTagName());
            } else if (!tagIds.add(tagId)) {
                errors.add(field, "같은 태그가 두 번 들어 있습니다.");
            } else {
                usedGroupIds.add(tag.getTagGroupId());
            }
        }

        String missing = requiredGroupIds.stream().filter(id -> !usedGroupIds.contains(id))
                .map(id -> groups.get(id).getGroupName()).collect(Collectors.joining(", "));
        if (!missing.isEmpty()) {
            errors.add("tagIds", "필수 분류의 태그를 1개 이상 골라 주세요: " + missing);
        }
        return List.copyOf(tagIds);
    }

    // ── 옵션 ──

    private List<AdminProductForm.Option> options(List<OptionItem> raw, List<String> colors, boolean furniture,
            boolean update, Errors errors) {
        if (size(raw) == 0) {
            if (update) {
                errors.add("options", "옵션을 1개 이상 보내 주세요. 빠진 옵션은 삭제됩니다.");
                return List.of();
            }
            if (furniture) {
                errors.add("options", "가구는 옵션마다 가로·깊이·높이가 필요합니다. 옵션을 1개 이상 보내 주세요.");
                return List.of();
            }
            // 선택지가 없는 의류: 색상마다 기본 옵션 하나. 재고는 0(품절)으로 시작하고 재고 관리에서 채운다
            return colors.stream()
                    .map(color -> new AdminProductForm.Option(null, color, null, optionName(color, null), 0, 0, null, null, null))
                    .toList();
        }
        Map<Long, SizeEntity> sizes = findAll(raw, OptionItem::sizeId, sizeRepository::findAllById, SizeEntity::getSizeId);

        List<AdminProductForm.Option> options = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Set<String> colorAndSizes = new HashSet<>();
        Set<Long> optionIds = new HashSet<>();
        for (int i = 0; i < raw.size(); i++) {
            String field = "options[" + i + "]";
            OptionItem item = raw.get(i);
            if (item == null) {
                errors.add(field, "옵션 정보를 보내 주세요.");
                continue;
            }
            Long optionId = item.optionId();
            if (optionId != null && !update) {
                errors.add(field + ".optionId", "등록할 때는 옵션 번호를 보내지 않습니다.");
            } else if (optionId != null && !optionIds.add(optionId)) {
                errors.add(field + ".optionId", "같은 옵션이 두 번 들어 있습니다.");
            }
            boolean existing = update && optionId != null;
            String color = optionColor(item.color(), colors, field + ".color", errors);
            SizeEntity size = optionSize(item.sizeId(), sizes, furniture, field + ".sizeId", errors);
            AdminProductForm.Spec spec = spec(item.furnitureSpec(), furniture, field + ".furnitureSpec", errors);
            Long priceAdjustment = item.priceAdjustment() == null ? Long.valueOf(0)
                    : integer(item.priceAdjustment(), field + ".priceAdjustment", "추가 금액", BigDecimal.ZERO, MAX_PRICE, errors);
            // 이미 있는 옵션은 재고를 안 보내면 그대로 둔다 (재고는 주문으로도 바뀌므로)
            Long stock = existing && item.stock() == null ? null
                    : integer(item.stock(), field + ".stock", "재고", BigDecimal.ZERO, MAX_STOCK, errors);
            if (item.expectedStock() != null && item.expectedStock() < 0) {
                errors.add(field + ".expectedStock", "보던 재고는 0 이상이어야 합니다.");
            }
            ProductOptionStatus status = optionStatus(item.optionStatus(), field + ".optionStatus", errors);

            String name = item.optionName() == null || item.optionName().isBlank()
                    ? (existing ? null : optionName(color, size))
                    : text(item.optionName(), field + ".optionName", "옵션 이름", MAX_OPTION_NAME, errors);
            // 의류는 색상 + 사이즈가 같으면 이름이 달라도 같은 옵션이다 (가구는 색이 같아도 규격이 다를 수 있다)
            if (size != null && !colorAndSizes.add(color + "|" + size.getSizeId())) {
                errors.add(field + ".sizeId", "색상과 사이즈가 같은 옵션이 두 번 들어 있습니다.");
            } else if (name != null && !names.add(name)) {
                errors.add(field + ".optionName", "옵션 이름이 겹칩니다: " + name); // DB의 UNIQUE(productId, optionName)
            }

            if (priceAdjustment != null && (stock != null || existing)) {
                options.add(new AdminProductForm.Option(optionId, color, size == null ? null : size.getSizeId(), name,
                        priceAdjustment, stock == null ? null : stock.intValue(), item.expectedStock(), status, spec));
            }
        }
        return options;
    }

    // 관리자가 고를 수 있는 옵션 상태: 판매 / 판매 중지. 품절은 재고로 정해진다
    private ProductOptionStatus optionStatus(String raw, String field, Errors errors) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.strip().toUpperCase();
        if (value.equals(ProductOptionStatus.ON_SALE.name()) || value.equals(ProductOptionStatus.STOPPED.name())) {
            return ProductOptionStatus.valueOf(value);
        }
        errors.add(field, "ON_SALE(판매) 또는 STOPPED(판매 중지)만 고를 수 있습니다. 품절은 재고가 0이면 자동입니다.");
        return null;
    }

    // 모든 색상은 옵션 하나 이상이 써야 한다 (옵션 없는 색상은 화면에서 고를 수 없는 빈 색상이 된다)
    private void unusedColors(List<String> colors, List<AdminProductForm.Option> options, Errors errors) {
        if (options.isEmpty()) {
            return; // 옵션 쪽 오류가 이미 있다
        }
        Set<String> used = options.stream().map(AdminProductForm.Option::color).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        for (int i = 0; i < colors.size(); i++) {
            if (!used.contains(colors.get(i))) {
                errors.add("colors[" + i + "]", "이 색상을 쓰는 옵션이 없습니다: " + colors.get(i));
            }
        }
    }

    // 옵션의 색상은 이 상품의 색상 중 하나여야 한다. 상품 색상이 하나뿐이면 생략해도 그 색상으로 채운다
    private String optionColor(String raw, List<String> colors, String field, Errors errors) {
        String color = raw == null || raw.isBlank() ? null : raw.strip();
        if (color == null) {
            if (colors.size() > 1) {
                errors.add(field, "옵션의 색상을 골라 주세요.");
            }
            return colors.size() == 1 ? colors.get(0) : null;
        }
        if (!colors.contains(color)) {
            errors.add(field, "이 상품의 색상(colors)에 없는 색상입니다: " + color);
        }
        return color;
    }

    private SizeEntity optionSize(Long sizeId, Map<Long, SizeEntity> sizes, boolean furniture, String field, Errors errors) {
        if (furniture) {
            if (sizeId != null) {
                errors.add(field, "가구는 사이즈 대신 가로·깊이·높이를 입력합니다.");
            }
            return null;
        }
        if (sizeId == null) {
            errors.add(field, "사이즈를 골라 주세요.");
            return null;
        }
        if (!sizes.containsKey(sizeId)) {
            errors.add(field, "없는 사이즈입니다: " + sizeId);
        }
        return sizes.get(sizeId);
    }

    private AdminProductForm.Spec spec(FurnitureSpec raw, boolean furniture, String field, Errors errors) {
        if (!furniture) {
            if (raw != null) {
                errors.add(field, "의류에는 가구 치수를 입력하지 않습니다.");
            }
            return null;
        }
        if (raw == null) {
            errors.add(field, "가로·깊이·높이(mm)를 입력해 주세요.");
            return null;
        }
        millimeter(raw.widthMm(), field + ".widthMm", "가로", errors);
        millimeter(raw.depthMm(), field + ".depthMm", "깊이", errors);
        millimeter(raw.heightMm(), field + ".heightMm", "높이", errors);
        return new AdminProductForm.Spec(raw.widthMm(), raw.depthMm(), raw.heightMm());
    }

    private void millimeter(BigDecimal value, String field, String label, Errors errors) {
        if (value == null || value.signum() <= 0 || value.compareTo(MAX_MM) > 0 || decimals(value) > 2) {
            errors.add(field, label + "는 0보다 크고 100,000mm 이하인 숫자(소수 둘째 자리까지)로 입력해 주세요.");
        }
    }

    // 더미 상품과 같은 모양: "블랙 / M", 사이즈가 없으면 "월넛", 둘 다 없으면 "기본"
    private String optionName(String color, SizeEntity size) {
        String name = Stream.of(color == null ? "" : color, size == null ? "" : size.getSizeName())
                .filter(part -> !part.isEmpty()).collect(Collectors.joining(" / "));
        return name.isEmpty() ? DEFAULT_OPTION_NAME : name;
    }

    // ── 실측 (의류, cm) ──

    private List<AdminProductForm.Measure> measures(List<MeasureGroup> raw, List<OptionItem> rawOptions,
            boolean furniture, Errors errors) {
        if (size(raw) == 0) {
            return List.of();
        }
        if (furniture) {
            errors.add("measures", "가구는 실측표 대신 옵션의 가로·깊이·높이를 입력합니다.");
            return List.of();
        }
        Set<Long> optionSizeIds = ids(rawOptions, OptionItem::sizeId);

        List<AdminProductForm.Measure> measures = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < raw.size(); i++) {
            MeasureGroup row = raw.get(i);
            Long sizeId = row == null ? null : row.sizeId();
            if (sizeId == null || !optionSizeIds.contains(sizeId)) {
                errors.add("measures[" + i + "].sizeId", "이 상품의 옵션에 있는 사이즈여야 합니다.");
                continue;
            }
            for (int j = 0; j < size(row.items()); j++) {
                MeasureItem item = row.items().get(j);
                String field = "measures[" + i + "].items[" + j + "]";
                String code = item == null ? null : item.measureCode();
                BigDecimal value = item == null ? null : item.measureValue();
                if (code == null || !MEASURE_CODES.contains(code)) {
                    errors.add(field + ".measureCode", "없는 실측 항목입니다: " + code);
                } else if (!seen.add(sizeId + ":" + code)) {
                    errors.add(field + ".measureCode", "같은 사이즈에 같은 실측 항목이 두 번 들어 있습니다.");
                }
                if (value == null || value.signum() <= 0 || value.compareTo(MAX_CM) > 0 || decimals(value) > 1) {
                    errors.add(field + ".measureValue", "실측은 0보다 크고 999.9cm 이하인 숫자(소수 첫째 자리까지)로 입력해 주세요.");
                }
                measures.add(new AdminProductForm.Measure(sizeId, code, value));
            }
        }
        return measures;
    }

    // ── 공통 ──

    // 앞뒤 공백을 뺀 글자. 비었거나 너무 길면 오류를 적고 null
    private String text(String raw, String field, String label, int max, Errors errors) {
        String value = raw == null ? "" : raw.strip();
        if (value.isEmpty()) {
            errors.add(field, label + " 입력이 필요합니다.");
            return null;
        }
        if (value.length() > max) {
            errors.add(field, label + " 글자 수는 " + String.format("%,d", max) + "자까지입니다.");
            return null;
        }
        return value;
    }

    // min 이상 max 이하의 정수. 아니면 오류를 적고 null
    private Long integer(BigDecimal value, String field, String label, BigDecimal min, BigDecimal max, Errors errors) {
        if (value == null || decimals(value) > 0 || value.compareTo(min) < 0 || value.compareTo(max) > 0) {
            errors.add(field, label + ": " + String.format("%,d", min.longValue()) + " 이상 "
                    + String.format("%,d", max.longValue()) + " 이하의 정수로 입력해 주세요.");
            return null;
        }
        return value.longValueExact();
    }

    // 소수점 아래 자릿수 (10.00은 0자리)
    private int decimals(BigDecimal value) {
        return Math.max(0, value.stripTrailingZeros().scale());
    }

    private int size(Collection<?> list) {
        return list == null ? 0 : list.size();
    }

    // 요청 줄들에서 번호만 모은다 (빈 줄·빈 번호는 뺀다)
    private <R> Set<Long> ids(List<R> rows, Function<R, Long> id) {
        return rows == null ? Set.of()
                : rows.stream().filter(Objects::nonNull).map(id).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    // 요청에 있는 번호들을 한 번에 조회해서 번호 → Entity로 (한 줄씩 조회하지 않게)
    private <R, E> Map<Long, E> findAll(List<R> rows, Function<R, Long> id, Function<Set<Long>, List<E>> find,
            Function<E, Long> entityId) {
        Set<Long> ids = ids(rows, id);
        return ids.isEmpty() ? Map.of()
                : find.apply(ids).stream().collect(Collectors.toMap(entityId, Function.identity()));
    }

    // 틀린 곳 모음
    private static class Errors {
        private final List<FieldErrorDto> list = new ArrayList<>();

        void add(String field, String message) {
            list.add(new FieldErrorDto(field, message));
        }

        void throwIfAny() {
            if (!list.isEmpty()) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, list);
            }
        }
    }
}
