package com.team.lifestyle.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.team.lifestyle.config.SecurityConfig;
import com.team.lifestyle.dto.AdminDashboardDto;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.service.AdminDashboardService;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;

// 대시보드는 ADMIN만. 파라미터가 서비스로 그대로 넘어가고, 날짜가 2026-12-01 모양으로 나가는지
@WebMvcTest(AdminDashboardController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = { "GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test" })
class AdminDashboardControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private AdminDashboardService adminDashboardService;
    @MockitoBean private CustomOAuth2UserService customOAuth2UserService;
    @MockitoBean private CustomOAuth2LoginSuccessHandler customOAuth2LoginSuccessHandler;

    private CustomOAuth2User user(MemberRole role) {
        return new CustomOAuth2User(OAuth2MemberDto.builder()
                .memberId(1L).provider("KAKAO").providerUserId("k-1")
                .nickname("관리자").role(role).status(MemberStatus.ACTIVE).build());
    }

    @Test
    @DisplayName("비로그인 401, 일반 회원 403")
    void adminOnly() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/dashboard").with(oauth2Login().oauth2User(user(MemberRole.USER))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(adminDashboardService);
    }

    @Test
    @DisplayName("관리자 200: period·from·to·unit이 그대로 넘어간다")
    void dashboard() throws Exception {
        LocalDate day = LocalDate.of(2026, 12, 1);
        when(adminDashboardService.getDashboard(null, "2026-12-01", "2026-12-07", "day")).thenReturn(new AdminDashboardDto(
                new AdminDashboardDto.Period(day, day.plusDays(6), "day"),
                new AdminDashboardDto.Members(50, 49, 3, 20),
                new AdminDashboardDto.Products(224, 222, 1, 1),
                new AdminDashboardDto.Orders(5, 1, 120000),
                List.of(new AdminDashboardDto.CategorySales(4L, "티셔츠", "의류", 7, 210000)),
                List.of(new AdminDashboardDto.AiUsage("FITTING", 3, 4, 66.7, 12.3, 5700L,
                        new BigDecimal("0.3"), "USD")),
                List.of(new AdminDashboardDto.Point(day, 1, 2, 0, 50000))));

        mockMvc.perform(get("/api/admin/dashboard").param("from", "2026-12-01").param("to", "2026-12-07").param("unit", "day")
                .with(oauth2Login().oauth2User(user(MemberRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period.from").value("2026-12-01"))
                .andExpect(jsonPath("$.members.newMembers").value(3))
                .andExpect(jsonPath("$.orders.paidAmount").value(120000))
                .andExpect(jsonPath("$.aiUsages[0].successRate").value(66.7))
                .andExpect(jsonPath("$.aiUsages[0].totalTokens").value(5700))
                .andExpect(jsonPath("$.series[0].date").value("2026-12-01"));
    }

    @Test
    @DisplayName("잘못된 기간 400 (공통 오류 모양)")
    void invalid() throws Exception {
        when(adminDashboardService.getDashboard("week", null, null, null))
                .thenThrow(new BusinessException(ErrorCode.INVALID_INPUT, "period", "기간은 ..."));

        mockMvc.perform(get("/api/admin/dashboard").param("period", "week").with(oauth2Login().oauth2User(user(MemberRole.ADMIN))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("period"));
    }
}
