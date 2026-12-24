package com.team.lifestyle.rag.recommend;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;


@Disabled("내 컴퓨터의 DB와 Gemini가 있어야 함. 돌릴 때만 이 줄을 주석 처리")
@SpringBootTest
@ActiveProfiles("local")
class ProductSearchServiceTest {

    @Autowired
    private ProductSearchService pss;

    @Autowired
    private VectorStore vectorStore;

    @Test
    void scoreTest() {
        List<String> queries = List.of(
                // 파는데 다른 말로 부르는 것
                "정장", "청바지", "반바지", "스웨터",
                // 안 파는 것을 문장으로
                "겨울 산행에 신을 등산화 추천해 줘",
                "결혼식에 입고 갈 여성 원피스",
                "강아지가 쓸 방석 찾아 줘",
                // 파는 물건의 오타
                "소퐈", "반팔 티셔쯔", "쳥바지");

        for (String q : queries) {
            System.out.println("== " + q);
            List<Document> docs = vectorStore.similaritySearch(
                    SearchRequest.builder().query(q).topK(5).similarityThresholdAll().build());
            for (Document d : docs) {
                System.out.printf("%.3f  %s  %s  %s%n",
                        d.getScore(),
                        d.getScore() < 0.61 ? "[잘림]" : "      ",
                        d.getMetadata().get("productId"),
                        d.getText().lines().findFirst().orElse(""));
            }
        }
    }

    @Test
    void filterTest() {
        // 가구로 걸면 결과가 있고, 전부 가구여야 한다
        List<Document> furniture = pss.search("원룸 거실에 둘 아늑한 소파", "가구", 5);
        assertFalse(furniture.isEmpty());
        for (Document d : furniture) {
            assertEquals("가구", d.getMetadata().get("topCategory"));
        }

        // 같은 질문을 의류로 걸면 가구가 하나도 없어야 한다 (비어 있어도 정상)
        for (Document d : pss.search("원룸 거실에 둘 아늑한 소파", "의류", 5)) {
            assertEquals("의류", d.getMetadata().get("topCategory"));
        }
    }

//    @Test
//    void searchTest() {
//        List<String> queries = List.of(
//                "인공눈물",
//                "원피스",
//                "정장"
//        );
//
//        for (String q : queries) {
//            System.out.println("== " + q);
//            List<Document> docs = pss.search(q, null, 5);
//
//            if (docs.isEmpty()) {
//                System.out.println("결과 없음");
//            }
//
//            for (Document d : docs) {
//                System.out.printf("%.3f  %s  %s%n",
//                        d.getScore(),
//                        d.getMetadata().get("productId"),
//                        d.getText().lines().findFirst().orElse(""));   // 첫 줄 = 상품명
//            }
//        }
//    }

}