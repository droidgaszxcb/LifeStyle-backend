package com.team.lifestyle.config;

import java.time.Duration;
import java.util.List;

import org.springframework.ai.openai.setup.OpenAiSetup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.openai.client.OpenAIClient;

import io.micrometer.observation.ObservationRegistry;

@Configuration
public class OpenAiConfig {

	@Bean
    OpenAIClient openAIClient(@Value("${spring.ai.openai.api-key}") String apiKey) {
        return OpenAiSetup.setupSyncClient(
                null,                     // 기본 OpenAI 주소
                apiKey,
                null, null, null, null,   // credential, Azure 배포명·버전, 조직 ID
                false, false,             // Azure, GitHub Models
                null,                     // modelName
                Duration.ofSeconds(120),  // 처리 제한
                0,                        // SDK 자동 재시도 끔
                null, null,               // proxy, 추가 헤더
                ObservationRegistry.NOOP, null, List.of());
    }
	
	
}
