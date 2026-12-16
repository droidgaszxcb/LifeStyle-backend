package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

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

@ExtendWith(MockitoExtension.class)
class MemberServiceTest {

    @Mock private MemberRepository memberRepository;
    @Mock private MemberOAuthRepository memberOAuthRepository;

    @InjectMocks private MemberService memberService;

    private final OAuth2MemberDto social = OAuth2MemberDto.builder()
            .provider("GOOGLE").providerUserId("g-new").email("google@example.com").name("구글이름").build();

    private SignupRequest valid() {
        return new SignupRequest(" new@example.com ", " 김민준 ", " 새회원 ", "01012345678", "1998-03-15", true, true, false);
    }

    private List<String> fields(BusinessException e) {
        return e.getErrors().stream().map(x -> x.field()).toList();
    }

    @Test
    @DisplayName("가입: 회원과 소셜 연결을 저장하고, 입력은 공백 제거·전화번호 정리, 동의 시각·첫 로그인 시각 기록")
    void signup() {
        when(memberOAuthRepository.findByProviderAndProviderUserId("GOOGLE", "g-new")).thenReturn(Optional.empty());
        when(memberRepository.existsByNickname("새회원")).thenReturn(false);

        MemberEntity member = memberService.signup(social, valid());

        assertEquals("new@example.com", member.getEmail());
        assertEquals("김민준", member.getName());
        assertEquals("새회원", member.getNickname());
        assertEquals("010-1234-5678", member.getPhone());
        assertEquals(LocalDate.of(1998, 3, 15), member.getBirthDate());
        assertEquals(MemberRole.USER, member.getRole());
        assertEquals(MemberStatus.ACTIVE, member.getStatus());
        assertEquals("N", member.getMarketingAgreed());
        assertNotNull(member.getTermsAgreedAt());
        assertNotNull(member.getPrivacyAgreedAt());
        assertEquals(member.getCreatedAt(), member.getLastLoginAt());

        ArgumentCaptor<MemberOAuthEntity> oauth = ArgumentCaptor.forClass(MemberOAuthEntity.class);
        verify(memberRepository).saveAndFlush(member);
        verify(memberOAuthRepository).saveAndFlush(oauth.capture());
        assertSame(member, oauth.getValue().getMember());
        assertEquals("GOOGLE", oauth.getValue().getProvider());
        assertEquals("g-new", oauth.getValue().getProviderUserId());
    }

    @Test
    @DisplayName("마케팅 동의하면 Y")
    void marketingAgreed() {
        when(memberOAuthRepository.findByProviderAndProviderUserId("GOOGLE", "g-new")).thenReturn(Optional.empty());
        SignupRequest request = new SignupRequest("a@b.co", "이름", "닉네임", "010-1234-5678", "2000-01-31", true, true, true);

        assertEquals("Y", memberService.signup(social, request).getMarketingAgreed());
    }

    @Test
    @DisplayName("닉네임이 이미 있으면 409 DUPLICATE_NICKNAME (field nickname), 저장 안 함")
    void duplicateNickname() {
        when(memberOAuthRepository.findByProviderAndProviderUserId("GOOGLE", "g-new")).thenReturn(Optional.empty());
        when(memberRepository.existsByNickname("새회원")).thenReturn(true);

        BusinessException e = assertThrows(BusinessException.class, () -> memberService.signup(social, valid()));

        assertEquals(ErrorCode.DUPLICATE_NICKNAME, e.getErrorCode());
        assertEquals(List.of("nickname"), fields(e));
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("같은 소셜 계정으로 이미 가입했으면 409 ALREADY_SIGNED_UP, 저장 안 함")
    void alreadyRegistered() {
        when(memberOAuthRepository.findByProviderAndProviderUserId("GOOGLE", "g-new"))
                .thenReturn(Optional.of(MemberOAuthEntity.builder().provider("GOOGLE").providerUserId("g-new").build()));

        BusinessException e = assertThrows(BusinessException.class, () -> memberService.signup(social, valid()));

        assertEquals(ErrorCode.ALREADY_SIGNED_UP, e.getErrorCode());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("확인 뒤 같은 순간에 다른 사람이 같은 닉네임으로 먼저 가입하면 (DB 고유키) 409 닉네임")
    void nicknameRace() {
        when(memberOAuthRepository.findByProviderAndProviderUserId("GOOGLE", "g-new")).thenReturn(Optional.empty());
        when(memberRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uq01_1"));

        BusinessException e = assertThrows(BusinessException.class, () -> memberService.signup(social, valid()));

        assertEquals(ErrorCode.DUPLICATE_NICKNAME, e.getErrorCode());
        verify(memberOAuthRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("가입 버튼을 동시에 두 번 눌러 소셜 연결 고유키에 막히면 409 ALREADY_SIGNED_UP")
    void oauthRace() {
        when(memberOAuthRepository.findByProviderAndProviderUserId("GOOGLE", "g-new")).thenReturn(Optional.empty());
        when(memberOAuthRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uq02_1"));

        BusinessException e = assertThrows(BusinessException.class, () -> memberService.signup(social, valid()));

        assertEquals(ErrorCode.ALREADY_SIGNED_UP, e.getErrorCode());
    }

    @Test
    @DisplayName("빈 입력은 모든 칸 오류를 한 번에 400")
    void validateEmpty() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> memberService.signup(social, new SignupRequest(null, " ", "", null, null, null, false, null)));

        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals(List.of("name", "nickname", "email", "phone", "birthDate", "termsAgreed", "privacyAgreed"), fields(e));
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("형식 오류: 닉네임 길이, 이메일, 집 전화, 날짜 형식")
    void validateFormat() {
        BusinessException e = assertThrows(BusinessException.class, () -> MemberService.validate(
                new SignupRequest("no-at-sign", "이름", "가", "02-123-4567", "1998/03/15", true, true, false)));

        assertEquals(List.of("nickname", "email", "phone", "birthDate"), fields(e));
        assertEquals("닉네임은 2~12자로 입력해 주세요.", e.getErrors().get(0).message());
        assertEquals("생년월일은 2000-01-31 형식으로 입력해 주세요.", e.getErrors().get(3).message());
    }

    @Test
    @DisplayName("닉네임 13자, 미래 생년월일, 1900년 이전은 오류 / 12자는 통과")
    void validateRange() {
        String tomorrow = LocalDate.now().plusDays(1).toString();
        BusinessException e = assertThrows(BusinessException.class, () -> MemberService.validate(
                new SignupRequest("a@b.co", "이름", "가나다라마바사아자차카타파", "010-1234-5678", tomorrow, true, true, false)));
        assertEquals(List.of("nickname", "birthDate"), fields(e));

        BusinessException old = assertThrows(BusinessException.class, () -> MemberService.validate(
                new SignupRequest("a@b.co", "이름", "닉네임", "010-1234-5678", "1899-12-31", true, true, false)));
        assertEquals(List.of("birthDate"), fields(old));

        assertEquals("가나다라마바사아자차카타",
                MemberService.validate(new SignupRequest("a@b.co", "이름", "가나다라마바사아자차카타", "010-1234-5678",
                        "2000-02-29", true, true, null)).nickname());
    }

    @Test
    @DisplayName("본문이 없으면 400")
    void validateNull() {
        BusinessException e = assertThrows(BusinessException.class, () -> memberService.signup(social, null));
        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
    }

    @Test
    @DisplayName("회원 잠금: 활성 회원만 통과, 탈퇴·정지·없는 회원은 404")
    void lockActive() {
        when(memberRepository.findForUpdate(2L))
                .thenReturn(Optional.of(MemberEntity.builder().status(MemberStatus.ACTIVE).build()))
                .thenReturn(Optional.of(MemberEntity.builder().status(MemberStatus.WITHDRAWN).build()))
                .thenReturn(Optional.of(MemberEntity.builder().status(MemberStatus.SUSPENDED).build()))
                .thenReturn(Optional.empty());

        memberService.lockActive(2L);
        for (int i = 0; i < 3; i++) {
            assertEquals(ErrorCode.MEMBER_NOT_FOUND,
                    assertThrows(BusinessException.class, () -> memberService.lockActive(2L)).getErrorCode());
        }
    }
}
