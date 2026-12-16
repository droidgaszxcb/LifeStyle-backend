package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.test.util.ReflectionTestUtils;

import com.team.lifestyle.dto.AdminProductSavedDto;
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
import com.team.lifestyle.entity.FurnitureSpecEntity;
import com.team.lifestyle.entity.MaterialEntity;
import com.team.lifestyle.entity.MeasureEntity;
import com.team.lifestyle.entity.ProductColorEntity;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductImageEntity;
import com.team.lifestyle.entity.ProductMaterialEntity;
import com.team.lifestyle.entity.ProductOptionEntity;
import com.team.lifestyle.entity.ProductTagEntity;
import com.team.lifestyle.entity.SizeEntity;
import com.team.lifestyle.entity.TagEntity;
import com.team.lifestyle.entity.TagGroupEntity;
import com.team.lifestyle.enums.ProductImageType;
import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.BrandRepository;
import com.team.lifestyle.repository.CategoryRepository;
import com.team.lifestyle.repository.CategoryTagGroupRepository;
import com.team.lifestyle.repository.FurnitureSpecRepository;
import com.team.lifestyle.repository.MaterialRepository;
import com.team.lifestyle.repository.MeasureRepository;
import com.team.lifestyle.repository.ProductColorRepository;
import com.team.lifestyle.repository.ProductImageRepository;
import com.team.lifestyle.repository.ProductMaterialRepository;
import com.team.lifestyle.repository.ProductOptionRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.repository.ProductTagRepository;
import com.team.lifestyle.repository.SizeRepository;
import com.team.lifestyle.repository.TagGroupRepository;
import com.team.lifestyle.repository.TagRepository;
import com.team.lifestyle.support.TestEntities;

// 상품 등록: 입력 검사(AdminProductFormChecker)와 저장(AdminProductWriteService)을 이어서 확인한다
// 저장소는 가짜이고, 저장한 Entity를 saved에 모아서 본다
class AdminProductWriteServiceTest {

    private static final long TSHIRT = 4L;
    private static final long SOFA = 10L;

    private final CategoryTagGroupRepository categoryTagGroupRepository = mock(CategoryTagGroupRepository.class);
    private final VectorSyncMarker vectorSyncMarker = mock(VectorSyncMarker.class);
    private final List<Object> saved = new ArrayList<>();
    private final AtomicLong nextId = new AtomicLong(100);
    private AdminProductWriteService service;
    private final ProductImageRepository imageRepository = mock(ProductImageRepository.class);
    private ProductRepository products;
    private ProductColorRepository colorRepository;
    private ProductOptionRepository optionRepository;
    private FurnitureSpecRepository specRepository;
    private MeasureRepository measureRepository;
    private ProductMaterialRepository materialRepository;
    private ProductTagRepository tagRepository;

    @BeforeEach
    void setUp() {
        CategoryRepository categories = mock(CategoryRepository.class);
        stubFind(categories, CategoryEntity::getCategoryId, category(1, null, "의류", "CLOTHING"), category(2, null, "가구", "FURNITURE"),
                category(3, null, "전체", "COMMON"), category(TSHIRT, 1L, "티셔츠", "TOP"), category(SOFA, 2L, "소파", "FURNITURE"));
        lenient().when(categories.findByCategoryType("COMMON")).thenReturn(List.of(category(3, null, "전체", "COMMON")));
        BrandRepository brands = mock(BrandRepository.class);
        stubFind(brands, BrandEntity::getBrandId, TestEntities.create(BrandEntity.class, "brandId", 1L, "brandName", "노스라인"));
        MaterialRepository materials = mock(MaterialRepository.class);
        stubFind(materials, MaterialEntity::getMaterialId, material(1, 1, "면"), material(2, 1, "폴리에스터"),
                material(9, 2, "원목"), material(18, 3, "가죽"));
        SizeRepository sizes = mock(SizeRepository.class);
        stubFind(sizes, SizeEntity::getSizeId, size(1, "S"), size(2, "M"), size(3, "L"));
        TagRepository tags = mock(TagRepository.class);
        stubFind(tags, TagEntity::getTagId, tag(11, 1, "캐주얼", "Y"), tag(12, 1, "미니멀", "Y"), tag(13, 1, "옛날태그", "N"),
                tag(21, 2, "봄", "Y"), tag(51, 5, "모던", "Y"), tag(81, 8, "웜톤", "Y"));
        TagGroupRepository groups = mock(TagGroupRepository.class);
        stubFind(groups, TagGroupEntity::getTagGroupId, group(1, 1, "스타일"), group(2, 1, "계절"), group(5, 2, "인테리어 스타일"),
                group(8, 3, "색감"));

        products = stubSave(ProductRepository.class, "productId");
        colorRepository = stubSave(ProductColorRepository.class, "productColorId");
        optionRepository = stubSave(ProductOptionRepository.class, "productOptionId");
        specRepository = stubSave(FurnitureSpecRepository.class, "furnitureSpecId");
        measureRepository = stubSave(MeasureRepository.class, "measureId");
        materialRepository = stubSave(ProductMaterialRepository.class, "productMaterialId");
        tagRepository = stubSave(ProductTagRepository.class, "productTagId");
        service = new AdminProductWriteService(
                new AdminProductFormChecker(categories, brands, materials, sizes, tags, groups, categoryTagGroupRepository),
                products, colorRepository, optionRepository, specRepository, measureRepository, materialRepository,
                tagRepository, imageRepository, categories, vectorSyncMarker);
    }

    // ── 저장 ──

    @Test
    @DisplayName("의류: 상품·색상·옵션·소재·태그·실측을 저장하고 벡터 작업을 만든다. 옵션 이름은 색상 / 사이즈")
    void createClothes() {
        AdminProductSavedDto result = service.create(new AdminProductRequest(TSHIRT, 1L, "  워시드 티셔츠 ", "부드러운 면", n("39000"),
                List.of("블랙", "화이트"), List.of(new MaterialItem(1L, n("95.5")), new MaterialItem(2L, n("4.5"))), List.of(11L, 81L),
                List.of(option("블랙", 1L, "3"), option("화이트", 2L, "0")),
                List.of(new MeasureGroup(1L, List.of(new MeasureItem("CHEST", n("53.5")))))));

        ProductEntity product = saved(ProductEntity.class).get(0);
        assertEquals("워시드 티셔츠", product.getProductName());
        assertEquals(39000L, product.getBasePrice());
        assertEquals("노스라인", product.getBrand().getBrandName());
        assertEquals(ProductSaleStatus.ON_SALE, product.getSaleStatus());
        assertEquals(product.getCreatedAt(), product.getUpdatedAt());

        List<ProductColorEntity> colors = saved(ProductColorEntity.class);
        List<ProductOptionEntity> options = saved(ProductOptionEntity.class);
        assertEquals(List.of("블랙 / S", "화이트 / M"), options.stream().map(ProductOptionEntity::getOptionName).toList());
        assertEquals(colors.stream().map(ProductColorEntity::getProductColorId).toList(),
                options.stream().map(ProductOptionEntity::getProductColorId).toList());
        assertEquals(List.of(ProductOptionStatus.ON_SALE, ProductOptionStatus.SOLD_OUT),
                options.stream().map(ProductOptionEntity::getOptionStatus).toList());
        assertEquals(List.of(0L, 0L), options.stream().map(ProductOptionEntity::getPriceAdjustment).toList());
        assertEquals(List.of(n("95.5"), n("4.5")), saved(ProductMaterialEntity.class).stream().map(ProductMaterialEntity::getMaterialRatio).toList());
        assertEquals(List.of(11L, 81L), saved(ProductTagEntity.class).stream().map(ProductTagEntity::getTagId).toList());
        assertEquals("CHEST", saved(MeasureEntity.class).get(0).getMeasureCode());
        assertEquals(0, saved(FurnitureSpecEntity.class).size());

        // 모든 줄이 이 상품에 연결되고, 응답에 이미지 업로드용 번호가 있다
        Long productId = product.getProductId();
        assertEquals(List.of(productId, productId), options.stream().map(ProductOptionEntity::getProductId).toList());
        verify(vectorSyncMarker).markCreated(eq(productId), any());
        assertEquals(productId, result.productId());
        assertEquals(ProductSaleStatus.ON_SALE, result.saleStatus());
        assertEquals(List.of("블랙", "화이트"), result.colors().stream().map(AdminProductSavedDto.Color::colorName).toList());
        assertEquals(options.stream().map(ProductOptionEntity::getProductOptionId).toList(),
                result.options().stream().map(AdminProductSavedDto.Option::optionId).toList());
    }

    @Test
    @DisplayName("가구: 옵션마다 치수를 저장하고, 색상·이름이 없으면 '기본' 옵션, 공용 소재(가죽)도 쓸 수 있다")
    void createFurniture() {
        service.create(new AdminProductRequest(SOFA, null, "소파", "설명", n("990000"), null,
                List.of(new MaterialItem(9L, null), new MaterialItem(18L, null)), null,
                List.of(new OptionItem(null, null, null, null, null, n("2"), null, null, spec("1800", "850.5", "740"))), null));

        ProductOptionEntity option = saved(ProductOptionEntity.class).get(0);
        assertEquals("기본", option.getOptionName());
        assertNull(option.getProductColorId());
        FurnitureSpecEntity spec = saved(FurnitureSpecEntity.class).get(0);
        assertEquals(option.getProductOptionId(), spec.getProductOptionId());
        assertEquals(n("850.5"), spec.getDepthMm());
        assertNull(saved(ProductEntity.class).get(0).getBrand());
        assertNull(saved(ProductMaterialEntity.class).get(0).getMaterialRatio());
    }

    @Test
    @DisplayName("의류 옵션이 없으면 색상마다 재고 0인 기본 옵션을 만들고 상품은 품절로 시작한다")
    void defaultOption() {
        AdminProductSavedDto result = service.create(clothes(List.of("블랙", "화이트"), null, List.of(11L)));

        assertEquals(ProductSaleStatus.SOLD_OUT, result.saleStatus());
        assertEquals(List.of("블랙", "화이트"), result.options().stream().map(AdminProductSavedDto.Option::optionName).toList());
        assertEquals(List.of(0, 0), saved(ProductOptionEntity.class).stream().map(ProductOptionEntity::getStock).toList());
    }

    @Test
    @DisplayName("색상이 하나면 옵션의 색상을 생략해도 그 색상으로 채운다")
    void singleColor() {
        service.create(clothes(List.of("블랙"), List.of(option(null, 1L, "1")), List.of()));

        assertEquals(saved(ProductColorEntity.class).get(0).getProductColorId(),
                saved(ProductOptionEntity.class).get(0).getProductColorId());
        assertEquals("블랙 / S", saved(ProductOptionEntity.class).get(0).getOptionName());
    }

    // ── 입력 검사 ──

    @Test
    @DisplayName("카테고리: 없음·없는 번호·최상위(의류)는 바로 400")
    void category() {
        for (Long id : Arrays.asList(null, 999L, 1L)) {
            assertErrors(new AdminProductRequest(id, null, null, null, null, null, null, null, null, null), "categoryId");
        }
        assertErrors(null, "categoryId");
    }

    @Test
    @DisplayName("틀린 곳을 한 번에 모두 알려 주고 아무것도 저장하지 않는다")
    void allErrorsAtOnce() {
        assertErrors(new AdminProductRequest(TSHIRT, 99L, " ", null, n("1000.5"), null, null, null,
                        List.of(new OptionItem(null, null, null, null, n("-1"), n("1.5"), null, null, null)), null),
                "brandId", "productName", "description", "basePrice", "colors", "materials",
                "options[0].sizeId", "options[0].priceAdjustment", "options[0].stock");
    }

    @Test
    @DisplayName("소재: 합계 100 아님, 상품군이 다른 소재, 중복, 없는 소재, 비율 없음 → 400")
    void materials() {
        assertErrors(withMaterials(new MaterialItem(1L, n("60")), new MaterialItem(2L, n("30"))), "materials");
        assertErrors(withMaterials(new MaterialItem(9L, n("100"))), "materials[0].materialId");
        assertErrors(withMaterials(new MaterialItem(1L, n("50")), new MaterialItem(1L, n("50"))), "materials[1].materialId");
        assertErrors(withMaterials(new MaterialItem(77L, n("100")), null), "materials[0].materialId", "materials[1].materialId", "materials[1].ratio");
        assertErrors(withMaterials(new MaterialItem(1L, n("33.333")), new MaterialItem(2L, n("0"))), "materials[0].ratio", "materials[1].ratio");
    }

    @Test
    @DisplayName("태그: 필수 분류(스타일·계절)가 빠지면 이름을 알려 주고, 사용 중지·다른 상품군·중복·없는 태그는 400")
    void tags() {
        lenient().when(categoryTagGroupRepository.findByCategoryIdOrderByCategoryTagGroupIdAsc(TSHIRT)).thenReturn(List.of(
                CategoryTagGroupEntity.of(TSHIRT, 1L, true), CategoryTagGroupEntity.of(TSHIRT, 2L, true), CategoryTagGroupEntity.of(TSHIRT, 8L, false)));

        List<FieldErrorDto> errors = assertErrors(clothes(List.of("블랙"), null, List.of(11L)), "tagIds");
        assertEquals("필수 분류의 태그를 1개 이상 골라 주세요: 계절", errors.get(0).message());
        // 사용 중지된 태그로는 필수 분류를 채울 수 없다
        assertErrors(clothes(List.of("블랙"), null, List.of(13L, 21L)), "tagIds[0]", "tagIds");
        assertErrors(clothes(List.of("블랙"), null, Arrays.asList(11L, 21L, 51L, 11L, 999L, null)),
                "tagIds[2]", "tagIds[3]", "tagIds[4]", "tagIds[5]");
        service.create(clothes(List.of("블랙"), null, List.of(11L, 12L, 21L)));
    }

    @Test
    @DisplayName("의류 옵션: 상품에 없는 색상, 여러 색인데 색상 생략, 같은 색상+사이즈, 가구 치수 → 400")
    void clothesOptions() {
        assertErrors(clothes(List.of("블랙", "화이트"), List.of(option("레드", 1L, "1"), option(null, 1L, "1")), null),
                "options[0].color", "options[1].color", "colors[0]", "colors[1]"); // 두 색상 모두 쓰는 옵션이 없게 된다
        assertErrors(clothes(List.of("블랙"), List.of(option("블랙", 1L, "1"),
                new OptionItem(null, "블랙", 1L, "다른 이름", null, n("1"), null, null, null)), null), "options[1].sizeId");
        assertErrors(clothes(List.of("블랙"), Arrays.asList(new OptionItem(null, "블랙", 99L, null, null, n("1000001"), null, null, spec("1", "1", "1")), null), null),
                "options[0].sizeId", "options[0].furnitureSpec", "options[0].stock", "options[1]");
        assertErrors(clothes(List.of("블랙", " 블랙 ", ""), null, null), "colors[1]", "colors[2]");
    }

    @Test
    @DisplayName("가구: 옵션 없음, 치수 없음·0 이하, 사이즈·혼용률·실측을 보냄, 이름이 겹침 → 400")
    void furnitureOptions() {
        assertErrors(furniture(List.of(new MaterialItem(9L, null)), null, null), "options");
        assertErrors(furniture(List.of(new MaterialItem(9L, n("100"))), List.of(
                        new OptionItem(null, null, 1L, "A", null, n("1"), null, null, null),
                        new OptionItem(null, null, null, "A", null, n("1"), null, null, spec("0", null, "1"))),
                        List.of(new MeasureGroup(1L, List.of()))),
                "materials[0].ratio", "options[0].sizeId", "options[0].furnitureSpec",
                "options[1].furnitureSpec.widthMm", "options[1].furnitureSpec.depthMm", "options[1].optionName", "measures");
    }

    @Test
    @DisplayName("실측: 옵션에 없는 사이즈, 모르는 항목, 중복, 소수 둘째 자리 → 400")
    void measures() {
        assertErrors(new AdminProductRequest(TSHIRT, null, "티", "설명", n("1"), List.of("블랙"), List.of(new MaterialItem(1L, n("100"))), null,
                        List.of(option("블랙", 1L, "1")), List.of(new MeasureGroup(2L, List.of()),
                                new MeasureGroup(1L, List.of(new MeasureItem("CHEST", n("50")), new MeasureItem("CHEST", n("50.25")),
                                        new MeasureItem("목둘레", n("40")))))),
                "measures[0].sizeId", "measures[1].items[1].measureCode", "measures[1].items[1].measureValue", "measures[1].items[2].measureCode");
    }

    @Test
    @DisplayName("등록: 옵션 번호를 보내면 400, 판매 중지로 등록한 옵션은 재고가 있어도 STOPPED이고 상품은 품절")
    void createWithOptionIdOrStopped() {
        assertErrors(clothes(List.of("블랙"), List.of(new OptionItem(5L, "블랙", 1L, null, null, n("1"), null, null, null)), null),
                "options[0].optionId");
        AdminProductSavedDto result = service.create(clothes(List.of("블랙"),
                List.of(new OptionItem(null, "블랙", 1L, null, null, n("3"), null, "STOPPED", null)), null));
        assertEquals(ProductOptionStatus.STOPPED, result.options().get(0).optionStatus());
        assertEquals(ProductSaleStatus.SOLD_OUT, result.saleStatus());
    }

    @Test
    @DisplayName("등록: 옵션이 쓰지 않는 색상, SOLD_OUT 같은 상태 값은 400")
    void unusedColorAndStatus() {
        assertErrors(clothes(List.of("블랙", "화이트"), List.of(option("블랙", 1L, "1")), null), "colors[1]");
        assertErrors(clothes(List.of("블랙"), List.of(new OptionItem(null, "블랙", 1L, null, null, n("1"), null, "SOLD_OUT", null)), null),
                "options[0].optionStatus");
    }

    // ── 수정 ──
    // 지금 상품 7(티셔츠, 판매중): 색상 블랙(31)
    //   옵션 701 블랙/S 재고 3 판매, 702 블랙/M 재고 0 품절, 703 블랙/L 재고 4 판매 중지, 704 "화이트 / M" 지운 옵션
    //   소재 면 100, 태그 11·21, 실측 S·M

    private ProductEntity current;
    private List<ProductOptionEntity> currentOptions;

    private void givenProduct(ProductSaleStatus status, int stockS) {
        current = TestEntities.create(ProductEntity.class, "productId", 7L, "categoryId", TSHIRT, "productName", "티셔츠",
                "description", "설명", "basePrice", 30000L, "saleStatus", status);
        currentOptions = List.of(
                opt(701, 31L, 1L, "블랙 / S", stockS, ProductOptionStatus.ON_SALE, "Y"),
                opt(702, 31L, 2L, "블랙 / M", 0, ProductOptionStatus.SOLD_OUT, "Y"),
                opt(703, 31L, 3L, "블랙 / L", 4, ProductOptionStatus.STOPPED, "Y"),
                opt(704, 32L, 2L, "화이트 / M", 0, ProductOptionStatus.SOLD_OUT, "N"));
        lenient().when(products.findForUpdate(7L)).thenReturn(Optional.of(current));
        lenient().when(optionRepository.findAllForUpdate(7L)).thenReturn(currentOptions.stream().filter(ProductOptionEntity::isEnabled).toList());
        lenient().when(optionRepository.findByProductIdOrderByProductOptionIdAsc(7L)).thenReturn(currentOptions);
        lenient().when(colorRepository.findByProductIdOrderByProductColorIdAsc(7L)).thenReturn(new ArrayList<>(List.of(
                TestEntities.create(ProductColorEntity.class, "productColorId", 31L, "productId", 7L, "colorName", "블랙"),
                TestEntities.create(ProductColorEntity.class, "productColorId", 32L, "productId", 7L, "colorName", "화이트"))));
        lenient().when(materialRepository.findByProductId(7L)).thenReturn(List.of(
                TestEntities.create(ProductMaterialEntity.class, "productMaterialId", 1L, "productId", 7L, "materialId", 1L, "materialRatio", n("100.00"))));
        lenient().when(tagRepository.findByProductId(7L)).thenReturn(List.of(
                TestEntities.create(ProductTagEntity.class, "productTagId", 1L, "productId", 7L, "tagId", 11L),
                TestEntities.create(ProductTagEntity.class, "productTagId", 2L, "productId", 7L, "tagId", 21L)));
        lenient().when(measureRepository.findByProductIdOrderBySizeIdAscMeasureIdAsc(7L)).thenReturn(List.of(
                TestEntities.create(MeasureEntity.class, "measureId", 1L, "productId", 7L, "sizeId", 1L, "measureCode", "CHEST", "measureValue", n("50")),
                TestEntities.create(MeasureEntity.class, "measureId", 2L, "productId", 7L, "sizeId", 2L, "measureCode", "CHEST", "measureValue", n("52"))));
    }

    private ProductOptionEntity opt(long id, Long colorId, Long sizeId, String name, int stock, ProductOptionStatus status, String enabled) {
        return TestEntities.create(ProductOptionEntity.class, "productOptionId", id, "productId", 7L, "productColorId", colorId,
                "sizeId", sizeId, "optionName", name, "priceAdjustment", 0L, "stock", stock, "optionStatus", status, "enabled", enabled);
    }

    private ProductOptionEntity currentOption(long id) {
        return currentOptions.stream().filter(o -> o.getProductOptionId() == id).findFirst().orElseThrow();
    }

    // 지금 상품과 같은 내용 (옵션만 바꿔 끼운다)
    private AdminProductRequest edit(List<String> colors, OptionItem... options) {
        return new AdminProductRequest(TSHIRT, null, "티셔츠", "설명", n("30000"), colors,
                List.of(new MaterialItem(1L, n("100"))), List.of(11L, 21L), Arrays.asList(options), null);
    }

    private OptionItem keep(long id, String color, long sizeId) {
        return new OptionItem(id, color, sizeId, null, null, null, null, null, null);
    }

    @Test
    @DisplayName("수정: 옵션 고치기(재고·추가 금액), 상태 안 보내면 판매 중지 유지, 새 옵션·새 색상 추가, 빠진 옵션은 enabled='N'")
    void updateOptions() {
        givenProduct(ProductSaleStatus.ON_SALE, 3);

        AdminProductSavedDto result = service.update(7L, edit(List.of("블랙", "초록"),
                new OptionItem(701L, "블랙", 1L, null, n("1000"), n("5"), 3, null, null),
                keep(703, "블랙", 3),
                new OptionItem(null, "초록", 1L, null, null, n("2"), null, null, null)));

        ProductOptionEntity s = currentOption(701);
        assertEquals(List.of(5, 1000L, ProductOptionStatus.ON_SALE, "블랙 / S"),
                List.of(s.getStock(), s.getPriceAdjustment(), s.getOptionStatus(), s.getOptionName()));
        assertEquals(List.of(4, ProductOptionStatus.STOPPED), List.of(currentOption(703).getStock(), currentOption(703).getOptionStatus()));
        assertEquals("N", currentOption(702).getEnabled());
        ProductOptionEntity added = saved(ProductOptionEntity.class).get(0);
        assertEquals("초록 / S", added.getOptionName());
        assertEquals(saved(ProductColorEntity.class).get(0).getProductColorId(), added.getProductColorId());
        verify(optionRepository).flush(); // 고친 옵션을 먼저 반영하고 새 옵션을 넣는다
        assertEquals(List.of("블랙 / S", "블랙 / L", "초록 / S"), result.options().stream().map(AdminProductSavedDto.Option::optionName).toList());
        assertEquals(List.of("블랙", "초록"), result.colors().stream().map(AdminProductSavedDto.Color::colorName).toList());
        assertEquals(ProductSaleStatus.ON_SALE, result.saleStatus());
        // 화이트(32)는 지운 옵션 704가 써서 행을 남긴다
        verify(colorRepository).deleteAll(List.of());
        // 이름·설명·소재·태그가 그대로면 벡터를 다시 만들지 않는다
        verify(vectorSyncMarker, never()).markUpdated(any(), any());
    }

    @Test
    @DisplayName("수정: 지운 옵션과 같은 이름의 새 옵션은 그 행을 되살린다 (UNIQUE(productId, optionName))")
    void reviveDeletedOption() {
        givenProduct(ProductSaleStatus.ON_SALE, 3);

        service.update(7L, edit(List.of("블랙", "화이트"), keep(701, "블랙", 1),
                new OptionItem(null, "화이트", 2L, null, null, n("6"), null, null, null)));

        ProductOptionEntity revived = currentOption(704);
        assertEquals(List.of("Y", 6, ProductOptionStatus.ON_SALE), List.of(revived.getEnabled(), revived.getStock(), revived.getOptionStatus()));
        assertEquals(List.of(), saved(ProductOptionEntity.class));
    }

    @Test
    @DisplayName("수정: 두 옵션의 이름을 맞바꾸면 임시 이름으로 먼저 반영한 뒤 바꾼다 (UNIQUE가 중간에 걸리지 않게)")
    void swapNames() {
        givenProduct(ProductSaleStatus.ON_SALE, 3);
        List<String> namesAtFlush = new ArrayList<>();
        org.mockito.Mockito.doAnswer(call -> namesAtFlush.add(currentOption(701).getOptionName() + "|" + currentOption(702).getOptionName()))
                .when(optionRepository).flush();

        service.update(7L, edit(List.of("블랙"),
                new OptionItem(701L, "블랙", 1L, "블랙 / M", null, null, null, null, null),
                new OptionItem(702L, "블랙", 2L, "블랙 / S", null, null, null, null, null)));

        assertEquals(List.of("#701|#702", "블랙 / M|블랙 / S"), namesAtFlush);
    }

    @Test
    @DisplayName("수정: 판매 상태 - 살 수 있는 옵션이 없어지면 품절, 품절 상품에 재고가 생기면 판매중")
    void updateSaleStatus() {
        givenProduct(ProductSaleStatus.ON_SALE, 3);
        OptionItem stopS = new OptionItem(701L, "블랙", 1L, null, null, null, null, "STOPPED", null);
        assertEquals(ProductSaleStatus.SOLD_OUT, service.update(7L, edit(List.of("블랙"), stopS)).saleStatus());

        givenProduct(ProductSaleStatus.SOLD_OUT, 0);
        OptionItem fillM = new OptionItem(702L, "블랙", 2L, null, null, n("2"), null, null, null);
        AdminProductSavedDto result = service.update(7L, edit(List.of("블랙"), keep(701, "블랙", 1), fillM));
        assertEquals(ProductSaleStatus.ON_SALE, result.saleStatus());
        assertEquals(ProductOptionStatus.ON_SALE, currentOption(702).getOptionStatus());
    }

    @Test
    @DisplayName("수정: 소재·태그·실측은 같은 건 두고 바뀐 것만 고친다. 이름·소재·태그가 바뀌면 벡터 재생성 표시")
    void replaceLists() {
        givenProduct(ProductSaleStatus.ON_SALE, 3);
        ProductTagEntity tag21 = tagRepository.findByProductId(7L).get(1);
        MeasureEntity measureM = measureRepository.findByProductIdOrderBySizeIdAscMeasureIdAsc(7L).get(1);
        ProductMaterialEntity cotton = materialRepository.findByProductId(7L).get(0);

        service.update(7L, new AdminProductRequest(TSHIRT, null, "새 이름", "설명", n("30000"), List.of("블랙"),
                List.of(new MaterialItem(1L, n("90")), new MaterialItem(2L, n("10"))), List.of(11L, 12L),
                List.of(keep(701, "블랙", 1)), null));

        assertEquals(n("90"), cotton.getMaterialRatio());
        assertEquals(List.of(2L), saved(ProductMaterialEntity.class).stream().map(ProductMaterialEntity::getMaterialId).toList());
        assertEquals(List.of(12L), saved(ProductTagEntity.class).stream().map(ProductTagEntity::getTagId).toList());
        verify(tagRepository).deleteAll(List.of(tag21));
        // 실측을 안 보내면 그대로 두되, 남은 옵션(S)에 없는 사이즈(M)의 실측은 지운다
        verify(measureRepository).deleteAll(List.of(measureM));
        assertEquals("새 이름", current.getProductName());
        verify(vectorSyncMarker).markUpdated(eq(7L), any());
    }

    @Test
    @DisplayName("수정: 사용 중지된 태그(13)는 본문에 없어도 연결을 남기고, 그것만으로는 벡터를 다시 만들지 않는다. 사용 중인 태그는 빼면 지운다")
    void keepDisabledTagLink() {
        givenProduct(ProductSaleStatus.ON_SALE, 3);
        ProductTagEntity tag11 = TestEntities.create(ProductTagEntity.class, "productTagId", 1L, "productId", 7L, "tagId", 11L);
        ProductTagEntity tag21 = TestEntities.create(ProductTagEntity.class, "productTagId", 2L, "productId", 7L, "tagId", 21L);
        ProductTagEntity disabled = TestEntities.create(ProductTagEntity.class, "productTagId", 3L, "productId", 7L, "tagId", 13L);
        when(tagRepository.findByProductId(7L)).thenReturn(List.of(tag11, tag21, disabled));
        when(tagRepository.findDisabledTagIds(7L)).thenReturn(Set.of(13L));

        // 태그를 손대지 않고 저장 (화면이 보내는 것은 사용 중인 11·21)
        service.update(7L, edit(List.of("블랙"), keep(701, "블랙", 1)));
        verify(tagRepository).deleteAll(List.of());
        verify(vectorSyncMarker, never()).markUpdated(any(), any());

        // 사용 중인 21을 빼고 저장 → 21만 지운다
        service.update(7L, new AdminProductRequest(TSHIRT, null, "티셔츠", "설명", n("30000"), List.of("블랙"),
                List.of(new MaterialItem(1L, n("100"))), List.of(11L), List.of(keep(701, "블랙", 1)), null));
        verify(tagRepository).deleteAll(List.of(tag21));
        verify(vectorSyncMarker).markUpdated(eq(7L), any());
    }

    @Test
    @DisplayName("수정 거부: 없는·삭제된 상품 404, 다른 상품의 옵션 번호, 색상·사이즈 변경, 의류→가구, 재고가 그사이 바뀜 409")
    void updateRejected() {
        givenProduct(ProductSaleStatus.ON_SALE, 3);
        assertEquals(ErrorCode.PRODUCT_NOT_FOUND,
                assertThrows(BusinessException.class, () -> service.update(8L, edit(List.of("블랙"), keep(701, "블랙", 1)))).getErrorCode());
        assertUpdateErrors(edit(List.of("블랙"), keep(999, "블랙", 1)), "options[0].optionId");
        assertUpdateErrors(edit(List.of("블랙"), keep(704, "블랙", 2)), "options[0].optionId"); // 지운 옵션
        assertUpdateErrors(edit(List.of("블랙"), keep(701, "블랙", 2)), "options[0]");
        assertUpdateErrors(new AdminProductRequest(SOFA, null, "소파", "설명", n("1"), null, List.of(new MaterialItem(9L, null)), List.of(),
                List.of(new OptionItem(701L, null, null, null, null, null, null, null, spec("1", "1", "1"))), null), "categoryId");
        assertUpdateErrors(new AdminProductRequest(TSHIRT, null, "티", "설명", n("1"), List.of("블랙"), List.of(new MaterialItem(1L, n("100"))), null,
                List.of(), null), "options");
        BusinessException changed = assertThrows(BusinessException.class, () -> service.update(7L,
                edit(List.of("블랙"), new OptionItem(701L, "블랙", 1L, null, null, n("9"), 2, null, null))));
        assertEquals(List.of(ErrorCode.STOCK_CHANGED, "options[0].stock"), List.of(changed.getErrorCode(), changed.getErrors().get(0).field()));

        current = TestEntities.create(ProductEntity.class, "productId", 7L, "categoryId", TSHIRT, "saleStatus", ProductSaleStatus.DELETED);
        when(products.findForUpdate(7L)).thenReturn(Optional.of(current));
        assertEquals(ErrorCode.PRODUCT_NOT_FOUND,
                assertThrows(BusinessException.class, () -> service.update(7L, edit(List.of("블랙"), keep(701, "블랙", 1)))).getErrorCode());
    }

    @Test
    @DisplayName("수정 거부: 사진이 있는 색상·옵션을 빼면 400 (사진을 먼저 지운다)")
    void imagesBlockRemoval() {
        givenProduct(ProductSaleStatus.ON_SALE, 3);
        when(imageRepository.findByProductIdOrderBySortOrderAscProductImageIdAsc(7L)).thenReturn(List.of(
                TestEntities.create(ProductImageEntity.class, "productImageId", 1L, "productId", 7L, "productColorId", 32L,
                        "imageType", ProductImageType.FITTING),
                TestEntities.create(ProductImageEntity.class, "productImageId", 2L, "productId", 7L, "productOptionId", 702L,
                        "imageType", ProductImageType.PLACEMENT)));

        List<FieldErrorDto> errors = assertUpdateErrors(edit(List.of("블랙"), keep(701, "블랙", 1)), "colors", "options");
        assertTrue(errors.stream().anyMatch(e -> e.message().contains("'화이트' 색상")));
        assertTrue(errors.stream().anyMatch(e -> e.message().contains("'블랙 / M' 옵션")));
        assertEquals("Y", currentOption(702).getEnabled()); // 아무것도 바뀌지 않음
    }

    private List<FieldErrorDto> assertUpdateErrors(AdminProductRequest request, String... fields) {
        BusinessException e = assertThrows(BusinessException.class, () -> service.update(7L, request));
        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals(Stream.of(fields).sorted().toList(), e.getErrors().stream().map(FieldErrorDto::field).sorted().toList());
        assertEquals(List.of(), saved);
        return e.getErrors();
    }

    // ── 도우미 ──

    private List<FieldErrorDto> assertErrors(AdminProductRequest request, String... fields) {
        BusinessException e = assertThrows(BusinessException.class, () -> service.create(request));
        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals(Stream.of(fields).sorted().toList(), e.getErrors().stream().map(FieldErrorDto::field).sorted().toList());
        assertEquals(List.of(), saved);
        verifyNoInteractions(vectorSyncMarker);
        return e.getErrors();
    }

    private AdminProductRequest clothes(List<String> colors, List<OptionItem> options, List<Long> tagIds) {
        return new AdminProductRequest(TSHIRT, null, "티셔츠", "설명", n("30000"), colors, List.of(new MaterialItem(1L, n("100"))), tagIds, options, null);
    }

    private AdminProductRequest withMaterials(MaterialItem... materials) {
        return new AdminProductRequest(TSHIRT, null, "티셔츠", "설명", n("30000"), List.of("블랙"), Arrays.asList(materials), null, null, null);
    }

    private AdminProductRequest furniture(List<MaterialItem> materials, List<OptionItem> options, List<MeasureGroup> measures) {
        return new AdminProductRequest(SOFA, null, "소파", "설명", n("1"), null, materials, null, options, measures);
    }

    private OptionItem option(String color, Long sizeId, String stock) {
        return new OptionItem(null, color, sizeId, null, null, n(stock), null, null, null);
    }

    private FurnitureSpec spec(String width, String depth, String height) {
        return new FurnitureSpec(n(width), n(depth), n(height));
    }

    private static BigDecimal n(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    private static CategoryEntity category(long id, Long parentId, String name, String type) {
        return TestEntities.create(CategoryEntity.class, "categoryId", id, "parentCategoryId", parentId, "categoryName", name, "categoryType", type);
    }

    private static MaterialEntity material(long id, long categoryId, String name) {
        return TestEntities.create(MaterialEntity.class, "materialId", id, "categoryId", categoryId, "materialName", name);
    }

    private static SizeEntity size(long id, String name) {
        return TestEntities.create(SizeEntity.class, "sizeId", id, "sizeName", name);
    }

    private static TagEntity tag(long id, long groupId, String name, String enabled) {
        return TestEntities.create(TagEntity.class, "tagId", id, "tagGroupId", groupId, "tagName", name, "enabled", enabled);
    }

    private static TagGroupEntity group(long id, long categoryId, String name) {
        return TestEntities.create(TagGroupEntity.class, "tagGroupId", id, "categoryId", categoryId, "groupName", name);
    }

    private <T> List<T> saved(Class<T> type) {
        return saved.stream().filter(type::isInstance).map(type::cast).toList();
    }

    @SafeVarargs
    private static <E> void stubFind(JpaRepository<E, Long> repository, java.util.function.Function<E, Long> id, E... rows) {
        lenient().when(repository.findById(any())).thenAnswer(call -> Stream.of(rows)
                .filter(row -> id.apply(row).equals(call.getArgument(0))).findFirst().map(Optional::of).orElse(Optional.empty()));
        lenient().when(repository.findAllById(anySet())).thenAnswer(call -> Stream.of(rows)
                .filter(row -> ((Collection<?>) call.getArgument(0)).contains(id.apply(row))).toList());
    }

    // 저장하면 번호를 붙이고 saved에 모은다
    @SuppressWarnings("unchecked")
    private <E, R extends JpaRepository<E, Long>> R stubSave(Class<R> type, String idField) {
        R repository = mock(type);
        lenient().when(repository.save(any())).thenAnswer(call -> keep(call.getArgument(0), idField));
        lenient().when(repository.saveAll(anyList())).thenAnswer(call -> ((List<E>) call.getArgument(0)).stream()
                .map(entity -> keep(entity, idField)).toList());
        return repository;
    }

    private <E> E keep(E entity, String idField) {
        ReflectionTestUtils.setField(entity, idField, nextId.incrementAndGet());
        saved.add(entity);
        return entity;
    }
}
