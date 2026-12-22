package com.team.lifestyle.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.team.lifestyle.dto.AdminOrderDetailDto;
import com.team.lifestyle.dto.AdminOrderStatusRequest;
import com.team.lifestyle.dto.AdminOrderSummaryDto;
import com.team.lifestyle.dto.AdminOrdererDto;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.dto.OrderCancelRequest;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.enums.OrderStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.service.AdminOrderService;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;

// 관리자 주소는 ADMIN만: 비로그인 401, 일반 회원 403. 파라미터·본문·관리자 번호가 서비스로 잘 넘어가는지
@WebMvcTest(AdminOrderController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = { "GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test" })
class AdminOrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private AdminOrderService adminOrderService;
    @MockitoBean private CustomOAuth2UserService customOAuth2UserService;
    @MockitoBean private CustomOAuth2LoginSuccessHandler customOAuth2LoginSuccessHandler;

    private CustomOAuth2User user(Long memberId, MemberRole role) {
        return new CustomOAuth2User(OAuth2MemberDto.builder()
                .memberId(memberId).provider("KAKAO").providerUserId("k-" + memberId)
                .nickname("회원" + memberId).role(role).status(MemberStatus.ACTIVE).build());
    }

    private AdminOrderDetailDto detail(OrderStatus status, OrderStatus next) {
        return new AdminOrderDetailDto(14L, LocalDateTime.of(2026, 12, 1, 10, 0), status, 100000L, next, false,
                new AdminOrdererDto(2L, "도시남자", "김민준", "user01@example.com", MemberStatus.ACTIVE),
                List.of(), null, null, null);
    }

    @Test
    @DisplayName("비로그인 401, 일반 회원 403 (서비스까지 안 감)")
    void adminOnly() throws Exception {
        mockMvc.perform(get("/api/admin/orders")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/orders").with(oauth2Login().oauth2User(user(2L, MemberRole.USER))))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/admin/orders/14/status").with(oauth2Login().oauth2User(user(2L, MemberRole.USER)))
                .with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"orderStatus\":\"PREPARING\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(adminOrderService);
    }

    @Test
    @DisplayName("관리자 목록: 검색 조건이 그대로 넘어가고 page 기본 1, size 기본 20")
    void list() throws Exception {
        when(adminOrderService.getOrders("SHIPPING", "2026-12-01", "2026-12-08", "도시", 2L, 1, 20)).thenReturn(
                new PageResponseDto<>(List.of(new AdminOrderSummaryDto(14L, LocalDateTime.of(2026, 12, 1, 10, 0),
                        OrderStatus.SHIPPING, 100000L, 0, List.of(),
                        new AdminOrdererDto(2L, "도시남자", "김민준", "user01@example.com", MemberStatus.ACTIVE))),
                        1, 20, 1, 1));

        mockMvc.perform(get("/api/admin/orders").param("status", "SHIPPING").param("from", "2026-12-01")
                .param("to", "2026-12-08").param("keyword", "도시").param("memberId", "2")
                .with(oauth2Login().oauth2User(user(1L, MemberRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].orderer.nickname").value("도시남자"))
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-12-01T10:00:00"));
    }

    @Test
    @DisplayName("배송 상태 변경: CSRF 없으면 403, 있으면 세션의 관리자 번호로 처리")
    void changeStatus() throws Exception {
        String body = "{\"orderStatus\":\"PREPARING\"}";
        mockMvc.perform(patch("/api/admin/orders/14/status").with(oauth2Login().oauth2User(user(1L, MemberRole.ADMIN)))
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());

        when(adminOrderService.changeStatus(eq(1L), eq(14L), any())).thenReturn(detail(OrderStatus.PREPARING, OrderStatus.SHIPPING));
        mockMvc.perform(patch("/api/admin/orders/14/status").with(oauth2Login().oauth2User(user(1L, MemberRole.ADMIN)))
                .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderStatus").value("PREPARING"))
                .andExpect(jsonPath("$.nextStatus").value("SHIPPING"));
        verify(adminOrderService).changeStatus(1L, 14L, new AdminOrderStatusRequest("PREPARING"));
    }

    @Test
    @DisplayName("관리자 취소: 409면 code와 이유 문장이 그대로 나간다")
    void cancelConflict() throws Exception {
        when(adminOrderService.cancel(1L, 14L, new OrderCancelRequest("OUT_OF_STOCK", null))).thenThrow(
                new BusinessException(ErrorCode.ORDER_STATUS_NOT_CHANGEABLE, "orderStatus", "배송이 시작된 주문은 취소할 수 없습니다."));

        mockMvc.perform(post("/api/admin/orders/14/cancel").with(oauth2Login().oauth2User(user(1L, MemberRole.ADMIN)))
                .with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"cancelReason\":\"OUT_OF_STOCK\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_STATUS_NOT_CHANGEABLE"))
                .andExpect(jsonPath("$.errors[0].message").value("배송이 시작된 주문은 취소할 수 없습니다."));
    }
}
