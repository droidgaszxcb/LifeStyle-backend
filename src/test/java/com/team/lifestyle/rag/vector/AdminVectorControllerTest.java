package com.team.lifestyle.rag.vector;

import com.team.lifestyle.config.SecurityConfig;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminVectorController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {"GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test"})
class AdminVectorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private VectorSyncService vectorSyncService;
    @MockitoBean private CustomOAuth2UserService customOAuth2UserService;
    @MockitoBean private CustomOAuth2LoginSuccessHandler customOAuth2LoginSuccessHandler;

    private CustomOAuth2User user(MemberRole role) {
        return new CustomOAuth2User(OAuth2MemberDto.builder().memberId(1L)
                .provider("KAKAO").providerUserId("k").nickname("n").role(role).status(MemberStatus.ACTIVE).build());
    }

    @Test
    @DisplayName("비로그인 401, 일반 회원 403")
    void adminOnly() throws Exception {
        mockMvc.perform(get("/api/admin/vectors/sync-status")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/vectors/bulk").with(oauth2Login().oauth2User(user(MemberRole.USER))).with(csrf()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(vectorSyncService);
    }

    @Test
    @DisplayName("관리자: 전체 임베딩 200, 상태는 기본이 실패 목록, 다시 하기 204")
    void admin() throws Exception {
        when(vectorSyncService.registerMissing()).thenReturn(new VectorBulkResponse(483, 2));
        when(vectorSyncService.getStatus("FAILED", 1, 20)).thenReturn(
                new VectorSyncStatusResponse(2, 483, 0, 0, new PageResponseDto<>(List.of(), 1, 20, 0, 0)));

        mockMvc.perform(post("/api/admin/vectors/bulk").with(oauth2Login().oauth2User(user(MemberRole.ADMIN))).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alreadySaved").value(483))
                .andExpect(jsonPath("$.queued").value(2));
        mockMvc.perform(get("/api/admin/vectors/sync-status").with(oauth2Login().oauth2User(user(MemberRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.done").value(483))
                .andExpect(jsonPath("$.products.items").isEmpty());
        mockMvc.perform(post("/api/admin/vectors/5/retry").with(oauth2Login().oauth2User(user(MemberRole.ADMIN))).with(csrf()))
                .andExpect(status().isNoContent());
        verify(vectorSyncService).retry(5L);
    }
}
