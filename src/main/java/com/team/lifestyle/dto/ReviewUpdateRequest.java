package com.team.lifestyle.dto;

import java.util.List;

import org.springframework.web.multipart.MultipartFile;

import lombok.Getter;
import lombok.Setter;

// 리뷰 수정 (multipart/form-data). 남길 기존 사진 번호 + 새 사진
@Getter
@Setter
public class ReviewUpdateRequest {

    private Integer rating;
    private String content;
    private List<Long> keepImageIds;
    private List<MultipartFile> images;
}
