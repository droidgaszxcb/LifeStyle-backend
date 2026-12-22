package com.team.lifestyle.service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.repository.MemberRepository;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class CustomOAuth2LoginSuccessHandler
        implements AuthenticationSuccessHandler {

    private final MemberRepository memberRepository;

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication)
            throws IOException, ServletException {

        CustomOAuth2User oauthUser = (CustomOAuth2User) authentication.getPrincipal();

        if (oauthUser.getMemberId() == null) {
            response.sendRedirect("/signup");
        } else {
            // 기존 회원 로그인 성공 시각 (명세 F-MEM-01). 정지·탈퇴 회원은 CustomOAuth2UserService에서 이미 막혀 여기 오지 않는다
            memberRepository.updateLastLoginAt(oauthUser.getMemberId(), LocalDateTime.now());
            response.sendRedirect("/");
        }
    }
}
