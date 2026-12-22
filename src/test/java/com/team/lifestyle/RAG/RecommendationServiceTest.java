package com.team.lifestyle.RAG;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

@Disabled("내 컴퓨터의 DB와 Gemini가 있어야 함. 돌릴 때만 이 줄을 주석 처리")
@SpringBootTest
@ActiveProfiles("local")
class RecommendationServiceTest {

    @Autowired
    private RecommendationService recommendationService;

    @Test
    void recommendTest() {
        for (String q : List.of("정장", "쳥바지", "소퐈", "5만원 이하 셔츠", "결혼식에 입고 갈 여성 원피스")) {
            RecommendationResponse r = recommendationService.recommend(q, null);
            System.out.println("질문: " + q + " -> " + r.message());
            r.products().forEach(p -> System.out.println("   " + p.getProductName() + " " + p.getBasePrice() + "원"));
        }
    }
}
