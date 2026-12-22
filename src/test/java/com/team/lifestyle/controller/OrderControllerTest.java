package com.team.lifestyle.controller;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;

import com.team.lifestyle.config.SecurityConfig;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OrderCancelRequest;
import com.team.lifestyle.dto.OrderCreateRequest;
import com.team.lifestyle.dto.OrderLineRequest;
import com.team.lifestyle.dto.OrderPreviewRequest;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.service.OrderCreateService;
import com.team.lifestyle.service.OrderService;

// Controller + 실제 보안 설정만 띄워서 로그인·권한·파라미터 전달을 확인한다 (DB 없음)
@WebMvcTest(OrderController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = { "GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test" })
class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private OrderService orderService;
    @MockitoBean private OrderCreateService orderCreateService;
    @MockitoBean private CustomOAuth2UserService customOAuth2UserService;
    @MockitoBean private CustomOAuth2LoginSuccessHandler customOAuth2LoginSuccessHandler;

    private CustomOAuth2User member(Long memberId) {
        return new CustomOAuth2User(OAuth2MemberDto.builder()
                .memberId(memberId).provider("GOOGLE").providerUserId("g-" + memberId)
                .nickname("회원" + memberId).role(MemberRole.USER).status(MemberStatus.ACTIVE)
                .build());
    }

    @Test
    @DisplayName("비로그인으로 주문 내역을 보면 401")
    void ordersWithoutLogin() throws Exception {
        mockMvc.perform(get("/api/orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(orderService);
    }

    @Test
    @DisplayName("GUEST는 403")
    void ordersAsGuest() throws Exception {
        CustomOAuth2User guest = new CustomOAuth2User(
                OAuth2MemberDto.builder().provider("GOOGLE").providerUserId("g-new").build());

        mockMvc.perform(get("/api/orders").with(oauth2Login().oauth2User(guest)))
                .andExpect(status().isForbidden());

        verifyNoInteractions(orderService);
    }

    @Test
    @DisplayName("회원이면 세션 회원 번호와 status·page·size를 넘긴다 (기본값 page=1, size=10)")
    void orders() throws Exception {
        mockMvc.perform(get("/api/orders").param("status", "DELIVERED").with(oauth2Login().oauth2User(member(2L))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/orders").param("page", "2").param("size", "5").with(oauth2Login().oauth2User(member(3L))))
                .andExpect(status().isOk());

        verify(orderService).getOrders(2L, "DELIVERED", 1, 10);
        verify(orderService).getOrders(3L, null, 2, 5);
    }

    @Test
    @DisplayName("주문 상세: 세션 회원 번호와 주소의 주문 번호를 넘긴다, 비로그인은 401")
    void orderDetail() throws Exception {
        mockMvc.perform(get("/api/orders/14").with(oauth2Login().oauth2User(member(2L))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/orders/14"))
                .andExpect(status().isUnauthorized());

        verify(orderService).getOrder(2L, 14L);
    }

    @Test
    @DisplayName("남의 주문이면 서비스의 403이 오류 응답으로 나간다")
    void orderDetailOfOthers() throws Exception {
        when(orderService.getOrder(2L, 16L)).thenThrow(new BusinessException(ErrorCode.FORBIDDEN));

        mockMvc.perform(get("/api/orders/16").with(oauth2Login().oauth2User(member(2L))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("주문 취소: CSRF 토큰이 있어야 하고, 세션 회원·주문 번호·본문을 넘긴다")
    void cancel() throws Exception {
        String body = "{\"cancelReason\":\"OTHER\",\"reasonDetail\":\"배송이 너무 늦어요\"}";

        mockMvc.perform(post("/api/orders/14/cancel").contentType(MediaType.APPLICATION_JSON).content(body)
                .with(oauth2Login().oauth2User(member(2L))))
                .andExpect(status().isForbidden()); // CSRF 없음
        mockMvc.perform(post("/api/orders/14/cancel").contentType(MediaType.APPLICATION_JSON).content(body).with(csrf()))
                .andExpect(status().isUnauthorized()); // 비로그인
        mockMvc.perform(post("/api/orders/14/cancel").contentType(MediaType.APPLICATION_JSON).content(body)
                .with(oauth2Login().oauth2User(member(2L))).with(csrf()))
                .andExpect(status().isOk());

        verify(orderService).cancel(2L, 14L, new OrderCancelRequest("OTHER", "배송이 너무 늦어요"));
    }

    @Test
    @DisplayName("주문서 작성: CSRF 필요, 세션 회원 번호와 본문을 넘긴다 (orderId로 오해하지 않는다)")
    void preview() throws Exception {
        String body = "{\"path\":\"CART\",\"items\":[{\"optionId\":51,\"quantity\":2}]}";

        mockMvc.perform(post("/api/orders/preview").contentType(MediaType.APPLICATION_JSON).content(body)
                .with(oauth2Login().oauth2User(member(2L))))
                .andExpect(status().isForbidden()); // CSRF 없음
        mockMvc.perform(post("/api/orders/preview").contentType(MediaType.APPLICATION_JSON).content(body)
                .with(oauth2Login().oauth2User(member(2L))).with(csrf()))
                .andExpect(status().isOk());

        verify(orderCreateService).preview(2L, new OrderPreviewRequest("CART", List.of(new OrderLineRequest(51L, 2))));
    }

    @Test
    @DisplayName("결제하기: CSRF 필요, 201, 세션 회원 번호와 본문을 넘긴다")
    void create() throws Exception {
        String body = "{\"requestId\":\"req-1\",\"path\":\"DIRECT\",\"items\":[{\"optionId\":51,\"quantity\":1}],"
                + "\"recipientName\":\"kim\",\"recipientPhone\":\"010-1234-5678\",\"postalCode\":\"04524\","
                + "\"address\":\"seoul\",\"paymentMethod\":\"CARD\",\"expectedTotalAmount\":45000}";

        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(body)
                .with(oauth2Login().oauth2User(member(2L))))
                .andExpect(status().isForbidden()); // CSRF 없음
        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(body)
                .with(oauth2Login().oauth2User(member(2L))).with(csrf()))
                .andExpect(status().isCreated());

        verify(orderCreateService).create(2L, new OrderCreateRequest("req-1", "DIRECT", List.of(new OrderLineRequest(51L, 1)),
                "kim", "010-1234-5678", "04524", "seoul", null, null, "CARD", null, null, null, 45000L));
    }
}
