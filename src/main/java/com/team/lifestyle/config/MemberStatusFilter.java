package com.team.lifestyle.config;

import java.io.IOException;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.repository.MemberRepository;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

// 정지·탈퇴된 회원의 "이미 로그인해 있던 세션"을 끊는다 (F-ADM-09 정지 시 세션 끊기, F-MEM-05)
// 로그인할 때는 CustomOAuth2UserService가 막지만, 세션에는 로그인할 때의 상태가 그대로 남아 있어서
// 로그인한 요청마다 DB의 지금 상태를 확인한다 (회원 번호로 상태 한 칸만 조회)
// ACTIVE가 아니면 세션을 지우고 비로그인 요청으로 계속 진행 → 로그인이 필요한 API는 401
public class MemberStatusFilter extends OncePerRequestFilter {

    // 끊긴 이유. SecurityConfig의 401 응답이 이 값을 보고 정지(MEMBER_SUSPENDED)인지 알려 준다
    public static final String REVOKED_STATUS = MemberStatusFilter.class.getName() + ".REVOKED_STATUS";

    private final MemberRepository memberRepository;

    public MemberStatusFilter(MemberRepository memberRepository) {
        this.memberRepository = memberRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        // 가입 전(GUEST)은 회원 번호가 없어서 확인할 것이 없다
        if (authentication != null && authentication.getPrincipal() instanceof CustomOAuth2User user
                && user.getMemberId() != null) {
            MemberStatus status = memberRepository.findStatusById(user.getMemberId()).orElse(null);
            if (status != MemberStatus.ACTIVE) {
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
                SecurityContextHolder.clearContext();
                // 회원 행이 없으면 탈퇴와 같게 본다
                request.setAttribute(REVOKED_STATUS, status == null ? MemberStatus.WITHDRAWN : status);
            }
        }
        chain.doFilter(request, response);
    }
}
