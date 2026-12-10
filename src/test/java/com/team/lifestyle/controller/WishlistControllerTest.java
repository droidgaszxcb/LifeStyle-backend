package com.team.lifestyle.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.team.lifestyle.config.SecurityConfig;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.dto.WishlistItemDto;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;
import com.team.lifestyle.service.WishlistService;

// Controller + 실제 보안 설정만 띄워서 로그인·권한·CSRF·회원 번호 전달을 확인한다 (DB 없음, Service는 가짜)
@WebMvcTest(WishlistController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = { "GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test" })
class WishlistControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private WishlistService wishlistService;
    @MockitoBean private CustomOAuth2UserService customOAuth2UserService;
    @MockitoBean private CustomOAuth2LoginSuccessHandler customOAuth2LoginSuccessHandler;

    private CustomOAuth2User member(Long memberId) {
        return new CustomOAuth2User(OAuth2MemberDto.builder()
                .memberId(memberId).provider("GOOGLE").providerUserId("g-" + memberId)
                .nickname("회원" + memberId).role(MemberRole.USER).status(MemberStatus.ACTIVE)
                .build());
    }

    private CustomOAuth2User guest() {
        return new CustomOAuth2User(OAuth2MemberDto.builder().provider("GOOGLE").providerUserId("g-new").build());
    }

    @Test
    @DisplayName("비로그인으로 찜 목록을 보면 401")
    void listWithoutLogin() throws Exception {
        mockMvc.perform(get("/api/wishlist"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(wishlistService);
    }

    @Test
    @DisplayName("추가 정보 입력 전(GUEST)이면 찜 등록 403")
    void addAsGuest() throws Exception {
        mockMvc.perform(post("/api/wishlist/13").with(oauth2Login().oauth2User(guest())).with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(wishlistService);
    }

    @Test
    @DisplayName("CSRF 토큰 없이 찜 등록하면 403")
    void addWithoutCsrf() throws Exception {
        mockMvc.perform(post("/api/wishlist/13").with(oauth2Login().oauth2User(member(2L))))
                .andExpect(status().isForbidden());

        verifyNoInteractions(wishlistService);
    }

    @Test
    @DisplayName("회원이 찜 등록하면 204, 세션의 회원 번호로 저장")
    void add() throws Exception {
        mockMvc.perform(post("/api/wishlist/13").with(oauth2Login().oauth2User(member(2L))).with(csrf()))
                .andExpect(status().isNoContent());

        verify(wishlistService).add(2L, 13L);
    }

    @Test
    @DisplayName("회원이 찜 해제하면 204")
    void remove() throws Exception {
        mockMvc.perform(delete("/api/wishlist/13").with(oauth2Login().oauth2User(member(3L))).with(csrf()))
                .andExpect(status().isNoContent());

        verify(wishlistService).remove(3L, 13L);
    }

    @Test
    @DisplayName("회원의 찜 목록은 200, page·size를 그대로 넘긴다")
    void list() throws Exception {
        PageRequest pageRequest = PageRequest.of(1, 5);
        when(wishlistService.getWishlist(2L, 2, 5)).thenReturn(
                PageResponseDto.from(new PageImpl<WishlistItemDto>(List.of(), pageRequest, 6), item -> item));

        mockMvc.perform(get("/api/wishlist").param("page", "2").param("size", "5")
                        .with(oauth2Login().oauth2User(member(2L))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.totalElements").value(6));
    }
}
