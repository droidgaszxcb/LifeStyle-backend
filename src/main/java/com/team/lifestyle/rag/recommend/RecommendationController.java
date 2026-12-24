package com.team.lifestyle.rag.recommend;

import com.team.lifestyle.dto.CustomOAuth2User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
@Tag(name = "AI검색", description = "문장으로 상품을 찾는 API")
public class RecommendationController {

    private final RecommendationService recommendationService;

    @Operation(summary = "AI 상품 검색", description = "{question(1~300자)}. 비슷한 순서로 최대 10개. 없으면 products가 빈 배열이고 message에 안내가 온다. "
    + "빈 문장 300자 초과는 400, AI장애는 503 AI_SERVICE_UNAVAILABLE")
    @PostMapping("/recommendations")
    public RecommendationResponse recommend(@RequestBody RecommendationRequest request, @Parameter(hidden=true) @AuthenticationPrincipal CustomOAuth2User user) {
        return recommendationService.recommend(request.question(), user.getMemberId());
    }
}
