package com.team.lifestyle.service;

import java.util.Optional;

import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.GoogleResponse;
import com.team.lifestyle.dto.KakaoResponse;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.dto.OAuth2Response;
import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.entity.MemberOAuthEntity;
import com.team.lifestyle.entity.MemberStatusHistoryEntity;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.repository.MemberOAuthRepository;
import com.team.lifestyle.repository.MemberStatusHistoryRepository;

import lombok.RequiredArgsConstructor;

//구글용 + 네이버 + 카카오
@Service
@RequiredArgsConstructor
public class CustomOAuth2UserService extends DefaultOAuth2UserService{

	private final MemberOAuthRepository repo;
	private final MemberStatusHistoryRepository statusHistoryRepository;
	
	//리소스 서버로부터 사용자 정보 반환 > 자동으로 호출
	@Override
	public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
		
		//사용자 정보를 받는다. (구글, 카카오)
		OAuth2User oAuth2User = super.loadUser(userRequest);
		
		//System.out.println("제공자로부터 받은 개인 정보 >>" + oAuth2User);
		
		//application.yml 의 registration > 어떤 제공자로부터 로그인을 했는지 구분?
		String registrationId = userRequest.getClientRegistration().getRegistrationId(); //yml에 적은 registration 서비스 아이디 반환
		
        OAuth2Response oauthResponse = switch (registrationId) {

        case "google" ->
            new GoogleResponse(oAuth2User.getAttributes());

        case "kakao" ->
            new KakaoResponse(oAuth2User.getAttributes());

        default ->
            throw new OAuth2AuthenticationException(
                new OAuth2Error("unsupported_provider")
            );
    };
		
        String provider = oauthResponse.getProvider();
        String providerUserId = oauthResponse.getProviderId();

        if (providerUserId == null || providerUserId.isBlank()) {
            throw new OAuth2AuthenticationException(
                new OAuth2Error("missing_provider_id")
            );
        }
        
        Optional<MemberOAuthEntity> result =
                repo.findByProviderAndProviderUserId(
                    provider,
                    providerUserId
                );
        
        // 신규 회원
        if (result.isEmpty()) {

            OAuth2MemberDto dto = OAuth2MemberDto.builder()
                    .provider(provider)
                    .providerUserId(providerUserId)
                    .email(oauthResponse.getEmail())
                    .name(oauthResponse.getName())
                    .build();

            return new CustomOAuth2User(dto);
        }

        // 기존 회원
        MemberEntity member = result.get().getMember();

        if (member.getStatus() == MemberStatus.SUSPENDED) {
            // 가장 최근 정지 사유를 담아 보내면 CustomOAuth2LoginFailureHandler가 로그인 화면에 전달한다
            String reason = statusHistoryRepository
                    .findFirstByMemberIdAndAfterStatusOrderByChangedAtDescMemberStatusHistoryIdDesc(
                        member.getMemberId(), MemberStatus.SUSPENDED)
                    .map(MemberStatusHistoryEntity::getReason)
                    .orElse(null);

            throw new OAuth2AuthenticationException(
                new OAuth2Error(CustomOAuth2LoginFailureHandler.SUSPENDED_MEMBER, reason, null)
            );
        }

        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new OAuth2AuthenticationException(
                new OAuth2Error("inactive_member")
            );
        }

        OAuth2MemberDto dto = OAuth2MemberDto.builder()
                .memberId(member.getMemberId())
                .provider(provider)
                .providerUserId(providerUserId)
                .email(member.getEmail())
                .name(member.getName())
                .nickname(member.getNickname())
                .role(member.getRole())
                .status(member.getStatus())
                .build();

        return new CustomOAuth2User(dto);
	}
}
