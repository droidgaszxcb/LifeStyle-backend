package com.team.lifestyle.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.web.util.UriUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

// 소셜 로그인 실패 → 로그인 화면으로 (명세 F-MEM-01)
//   정지 회원: /login?error&reason=정지 사유 → 화면이 사유를 안내한다
//   그 밖(취소, 탈퇴 회원, 소셜 서버 오류): /login?error
public class CustomOAuth2LoginFailureHandler implements AuthenticationFailureHandler {

    // CustomOAuth2UserService가 정지 회원일 때 던지는 오류 코드. 사유는 오류의 description에 담는다
    public static final String SUSPENDED_MEMBER = "suspended_member";

    private static final String NO_REASON = "등록된 사유가 없습니다.";

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) throws IOException {
        String url = "/login?error";
        if (exception instanceof OAuth2AuthenticationException e && SUSPENDED_MEMBER.equals(e.getError().getErrorCode())) {
            String reason = e.getError().getDescription();
            url += "&reason=" + UriUtils.encode(reason == null || reason.isBlank() ? NO_REASON : reason, StandardCharsets.UTF_8);
        }
        response.sendRedirect(url);
    }
}
