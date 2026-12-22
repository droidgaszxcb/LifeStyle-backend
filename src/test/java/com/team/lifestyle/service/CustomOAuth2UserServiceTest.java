package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.RequestEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.web.client.RestOperations;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.entity.MemberOAuthEntity;
import com.team.lifestyle.entity.MemberStatusHistoryEntity;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.repository.MemberOAuthRepository;
import com.team.lifestyle.repository.MemberStatusHistoryRepository;

// 소셜 서버의 응답을 가짜로 넣어서, 제공자별 정보가 우리 형식으로 바뀌는지 확인한다 (실제 카카오·구글은 부르지 않는다)
class CustomOAuth2UserServiceTest {

    private final MemberOAuthRepository repository = mock(MemberOAuthRepository.class);
    private final MemberStatusHistoryRepository histories = mock(MemberStatusHistoryRepository.class);
    private final RestOperations rest = mock(RestOperations.class);
    private final CustomOAuth2UserService service = new CustomOAuth2UserService(repository, histories);

    @BeforeEach
    void setUp() {
        service.setRestOperations(rest);
        when(repository.findByProviderAndProviderUserId(anyString(), anyString())).thenReturn(Optional.empty());
    }

    @Test
    @DisplayName("카카오 신규: 숫자 id를 문자로 바꿔 KAKAO 계정으로 담고, 이메일이 없어도 GUEST로 로그인된다")
    void kakaoNewMember() {
        CustomOAuth2User user = login("kakao", "id", Map.of("id", 4123456789L,
                "kakao_account", Map.of("profile", Map.of("nickname", "라이언"))));

        assertEquals("KAKAO", user.getDto().getProvider());
        assertEquals("4123456789", user.getDto().getProviderUserId());
        assertEquals("라이언", user.getDto().getName());
        assertNull(user.getEmail());
        assertNull(user.getMemberId());
        assertEquals("ROLE_GUEST", user.getAuthorities().iterator().next().getAuthority());
    }

    @Test
    @DisplayName("카카오 신규: 닉네임에 동의하지 않아 kakao_account가 없거나 비어도 로그인된다. 이메일이 오면 담는다")
    void kakaoOptionalFields() {
        assertNull(login("kakao", "id", Map.of("id", 1L)).getDto().getName());
        assertNull(login("kakao", "id", Map.of("id", 1L, "kakao_account", Map.of())).getDto().getName());
        assertEquals("a@b.com", login("kakao", "id", Map.of("id", 1L, "kakao_account", Map.of("email", "a@b.com"))).getEmail());
    }

    @Test
    @DisplayName("카카오 기존 회원은 회원 번호·권한으로 로그인되고, 정지·탈퇴 회원은 막힌다")
    void kakaoExistingMember() {
        when(repository.findByProviderAndProviderUserId("KAKAO", "77")).thenReturn(Optional.of(linked(MemberStatus.ACTIVE)));
        CustomOAuth2User user = login("kakao", "id", Map.of("id", 77L));
        assertEquals(5L, user.getMemberId());
        assertEquals("ROLE_USER", user.getAuthorities().iterator().next().getAuthority());

        when(repository.findByProviderAndProviderUserId("KAKAO", "77")).thenReturn(Optional.of(linked(MemberStatus.SUSPENDED)));
        assertEquals("suspended_member", error("kakao", "id", Map.of("id", 77L)));
        when(repository.findByProviderAndProviderUserId("KAKAO", "77")).thenReturn(Optional.of(linked(MemberStatus.WITHDRAWN)));
        assertEquals("inactive_member", error("kakao", "id", Map.of("id", 77L)));
    }

    @Test
    @DisplayName("정지 회원: 가장 최근 정지 기록의 사유를 오류에 담는다. 기록이 없으면 사유 없이 막는다")
    void suspendedReason() {
        when(repository.findByProviderAndProviderUserId("KAKAO", "77")).thenReturn(Optional.of(linked(MemberStatus.SUSPENDED)));
        when(histories.findFirstByMemberIdAndAfterStatusOrderByChangedAtDescMemberStatusHistoryIdDesc(5L, MemberStatus.SUSPENDED))
                .thenReturn(Optional.of(MemberStatusHistoryEntity.of(5L, 1L, MemberStatus.ACTIVE, MemberStatus.SUSPENDED,
                        "반복 취소", LocalDateTime.of(2026, 12, 16, 10, 0))))
                .thenReturn(Optional.empty());

        OAuth2AuthenticationException e = assertThrows(OAuth2AuthenticationException.class, () -> login("kakao", "id", Map.of("id", 77L)));
        assertEquals("suspended_member", e.getError().getErrorCode());
        assertEquals("반복 취소", e.getError().getDescription());

        e = assertThrows(OAuth2AuthenticationException.class, () -> login("kakao", "id", Map.of("id", 77L)));
        assertNull(e.getError().getDescription());
    }

    @Test
    @DisplayName("구글은 그대로: sub·email·name을 GOOGLE 계정으로 담는다. 모르는 제공자는 거부한다")
    void googleAndUnknown() {
        CustomOAuth2User user = login("google", "sub", Map.of("sub", "g-1", "email", "g@b.com", "name", "홍길동"));
        assertEquals("GOOGLE", user.getDto().getProvider());
        assertEquals("g-1", user.getDto().getProviderUserId());
        assertEquals("g@b.com", user.getEmail());

        assertEquals("unsupported_provider", error("naver", "id", Map.of("id", 1L)));
    }

    private String error(String registrationId, String idField, Map<String, Object> body) {
        return assertThrows(OAuth2AuthenticationException.class, () -> login(registrationId, idField, body)).getError().getErrorCode();
    }

    private CustomOAuth2User login(String registrationId, String idField, Map<String, Object> body) {
        when(rest.exchange(any(RequestEntity.class), any(ParameterizedTypeReference.class)))
                .thenReturn(ResponseEntity.ok(new HashMap<>(body)));
        ClientRegistration registration = ClientRegistration.withRegistrationId(registrationId)
                .clientId("test").clientSecret("test").authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost/login/oauth2/code/" + registrationId)
                .authorizationUri("http://localhost/authorize").tokenUri("http://localhost/token")
                .userInfoUri("http://localhost/me").userNameAttributeName(idField).build();
        OAuth2AccessToken token = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "token",
                Instant.now(), Instant.now().plusSeconds(60));
        return (CustomOAuth2User) service.loadUser(new OAuth2UserRequest(registration, token));
    }

    private static MemberOAuthEntity linked(MemberStatus status) {
        MemberEntity member = MemberEntity.builder().memberId(5L).nickname("자취생").role(MemberRole.USER).status(status).build();
        return MemberOAuthEntity.builder().member(member).provider("KAKAO").providerUserId("77").build();
    }
}
