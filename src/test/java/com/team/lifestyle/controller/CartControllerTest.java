package com.team.lifestyle.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.team.lifestyle.config.SecurityConfig;
import com.team.lifestyle.dto.CartAddRequest;
import com.team.lifestyle.dto.CartQuantityRequest;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.service.CartService;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;

// Controller + 실제 보안 설정만 띄워서 로그인·권한·CSRF·JSON 본문·회원 번호 전달을 확인한다 (DB 없음)
@WebMvcTest(CartController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = { "GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test" })
class CartControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private CartService cartService;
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
    @DisplayName("비로그인으로 장바구니를 보면 401")
    void cartWithoutLogin() throws Exception {
        mockMvc.perform(get("/api/cart"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(cartService);
    }

    @Test
    @DisplayName("GUEST는 담기 403")
    void addAsGuest() throws Exception {
        mockMvc.perform(post("/api/cart/items").with(oauth2Login().oauth2User(guest())).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"optionId\":51,\"quantity\":1}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(cartService);
    }

    @Test
    @DisplayName("CSRF 토큰 없이 담으면 403")
    void addWithoutCsrf() throws Exception {
        mockMvc.perform(post("/api/cart/items").with(oauth2Login().oauth2User(member(2L)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"optionId\":51,\"quantity\":1}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(cartService);
    }

    @Test
    @DisplayName("회원이 담으면 201, JSON 본문과 세션 회원 번호를 넘긴다")
    void add() throws Exception {
        mockMvc.perform(post("/api/cart/items").with(oauth2Login().oauth2User(member(2L))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"optionId\":51,\"quantity\":2}"))
                .andExpect(status().isCreated());

        verify(cartService).add(2L, new CartAddRequest(51L, 2));
    }

    @Test
    @DisplayName("JSON 형식이 깨지면 400")
    void addBrokenJson() throws Exception {
        mockMvc.perform(post("/api/cart/items").with(oauth2Login().oauth2User(member(2L))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"optionId\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));

        verifyNoInteractions(cartService);
    }

    @Test
    @DisplayName("수량 변경 200")
    void changeQuantity() throws Exception {
        mockMvc.perform(patch("/api/cart/items/1").with(oauth2Login().oauth2User(member(3L))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":4}"))
                .andExpect(status().isOk());

        verify(cartService).changeQuantity(eq(3L), eq(1L), eq(new CartQuantityRequest(4)));
    }

    @Test
    @DisplayName("여러 개 삭제 204 (?ids=1,2,3)")
    void deleteItems() throws Exception {
        mockMvc.perform(delete("/api/cart/items").param("ids", "1,2,3")
                        .with(oauth2Login().oauth2User(member(2L))).with(csrf()))
                .andExpect(status().isNoContent());

        verify(cartService).delete(2L, List.of(1L, 2L, 3L));
    }

    @Test
    @DisplayName("ids가 숫자가 아니면 400")
    void deleteBadIds() throws Exception {
        mockMvc.perform(delete("/api/cart/items").param("ids", "1,a")
                        .with(oauth2Login().oauth2User(member(2L))).with(csrf()))
                .andExpect(status().isBadRequest());

        verify(cartService, org.mockito.Mockito.never()).delete(any(), any());
    }
}
