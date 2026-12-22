package com.team.lifestyle.dto;

import org.springframework.web.multipart.MultipartFile;

import lombok.Getter;
import lombok.Setter;

// 관리자 상품 이미지 업로드 (multipart/form-data). 한 번에 1장
@Getter
@Setter
public class AdminProductImageRequest {

    private MultipartFile image;
    private String imageType;      // MAIN / DETAIL / FITTING / PLACEMENT
    private Long productColorId;   // FITTING은 필수, MAIN·DETAIL은 색상별 사진일 때만
    private Long productOptionId;  // PLACEMENT는 필수, MAIN·DETAIL은 옵션별 사진일 때만
    private Integer sortOrder;     // DETAIL만. 없으면 맨 뒤
}
