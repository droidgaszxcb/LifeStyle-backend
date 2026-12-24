package com.team.lifestyle.config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.team.lifestyle.repository.MemberRepository;

// MemberStatusFilter를 Bean으로 만들고, SecurityConfig가 보안 필터 사이에 끼워 넣는다
// Filter Bean은 Spring Boot가 일반 서블릿 필터로도 자동 등록해서, 보안 필터 밖에서 한 번 더 돌지 않게 꺼 둔다
// (Controller 테스트(@WebMvcTest)는 이 설정을 읽지 않아서 필터 없이 돈다)
@Configuration
public class MemberStatusFilterConfig {

    @Bean
    MemberStatusFilter memberStatusFilter(MemberRepository memberRepository) {
        return new MemberStatusFilter(memberRepository);
    }

    @Bean
    FilterRegistrationBean<MemberStatusFilter> memberStatusFilterRegistration(MemberStatusFilter filter) {
        FilterRegistrationBean<MemberStatusFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}
