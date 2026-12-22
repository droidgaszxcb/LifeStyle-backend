package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

class CustomOAuth2LoginFailureHandlerTest {

    private final CustomOAuth2LoginFailureHandler handler = new CustomOAuth2LoginFailureHandler();

    @Test
    @DisplayName("정지 회원: 한글·특수문자·줄바꿈이 있는 사유도 깨지지 않게 reason으로 보낸다")
    void suspended() throws IOException {
        String reason = "반복 취소 & 재고 100% 점유?\n#문의=02-123";
        String url = redirect(new OAuth2AuthenticationException(new OAuth2Error("suspended_member", reason, null)));

        assertTrue(url.startsWith("/login?error&reason="), url);
        assertTrue(url.chars().allMatch(c -> c > 32 && c < 127), url);
        assertEquals(reason, UriUtils.decode(
                UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst("reason"), "UTF-8"));
    }

    @Test
    @DisplayName("정지 회원인데 사유 기록이 없으면 안내 문구를 보낸다")
    void suspendedWithoutReason() throws IOException {
        String url = redirect(new OAuth2AuthenticationException(new OAuth2Error("suspended_member")));
        assertEquals("등록된 사유가 없습니다.", UriUtils.decode(
                UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst("reason"), "UTF-8"));
    }

    @Test
    @DisplayName("그 밖의 실패(취소, 탈퇴 회원, 다른 오류)는 이유 없이 /login?error. 소셜 서버가 준 설명도 넘기지 않는다")
    void others() throws IOException {
        assertEquals("/login?error", redirect(new OAuth2AuthenticationException(new OAuth2Error("access_denied", "User denied", null))));
        assertEquals("/login?error", redirect(new OAuth2AuthenticationException(new OAuth2Error("inactive_member"))));
        assertEquals("/login?error", redirect(new BadCredentialsException("x")));
    }

    private String redirect(AuthenticationException e) throws IOException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationFailure(new MockHttpServletRequest(), response, e);
        return response.getRedirectedUrl();
    }
}
