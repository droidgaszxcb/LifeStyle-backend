package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.repository.MemberRepository;

@ExtendWith(MockitoExtension.class)
class CustomOAuth2LoginSuccessHandlerTest {

    @Mock
    private MemberRepository memberRepository;

    @InjectMocks
    private CustomOAuth2LoginSuccessHandler handler;

    @Test
    @DisplayName("기존 회원이 로그인하면 lastLoginAt을 지금 시각으로 갱신하고 메인으로 보낸다")
    void memberLoginUpdatesLastLoginAt() throws Exception {
        CustomOAuth2User member = new CustomOAuth2User(OAuth2MemberDto.builder()
                .memberId(7L)
                .provider("GOOGLE")
                .providerUserId("g-7")
                .nickname("회원")
                .role(MemberRole.USER)
                .status(MemberStatus.ACTIVE)
                .build());
        MockHttpServletResponse response = new MockHttpServletResponse();
        LocalDateTime before = LocalDateTime.now();

        handler.onAuthenticationSuccess(new MockHttpServletRequest(), response,
                new TestingAuthenticationToken(member, null));

        ArgumentCaptor<LocalDateTime> now = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(memberRepository).updateLastLoginAt(eq(7L), now.capture());
        assertFalse(now.getValue().isBefore(before));
        assertTrue(now.getValue().isBefore(LocalDateTime.now().plusSeconds(1)));
        assertEquals("/", response.getRedirectedUrl());
    }

    @Test
    @DisplayName("처음 온 사람(GUEST, 회원 번호 없음)은 갱신하지 않고 추가 정보 입력으로 보낸다")
    void guestLoginGoesToSignupWithoutUpdate() throws Exception {
        CustomOAuth2User guest = new CustomOAuth2User(OAuth2MemberDto.builder()
                .provider("GOOGLE")
                .providerUserId("g-new")
                .email("new@example.com")
                .name("새사람")
                .build());
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationSuccess(new MockHttpServletRequest(), response,
                new TestingAuthenticationToken(guest, null));

        verifyNoInteractions(memberRepository);
        assertEquals("/signup", response.getRedirectedUrl());
    }
}
