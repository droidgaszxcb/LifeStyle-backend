package com.team.lifestyle.controller;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;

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
import com.team.lifestyle.dto.MyInfoDto;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;
import com.team.lifestyle.service.MemberService;
import com.team.lifestyle.service.MyInfoService;

// 내 정보: 실제 보안 설정으로 로그인·CSRF, 수정 뒤 세션 닉네임 갱신, 탈퇴 뒤 세션 종료 확인 (DB 없음)
@WebMvcTest({ MyInfoController.class, MemberController.class })
@Import(SecurityConfig.class)
@TestPropertySource(properties = { "GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test" })
class MyInfoControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private MyInfoService myInfoService;
    @MockitoBean private MemberService memberService; // MemberController(회원가입)가 쓴다
    @MockitoBean private CustomOAuth2UserService customOAuth2UserService;
    @MockitoBean private CustomOAuth2LoginSuccessHandler customOAuth2LoginSuccessHandler;

    private static final String BODY = """
            {"email":"new@example.com","name":"김민준","nickname":"새닉네임","phone":"010-9876-5432",
             "birthDate":"1998-03-15","marketingAgreed":true}
            """;

    private CustomOAuth2User member() {
        return new CustomOAuth2User(OAuth2MemberDto.builder()
                .memberId(5L).provider("GOOGLE").providerUserId("g-5").nickname("옛닉네임")
                .role(MemberRole.USER).status(MemberStatus.ACTIVE).build());
    }

    private CustomOAuth2User guest() {
        return new CustomOAuth2User(OAuth2MemberDto.builder().provider("GOOGLE").providerUserId("g-new").build());
    }

    private MyInfoDto dto(String nickname) {
        return new MyInfoDto(5L, "new@example.com", "김민준", nickname, "010-9876-5432",
                LocalDate.of(1998, 3, 15), true, "GOOGLE", LocalDateTime.of(2026, 11, 2, 10, 0));
    }

    @Test
    @DisplayName("비로그인 조회 401, GUEST 조회 403")
    void getWithoutMember() throws Exception {
        mockMvc.perform(get("/api/members/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/members/me").with(oauth2Login().oauth2User(guest()))).andExpect(status().isForbidden());

        verifyNoInteractions(myInfoService);
    }

    @Test
    @DisplayName("조회 200: 세션의 회원 번호로, 날짜는 문자열")
    void getMyInfo() throws Exception {
        when(myInfoService.getMyInfo(5L)).thenReturn(dto("옛닉네임"));

        mockMvc.perform(get("/api/members/me").with(oauth2Login().oauth2User(member())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberId").value(5))
                .andExpect(jsonPath("$.birthDate").value("1998-03-15"))
                .andExpect(jsonPath("$.marketingAgreed").value(true))
                .andExpect(jsonPath("$.provider").value("GOOGLE"))
                .andExpect(jsonPath("$.joinedAt").value("2026-11-02T10:00:00"));
    }

    @Test
    @DisplayName("수정: CSRF 없으면 403")
    void updateWithoutCsrf() throws Exception {
        mockMvc.perform(patch("/api/members/me").with(oauth2Login().oauth2User(member()))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());

        verifyNoInteractions(myInfoService);
    }

    @Test
    @DisplayName("수정 200 → 같은 세션으로 /api/auth/me를 보면 새 닉네임")
    void updateRefreshesSession() throws Exception {
        when(myInfoService.update(eq(5L), any())).thenReturn(dto("새닉네임"));
        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(patch("/api/members/me").session(session).with(oauth2Login().oauth2User(member())).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("새닉네임"));

        verify(myInfoService).update(eq(5L), argThat(r -> "새닉네임".equals(r.nickname())
                && "1998-03-15".equals(r.birthDate()) && Boolean.TRUE.equals(r.marketingAgreed())));
        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(jsonPath("$.loggedIn").value(true))
                .andExpect(jsonPath("$.memberId").value(5))
                .andExpect(jsonPath("$.nickname").value("새닉네임"))
                .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    @DisplayName("수정: 닉네임 중복 409")
    void updateDuplicateNickname() throws Exception {
        when(myInfoService.update(eq(5L), any()))
                .thenThrow(new BusinessException(ErrorCode.DUPLICATE_NICKNAME, "nickname", "이미 사용 중인 닉네임입니다."));

        mockMvc.perform(patch("/api/members/me").with(oauth2Login().oauth2User(member())).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_NICKNAME"))
                .andExpect(jsonPath("$.errors[0].field").value("nickname"));
    }

    @Test
    @DisplayName("탈퇴 204 → 세션이 끝나서 /api/auth/me는 false, 세션 쿠키 삭제")
    void withdrawEndsSession() throws Exception {
        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(delete("/api/members/me").session(session).with(oauth2Login().oauth2User(member())).with(csrf()))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("JSESSIONID", 0));

        verify(myInfoService).withdraw(5L);
        assertTrue(session.isInvalid());
        mockMvc.perform(get("/api/auth/me")).andExpect(jsonPath("$.loggedIn").value(false));
    }

    @Test
    @DisplayName("탈퇴: 진행 중 주문이 있으면 409, 세션은 그대로")
    void withdrawBlocked() throws Exception {
        doThrow(new BusinessException(ErrorCode.WITHDRAW_NOT_ALLOWED, "orders", "진행 중인 주문이 있어 탈퇴할 수 없습니다."))
                .when(myInfoService).withdraw(5L);
        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(delete("/api/members/me").session(session).with(oauth2Login().oauth2User(member())).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WITHDRAW_NOT_ALLOWED"))
                .andExpect(jsonPath("$.errors[0].field").value("orders"));

        org.junit.jupiter.api.Assertions.assertFalse(session.isInvalid());
    }
}
