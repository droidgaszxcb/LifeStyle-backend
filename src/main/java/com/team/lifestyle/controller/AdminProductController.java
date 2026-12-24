package com.team.lifestyle.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.AdminProductSavedDto;
import com.team.lifestyle.dto.AdminProductImageRequest;
import com.team.lifestyle.dto.AdminProductOptionDto;
import com.team.lifestyle.dto.AdminProductRequest;
import com.team.lifestyle.dto.AdminProductStatusDto;
import com.team.lifestyle.dto.AdminProductStatusRequest;
import com.team.lifestyle.dto.AdminProductSummaryDto;
import com.team.lifestyle.dto.AdminStockDto;
import com.team.lifestyle.dto.AdminStockRequest;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.dto.ProductDetailDto.ImageInfo;
import com.team.lifestyle.service.AdminProductImageService;
import com.team.lifestyle.service.AdminProductService;
import com.team.lifestyle.service.AdminProductWriteService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 관리자 상품 관리. /api/admin/** 는 SecurityConfig에서 ADMIN만 (아니면 403, 비로그인 401)
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@Tag(name = "관리자 - 상품", description = "상품 목록·등록·수정, 판매 상태 변경·삭제, 옵션별 재고 조회·수정, 상품 이미지 업로드·삭제 (ADMIN만)")
public class AdminProductController {

    private final AdminProductService adminProductService;
    private final AdminProductImageService adminProductImageService;
    private final AdminProductWriteService adminProductWriteService;

    @Operation(summary = "상품 목록",
            description = "saleStatus = ON_SALE / SOLD_OUT / STOPPED / DELETED (없으면 전부, 판매 중지·삭제 상품도 보임), "
                    + "categoryId = 카테고리(상위면 하위까지), keyword = 상품명·브랜드·태그·카테고리(여러 단어면 모두 맞는 상품). 최근 등록순. "
                    + "totalStock = 옵션 재고 합계(삭제된 옵션 제외)")
    @GetMapping("/products")
    public PageResponseDto<AdminProductSummaryDto> getProducts(
            @RequestParam(name = "saleStatus", required = false) String saleStatus,
            @RequestParam(name = "categoryId", required = false) Long categoryId,
            @RequestParam(name = "keyword", required = false) String keyword,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return adminProductService.getProducts(saleStatus, categoryId, keyword, page, size);
    }

    @Operation(summary = "상품 등록",
            description = "하위 카테고리(티셔츠·소파 등)에 등록. 색상·옵션·소재·태그·실측을 한 번에 저장하고 하나라도 틀리면 아무것도 저장하지 않는다. "
                    + "의류: colors 1개 이상, 소재 ratio 합계 100, 옵션마다 sizeId(옵션이 없으면 재고 0인 기본 옵션 생성). "
                    + "가구: 옵션 1개 이상 + 옵션마다 furnitureSpec(mm), 소재 ratio 없이. "
                    + "카테고리의 필수 분류마다 태그 1개 이상. 재고가 모두 0이면 SOLD_OUT으로 등록. "
                    + "틀린 곳은 errors에 모두 담아 400. 이미지는 등록 후 상품 이미지 업로드로")
    @PostMapping("/products")
    public ResponseEntity<AdminProductSavedDto> createProduct(@RequestBody(required = false) AdminProductRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminProductWriteService.create(request));
    }

    @Operation(summary = "상품 수정",
            description = "등록과 같은 본문. 색상·소재·태그는 보낸 목록으로 전체 교체, measures는 안 보내면 그대로. "
                    + "options: optionId가 있으면 그 옵션 수정(색상·사이즈는 못 바꿈, stock 생략 시 그대로, "
                    + "expectedStock이 지금 재고와 다르면 409), 없으면 새 옵션. 빠진 옵션은 enabled='N'. "
                    + "optionStatus = ON_SALE / STOPPED (재고 0이면 SOLD_OUT). 의류↔가구로는 카테고리 변경 불가. "
                    + "사진이 있는 색상·옵션을 빼면 400 (사진 먼저 삭제). 살 수 있는 옵션이 없어지면 품절, 생기면 품절 해제. "
                    + "이름·설명·카테고리·브랜드·소재·태그가 바뀌면 벡터 재생성 표시. 없거나 삭제된 상품 404")
    @PutMapping("/products/{productId}")
    public AdminProductSavedDto updateProduct(@PathVariable("productId") Long productId,
            @RequestBody(required = false) AdminProductRequest request) {
        return adminProductWriteService.update(productId, request);
    }

    @Operation(summary = "판매 상태 변경",
            description = "{ saleStatus } = ON_SALE / SOLD_OUT / STOPPED (DELETED는 400, 상품 삭제로만). "
                    + "ON_SALE로 열어도 살 수 있는 옵션이 없으면 SOLD_OUT으로 응답. 이미 그 상태면 그대로 200. "
                    + "SOLD_OUT은 재입고하면 자동으로 풀리므로 계속 막아 두려면 STOPPED. "
                    + "판매 중지는 AI 검색 벡터 삭제, 다시 열면 재생성 작업으로 표시. 없거나 삭제된 상품 404")
    @PatchMapping("/products/{productId}/status")
    public AdminProductStatusDto changeStatus(@PathVariable("productId") Long productId,
            @RequestBody(required = false) AdminProductStatusRequest request) {
        return adminProductService.changeStatus(productId, request);
    }

    @Operation(summary = "상품 삭제",
            description = "소프트 삭제(판매 상태 = DELETED). 주문·리뷰 기록은 남고 쇼핑 화면에서 빠진다. 되돌릴 수 없음. "
                    + "AI 검색 벡터도 삭제 작업으로 표시. 없거나 이미 삭제된 상품 404")
    @DeleteMapping("/products/{productId}")
    public ResponseEntity<Void> deleteProduct(@PathVariable("productId") Long productId) {
        adminProductService.delete(productId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "옵션별 재고 조회",
            description = "삭제된 옵션만 빼고 판매중지·품절 옵션까지 모두. 없는 상품 404")
    @GetMapping("/products/{productId}/options")
    public List<AdminProductOptionDto> getOptions(@PathVariable("productId") Long productId) {
        return adminProductService.getOptions(productId);
    }

    @Operation(summary = "재고 수정",
            description = "{ stock, expectedStock(선택) }. stock = 0 이상 정수(최대 1,000,000). 0이면 옵션 품절, "
                    + "품절에서 채우면 판매중(판매중지는 그대로). 살 수 있는 옵션이 다 떨어지면 상품도 품절, 재입고하면 판매중 "
                    + "(판매중지·삭제 상품은 그대로). expectedStock = 화면에서 보던 재고, 그사이 주문으로 바뀌었으면 409. "
                    + "없거나 삭제된 옵션 404")
    @PatchMapping("/options/{optionId}/stock")
    public AdminStockDto changeStock(@PathVariable("optionId") Long optionId,
            @RequestBody(required = false) AdminStockRequest request) {
        return adminProductService.changeStock(optionId, request);
    }

    @Operation(summary = "상품 이미지 업로드",
            description = "multipart/form-data, 한 번에 1장: image(jpg·png·webp, 10MB 이하), "
                    + "imageType = MAIN / DETAIL / FITTING / PLACEMENT, productColorId(FITTING은 필수), "
                    + "productOptionId(PLACEMENT는 필수), sortOrder(DETAIL만, 없으면 맨 뒤). "
                    + "상세 10장, 피팅 색상당 1장, 배치 옵션당 1장 초과 409. "
                    + "대표는 교체할 때만 2장까지: 새 대표를 올리고 기존 대표를 삭제하면 새 대표로 바뀐다")
    @PostMapping(value = "/products/{productId}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImageInfo> uploadImage(@PathVariable("productId") Long productId,
            @ModelAttribute AdminProductImageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminProductImageService.upload(productId, request));
    }

    @Operation(summary = "상품 이미지 삭제",
            description = "DB와 파일을 같이 삭제 (다른 이미지가 같은 파일을 쓰면 파일은 남긴다). "
                    + "하나뿐인 대표 이미지는 409, 이 상품의 이미지가 아니면 404")
    @DeleteMapping("/products/{productId}/images/{imageId}")
    public ResponseEntity<Void> deleteImage(@PathVariable("productId") Long productId,
            @PathVariable("imageId") Long imageId) {
        adminProductImageService.delete(productId, imageId);
        return ResponseEntity.noContent().build();
    }
}
