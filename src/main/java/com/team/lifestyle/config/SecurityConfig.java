package com.team.lifestyle.config;


import java.io.IOException;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.service.CustomOAuth2LoginFailureHandler;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {
	
	private final CustomOAuth2UserService service;
	private final CustomOAuth2LoginSuccessHandler handler;
	// 정지·탈퇴 회원의 기존 세션 끊기. Controller 테스트(@WebMvcTest)에는 없어서 ObjectProvider로 있을 때만 쓴다
	private final ObjectProvider<MemberStatusFilter> memberStatusFilter;
	
	@Bean
	SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
		
        //csrf
		http.csrf(auth -> auth.spa());
		
		//폼 로그인(X)
		http.formLogin(auth -> auth.disable());
		
		//인증 헤더도 사용 안함
		http.httpBasic(auth -> auth.disable());
		
		//허가 URL
        http.authorizeHttpRequests(auth -> auth
                // 소셜 로그인
                .requestMatchers(
                    "/oauth2/**",
                    "/login/**",
                    "/error"
                ).permitAll()
                // 로그인 상태 조회
                .requestMatchers(
                    HttpMethod.GET, "/api/auth/me"
                ).permitAll()
                .requestMatchers(
                    HttpMethod.POST, "/api/auth/signup"
                ).hasRole("GUEST")
                // 관리자
                .requestMatchers(
                    "/api/admin/**"
                ).hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/test/db").permitAll()
                // Swagger
                .requestMatchers(
                    "/swagger-ui.html",
                    "/swagger-ui/**",
                    "/v3/api-docs",
                    "/v3/api-docs/**",
                    "/v3/api-docs.yaml"
                ).permitAll()
                .requestMatchers(HttpMethod.GET, "/images/**").permitAll()
                // 카테고리·상품 조회 (누구나)
                .requestMatchers(HttpMethod.GET,
                    "/api/categories",
                    "/api/products",
                    "/api/products/**",
                    "/api/filters",
                    "/api/main"
                ).permitAll()
                // 나머지 요청
                .anyRequest().hasAnyRole("USER", "ADMIN")
            );
		
		//OAuth2 설정
        http.oauth2Login(auth -> auth
                .successHandler(handler)
                .failureHandler(new CustomOAuth2LoginFailureHandler())
                .userInfoEndpoint(config ->
                    config.userService(service)
                )
            );
		
		//로그아웃(우리 사이트에서 로그아웃(O), 구글 로그아웃(X))
        http.logout(auth -> auth
                .logoutUrl("/api/auth/logout")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID")
                .logoutSuccessHandler((request, response, authentication) -> {
                    response.setStatus(204);
                })
            );
        
        // 세션의 회원이 지금도 ACTIVE인지 확인 (아니면 세션을 지우고 비로그인으로 진행)
        memberStatusFilter.ifAvailable(filter -> http.addFilterBefore(filter, AnonymousAuthenticationFilter.class));

        // 로그인 안 함 → 401, 권한 없음 → 403 (Controller 전에 막히는 경우)
        // 방금 정지돼서 세션이 끊긴 경우는 MEMBER_SUSPENDED로 알려 준다 (화면이 이유를 보여 줄 수 있게)
        http.exceptionHandling(auth -> auth
                .authenticationEntryPoint((request, response, e) ->
                        writeError(response, request.getAttribute(MemberStatusFilter.REVOKED_STATUS) == MemberStatus.SUSPENDED
                                ? ErrorCode.MEMBER_SUSPENDED : ErrorCode.UNAUTHORIZED))
                .accessDeniedHandler((request, response, e) ->
                        writeError(response, ErrorCode.FORBIDDEN))
        );
		
		return http.build();
		
	}
	// Security 단계에서 막힐 때 ErrorResponseDto와 같은 모양으로 응답
    private void writeError(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        response.setStatus(errorCode.getStatus().value());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":\"" + errorCode.name()
                + "\",\"message\":\"" + errorCode.getMessage()
                + "\",\"errors\":[]}");
    }
}
