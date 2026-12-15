package com.team.lifestyle.controller;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.dto.SignupRequest;
import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.service.MemberService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "회원 및 인증", description = "회원가입 및 로그인 관련 API")
public class MemberController {

	private final MemberService memberService;

	// 로그인 정보를 세션에 저장하는 도구 (Spring Security가 로그인 상태를 읽는 곳과 같은 곳)
	private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

	@Operation(
		    summary = "로그인 상태 조회",
		    description = "비로그인 상태 loggedIn false 반환"
		)
    @GetMapping("/me")
    public Map<String, Object> getLoginMember(
            @AuthenticationPrincipal CustomOAuth2User user) {

        if (user == null || user.getMemberId() == null) {
            return Map.of("loggedIn", false);
        }

        return Map.of(
            "loggedIn", true,
            "memberId", user.getMemberId(),
            "nickname", user.getDto().getNickname(),
            "role", user.getDto().getRole()
        );
    }

    @Operation(
            summary = "회원가입 (추가 정보 입력)",
            description = "소셜 인증만 끝난 신규 사용자(GUEST)만. { email, name, nickname, phone, birthDate(yyyy-MM-dd), "
                    + "termsAgreed, privacyAgreed, marketingAgreed }. 필수 동의 2개는 true, 닉네임 2~12자·중복이면 409. "
                    + "소셜 계정 정보는 세션 값을 쓴다. 성공하면 바로 로그인 상태가 되고 /me와 같은 모양으로 201")
    @PostMapping("/signup")
    public ResponseEntity<Map<String, Object>> signup(
            @RequestBody(required = false) SignupRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user,
            @Parameter(hidden = true) Authentication authentication,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {

        // 보안 설정이 GUEST만 들여보내지만, 혹시 몰라 한 번 더 확인 (이미 회원이면 가입할 수 없음)
        if (user == null || user.getMemberId() != null) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }

        MemberEntity member = memberService.signup(user.getDto(), request);

        // 가입이 끝났으니 GUEST 로그인 정보를 회원 로그인 정보로 바꾼다.
        // 구글 로그인 때 CustomOAuth2UserService가 기존 회원에게 만드는 것과 같은 모양
        CustomOAuth2User principal = new CustomOAuth2User(OAuth2MemberDto.builder()
                .memberId(member.getMemberId())
                .provider(user.getDto().getProvider())
                .providerUserId(user.getDto().getProviderUserId())
                .email(member.getEmail())
                .name(member.getName())
                .nickname(member.getNickname())
                .role(member.getRole())
                .status(member.getStatus())
                .build());
        String registrationId = authentication instanceof OAuth2AuthenticationToken token
                ? token.getAuthorizedClientRegistrationId()
                : "google";
        OAuth2AuthenticationToken memberLogin =
                new OAuth2AuthenticationToken(principal, principal.getAuthorities(), registrationId);

        // 권한이 바뀌는 순간이라 세션 번호를 새로 바꾸고(세션 고정 공격 방지), 새 로그인 정보를 세션에 저장한다
        httpRequest.changeSessionId();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(memberLogin);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "loggedIn", true,
                "memberId", member.getMemberId(),
                "nickname", member.getNickname(),
                "role", member.getRole()));
    }
}
