package com.team.lifestyle.dto;

import java.util.List;

import org.springframework.web.multipart.MultipartFile;

import lombok.Getter;
import lombok.Setter;

// 리뷰 작성 (multipart/form-data). productId·memberId는 받지 않는다 (서버가 주문 상품과 세션으로 채움)
@Getter
@Setter
public class ReviewCreateRequest {

    private Long orderItemId;
    private Integer rating;
    private String content;
    private List<MultipartFile> images;
}
