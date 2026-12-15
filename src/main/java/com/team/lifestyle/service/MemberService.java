package com.team.lifestyle.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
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

    // 프론트 가입 화면(profileRules.js)과 같은 규칙
    public static final int NICKNAME_MIN = 2;
    public static final int NICKNAME_MAX = 12;
    private static final int NAME_MAX = 50;
    private static final int EMAIL_MAX = 254;
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    private static final LocalDate BIRTH_MIN = LocalDate.of(1900, 1, 1);

    private final MemberRepository memberRepository;
    private final MemberOAuthRepository memberOAuthRepository;

    // 회원가입: 소셜 인증만 끝난 사용자(GUEST)의 소셜 정보 + 입력한 추가 정보로 회원을 만든다
    // 회원(tblMember)과 소셜 연결(tblMemberOauth)을 한 트랜잭션으로 저장해서 둘 중 하나만 남는 일이 없게 한다
    @Transactional
    public MemberEntity signup(OAuth2MemberDto social, SignupRequest request) {
        Signup input = validate(request);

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
                .marketingAgreed(input.marketingAgreed() ? "Y" : "N")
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

    private static BusinessException duplicateNickname() {
        return new BusinessException(ErrorCode.DUPLICATE_NICKNAME, "nickname", "이미 사용 중인 닉네임입니다.");
    }

    // 검사를 통과한 입력 (앞뒤 공백 제거, 전화번호는 010-1234-5678 모양)
    record Signup(String email, String name, String nickname, String phone, LocalDate birthDate, boolean marketingAgreed) {
    }

    // 틀린 칸을 한 번에 모두 알려 준다 (400)
    static Signup validate(SignupRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        List<FieldErrorDto> errors = new ArrayList<>();

        String name = AddressService.required(request.name(), "name", "이름", NAME_MAX, errors);

        String nickname = request.nickname() == null ? "" : request.nickname().strip();
        if (nickname.isEmpty()) {
            errors.add(new FieldErrorDto("nickname", "닉네임을 입력해 주세요."));
        } else if (nickname.length() < NICKNAME_MIN || nickname.length() > NICKNAME_MAX) {
            errors.add(new FieldErrorDto("nickname", "닉네임은 " + NICKNAME_MIN + "~" + NICKNAME_MAX + "자로 입력해 주세요."));
        }

        String email = request.email() == null ? "" : request.email().strip();
        if (email.isEmpty()) {
            errors.add(new FieldErrorDto("email", "이메일을 입력해 주세요."));
        } else if (email.length() > EMAIL_MAX || !EMAIL.matcher(email).matches()) {
            errors.add(new FieldErrorDto("email", "이메일 형식을 확인해 주세요."));
        }

        // 휴대전화만 받는다 (01로 시작). 저장 모양은 배송지와 같게 010-1234-5678
        String phone = null;
        if (request.phone() == null || request.phone().isBlank()) {
            errors.add(new FieldErrorDto("phone", "휴대전화 번호를 입력해 주세요."));
        } else {
            phone = AddressService.normalizePhone(request.phone());
            if (phone == null || !phone.startsWith("01")) {
                errors.add(new FieldErrorDto("phone", "휴대전화 번호 형식을 확인해 주세요. (예: 010-1234-5678)"));
                phone = null;
            }
        }

        LocalDate birthDate = null;
        if (request.birthDate() == null || request.birthDate().isBlank()) {
            errors.add(new FieldErrorDto("birthDate", "생년월일을 입력해 주세요."));
        } else {
            try {
                birthDate = LocalDate.parse(request.birthDate().strip());
                if (birthDate.isAfter(LocalDate.now()) || birthDate.isBefore(BIRTH_MIN)) {
                    errors.add(new FieldErrorDto("birthDate", "생년월일을 확인해 주세요."));
                }
            } catch (DateTimeParseException e) {
                errors.add(new FieldErrorDto("birthDate", "생년월일은 2000-01-31 형식으로 입력해 주세요."));
            }
        }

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
        return new Signup(email, name, nickname, phone, birthDate, Boolean.TRUE.equals(request.marketingAgreed()));
    }
}
