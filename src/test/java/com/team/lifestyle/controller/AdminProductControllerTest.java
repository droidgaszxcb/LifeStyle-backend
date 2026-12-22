package com.team.lifestyle.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;

import com.team.lifestyle.config.SecurityConfig;
import com.team.lifestyle.dto.AdminProductSavedDto;
import com.team.lifestyle.dto.AdminProductImageRequest;
import com.team.lifestyle.dto.AdminProductRequest;
import com.team.lifestyle.dto.AdminProductStatusDto;
import com.team.lifestyle.dto.AdminProductStatusRequest;
import com.team.lifestyle.dto.AdminStockDto;
import com.team.lifestyle.dto.AdminStockRequest;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.dto.ProductDetailDto.ImageInfo;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.enums.ProductImageType;
import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.service.AdminProductImageService;
import com.team.lifestyle.service.AdminProductService;
import com.team.lifestyle.service.AdminProductWriteService;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;

@WebMvcTest(AdminProductController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = { "GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test" })
class AdminProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private AdminProductService adminProductService;
    @MockitoBean private AdminProductImageService adminProductImageService;
    @MockitoBean private AdminProductWriteService adminProductWriteService;
    @MockitoBean private CustomOAuth2UserService customOAuth2UserService;
    @MockitoBean private CustomOAuth2LoginSuccessHandler customOAuth2LoginSuccessHandler;

    private CustomOAuth2User user(MemberRole role) {
        return new CustomOAuth2User(OAuth2MemberDto.builder().memberId(role == MemberRole.ADMIN ? 1L : 2L)
                .provider("KAKAO").providerUserId("k").nickname("n").role(role).status(MemberStatus.ACTIVE).build());
    }

    @Test
    @DisplayName("비로그인 401, 일반 회원 403")
    void adminOnly() throws Exception {
        mockMvc.perform(get("/api/admin/products")).andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/admin/options/1/stock").with(oauth2Login().oauth2User(user(MemberRole.USER))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"stock\":1}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(multipart("/api/admin/products/7/images").with(oauth2Login().oauth2User(user(MemberRole.USER))).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/admin/products/7/images/3").with(oauth2Login().oauth2User(user(MemberRole.USER))).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/admin/products/7/status").with(oauth2Login().oauth2User(user(MemberRole.USER))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"saleStatus\":\"STOPPED\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/admin/products/7").with(oauth2Login().oauth2User(user(MemberRole.USER))).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/products").with(oauth2Login().oauth2User(user(MemberRole.USER))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/admin/products/7").with(oauth2Login().oauth2User(user(MemberRole.USER))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(adminProductService, adminProductImageService, adminProductWriteService);
    }

    @Test
    @DisplayName("재고 수정: 1.5를 1로 자르지 않고 그대로 서비스에 넘긴다 (서비스가 400 처리)")
    void stockKeepsDecimal() throws Exception {
        when(adminProductService.changeStock(eq(100L), any()))
                .thenReturn(new AdminStockDto(100L, 7L, 1, ProductOptionStatus.ON_SALE, ProductSaleStatus.ON_SALE));

        mockMvc.perform(patch("/api/admin/options/100/stock").with(oauth2Login().oauth2User(user(MemberRole.ADMIN))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"stock\":1.5,\"expectedStock\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productSaleStatus").value("ON_SALE"));

        ArgumentCaptor<AdminStockRequest> sent = ArgumentCaptor.forClass(AdminStockRequest.class);
        verify(adminProductService).changeStock(eq(100L), sent.capture());
        assertEquals(0, new BigDecimal("1.5").compareTo(sent.getValue().stock()));
        assertEquals(3, sent.getValue().expectedStock());
    }

    @Test
    @DisplayName("이미지 업로드: multipart 칸을 요청 객체로 받고 201, 숫자 칸에 글자가 오면 400")
    void uploadImage() throws Exception {
        when(adminProductImageService.upload(eq(7L), any()))
                .thenReturn(new ImageInfo(99L, ProductImageType.FITTING, "/images/products/7/a.jpg", 11L, null, 1));
        MockMultipartFile file = new MockMultipartFile("image", "a.jpg", "image/jpeg", new byte[] { 1, 2 });

        mockMvc.perform(multipart("/api/admin/products/7/images").file(file).param("imageType", "FITTING").param("productColorId", "11")
                .with(oauth2Login().oauth2User(user(MemberRole.ADMIN))).with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productImageId").value(99))
                .andExpect(jsonPath("$.imageUrl").value("/images/products/7/a.jpg"));
        ArgumentCaptor<AdminProductImageRequest> sent = ArgumentCaptor.forClass(AdminProductImageRequest.class);
        verify(adminProductImageService).upload(eq(7L), sent.capture());
        assertEquals("FITTING", sent.getValue().getImageType());
        assertEquals(11L, sent.getValue().getProductColorId());
        assertEquals(2, sent.getValue().getImage().getSize());

        mockMvc.perform(multipart("/api/admin/products/7/images").file(file).param("imageType", "FITTING").param("productColorId", "abc")
                .with(oauth2Login().oauth2User(user(MemberRole.ADMIN))).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("productColorId"));
    }

    @Test
    @DisplayName("이미지 삭제: 204")
    void deleteImage() throws Exception {
        mockMvc.perform(delete("/api/admin/products/7/images/3").with(oauth2Login().oauth2User(user(MemberRole.ADMIN))).with(csrf()))
                .andExpect(status().isNoContent());
        verify(adminProductImageService).delete(7L, 3L);
    }

    @Test
    @DisplayName("상품 등록: JSON을 그대로 서비스에 넘기고 201 + 번호들, 숫자 자리에 글자가 오면 400")
    void createProduct() throws Exception {
        when(adminProductWriteService.create(any())).thenReturn(new AdminProductSavedDto(226L, ProductSaleStatus.ON_SALE,
                List.of(new AdminProductSavedDto.Color(31L, "블랙")), List.of(new AdminProductSavedDto.Option(610L, "블랙 / M", 1, null))));

        mockMvc.perform(post("/api/admin/products").with(oauth2Login().oauth2User(user(MemberRole.ADMIN))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        { "categoryId": 4, "productName": "티셔츠", "basePrice": 1000.5, "colors": ["블랙"], "tagIds": [1, 6],
                          "materials": [{ "materialId": 1, "ratio": 100 }],
                          "options": [{ "color": "블랙", "sizeId": 2, "stock": 1.5 }],
                          "measures": [{ "sizeId": 2, "items": [{ "measureCode": "CHEST", "measureValue": 53.5 }] }] }"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productId").value(226))
                .andExpect(jsonPath("$.colors[0].productColorId").value(31))
                .andExpect(jsonPath("$.options[0].optionId").value(610));
        ArgumentCaptor<AdminProductRequest> sent = ArgumentCaptor.forClass(AdminProductRequest.class);
        verify(adminProductWriteService).create(sent.capture());
        assertEquals(new BigDecimal("1000.5"), sent.getValue().basePrice()); // 소수를 잘라 받지 않는다
        assertEquals(new BigDecimal("1.5"), sent.getValue().options().get(0).stock());
        assertEquals(List.of(1L, 6L), sent.getValue().tagIds());
        assertEquals("CHEST", sent.getValue().measures().get(0).items().get(0).measureCode());

        mockMvc.perform(post("/api/admin/products").with(oauth2Login().oauth2User(user(MemberRole.ADMIN))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{ \"categoryId\": \"abc\" }"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("상품 수정: 200, 옵션 번호·보던 재고·상태를 그대로 서비스에 넘긴다")
    void updateProduct() throws Exception {
        when(adminProductWriteService.update(eq(7L), any())).thenReturn(new AdminProductSavedDto(7L, ProductSaleStatus.SOLD_OUT, List.of(), List.of()));

        mockMvc.perform(put("/api/admin/products/7").with(oauth2Login().oauth2User(user(MemberRole.ADMIN))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        { "categoryId": 4, "options": [{ "optionId": 701, "stock": 3, "expectedStock": 5, "optionStatus": "STOPPED" }] }"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saleStatus").value("SOLD_OUT"));
        ArgumentCaptor<AdminProductRequest> sent = ArgumentCaptor.forClass(AdminProductRequest.class);
        verify(adminProductWriteService).update(eq(7L), sent.capture());
        AdminProductRequest.OptionItem option = sent.getValue().options().get(0);
        assertEquals(List.of(701L, 5, "STOPPED"), List.of(option.optionId(), option.expectedStock(), option.optionStatus()));
    }

    @Test
    @DisplayName("판매 상태 변경 200, 상품 삭제 204")
    void statusAndDelete() throws Exception {
        when(adminProductService.changeStatus(7L, new AdminProductStatusRequest("ON_SALE")))
                .thenReturn(new AdminProductStatusDto(7L, ProductSaleStatus.SOLD_OUT));
        mockMvc.perform(patch("/api/admin/products/7/status").with(oauth2Login().oauth2User(user(MemberRole.ADMIN))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"saleStatus\":\"ON_SALE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(7))
                .andExpect(jsonPath("$.saleStatus").value("SOLD_OUT"));

        mockMvc.perform(delete("/api/admin/products/7").with(oauth2Login().oauth2User(user(MemberRole.ADMIN))).with(csrf()))
                .andExpect(status().isNoContent());
        verify(adminProductService).delete(7L);
    }
}
