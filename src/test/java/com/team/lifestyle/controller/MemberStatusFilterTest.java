package com.team.lifestyle.controller;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.team.lifestyle.config.MemberStatusFilterConfig;
import com.team.lifestyle.config.SecurityConfig;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.repository.MemberRepository;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;
import com.team.lifestyle.service.MemberService;
import com.team.lifestyle.service.MyInfoService;

// 실제 보안 설정 + MemberStatusFilter: 로그인해 있던 회원이 정지·탈퇴되면 다음 요청에서 세션이 끊기는지
@WebMvcTest({ MyInfoController.class, MemberController.class })
@Import({ SecurityConfig.class, MemberStatusFilterConfig.class })
@TestPropertySource(properties = { "GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test" })
class MemberStatusFilterTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private MemberRepository memberRepository;
    @MockitoBean private MyInfoService myInfoService;
    @MockitoBean private MemberService memberService; // MemberController(회원가입)가 쓴다
    @MockitoBean private CustomOAuth2UserService customOAuth2UserService;
    @MockitoBean private CustomOAuth2LoginSuccessHandler customOAuth2LoginSuccessHandler;

    private CustomOAuth2User member() {
        return new CustomOAuth2User(OAuth2MemberDto.builder()
                .memberId(5L).provider("KAKAO").providerUserId("k-5").nickname("자취생")
                .role(MemberRole.USER).status(MemberStatus.ACTIVE).build());
    }

    @Test
    @DisplayName("지금도 ACTIVE면 그대로 통과")
    void active() throws Exception {
        when(memberRepository.findStatusById(5L)).thenReturn(Optional.of(MemberStatus.ACTIVE));
        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(get("/api/members/me").session(session).with(oauth2Login().oauth2User(member())))
                .andExpect(status().isOk());
        assertFalse(session.isInvalid());
    }

    @Test
    @DisplayName("로그인 뒤 정지됐으면 세션을 지우고 401 MEMBER_SUSPENDED")
    void suspended() throws Exception {
        when(memberRepository.findStatusById(5L)).thenReturn(Optional.of(MemberStatus.SUSPENDED));
        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(get("/api/members/me").session(session).with(oauth2Login().oauth2User(member())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MEMBER_SUSPENDED"));
        assertTrue(session.isInvalid());
        verifyNoInteractions(myInfoService);
    }

    @Test
    @DisplayName("정지 후 로그인 상태 조회는 401이 아니라 loggedIn false")
    void suspendedAuthMe() throws Exception {
        when(memberRepository.findStatusById(5L)).thenReturn(Optional.of(MemberStatus.SUSPENDED));

        mockMvc.perform(get("/api/auth/me").with(oauth2Login().oauth2User(member())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loggedIn").value(false));
    }

    @Test
    @DisplayName("탈퇴했거나 회원 행이 없으면 일반 401 UNAUTHORIZED")
    void withdrawnOrMissing() throws Exception {
        when(memberRepository.findStatusById(5L)).thenReturn(Optional.of(MemberStatus.WITHDRAWN), Optional.empty());

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(get("/api/members/me").with(oauth2Login().oauth2User(member())))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        }
    }

    @Test
    @DisplayName("가입 전(GUEST)·비로그인은 DB를 보지 않는다")
    void guestSkipsLookup() throws Exception {
        CustomOAuth2User guest = new CustomOAuth2User(OAuth2MemberDto.builder().provider("KAKAO").providerUserId("k-new").build());
        mockMvc.perform(get("/api/auth/me").with(oauth2Login().oauth2User(guest))).andExpect(status().isOk());
        mockMvc.perform(get("/api/auth/me")).andExpect(status().isOk());
        verifyNoInteractions(memberRepository);
    }
}
