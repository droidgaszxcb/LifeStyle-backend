package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import com.team.lifestyle.dto.AdminProductImageRequest;
import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;
import com.team.lifestyle.dto.ProductDetailDto.ImageInfo;
import com.team.lifestyle.entity.ProductColorEntity;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductImageEntity;
import com.team.lifestyle.entity.ProductOptionEntity;
import com.team.lifestyle.enums.ProductImageType;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.ProductColorRepository;
import com.team.lifestyle.repository.ProductImageRepository;
import com.team.lifestyle.repository.ProductOptionRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.support.TestEntities;

@ExtendWith(MockitoExtension.class)
class AdminProductImageServiceTest {

    private static final Long PRODUCT = 7L;

    @Mock private ProductRepository productRepository;
    @Mock private ProductColorRepository productColorRepository;
    @Mock private ProductOptionRepository productOptionRepository;
    @Mock private ProductImageRepository productImageRepository;
    @Mock private ImageStorageService imageStorageService;

    @InjectMocks
    private AdminProductImageService service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "imageBaseUrl", "/images/");
    }

    private AdminProductImageRequest request(String type, Long colorId, Long optionId, Integer sortOrder) {
        AdminProductImageRequest request = new AdminProductImageRequest();
        request.setImage(new MockMultipartFile("image", "a.jpg", "image/jpeg", new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF }));
        request.setImageType(type);
        request.setProductColorId(colorId);
        request.setProductOptionId(optionId);
        request.setSortOrder(sortOrder);
        return request;
    }

    private ProductImageEntity image(long id, ProductImageType type, Long colorId, Long optionId, int sortOrder) {
        return TestEntities.create(ProductImageEntity.class, "productImageId", id, "productId", PRODUCT, "imageType", type,
                "productColorId", colorId, "productOptionId", optionId, "imagePath", "products/7/" + id + ".jpg",
                "sortOrder", sortOrder);
    }

    private void product(ProductSaleStatus status) {
        when(productRepository.findForUpdate(PRODUCT)).thenReturn(Optional.of(
                TestEntities.create(ProductEntity.class, "productId", PRODUCT, "saleStatus", status)));
    }

    private void currentImages(ProductImageEntity... images) {
        when(productImageRepository.findByProductIdOrderBySortOrderAscProductImageIdAsc(PRODUCT)).thenReturn(Arrays.asList(images));
    }

    private void saveWorks() {
        when(imageStorageService.save(any(), eq("products/7"))).thenReturn("products/7/new.jpg");
        when(productImageRepository.save(any())).thenAnswer(call -> {
            ProductImageEntity saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "productImageId", 99L);
            return saved;
        });
    }

    private ErrorCode uploadError(AdminProductImageRequest request) {
        ErrorCode code = assertThrows(BusinessException.class, () -> service.upload(PRODUCT, request)).getErrorCode();
        verify(imageStorageService, never()).save(any(), anyString());
        verify(productImageRepository, never()).save(any());
        return code;
    }

    // ── 업로드 ──

    @Test
    @DisplayName("상세: 순서를 안 보내면 맨 뒤(대표 순서는 세지 않음), 판매중지 상품도 올릴 수 있다")
    void detailGoesLast() {
        product(ProductSaleStatus.STOPPED);
        currentImages(image(1, ProductImageType.MAIN, null, null, 9), image(2, ProductImageType.DETAIL, null, null, 3));
        saveWorks();

        ImageInfo result = service.upload(PRODUCT, request("detail", null, null, null));

        assertEquals(new ImageInfo(99L, ProductImageType.DETAIL, "/images/products/7/new.jpg", null, null, 4), result);
    }

    @Test
    @DisplayName("상세: 순서를 보내면 그대로 저장한다")
    void detailKeepsSortOrder() {
        product(ProductSaleStatus.ON_SALE);
        currentImages(image(2, ProductImageType.DETAIL, null, null, 3));
        saveWorks();
        assertEquals(2, service.upload(PRODUCT, request("DETAIL", null, null, 2)).sortOrder());
    }

    @Test
    @DisplayName("대표: 순서를 보내도 무시하고 기존 대표 뒤에 둔다 (기존 대표를 지워야 바뀐다)")
    void newMainGoesAfterOldMain() {
        product(ProductSaleStatus.ON_SALE);
        currentImages(image(1, ProductImageType.MAIN, null, null, 1));
        saveWorks();
        assertEquals(2, service.upload(PRODUCT, request("MAIN", null, null, 1)).sortOrder());
    }

    @Test
    @DisplayName("피팅: 다른 색상의 피팅 사진이 있어도 이 색상이 없으면 올릴 수 있다")
    void fittingPerColor() {
        product(ProductSaleStatus.ON_SALE);
        when(productColorRepository.findById(11L)).thenReturn(Optional.of(
                TestEntities.create(ProductColorEntity.class, "productColorId", 11L, "productId", PRODUCT)));
        currentImages(image(3, ProductImageType.FITTING, 10L, null, 1));
        saveWorks();
        assertEquals(11L, service.upload(PRODUCT, request("FITTING", 11L, null, null)).productColorId());
    }

    @Test
    @DisplayName("장수 초과 409: 대표 3장째, 상세 11장째, 같은 색상 피팅, 같은 옵션 배치")
    void limits() {
        product(ProductSaleStatus.ON_SALE);
        currentImages(image(1, ProductImageType.MAIN, null, null, 1), image(2, ProductImageType.MAIN, null, null, 2));
        assertEquals(ErrorCode.PRODUCT_IMAGE_LIMIT_EXCEEDED, uploadError(request("MAIN", null, null, null)));

        currentImages(IntStream.rangeClosed(1, 10).mapToObj(i -> image(i, ProductImageType.DETAIL, null, null, i))
                .toArray(ProductImageEntity[]::new));
        assertEquals(ErrorCode.PRODUCT_IMAGE_LIMIT_EXCEEDED, uploadError(request("DETAIL", null, null, null)));

        when(productColorRepository.findById(10L)).thenReturn(Optional.of(
                TestEntities.create(ProductColorEntity.class, "productColorId", 10L, "productId", PRODUCT)));
        currentImages(image(3, ProductImageType.FITTING, 10L, null, 1));
        assertEquals(ErrorCode.PRODUCT_IMAGE_LIMIT_EXCEEDED, uploadError(request("FITTING", 10L, null, null)));

        when(productOptionRepository.findById(20L)).thenReturn(Optional.of(
                TestEntities.create(ProductOptionEntity.class, "productOptionId", 20L, "productId", PRODUCT, "enabled", "Y")));
        currentImages(image(4, ProductImageType.PLACEMENT, null, 20L, 1));
        assertEquals(ErrorCode.PRODUCT_IMAGE_LIMIT_EXCEEDED, uploadError(request("PLACEMENT", null, 20L, null)));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "FITTING, -, -, -, productColorId",
            "FITTING, 1, 2, -, productOptionId",
            "PLACEMENT, -, -, -, productOptionId",
            "PLACEMENT, 1, 2, -, productColorId",
            "POSTER, -, -, -, imageType",
            "-, -, -, -, imageType",
            "DETAIL, -, -, 0, sortOrder",
            "DETAIL, -, -, 1001, sortOrder" })
    @DisplayName("입력 오류 400: 상품을 잠그기 전에 막는다")
    void invalidInput(String type, Long colorId, Long optionId, Integer sortOrder, String field) {
        BusinessException e = assertThrows(BusinessException.class,
                () -> service.upload(PRODUCT, request(type, colorId, optionId, sortOrder)));
        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals(List.of(field), e.getErrors().stream().map(FieldErrorDto::field).toList());
        verifyNoInteractions(productRepository, imageStorageService);
    }

    @Test
    @DisplayName("파일이 없거나 빈 파일, 이미지가 아니면 400")
    void invalidFile() {
        AdminProductImageRequest request = request("MAIN", null, null, null);
        request.setImage(null);
        assertEquals(ErrorCode.INVALID_INPUT, uploadError(request));
        request.setImage(new MockMultipartFile("image", "a.jpg", "image/jpeg", new byte[0]));
        assertEquals(ErrorCode.INVALID_INPUT, uploadError(request));
        request.setImage(new MockMultipartFile("image", "a.gif", "image/gif", new byte[] { 1 }));
        assertEquals(ErrorCode.INVALID_INPUT, uploadError(request));
    }

    @Test
    @DisplayName("다른 상품의 색상, 다른 상품의 옵션, 삭제된 옵션은 400")
    void colorAndOptionMustBelongToProduct() {
        product(ProductSaleStatus.ON_SALE);
        when(productColorRepository.findById(10L)).thenReturn(Optional.of(
                TestEntities.create(ProductColorEntity.class, "productColorId", 10L, "productId", 8L)));
        assertEquals(ErrorCode.INVALID_INPUT, uploadError(request("FITTING", 10L, null, null)));

        when(productOptionRepository.findById(20L)).thenReturn(
                Optional.of(TestEntities.create(ProductOptionEntity.class, "productId", 8L, "enabled", "Y")),
                Optional.of(TestEntities.create(ProductOptionEntity.class, "productId", PRODUCT, "enabled", "N")));
        assertEquals(ErrorCode.INVALID_INPUT, uploadError(request("PLACEMENT", null, 20L, null)));
        assertEquals(ErrorCode.INVALID_INPUT, uploadError(request("PLACEMENT", null, 20L, null)));
    }

    @Test
    @DisplayName("없는 상품·삭제된 상품은 404")
    void productNotFound() {
        when(productRepository.findForUpdate(PRODUCT)).thenReturn(Optional.empty());
        assertEquals(ErrorCode.PRODUCT_NOT_FOUND, uploadError(request("MAIN", null, null, null)));
        product(ProductSaleStatus.DELETED);
        assertEquals(ErrorCode.PRODUCT_NOT_FOUND, uploadError(request("MAIN", null, null, null)));
    }

    // ── 삭제 ──

    @Test
    @DisplayName("하나뿐인 대표는 409, 새 대표를 올린 뒤에는 지울 수 있다")
    void mainNeedsReplacement() {
        ProductImageEntity main = image(1, ProductImageType.MAIN, null, null, 1);
        product(ProductSaleStatus.ON_SALE);
        when(productImageRepository.findById(1L)).thenReturn(Optional.of(main));
        currentImages(main, image(2, ProductImageType.DETAIL, null, null, 1));
        assertEquals(ErrorCode.MAIN_IMAGE_REQUIRED,
                assertThrows(BusinessException.class, () -> service.delete(PRODUCT, 1L)).getErrorCode());
        verify(productImageRepository, never()).delete(any());

        currentImages(main, image(5, ProductImageType.MAIN, null, null, 2));
        service.delete(PRODUCT, 1L);
        verify(productImageRepository).delete(main);
        verify(imageStorageService).deleteAfterCommit(List.of("products/7/1.jpg"));
    }

    @Test
    @DisplayName("다른 이미지가 같은 파일을 쓰면 DB 행만 지우고 파일은 남긴다")
    void keepsSharedFile() {
        ProductImageEntity fitting = image(3, ProductImageType.FITTING, 10L, null, 1);
        product(ProductSaleStatus.ON_SALE);
        when(productImageRepository.findById(3L)).thenReturn(Optional.of(fitting));
        when(productImageRepository.existsByImagePathAndProductImageIdNot("products/7/3.jpg", 3L)).thenReturn(true);

        service.delete(PRODUCT, 3L);

        verify(productImageRepository).delete(fitting);
        verify(imageStorageService, never()).deleteAfterCommit(anyList());
    }

    @Test
    @DisplayName("다른 상품의 이미지 번호면 404")
    void imageOfOtherProduct() {
        product(ProductSaleStatus.ON_SALE);
        when(productImageRepository.findById(3L)).thenReturn(Optional.of(
                TestEntities.create(ProductImageEntity.class, "productImageId", 3L, "productId", 8L)));
        assertEquals(ErrorCode.PRODUCT_IMAGE_NOT_FOUND,
                assertThrows(BusinessException.class, () -> service.delete(PRODUCT, 3L)).getErrorCode());
        verify(productImageRepository, never()).delete(any());
    }
}
