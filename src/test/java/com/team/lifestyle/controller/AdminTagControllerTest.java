package com.team.lifestyle.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import com.team.lifestyle.dto.AdminTagCreateRequest;
import com.team.lifestyle.dto.AdminTagDto;
import com.team.lifestyle.dto.AdminTagGroupCreateRequest;
import com.team.lifestyle.dto.AdminTagGroupDto;
import com.team.lifestyle.dto.AdminTagGroupUpdateRequest;
import com.team.lifestyle.dto.CategoryTagGroupDto;
import com.team.lifestyle.dto.CategoryTagGroupRequest;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.service.AdminTagService;
import com.team.lifestyle.service.CustomOAuth2LoginSuccessHandler;
import com.team.lifestyle.service.CustomOAuth2UserService;

@WebMvcTest(AdminTagController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = { "GOOGLE_CLIENT_ID=test", "GOOGLE_PASSWORD=test" })
class AdminTagControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private AdminTagService adminTagService;
    @MockitoBean private CustomOAuth2UserService customOAuth2UserService;
    @MockitoBean private CustomOAuth2LoginSuccessHandler customOAuth2LoginSuccessHandler;

    private CustomOAuth2User user(MemberRole role) {
        return new CustomOAuth2User(OAuth2MemberDto.builder().memberId(role == MemberRole.ADMIN ? 1L : 2L)
                .provider("KAKAO").providerUserId("k").nickname("n").role(role).status(MemberStatus.ACTIVE).build());
    }

    @Test
    @DisplayName("비로그인 401, 일반 회원 403")
    void adminOnly() throws Exception {
        mockMvc.perform(get("/api/admin/tags")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/categories/4/tag-groups").with(oauth2Login().oauth2User(user(MemberRole.USER))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(adminTagService);
    }

    @Test
    @DisplayName("태그 등록 201")
    void create() throws Exception {
        when(adminTagService.create(new AdminTagCreateRequest(1L, "워크웨어")))
                .thenReturn(new AdminTagDto(30L, 1L, "워크웨어", true, 0));

        mockMvc.perform(post("/api/admin/tags").with(oauth2Login().oauth2User(user(MemberRole.ADMIN))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"tagGroupId\":1,\"tagName\":\"워크웨어\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tagId").value(30))
                .andExpect(jsonPath("$.enabled").value(true));
    }

    @Test
    @DisplayName("태그 분류 추가 201, 일반 회원 403")
    void createGroup() throws Exception {
        when(adminTagService.createGroup(new AdminTagGroupCreateRequest(3L, "디자인 특징")))
                .thenReturn(new AdminTagGroupDto(20L, 3L, "전체", "디자인 특징", List.of()));
        String body = "{\"categoryId\":3,\"groupName\":\"디자인 특징\"}";

        mockMvc.perform(post("/api/admin/tag-groups").with(oauth2Login().oauth2User(user(MemberRole.USER))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/tag-groups").with(oauth2Login().oauth2User(user(MemberRole.ADMIN))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tagGroupId").value(20))
                .andExpect(jsonPath("$.tags").isEmpty());
    }

    @Test
    @DisplayName("태그 분류 이름 수정: 이름이 겹치면 프론트가 기다리는 409 DUPLICATE_TAG_GROUP")
    void renameGroupConflict() throws Exception {
        when(adminTagService.renameGroup(2L, new AdminTagGroupUpdateRequest("공간")))
                .thenThrow(new BusinessException(ErrorCode.DUPLICATE_TAG_GROUP, "groupName", "같은 이름의 태그 분류가 있습니다."));

        mockMvc.perform(patch("/api/admin/tag-groups/2").with(oauth2Login().oauth2User(user(MemberRole.ADMIN))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"groupName\":\"공간\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_TAG_GROUP"));
    }

    @Test
    @DisplayName("필수 분류 지정: 배열 본문을 받고 isRequired 이름 그대로 주고받는다")
    void replace() throws Exception {
        when(adminTagService.replaceCategoryTagGroups(4L, List.of(new CategoryTagGroupRequest(1L, true))))
                .thenReturn(List.of(new CategoryTagGroupDto(1L, "스타일", true, List.of(new CategoryTagGroupDto.Tag(1L, "캐주얼")))));

        mockMvc.perform(put("/api/admin/categories/4/tag-groups").with(oauth2Login().oauth2User(user(MemberRole.ADMIN)))
                .with(csrf()).contentType(MediaType.APPLICATION_JSON).content("[{\"tagGroupId\":1,\"isRequired\":true}]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].isRequired").value(true))
                .andExpect(jsonPath("$[0].tags[0].tagName").value("캐주얼"));
    }
}
