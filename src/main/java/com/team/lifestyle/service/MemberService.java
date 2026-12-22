package com.team.lifestyle.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;
import com.team.lifestyle.dto.OAuth2MemberDto;
import com.team.lifestyle.dto.SignupRequest;
import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.entity.MemberOAuthEntity;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.MemberOAuthRepository;
import com.team.lifestyle.repository.MemberRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberService {

    private final MemberRepository memberRepository;
    private final MemberOAuthRepository memberOAuthRepository;

    // 회원가입: 소셜 인증만 끝난 사용자(GUEST)의 소셜 정보 + 입력한 추가 정보로 회원을 만든다
    // 회원(tblMember)과 소셜 연결(tblMemberOauth)을 한 트랜잭션으로 저장해서 둘 중 하나만 남는 일이 없게 한다
    @Transactional
    public MemberEntity signup(OAuth2MemberDto social, SignupRequest request) {
        MemberRules.Profile input = validate(request);

        // 같은 소셜 계정으로 이미 가입함 (가입 버튼을 두 번 누름, 다른 탭에서 먼저 가입함)
        if (memberOAuthRepository.findByProviderAndProviderUserId(social.getProvider(), social.getProviderUserId()).isPresent()) {
            throw new BusinessException(ErrorCode.ALREADY_SIGNED_UP);
        }
        if (memberRepository.existsByNickname(input.nickname())) {
            throw duplicateNickname();
        }

        LocalDateTime now = LocalDateTime.now();
        MemberEntity member = MemberEntity.builder()
                .email(input.email())
                .name(input.name())
                .nickname(input.nickname())
                .phone(input.phone())
                .birthDate(input.birthDate())
                .role(MemberRole.USER)
                .status(MemberStatus.ACTIVE)
                .termsAgreedAt(now)
                .privacyAgreedAt(now)
                .marketingAgreed(Boolean.TRUE.equals(request.marketingAgreed()) ? "Y" : "N")
                .createdAt(now)
                .updatedAt(now)
                .lastLoginAt(now) // 가입하면 바로 로그인 상태가 되므로 첫 로그인 시각
                .build();

        // 위에서 확인한 뒤 같은 순간에 다른 요청이 먼저 저장했으면 DB 고유키가 막는다.
        // 회원을 먼저, 소셜 연결을 나중에 저장하므로 어느 단계에서 막혔는지로 원인을 구분한다
        try {
            memberRepository.saveAndFlush(member);
        } catch (DataIntegrityViolationException e) {
            throw duplicateNickname();
        }
        try {
            memberOAuthRepository.saveAndFlush(MemberOAuthEntity.builder()
                    .member(member)
                    .provider(social.getProvider())
                    .providerUserId(social.getProviderUserId())
                    .createdAt(now)
                    .build());
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.ALREADY_SIGNED_UP);
        }
        return member;
    }

    // 회원 행을 잠그고 지금도 활성 회원인지 확인한다. 부른 쪽의 트랜잭션이 끝날 때까지 잠근다 (그래서 트랜잭션 안에서만 부를 수 있다)
    // 주문·배송지 저장이 탈퇴(MyInfoService.withdraw)와 동시에 와도 차례로 처리된다 → 탈퇴한 회원의 주문·주소가 생기지 않는다
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockActive(Long memberId) {
        memberRepository.findForUpdate(memberId)
                .filter(member -> member.getStatus() == MemberStatus.ACTIVE)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
    }

    private static BusinessException duplicateNickname() {
        return new BusinessException(ErrorCode.DUPLICATE_NICKNAME, "nickname", "이미 사용 중인 닉네임입니다.");
    }

    // 틀린 칸을 한 번에 모두 알려 준다 (400). 칸별 규칙은 내 정보 수정과 같은 MemberRules를 쓴다
    static MemberRules.Profile validate(SignupRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        List<FieldErrorDto> errors = new ArrayList<>();
        MemberRules.Profile input = MemberRules.profile(request.email(), request.name(), request.nickname(),
                request.phone(), request.birthDate(), errors);

        // 필수 동의 두 개는 꼭 true여야 한다. 동의 시각은 서버가 기록
        if (!Boolean.TRUE.equals(request.termsAgreed())) {
            errors.add(new FieldErrorDto("termsAgreed", "이용약관에 동의해 주세요."));
        }
        if (!Boolean.TRUE.equals(request.privacyAgreed())) {
            errors.add(new FieldErrorDto("privacyAgreed", "개인정보 수집·이용에 동의해 주세요."));
        }

        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, errors);
        }
        return input;
    }
}
