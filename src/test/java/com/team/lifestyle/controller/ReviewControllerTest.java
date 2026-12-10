package com.team.lifestyle.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.team.lifestyle.config.SecurityConfig;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.dto.ReviewCreateRequest;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;
import com.team.lifestyle.service.ReviewService;
import com.team.lifestyle.service.ReviewWriteService;

// Controller + 실제 보안 설정(SecurityConfig)만 띄워서 로그인·권한·CSRF를 확인한다 (DB 없음, Service는 가짜)
@WebMvcTest(ReviewController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = { "GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test" })
class ReviewControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private ReviewService reviewService;
    @MockitoBean private ReviewWriteService reviewWriteService;
    @MockitoBean private CustomOAuth2UserService customOAuth2UserService;
    @MockitoBean private CustomOAuth2LoginSuccessHandler customOAuth2LoginSuccessHandler;

    // 세션에 들어 있는 로그인 회원 (구글 로그인 후 CustomOAuth2UserService가 만드는 것과 같은 객체)
    private CustomOAuth2User member(Long memberId) {
        return new CustomOAuth2User(OAuth2MemberDto.builder()
                .memberId(memberId).provider("GOOGLE").providerUserId("g-" + memberId)
                .nickname("회원" + memberId).role(MemberRole.USER).status(MemberStatus.ACTIVE)
                .build());
    }

    // 구글 인증만 끝내고 추가 정보를 안 넣은 사용자 (memberId 없음 → ROLE_GUEST)
    private CustomOAuth2User guest() {
        return new CustomOAuth2User(OAuth2MemberDto.builder().provider("GOOGLE").providerUserId("g-new").build());
    }

    private MockMultipartFile photo() {
        return new MockMultipartFile("images", "a.jpg", "image/jpeg", new byte[] { 1, 2, 3 });
    }

    @Test
    @DisplayName("비로그인으로 리뷰를 쓰면 401 (Service까지 가지 않음)")
    void createWithoutLogin() throws Exception {
        mockMvc.perform(multipart("/api/products/13/reviews").file(photo()).with(csrf()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(reviewWriteService);
    }

    @Test
    @DisplayName("추가 정보 입력 전(GUEST)이면 403")
    void createAsGuest() throws Exception {
        mockMvc.perform(multipart("/api/products/13/reviews").with(oauth2Login().oauth2User(guest())).with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(reviewWriteService);
    }

    @Test
    @DisplayName("CSRF 토큰 없이 보내면 403")
    void createWithoutCsrf() throws Exception {
        mockMvc.perform(multipart("/api/products/13/reviews").with(oauth2Login().oauth2User(member(2L))))
                .andExpect(status().isForbidden());

        verifyNoInteractions(reviewWriteService);
    }

    @Test
    @DisplayName("회원이 쓰면 201이고, 회원 번호는 요청 값(memberId=999)이 아니라 세션의 2번을 쓴다")
    void createAsMember() throws Exception {
        mockMvc.perform(multipart("/api/products/13/reviews")
                        .file(photo())
                        .param("orderItemId", "7")
                        .param("rating", "5")
                        .param("content", "사이즈가 딱 맞고 원단이 좋아요")
                        .param("memberId", "999")
                        .with(oauth2Login().oauth2User(member(2L)))
                        .with(csrf()))
                .andExpect(status().isCreated());

        ArgumentCaptor<ReviewCreateRequest> request = ArgumentCaptor.forClass(ReviewCreateRequest.class);
        verify(reviewWriteService).create(eq(13L), eq(2L), request.capture());
        org.junit.jupiter.api.Assertions.assertEquals(7L, request.getValue().getOrderItemId());
        org.junit.jupiter.api.Assertions.assertEquals(1, request.getValue().getImages().size());
    }

    @Test
    @DisplayName("평점에 숫자가 아닌 값을 보내면 400 (형식 오류)")
    void createWithBadRating() throws Exception {
        mockMvc.perform(multipart("/api/products/13/reviews")
                        .param("rating", "abc")
                        .with(oauth2Login().oauth2User(member(2L)))
                        .with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("rating"));
    }

    @Test
    @DisplayName("수정은 PATCH multipart, 남길 사진 번호를 같이 받는다")
    void updateAsMember() throws Exception {
        mockMvc.perform(multipart("/api/reviews/100")
                        .param("rating", "4")
                        .param("content", "다시 써 보니 더 좋네요 추천해요")
                        .param("keepImageIds", "1", "2")
                        .with(request -> { request.setMethod("PATCH"); return request; })
                        .with(oauth2Login().oauth2User(member(3L)))
                        .with(csrf()))
                .andExpect(status().isOk());

        verify(reviewWriteService).update(eq(100L), eq(3L), any());
    }

    @Test
    @DisplayName("삭제는 204, 세션의 회원 번호로 Service를 부른다")
    void deleteAsMember() throws Exception {
        mockMvc.perform(delete("/api/reviews/100").with(oauth2Login().oauth2User(member(3L))).with(csrf()))
                .andExpect(status().isNoContent());

        verify(reviewWriteService).delete(100L, 3L);
    }
}
