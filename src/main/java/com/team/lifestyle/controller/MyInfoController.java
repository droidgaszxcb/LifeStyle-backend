package com.team.lifestyle.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.MyInfoDto;
import com.team.lifestyle.dto.MyInfoUpdateRequest;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.service.MyInfoService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/members/me")
@RequiredArgsConstructor
@Tag(name = "내 정보", description = "마이페이지 회원 정보 조회·수정·탈퇴")
public class MyInfoController {

    private final MyInfoService myInfoService;

    // 로그인 정보를 세션에 저장하는 도구 (닉네임을 바꾸면 세션의 로그인 정보도 바꿔 둔다)
    private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

    @Operation(summary = "내 정보 조회", description = "이메일·이름·닉네임·휴대전화·생년월일·마케팅 수신·연동 제공자·가입일. 소셜 토큰·고유 ID는 제외")
    @GetMapping
    public MyInfoDto getMyInfo(@Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return myInfoService.getMyInfo(user.getMemberId());
    }

    @Operation(summary = "내 정보 수정",
            description = "{ email, name, nickname, phone, birthDate(yyyy-MM-dd), marketingAgreed }. 글자 칸은 모두 필수, "
                    + "marketingAgreed는 빠지면 그대로. 닉네임 2~12자, 다른 회원과 겹치면 409. 소셜 계정은 못 바꿈")
    @PatchMapping
    public MyInfoDto update(@RequestBody(required = false) MyInfoUpdateRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user,
            @Parameter(hidden = true) Authentication authentication,
            HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        MyInfoDto updated = myInfoService.update(user.getMemberId(), request);

        // 세션에 들고 있는 로그인 정보(닉네임 등)도 새 값으로 바꾼다. 안 바꾸면 /api/auth/me가 옛 닉네임을 보여 준다
        OAuth2MemberDto old = user.getDto();
        CustomOAuth2User principal = new CustomOAuth2User(OAuth2MemberDto.builder()
                .memberId(old.getMemberId())
                .provider(old.getProvider())
                .providerUserId(old.getProviderUserId())
                .email(updated.email())
                .name(updated.name())
                .nickname(updated.nickname())
                .role(old.getRole())
                .status(old.getStatus())
                .build());
        String registrationId = authentication instanceof OAuth2AuthenticationToken token
                ? token.getAuthorizedClientRegistrationId()
                : "google";
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new OAuth2AuthenticationToken(principal, principal.getAuthorities(), registrationId));
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);

        return updated;
    }

    @Operation(summary = "회원 탈퇴",
            description = "진행 중(주문 완료·배송 준비·배송 중) 주문이 있으면 409. 소셜 연결·배송지·찜·장바구니 삭제, 개인정보 비우고 "
                    + "withdrawnAt 기록, 지난 주문의 받는 사람·주소 비움, AI 기록의 회원 번호 비움, 세션 종료. 204")
    @DeleteMapping
    public ResponseEntity<Void> withdraw(@Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user,
            @Parameter(hidden = true) Authentication authentication,
            HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        myInfoService.withdraw(user.getMemberId());

        // 탈퇴가 DB에 저장된 뒤 로그아웃과 똑같이 세션을 끝낸다 (세션 삭제 + 로그인 정보 비우기 + 세션 쿠키 삭제)
        new SecurityContextLogoutHandler().logout(httpRequest, httpResponse, authentication);
        new CookieClearingLogoutHandler("JSESSIONID").logout(httpRequest, httpResponse, authentication);
        return ResponseEntity.noContent().build();
    }
}
