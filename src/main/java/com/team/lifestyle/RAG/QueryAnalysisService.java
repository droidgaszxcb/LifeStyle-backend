package com.team.lifestyle.RAG;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

@Service
public class QueryAnalysisService {

    private static final String SYSTEM_PROMPT = """
            너는 남성 의류, 가구 쇼핑몰의 검색 도우미다.
            너는 사용자의 질문을 상품 검색에 쓸 수 있게 다듬는다. 질문에 답하지는 않는다.
            
            [판매중 상품]
            - 의류(남성용): 티셔츠, 셔츠, 니트, 가디건, 팬츠, 슬랙스, 쇼츠, 조거 팬츠, 데님 진, 재킷, 블레이저, 코트
            - 가구: 소파, 테이블, 책상, 침대, 수납장, 의자
            
            [Searchable]
            - 판매중 상품을 찾는 질문이면 true
            - 여성복, 신발, 가전, 반려동물 등 판매중 상품이 아니라면 false
            - 무슨 뜻인지 알 수 없으면 false
            
            [TopCategory]
            - "의류", "가구", "전체"중 하나. 둘 다 찾거나 애매하면 "전체"
            
            [SearchQuery]
            - 오타를 고친다. 예시: 소퐈 -> 소파 / 팃츠 -> 티셔츠
            - 상품명에 쓰는 말로 가능하면 바꾼다. 예: 정장 -> 블레이저, 슬랙스 / 청바지 -> 데님 진 / 반바지 -> 쇼츠
            - 색상, 상황, 계절, 분위기는 그대로 남긴다. 질문에 없는 조건은 추가하지 않는다.
            - searchable이 false면 빈 문자열
            - 가격은 넣지 않는다. 예: 5만원 이하 셔츠 -> 셔츠
            
            [MinPrice, MaxPrice]
            - 원 단위 숫자. 질문에 가격이 없다면 null
            - 예: 5만원 이하 -> maxPrice 50000 / 10만원 이상 -> minPrice 100000 / 10만원대 -> minPrice 100000, maxPrice 199999

            """;

    private final ChatClient chatClient;

    public QueryAnalysisService(ChatClient.Builder builder) {
        this.chatClient = builder.defaultSystem(SYSTEM_PROMPT).build();
    }

    public QueryAnalysis analysis(String question) {
        return chatClient.prompt()
                .user(question)
                .call()
                .entity(QueryAnalysis.class);
    }

}
