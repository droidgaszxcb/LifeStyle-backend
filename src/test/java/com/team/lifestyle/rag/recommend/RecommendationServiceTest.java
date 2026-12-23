package com.team.lifestyle.rag.recommend;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@Disabled("내 컴퓨터의 DB와 Gemini가 있어야 함. 돌릴 때만 이 줄을 주석 처리")
@SpringBootTest
@ActiveProfiles("local")
class RecommendationServiceTest {

    @Autowired
    private RecommendationService recommendationService;
    @Autowired
    private QueryAnalysisService qas;
    @Autowired
    private ProductSearchService pss;

    String[] quests = {
            "스웨터 추천좀",
            "정장이 필요한데 상의, 하의 각각 6만원대 이하로 추천좀",
            "슬렉스가 필요한데 같은 슬랙스지만 갈색, 검은색이 있는거로 추천좀",
            "구두 추천좀",
            "양복이필요한데상의하의각각6만원대이하로추천좀"
    };

    @Test
    void recommendTest() {
        for (String q : quests) {
            RecommendationResponse r = recommendationService.recommend(q, null);
            System.out.println("질문: " + q + " -> " + r.message());
            r.products().forEach(p -> System.out.println("   " + p.getProductName() + " " + p.getBasePrice() + "원 | " + r.reasons().get(p.getProductId())));
        }
    }

    @Test
    void scoreTest() {
        for (String q : quests) {
            QueryAnalysis a = qas.analysis(q);
            System.out.println("질문: " + q + " -> " + a);
            if (!a.searchable()) continue;

            for (Document d : pss.search(a.searchQuery(), a.categoryFilter(), 100)) {
                System.out.printf("   %.3f %s%n", d.getScore(), d.getText().split("\n")[0]);
            }
        }
    }
}
