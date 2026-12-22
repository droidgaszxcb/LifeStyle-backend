package com.team.lifestyle.dto;

import java.util.Map;

// 카카오 사용자 정보 (GET https://kapi.kakao.com/v2/user/me)
//   { id, kakao_account: { email, profile: { nickname, profile_image_url } } }
//   동의하지 않은 항목은 아예 오지 않는다 → null. 이메일·이름은 가입 화면에서 직접 입력받으므로 없어도 된다
public class KakaoResponse implements OAuth2Response {

    private final Map<String, Object> attributes;

    public KakaoResponse(Map<String, Object> attributes) {
        this.attributes = attributes;
    }

    @Override
    public String getProvider() {
        return "KAKAO";
    }

    // 카카오 회원번호 (숫자). 같은 사람이라도 카카오 앱이 다르면 번호가 다르다
    @Override
    public String getProviderId() {
        return text(attributes, "id");
    }

    @Override
    public String getEmail() {
        return text(account(), "email");
    }

    // 실명이 아니라 카카오 닉네임
    @Override
    public String getName() {
        return text(profile(), "nickname");
    }

    @Override
    public String getPicture() {
        return text(profile(), "profile_image_url");
    }

    private Map<?, ?> account() {
        return child(attributes, "kakao_account");
    }

    private Map<?, ?> profile() {
        return child(account(), "profile");
    }

    private static Map<?, ?> child(Map<?, ?> parent, String key) {
        return parent.get(key) instanceof Map<?, ?> map ? map : Map.of();
    }

    private static String text(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value == null ? null : value.toString();
    }
}
