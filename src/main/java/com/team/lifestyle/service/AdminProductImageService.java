package com.team.lifestyle.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.team.lifestyle.dto.AdminProductImageRequest;
import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;
import com.team.lifestyle.dto.ProductDetailDto.ImageInfo;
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

import lombok.RequiredArgsConstructor;

// 관리자 상품 이미지 업로드·삭제 (명세 F-ADM-04). 파일 저장은 ImageStorageService
@Service
@RequiredArgsConstructor
public class AdminProductImageService {

    private static final int MAX_DETAIL = 10;
    private static final int MAX_SORT_ORDER = 1000;
    // 대표는 1장이지만, 교체하는 동안(새 대표 업로드 → 기존 대표 삭제)만 2장이 된다
    private static final int MAX_MAIN_WHILE_REPLACING = 2;

    private final ProductRepository productRepository;
    private final ProductColorRepository productColorRepository;
    private final ProductOptionRepository productOptionRepository;
    private final ProductImageRepository productImageRepository;
    private final ImageStorageService imageStorageService;

    @Value("${app.image.base-url}")
    private String imageBaseUrl;

    // ── 업로드 ──

    @Transactional
    public ImageInfo upload(Long productId, AdminProductImageRequest request) {
        // 1. 입력값 확인 (틀린 칸을 한 번에 모두 알려 준다)
        ProductImageType type = checkInput(request);

        // 2. 상품을 잠근다. 같은 상품에 동시에 올려도 장수 확인을 나란히 통과하지 못한다
        lockProduct(productId);

        // 3. 색상·옵션이 이 상품의 것인지
        checkColorAndOption(productId, request);

        // 4. 장수 확인
        List<ProductImageEntity> images = productImageRepository.findByProductIdOrderBySortOrderAscProductImageIdAsc(productId);
        checkLimit(images, type, request);

        // 5. 파일 저장 → DB 저장. DB 저장이 실패해 롤백되면 파일도 지워진다
        String path = imageStorageService.save(request.getImage(), "products/" + productId);
        ProductImageEntity image = productImageRepository.save(ProductImageEntity.create(productId, type, path,
                request.getProductColorId(), request.getProductOptionId(), sortOrder(images, type, request.getSortOrder())));
        return new ImageInfo(image.getProductImageId(), type, imageBaseUrl + path,
                image.getProductColorId(), image.getProductOptionId(), image.getSortOrder());
    }

    // ── 삭제 ──

    @Transactional
    public void delete(Long productId, Long imageId) {
        lockProduct(productId);

        ProductImageEntity image = productImageRepository.findById(imageId)
                .filter(found -> found.getProductId().equals(productId))
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_IMAGE_NOT_FOUND));
        if (image.getImageType() == ProductImageType.MAIN) {
            long mainCount = productImageRepository.findByProductIdOrderBySortOrderAscProductImageIdAsc(productId).stream()
                    .filter(other -> other.getImageType() == ProductImageType.MAIN)
                    .count();
            if (mainCount <= 1) {
                throw new BusinessException(ErrorCode.MAIN_IMAGE_REQUIRED);
            }
        }

        // 다른 이미지가 같은 파일을 쓰고 있으면 DB 행만 지운다 (대표 사진을 지웠는데 피팅 사진까지 깨지는 것 방지)
        boolean fileShared = productImageRepository.existsByImagePathAndProductImageIdNot(image.getImagePath(), imageId);
        productImageRepository.delete(image);
        if (!fileShared) {
            imageStorageService.deleteAfterCommit(List.of(image.getImagePath()));
        }
    }

    // ── 확인 ──

    private ProductImageType checkInput(AdminProductImageRequest request) {
        List<FieldErrorDto> errors = new ArrayList<>();

        MultipartFile file = request.getImage();
        if (file == null || file.isEmpty()) {
            errors.add(new FieldErrorDto("image", "사진을 선택해 주세요."));
        } else if (!ImageStorageService.isAllowedImage(file)) {
            errors.add(new FieldErrorDto("image", "jpg, png, webp 이미지만 올릴 수 있습니다."));
        }

        ProductImageType type = parseType(request.getImageType());
        if (type == null) {
            errors.add(new FieldErrorDto("imageType", "MAIN, DETAIL, FITTING, PLACEMENT 중 하나여야 합니다."));
        }
        // 피팅 사진은 색상 단위, 배치 사진은 옵션 단위. 다른 쪽 번호까지 오면 무엇에 연결할지 애매해서 받지 않는다
        if (type == ProductImageType.FITTING) {
            if (request.getProductColorId() == null) {
                errors.add(new FieldErrorDto("productColorId", "피팅 사진은 색상을 선택해 주세요."));
            }
            if (request.getProductOptionId() != null) {
                errors.add(new FieldErrorDto("productOptionId", "피팅 사진은 옵션이 아니라 색상에 연결합니다."));
            }
        }
        if (type == ProductImageType.PLACEMENT) {
            if (request.getProductOptionId() == null) {
                errors.add(new FieldErrorDto("productOptionId", "배치 사진은 옵션을 선택해 주세요."));
            }
            if (request.getProductColorId() != null) {
                errors.add(new FieldErrorDto("productColorId", "배치 사진은 색상이 아니라 옵션에 연결합니다."));
            }
        }
        if (request.getSortOrder() != null && (request.getSortOrder() < 1 || request.getSortOrder() > MAX_SORT_ORDER)) {
            errors.add(new FieldErrorDto("sortOrder", "순서는 1~1,000 사이여야 합니다."));
        }

        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, errors);
        }
        return type;
    }

    private ProductImageType parseType(String value) {
        try {
            return value == null ? null : ProductImageType.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // 없거나 삭제된 상품이면 404. 판매 중지 상품은 사진을 바꿀 수 있다
    private void lockProduct(Long productId) {
        productRepository.findForUpdate(productId)
                .filter(product -> product.getSaleStatus() != ProductSaleStatus.DELETED)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
    }

    private void checkColorAndOption(Long productId, AdminProductImageRequest request) {
        if (request.getProductColorId() != null) {
            productColorRepository.findById(request.getProductColorId())
                    .filter(color -> color.getProductId().equals(productId))
                    .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_INPUT, "productColorId", "이 상품의 색상이 아닙니다."));
        }
        if (request.getProductOptionId() != null) {
            productOptionRepository.findById(request.getProductOptionId())
                    .filter(ProductOptionEntity::isEnabled)
                    .filter(option -> option.getProductId().equals(productId))
                    .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_INPUT, "productOptionId", "이 상품의 옵션이 아닙니다."));
        }
    }

    private void checkLimit(List<ProductImageEntity> images, ProductImageType type, AdminProductImageRequest request) {
        List<ProductImageEntity> sameType = images.stream().filter(image -> image.getImageType() == type).toList();
        String message = switch (type) {
            case MAIN -> sameType.size() >= MAX_MAIN_WHILE_REPLACING
                    ? "대표 사진이 이미 2장입니다. 기존 대표 사진을 먼저 삭제해 주세요." : null;
            case DETAIL -> sameType.size() >= MAX_DETAIL
                    ? "상세 사진은 최대 " + MAX_DETAIL + "장까지 올릴 수 있습니다." : null;
            case FITTING -> sameType.stream().anyMatch(image -> request.getProductColorId().equals(image.getProductColorId()))
                    ? "이 색상의 피팅 사진이 이미 있습니다. 기존 사진을 먼저 삭제해 주세요." : null;
            case PLACEMENT -> sameType.stream().anyMatch(image -> request.getProductOptionId().equals(image.getProductOptionId()))
                    ? "이 옵션의 배치 사진이 이미 있습니다. 기존 사진을 먼저 삭제해 주세요." : null;
        };
        if (message != null) {
            throw new BusinessException(ErrorCode.PRODUCT_IMAGE_LIMIT_EXCEEDED, "image", message);
        }
    }

    // 상세: 보낸 순서 그대로, 없으면 맨 뒤. 대표: 항상 기존 대표 뒤 (기존 대표를 지워야 새 대표로 바뀐다)
    // 피팅·배치: 색상·옵션당 1장이라 순서가 없다
    private int sortOrder(List<ProductImageEntity> images, ProductImageType type, Integer requested) {
        if (type == ProductImageType.FITTING || type == ProductImageType.PLACEMENT) {
            return 1;
        }
        if (type == ProductImageType.DETAIL && requested != null) {
            return requested;
        }
        return images.stream()
                .filter(image -> image.getImageType() == type)
                .mapToInt(ProductImageEntity::getSortOrder)
                .max()
                .orElse(0) + 1;
    }
}
