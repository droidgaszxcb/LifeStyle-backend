package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.test.util.ReflectionTestUtils;

import com.team.lifestyle.dto.AdminProductCreatedDto;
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
import com.team.lifestyle.entity.ProductMaterialEntity;
import com.team.lifestyle.entity.ProductOptionEntity;
import com.team.lifestyle.entity.ProductTagEntity;
import com.team.lifestyle.entity.SizeEntity;
import com.team.lifestyle.entity.TagEntity;
import com.team.lifestyle.entity.TagGroupEntity;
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
        stubFind(sizes, SizeEntity::getSizeId, size(1, "S"), size(2, "M"));
        TagRepository tags = mock(TagRepository.class);
        stubFind(tags, TagEntity::getTagId, tag(11, 1, "캐주얼", "Y"), tag(12, 1, "미니멀", "Y"), tag(13, 1, "옛날태그", "N"),
                tag(21, 2, "봄", "Y"), tag(51, 5, "모던", "Y"), tag(81, 8, "웜톤", "Y"));
        TagGroupRepository groups = mock(TagGroupRepository.class);
        stubFind(groups, TagGroupEntity::getTagGroupId, group(1, 1, "스타일"), group(2, 1, "계절"), group(5, 2, "인테리어 스타일"),
                group(8, 3, "색감"));

        ProductRepository products = stubSave(ProductRepository.class, "productId");
        service = new AdminProductWriteService(
                new AdminProductFormChecker(categories, brands, materials, sizes, tags, groups, categoryTagGroupRepository),
                products,
                stubSave(ProductColorRepository.class, "productColorId"),
                stubSave(ProductOptionRepository.class, "productOptionId"),
                stubSave(FurnitureSpecRepository.class, "furnitureSpecId"),
                stubSave(MeasureRepository.class, "measureId"),
                stubSave(ProductMaterialRepository.class, "productMaterialId"),
                stubSave(ProductTagRepository.class, "productTagId"),
                vectorSyncMarker);
    }

    // ── 저장 ──

    @Test
    @DisplayName("의류: 상품·색상·옵션·소재·태그·실측을 저장하고 벡터 작업을 만든다. 옵션 이름은 색상 / 사이즈")
    void createClothes() {
        AdminProductCreatedDto result = service.create(new AdminProductRequest(TSHIRT, 1L, "  워시드 티셔츠 ", "부드러운 면", n("39000"),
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
        assertEquals(List.of("블랙", "화이트"), result.colors().stream().map(AdminProductCreatedDto.Color::colorName).toList());
        assertEquals(options.stream().map(ProductOptionEntity::getProductOptionId).toList(),
                result.options().stream().map(AdminProductCreatedDto.Option::optionId).toList());
    }

    @Test
    @DisplayName("가구: 옵션마다 치수를 저장하고, 색상·이름이 없으면 '기본' 옵션, 공용 소재(가죽)도 쓸 수 있다")
    void createFurniture() {
        service.create(new AdminProductRequest(SOFA, null, "소파", "설명", n("990000"), null,
                List.of(new MaterialItem(9L, null), new MaterialItem(18L, null)), null,
                List.of(new OptionItem(null, null, null, null, n("2"), spec("1800", "850.5", "740"))), null));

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
        AdminProductCreatedDto result = service.create(clothes(List.of("블랙", "화이트"), null, List.of(11L)));

        assertEquals(ProductSaleStatus.SOLD_OUT, result.saleStatus());
        assertEquals(List.of("블랙", "화이트"), result.options().stream().map(AdminProductCreatedDto.Option::optionName).toList());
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
                        List.of(new OptionItem(null, null, null, n("-1"), n("1.5"), null)), null),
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
                "options[0].color", "options[1].color");
        assertErrors(clothes(List.of("블랙"), List.of(option("블랙", 1L, "1"),
                new OptionItem("블랙", 1L, "다른 이름", null, n("1"), null)), null), "options[1].sizeId");
        assertErrors(clothes(List.of("블랙"), Arrays.asList(new OptionItem("블랙", 99L, null, null, n("1000001"), spec("1", "1", "1")), null), null),
                "options[0].sizeId", "options[0].furnitureSpec", "options[0].stock", "options[1]");
        assertErrors(clothes(List.of("블랙", " 블랙 ", ""), null, null), "colors[1]", "colors[2]");
    }

    @Test
    @DisplayName("가구: 옵션 없음, 치수 없음·0 이하, 사이즈·혼용률·실측을 보냄, 이름이 겹침 → 400")
    void furnitureOptions() {
        assertErrors(furniture(List.of(new MaterialItem(9L, null)), null, null), "options");
        assertErrors(furniture(List.of(new MaterialItem(9L, n("100"))), List.of(
                        new OptionItem(null, 1L, "A", null, n("1"), null),
                        new OptionItem(null, null, "A", null, n("1"), spec("0", null, "1"))),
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
        return new OptionItem(color, sizeId, null, null, n(stock), null);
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
