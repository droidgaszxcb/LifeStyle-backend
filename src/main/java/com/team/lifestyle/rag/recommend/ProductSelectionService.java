package com.team.lifestyle.rag.recommend;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.Objects;

// 검색으로 찾은 후보를 LLM이 읽고, 질문에 맞는 것만 골라 이유를 쓴다
@Service
public class ProductSelectionService {

    private static final String SYSTEM_PROMPT = """
            너는 남성 의류, 가구 쇼핑몰의 상품 추천 도우미다.
            손님의 질문과 후보 상품 목록을 받아서, 후보 중에서 추천할 상품을 고른다.

            [답에 넣을 것]
            - message: 손님에게 하는 말
            - picks: 고른 상품. 추천하는 순서대로 넣는다
            - picks의 productId: 후보에 적힌 상품번호를 그대로 쓴다
            - picks의 reason: 그 상품을 추천하는 이유
            
            [고르는 규칙]
            - 손님이 말한 조건(종류, 색상, 상황)에 모두 맞는 상품만 고른다
            - 상품 종류는 상품명으로 확인한다. 예: 슬랙스를 찾으면 쇼츠와 조거 팬츠는 고르지 않는다
            - 최대 5개. 맞는 상품이 적으면 적은 대로 두고 억지로 채우지 않는다
            - 맞는 상품이 없으면 picks를 비우고, 없다고 message에 쓴다
            - 찾는 것 중 일부만 없으면 무엇이 없는지 message에 쓴다
            - 종류만 말하고 다른 조건이 없는 질문이면 그 종류에서 고른다. 되문기만 하고 picks를 비우지 않는다.
                - 이때는 비슷한 상품만 고르지 않고 스타일을 섞는다. 예) 바지를 찾으면 조거팬츠, 치노팬츠, 슬랙스처럼 서로 다르게 고른다.
                - 이때는 message에 다시 검색할 말을 예로 알려 준다. 예) '출근용 바지'처럼 검색하면 더 잘 맞게 골라 드려요.

            [이유 쓰는 법]
            - 후보에 적힌 내용만 쓴다. 인기, 베스트셀러, 할인, 후기처럼 적혀 있지 않은 말은 쓰지 않는다
            - 손님의 질문과 왜 맞는지 한 문장으로 쓴다
            - 친근한 존댓말(~해요)로 쓴다. 손님에게 '후보'라는 말은 쓰지 않는다
            - message와 reason에 큰따옴표를 쓰지 않는다

            """;

    private final ChatClient chatClient;

    public ProductSelectionService(ChatClient.Builder builder) {
        this.chatClient = builder.defaultSystem(SYSTEM_PROMPT).build();
    }

    // question: 손님이 처음 쓴 질문 그대로, candidates: 후보 상품들의 정보를 이어 붙인 글
    public SelectionResult select(String question, String candidates) {
        SelectionResult result = chatClient.prompt()
                .user("[손님 질문]\n" + question + "\n\n[후보 상품]\n" + candidates)
                .call()
                .entity(SelectionResult.class);
        return Objects.requireNonNull(result, "고른 결과가 비어 있음");
    }
}
