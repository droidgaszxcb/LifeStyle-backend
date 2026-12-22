package com.team.lifestyle.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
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
import com.team.lifestyle.dto.AdminMemberDetailDto;
import com.team.lifestyle.dto.AdminMemberStatusRequest;
import com.team.lifestyle.dto.AdminMemberSummaryDto;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.service.AdminMemberService;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;

@WebMvcTest(AdminMemberController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = { "GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test" })
class AdminMemberControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private AdminMemberService adminMemberService;
    @MockitoBean private CustomOAuth2UserService customOAuth2UserService;
    @MockitoBean private CustomOAuth2LoginSuccessHandler customOAuth2LoginSuccessHandler;

    private static final String SUSPEND = "{\"status\":\"SUSPENDED\",\"reason\":\"도배\"}";

    private CustomOAuth2User user(Long memberId, MemberRole role) {
        return new CustomOAuth2User(OAuth2MemberDto.builder()
                .memberId(memberId).provider("KAKAO").providerUserId("k-" + memberId)
                .nickname("회원" + memberId).role(role).status(MemberStatus.ACTIVE).build());
    }

    private AdminMemberDetailDto detail(MemberStatus status) {
        return new AdminMemberDetailDto(2L, "도시남자", "김민준", "user01@example.com", "010-1000-0001", null, true,
                "KAKAO", MemberRole.USER, status, "도배", true, LocalDateTime.of(2026, 11, 1, 10, 0), null, null);
    }

    @Test
    @DisplayName("비로그인 401, 일반 회원 403 (서비스까지 안 감)")
    void adminOnly() throws Exception {
        mockMvc.perform(get("/api/admin/members")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mockMvc.perform(get("/api/admin/members/2").with(oauth2Login().oauth2User(user(2L, MemberRole.USER))))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/admin/members/3/status").with(oauth2Login().oauth2User(user(2L, MemberRole.USER)))
                .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(SUSPEND))
                .andExpect(status().isForbidden());
        verifyNoInteractions(adminMemberService);
    }

    @Test
    @DisplayName("목록: 조건이 그대로 넘어가고 size 기본 20")
    void list() throws Exception {
        when(adminMemberService.getMembers("SUSPENDED", "도시", 1, 20)).thenReturn(new PageResponseDto<>(List.of(
                new AdminMemberSummaryDto(2L, "도시남자", "김민준", "user01@example.com", "KAKAO", MemberRole.USER,
                        MemberStatus.SUSPENDED, LocalDateTime.of(2026, 11, 1, 10, 0), null)), 1, 20, 1, 1));

        mockMvc.perform(get("/api/admin/members").param("status", "SUSPENDED").param("keyword", "도시")
                .with(oauth2Login().oauth2User(user(1L, MemberRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].provider").value("KAKAO"))
                .andExpect(jsonPath("$.items[0].joinedAt").value("2026-11-01T10:00:00"));
    }

    @Test
    @DisplayName("상태 변경: CSRF 없으면 403, 있으면 세션의 관리자 번호로 처리")
    void changeStatus() throws Exception {
        mockMvc.perform(patch("/api/admin/members/2/status").with(oauth2Login().oauth2User(user(1L, MemberRole.ADMIN)))
                .contentType(MediaType.APPLICATION_JSON).content(SUSPEND))
                .andExpect(status().isForbidden());

        AdminMemberStatusRequest request = new AdminMemberStatusRequest("SUSPENDED", "도배");
        when(adminMemberService.changeStatus(1L, 2L, request)).thenReturn(detail(MemberStatus.SUSPENDED));
        mockMvc.perform(patch("/api/admin/members/2/status").with(oauth2Login().oauth2User(user(1L, MemberRole.ADMIN)))
                .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(SUSPEND))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.suspendedReason").value("도배"));
        verify(adminMemberService).changeStatus(1L, 2L, request);
    }

    @Test
    @DisplayName("상태 변경 409: code와 이유 문장이 그대로 나간다")
    void conflict() throws Exception {
        when(adminMemberService.changeStatus(1L, 1L, new AdminMemberStatusRequest("SUSPENDED", "도배"))).thenThrow(
                new BusinessException(ErrorCode.MEMBER_STATUS_NOT_CHANGEABLE, "memberId", "본인 계정의 상태는 바꿀 수 없습니다."));

        mockMvc.perform(patch("/api/admin/members/1/status").with(oauth2Login().oauth2User(user(1L, MemberRole.ADMIN)))
                .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(SUSPEND))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMBER_STATUS_NOT_CHANGEABLE"))
                .andExpect(jsonPath("$.errors[0].message").value("본인 계정의 상태는 바꿀 수 없습니다."));
    }
}
