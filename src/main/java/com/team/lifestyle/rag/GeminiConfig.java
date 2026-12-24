package com.team.lifestyle.rag;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import org.springframework.ai.google.genai.embedding.GoogleGenAiEmbeddingConnectionDetails;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

// Gemini 연결에 시간 제한을 건다. application.yml에는 이 설정이 없어서 연결을 직접 만든다
@Configuration
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "google-genai")
public class GeminiConfig {

    private static final int TIMEOUT_MILLIS = 15_000; // 한 번 부를 때 최대 15초
    private static final int ATTEMPTS = 2;            // Gemini가 503 등으로 거절하면 한 번만 더

    // 채팅(질문 분석, 상품 고르기)이 쓰는 연결
    // @Value를 쓰지 않는 이유: Spring AI가 이 연결을 설정값이 준비되기 전에 만들어서 "${...}" 글자가 그대로 키로 들어간다
    @Bean
    Client geminiClient(Environment environment) {
        return Client.builder()
                .apiKey(environment.getRequiredProperty("spring.ai.google.genai.api-key"))
                .httpOptions(httpOptions().build())
                .build();
    }

    // 임베딩이 쓰는 연결. 위에서 만든 연결을 같이 쓴다
    @Bean
    GoogleGenAiEmbeddingConnectionDetails geminiEmbeddingConnection(Client geminiClient, Environment environment) {
        return GoogleGenAiEmbeddingConnectionDetails.builder()
                .apiKey(environment.getRequiredProperty("spring.ai.google.genai.embedding.api-key"))
                .genAiClient(geminiClient)
                .build();
    }

    static HttpOptions.Builder httpOptions() {
        return HttpOptions.builder()
                .timeout(TIMEOUT_MILLIS)
                .retryOptions(HttpRetryOptions.builder().attempts(ATTEMPTS).build());
    }
}
