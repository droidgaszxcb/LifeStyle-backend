package com.team.lifestyle.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.team.lifestyle.config.SecurityConfig;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;
import com.team.lifestyle.service.MemberService;

// 회원가입: 실제 보안 설정으로 GUEST만 들어오는지, 가입 뒤 세션이 회원 로그인으로 바뀌는지 확인 (DB 없음)
@WebMvcTest(MemberController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = { "GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test" })
class MemberControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private MemberService memberService;
    @MockitoBean private CustomOAuth2UserService customOAuth2UserService;
    @MockitoBean private CustomOAuth2LoginSuccessHandler customOAuth2LoginSuccessHandler;

    private static final String BODY = """
            {"email":"new@example.com","name":"김민준","nickname":"새회원","phone":"010-1234-5678",
             "birthDate":"1998-03-15","termsAgreed":true,"privacyAgreed":true,"marketingAgreed":false}
            """;

    private CustomOAuth2User guest() {
        return new CustomOAuth2User(OAuth2MemberDto.builder().provider("GOOGLE").providerUserId("g-new").build());
    }

    private CustomOAuth2User member() {
        return new CustomOAuth2User(OAuth2MemberDto.builder()
                .memberId(5L).provider("GOOGLE").providerUserId("g-5")
                .nickname("회원5").role(MemberRole.USER).status(MemberStatus.ACTIVE).build());
    }

    private MemberEntity saved() {
        return MemberEntity.builder().memberId(54L).email("new@example.com").name("김민준").nickname("새회원")
                .role(MemberRole.USER).status(MemberStatus.ACTIVE).build();
    }

    @Test
    @DisplayName("비로그인 가입 401")
    void signupWithoutLogin() throws Exception {
        mockMvc.perform(post("/api/auth/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(memberService);
    }

    @Test
    @DisplayName("이미 회원이면 가입 403")
    void signupAsMember() throws Exception {
        mockMvc.perform(post("/api/auth/signup").with(oauth2Login().oauth2User(member())).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());

        verifyNoInteractions(memberService);
    }

    @Test
    @DisplayName("CSRF 토큰 없으면 403")
    void signupWithoutCsrf() throws Exception {
        mockMvc.perform(post("/api/auth/signup").with(oauth2Login().oauth2User(guest()))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());

        verifyNoInteractions(memberService);
    }

    @Test
    @DisplayName("GUEST 가입 201 → 같은 세션으로 /me를 보면 새 회원으로 로그인된 상태, 세션 번호는 바뀜")
    void signupThenLoggedIn() throws Exception {
        when(memberService.signup(any(), any())).thenReturn(saved());
        MockHttpSession session = new MockHttpSession();
        String before = session.getId();

        mockMvc.perform(post("/api/auth/signup").session(session).with(oauth2Login().oauth2User(guest())).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.loggedIn").value(true))
                .andExpect(jsonPath("$.memberId").value(54))
                .andExpect(jsonPath("$.nickname").value("새회원"))
                .andExpect(jsonPath("$.role").value("USER"));

        verify(memberService).signup(
                argThat(dto -> "GOOGLE".equals(dto.getProvider()) && "g-new".equals(dto.getProviderUserId())),
                argThat(req -> "새회원".equals(req.nickname()) && Boolean.TRUE.equals(req.termsAgreed())));

        org.junit.jupiter.api.Assertions.assertNotEquals(before, session.getId());
        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(jsonPath("$.loggedIn").value(true))
                .andExpect(jsonPath("$.memberId").value(54))
                .andExpect(jsonPath("$.role").value("USER"));
        // 회원이 됐으니 회원 전용 API 권한도 통과한다 (가입 API는 이제 403)
        mockMvc.perform(post("/api/auth/signup").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("닉네임 중복 409 + field nickname")
    void signupDuplicateNickname() throws Exception {
        when(memberService.signup(any(), any()))
                .thenThrow(new BusinessException(ErrorCode.DUPLICATE_NICKNAME, "nickname", "이미 사용 중인 닉네임입니다."));

        mockMvc.perform(post("/api/auth/signup").with(oauth2Login().oauth2User(guest())).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_NICKNAME"))
                .andExpect(jsonPath("$.errors[0].field").value("nickname"));
    }

    @Test
    @DisplayName("GUEST의 /me는 loggedIn false (가입 전)")
    void meAsGuest() throws Exception {
        mockMvc.perform(get("/api/auth/me").with(oauth2Login().oauth2User(guest())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loggedIn").value(false));
    }
}
