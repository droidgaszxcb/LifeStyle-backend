package com.team.lifestyle.controller;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import com.team.lifestyle.dto.AddressCreateRequest;
import com.team.lifestyle.dto.AddressUpdateRequest;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.service.AddressService;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;

// Controller + 실제 보안 설정만 띄워서 로그인·권한·CSRF·JSON 본문·회원 번호 전달을 확인한다 (DB 없음)
@WebMvcTest(AddressController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = { "GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test" })
class AddressControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private AddressService addressService;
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
    @DisplayName("비로그인으로 배송지 목록을 보면 401")
    void listWithoutLogin() throws Exception {
        mockMvc.perform(get("/api/addresses"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(addressService);
    }

    @Test
    @DisplayName("GUEST는 배송지 등록 403")
    void createAsGuest() throws Exception {
        mockMvc.perform(post("/api/addresses").with(oauth2Login().oauth2User(guest())).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(addressService);
    }

    @Test
    @DisplayName("CSRF 토큰 없이 등록하면 403")
    void createWithoutCsrf() throws Exception {
        mockMvc.perform(post("/api/addresses").with(oauth2Login().oauth2User(member(2L)))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(addressService);
    }

    @Test
    @DisplayName("등록 201, JSON 본문(isDefault 포함)과 세션 회원 번호를 넘긴다")
    void create() throws Exception {
        String body = "{\"addressName\":\"집\",\"recipientName\":\"김민준\",\"recipientPhone\":\"010-1234-5678\","
                + "\"postalCode\":\"04001\",\"address\":\"서울\",\"detailAddress\":\"101동\",\"isDefault\":true}";
        mockMvc.perform(post("/api/addresses").with(oauth2Login().oauth2User(member(2L))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());

        verify(addressService).create(2L,
                new AddressCreateRequest("집", "김민준", "010-1234-5678", "04001", "서울", "101동", true));
    }

    @Test
    @DisplayName("수정 200, 보낸 값만 넘어간다")
    void update() throws Exception {
        mockMvc.perform(patch("/api/addresses/1").with(oauth2Login().oauth2User(member(2L))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"recipientName\":\"이서준\"}"))
                .andExpect(status().isOk());

        verify(addressService).update(eq(2L), eq(1L), eq(new AddressUpdateRequest(null, "이서준", null, null, null, null)));
    }

    @Test
    @DisplayName("삭제 204, 기본 지정 200")
    void deleteAndDefault() throws Exception {
        mockMvc.perform(delete("/api/addresses/1").with(oauth2Login().oauth2User(member(2L))).with(csrf()))
                .andExpect(status().isNoContent());
        mockMvc.perform(put("/api/addresses/2/default").with(oauth2Login().oauth2User(member(2L))).with(csrf()))
                .andExpect(status().isOk());

        verify(addressService).delete(2L, 1L);
        verify(addressService).setDefault(2L, 2L);
    }
}
