package com.team.lifestyle.rag.vector;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

// 10초마다 벡터 갱신을 부른다. 앞의 것이 끝나고 10초를 세므로 겹쳐서 돌지 않는다
// @EnableScheduling을 쓰지 않는 이유: 스프링이 TaskExecutor를 하나 더 만들어서 VirtualFittingService가 어느 것을 쓸지 몰라 서버가 안 켜진다
// Gemini 임베딩을 켰을 때만 돈다 (팀 테스트 설정은 AI를 꺼 두므로 테스트 DB를 건드리지 않는다)
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "spring.ai.model.embedding", havingValue = "google-genai")
public class VectorSyncScheduler {

    private static final int DELAY_SECONDS = 10;

    private final VectorSyncService vectorSyncService;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();

    // 서버가 다 켜진 뒤에 시작한다
    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        executor.scheduleWithFixedDelay(this::run, DELAY_SECONDS, DELAY_SECONDS, TimeUnit.SECONDS);
    }

    private void run() {
        try {
            vectorSyncService.syncPending();
        } catch (RuntimeException e) {
            // 여기서 잡지 않으면 한 번만 실패해도 반복이 멈춘다
            log.error("벡터 갱신을 시작하지 못함", e);
        }
    }

    // 서버가 꺼질 때. 하다 만 상품은 대기로 남아서 다음에 켜지면 이어서 한다
    @PreDestroy
    public void stop() {
        executor.shutdownNow();
    }
}
