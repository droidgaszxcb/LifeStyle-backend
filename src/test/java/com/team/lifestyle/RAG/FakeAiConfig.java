package com.team.lifestyle.RAG;

import org.mockito.Mockito;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

// application-test.yml은 AI를 전부 끈다. 그 상태에서도 서버가 켜지는지 확인할 수 있게 가짜 AI를 넣어 준다
// src/test에 있어서 실제 서버에는 들어가지 않는다
@Configuration
@Profile("test")
class FakeAiConfig {

    @Bean
    VectorStore vectorStore() {
        return Mockito.mock(VectorStore.class);
    }

    @Bean
    ChatClient.Builder chatClientBuilder() {
        // builder.defaultSystem(...).build()처럼 이어 부르는 것도 null이 안 나오게 한다
        return Mockito.mock(ChatClient.Builder.class, Mockito.RETURNS_DEEP_STUBS);
    }
}
