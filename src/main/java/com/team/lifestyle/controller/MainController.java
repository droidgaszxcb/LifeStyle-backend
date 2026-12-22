package com.team.lifestyle.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.MainDto;
import com.team.lifestyle.service.MainService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/main")
@RequiredArgsConstructor
@Tag(name = "상품", description = "카테고리·상품 조회 API")
public class MainController {

    private final MainService mainService;

    @Operation(summary = "메인 페이지",
            description = "카테고리 바로가기(카테고리 트리), 신상품 8개(최근 등록순), "
                    + "인기 상품 8개(찜 많은 순 → 평균 평점 → 리뷰 수 → 최신순). 판매 중지·삭제 상품 제외. "
                    + "로그인 상태이면 카드에 찜 여부(wished) 포함. 카드마다 태그 이름 tags(사용 중지 태그 제외, 없으면 [])")
    @GetMapping
    public MainDto getMain(@Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return mainService.getMain(user == null ? null : user.getMemberId());
    }
}
