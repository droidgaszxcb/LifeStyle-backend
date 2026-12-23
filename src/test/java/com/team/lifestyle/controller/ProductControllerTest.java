package com.team.lifestyle.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.team.lifestyle.config.SecurityConfig;
import com.team.lifestyle.dto.ProductSearchCondition;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;
import com.team.lifestyle.service.ProductDetailService;
import com.team.lifestyle.service.ProductService;

// 상품 목록 필터: 같은 이름을 반복해서 보낸 값이 목록으로 들어오는지
@WebMvcTest(ProductController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = { "GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test" })
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private ProductService productService;
    @MockitoBean private ProductDetailService productDetailService;
    @MockitoBean private CustomOAuth2UserService customOAuth2UserService;
    @MockitoBean private CustomOAuth2LoginSuccessHandler customOAuth2LoginSuccessHandler;

    private ProductSearchCondition received() {
        ArgumentCaptor<ProductSearchCondition> captor = ArgumentCaptor.forClass(ProductSearchCondition.class);
        verify(productService).getProducts(captor.capture(), isNull());
        return captor.getValue();
    }

    @Test
    @DisplayName("색상·사이즈·브랜드·소재는 같은 이름을 반복하면 여러 개가 들어온다")
    void multiSelect() throws Exception {
        mockMvc.perform(get("/api/products").param("color", "블랙", "화이트").param("sizeId", "1", "2")
                .param("brandId", "3", "4").param("materialId", "5", "6")).andExpect(status().isOk());

        ProductSearchCondition condition = received();
        assertEquals(List.of("블랙", "화이트"), condition.getColor());
        assertEquals(List.of(1L, 2L), condition.getSizeId());
        assertEquals(List.of(3L, 4L), condition.getBrandId());
        assertEquals(List.of(5L, 6L), condition.getMaterialId());
    }

    @Test
    @DisplayName("예전처럼 하나만 보내도 된다")
    void singleSelect() throws Exception {
        mockMvc.perform(get("/api/products").param("color", "블랙").param("sizeId", "1")).andExpect(status().isOk());

        ProductSearchCondition condition = received();
        assertEquals(List.of("블랙"), condition.getColor());
        assertEquals(List.of(1L), condition.getSizeId());
    }

    @Test
    @DisplayName("번호 자리에 글자가 섞이면 400")
    void rejectsText() throws Exception {
        mockMvc.perform(get("/api/products").param("sizeId", "1", "abc")).andExpect(status().isBadRequest());
    }
}
