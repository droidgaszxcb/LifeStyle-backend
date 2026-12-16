package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import com.team.lifestyle.dto.MyInfoDto;
import com.team.lifestyle.dto.MyInfoUpdateRequest;
import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.entity.MemberOAuthEntity;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.CartItemRepository;
import com.team.lifestyle.repository.DeliveryAddressRepository;
import com.team.lifestyle.repository.MemberOAuthRepository;
import com.team.lifestyle.repository.MemberRepository;
import com.team.lifestyle.repository.OrderRepository;
import com.team.lifestyle.repository.WishlistRepository;

@ExtendWith(MockitoExtension.class)
class MyInfoServiceTest {

    @Mock private MemberRepository memberRepository;
    @Mock private MemberOAuthRepository memberOAuthRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private CartItemRepository cartItemRepository;
    @Mock private WishlistRepository wishlistRepository;
    @Mock private DeliveryAddressRepository deliveryAddressRepository;

    @InjectMocks private MyInfoService myInfoService;

    private static final LocalDateTime JOINED = LocalDateTime.of(2026, 11, 2, 10, 0);

    private MemberEntity member(Long id, MemberStatus status, MemberRole role) {
        return MemberEntity.builder().memberId(id).email("old@example.com").name("김철수").nickname("옛닉네임")
                .phone("010-1111-2222").birthDate(LocalDate.of(1995, 4, 12)).role(role).status(status)
                .termsAgreedAt(JOINED).privacyAgreedAt(JOINED).marketingAgreed("N").createdAt(JOINED).updatedAt(JOINED)
                .build();
    }

    private MemberEntity active() {
        return member(5L, MemberStatus.ACTIVE, MemberRole.USER);
    }

    private void googleLinked() {
        when(memberOAuthRepository.findByMember_MemberIdOrderByMemberOauthIdAsc(5L))
                .thenReturn(List.of(MemberOAuthEntity.builder().provider("GOOGLE").providerUserId("g-5").build()));
    }

    private MyInfoUpdateRequest request(String nickname, Boolean marketing) {
        return new MyInfoUpdateRequest(" new@example.com ", " 김민준 ", nickname, "01098765432", "1998-03-15", marketing);
    }

    private List<String> fields(BusinessException e) {
        return e.getErrors().stream().map(x -> x.field()).toList();
    }

    // ===== 조회 =====

    @Test
    @DisplayName("조회: 회원 정보 + 연동 제공자 + 가입일, 마케팅 Y/N은 true/false")
    void getMyInfo() {
        when(memberRepository.findById(5L)).thenReturn(Optional.of(active()));
        googleLinked();

        MyInfoDto dto = myInfoService.getMyInfo(5L);

        assertEquals(5L, dto.memberId());
        assertEquals("옛닉네임", dto.nickname());
        assertEquals("010-1111-2222", dto.phone());
        assertEquals(LocalDate.of(1995, 4, 12), dto.birthDate());
        assertFalse(dto.marketingAgreed());
        assertEquals("GOOGLE", dto.provider());
        assertEquals(JOINED, dto.joinedAt());
    }

    @Test
    @DisplayName("조회: 연동 계정이 없으면 provider null")
    void getMyInfoWithoutOauth() {
        when(memberRepository.findById(5L)).thenReturn(Optional.of(active()));
        when(memberOAuthRepository.findByMember_MemberIdOrderByMemberOauthIdAsc(5L)).thenReturn(List.of());

        assertNull(myInfoService.getMyInfo(5L).provider());
    }

    @Test
    @DisplayName("조회: 정지·탈퇴한 회원(세션만 남은 경우)이나 없는 회원은 404")
    void getMyInfoNotActive() {
        when(memberRepository.findById(12L)).thenReturn(Optional.of(member(12L, MemberStatus.SUSPENDED, MemberRole.USER)));
        when(memberRepository.findById(99L)).thenReturn(Optional.empty());

        assertEquals(ErrorCode.MEMBER_NOT_FOUND,
                assertThrows(BusinessException.class, () -> myInfoService.getMyInfo(12L)).getErrorCode());
        assertEquals(ErrorCode.MEMBER_NOT_FOUND,
                assertThrows(BusinessException.class, () -> myInfoService.getMyInfo(99L)).getErrorCode());
    }

    // ===== 수정 =====

    @Test
    @DisplayName("수정: 공백 제거·전화번호 정리 후 저장, 마케팅 동의 Y, 수정 시각 갱신")
    void update() {
        MemberEntity member = active();
        when(memberRepository.findForUpdate(5L)).thenReturn(Optional.of(member));
        when(memberRepository.existsByNickname("새닉네임")).thenReturn(false);
        googleLinked();

        MyInfoDto dto = myInfoService.update(5L, request(" 새닉네임 ", true));

        assertEquals("new@example.com", dto.email());
        assertEquals("김민준", dto.name());
        assertEquals("새닉네임", dto.nickname());
        assertEquals("010-9876-5432", dto.phone());
        assertEquals(LocalDate.of(1998, 3, 15), dto.birthDate());
        assertTrue(dto.marketingAgreed());
        assertEquals("Y", member.getMarketingAgreed());
        assertTrue(member.getUpdatedAt().isAfter(JOINED));
        verify(memberRepository).saveAndFlush(member);
    }

    @Test
    @DisplayName("수정: 닉네임을 안 바꾸면 중복 확인을 안 함, 마케팅이 빠지면(null) 그대로")
    void updateSameNickname() {
        MemberEntity member = active();
        when(memberRepository.findForUpdate(5L)).thenReturn(Optional.of(member));
        googleLinked();

        myInfoService.update(5L, request("옛닉네임", null));

        verify(memberRepository, never()).existsByNickname(anyString());
        assertEquals("N", member.getMarketingAgreed());
    }

    @Test
    @DisplayName("수정: 다른 회원이 쓰는 닉네임이면 409 (field nickname), 저장 안 함")
    void updateDuplicateNickname() {
        when(memberRepository.findForUpdate(5L)).thenReturn(Optional.of(active()));
        when(memberRepository.existsByNickname("자취생")).thenReturn(true);

        BusinessException e = assertThrows(BusinessException.class,
                () -> myInfoService.update(5L, request("자취생", false)));

        assertEquals(ErrorCode.DUPLICATE_NICKNAME, e.getErrorCode());
        assertEquals(List.of("nickname"), fields(e));
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("수정: 확인 뒤 같은 순간에 다른 사람이 먼저 같은 닉네임을 저장하면 (DB 고유키) 409")
    void updateNicknameRace() {
        when(memberRepository.findForUpdate(5L)).thenReturn(Optional.of(active()));
        when(memberRepository.existsByNickname("새닉네임")).thenReturn(false);
        when(memberRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uq01_1"));

        assertEquals(ErrorCode.DUPLICATE_NICKNAME, assertThrows(BusinessException.class,
                () -> myInfoService.update(5L, request("새닉네임", false))).getErrorCode());
    }

    @Test
    @DisplayName("수정: 빈 칸·형식 오류는 회원을 읽기 전에 모든 칸을 한 번에 400")
    void updateValidation() {
        BusinessException e = assertThrows(BusinessException.class, () -> myInfoService.update(5L,
                new MyInfoUpdateRequest("no-at", " ", "가", "02-123-4567", "1998/03/15", true)));

        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals(List.of("name", "nickname", "email", "phone", "birthDate"), fields(e));
        verifyNoInteractions(memberRepository);
    }

    @Test
    @DisplayName("수정: 본문이 없으면 400")
    void updateNullBody() {
        assertEquals(ErrorCode.INVALID_INPUT,
                assertThrows(BusinessException.class, () -> myInfoService.update(5L, null)).getErrorCode());
    }

    @Test
    @DisplayName("수정: 잠그고 읽었더니 그사이 정지·탈퇴했으면 404, 저장하지 않는다 (정지를 되돌리지 않는다)")
    void updateNotActive() {
        when(memberRepository.findForUpdate(5L))
                .thenReturn(Optional.of(member(5L, MemberStatus.SUSPENDED, MemberRole.USER)))
                .thenReturn(Optional.of(member(5L, MemberStatus.WITHDRAWN, MemberRole.USER)));

        for (int i = 0; i < 2; i++) {
            assertEquals(ErrorCode.MEMBER_NOT_FOUND, assertThrows(BusinessException.class,
                    () -> myInfoService.update(5L, request("새닉네임", false))).getErrorCode());
        }
        verify(memberRepository, never()).saveAndFlush(any());
    }

    // ===== 탈퇴 =====

    @Test
    @DisplayName("탈퇴: 개인정보 비우고 WITHDRAWN 저장 → 소셜 연결·배송지·찜·장바구니 삭제, 주문 주소·AI 기록 회원 번호 비우기")
    void withdraw() {
        MemberEntity member = active();
        when(memberRepository.findForUpdate(5L)).thenReturn(Optional.of(member));
        when(orderRepository.existsByMemberIdAndOrderStatusIn(5L, MyInfoService.ACTIVE_ORDER_STATUSES)).thenReturn(false);

        myInfoService.withdraw(5L);

        assertEquals(MemberStatus.WITHDRAWN, member.getStatus());
        assertNotNull(member.getWithdrawnAt());
        assertNull(member.getEmail());
        assertNull(member.getName());
        assertNull(member.getNickname());
        assertNull(member.getPhone());
        assertNull(member.getBirthDate());
        assertEquals("N", member.getMarketingAgreed());
        assertEquals(JOINED, member.getTermsAgreedAt()); // 동의 기록(NOT NULL)은 남김

        // 회원 행을 먼저 저장한 뒤 일괄 정리 (일괄 UPDATE가 영속성 컨텍스트를 비우기 때문)
        InOrder order = inOrder(memberRepository, memberOAuthRepository, deliveryAddressRepository,
                wishlistRepository, cartItemRepository, orderRepository);
        order.verify(memberRepository).saveAndFlush(member);
        order.verify(memberOAuthRepository).deleteAllByMemberId(5L);
        order.verify(deliveryAddressRepository).deleteAllByMemberId(5L);
        order.verify(wishlistRepository).deleteAllByMemberId(5L);
        order.verify(cartItemRepository).deleteAllByMemberId(5L);
        order.verify(orderRepository).clearShippingByMemberId(5L);
        order.verify(memberRepository).clearAiUsageMember(5L);
    }

    @Test
    @DisplayName("탈퇴: 진행 중 주문이 있으면 409, 아무것도 지우지 않음")
    void withdrawWithActiveOrders() {
        MemberEntity member = active();
        when(memberRepository.findForUpdate(5L)).thenReturn(Optional.of(member));
        when(orderRepository.existsByMemberIdAndOrderStatusIn(5L, MyInfoService.ACTIVE_ORDER_STATUSES)).thenReturn(true);

        BusinessException e = assertThrows(BusinessException.class, () -> myInfoService.withdraw(5L));

        assertEquals(ErrorCode.WITHDRAW_NOT_ALLOWED, e.getErrorCode());
        assertEquals(List.of("orders"), fields(e));
        assertEquals(MemberStatus.ACTIVE, member.getStatus());
        verify(memberRepository, never()).saveAndFlush(any());
        verifyNoInteractions(memberOAuthRepository, deliveryAddressRepository, wishlistRepository, cartItemRepository);
        verify(orderRepository, never()).clearShippingByMemberId(anyLong());
    }

    @Test
    @DisplayName("탈퇴: 관리자 계정은 409")
    void withdrawAdmin() {
        when(memberRepository.findForUpdate(1L)).thenReturn(Optional.of(member(1L, MemberStatus.ACTIVE, MemberRole.ADMIN)));

        BusinessException e = assertThrows(BusinessException.class, () -> myInfoService.withdraw(1L));

        assertEquals(ErrorCode.WITHDRAW_NOT_ALLOWED, e.getErrorCode());
        assertEquals(List.of("role"), fields(e));
        verifyNoInteractions(orderRepository);
    }

    @Test
    @DisplayName("탈퇴: 이미 탈퇴한 회원(두 번째 요청)은 404")
    void withdrawTwice() {
        when(memberRepository.findForUpdate(13L)).thenReturn(Optional.of(member(13L, MemberStatus.WITHDRAWN, MemberRole.USER)));

        assertEquals(ErrorCode.MEMBER_NOT_FOUND,
                assertThrows(BusinessException.class, () -> myInfoService.withdraw(13L)).getErrorCode());
        verifyNoInteractions(orderRepository, memberOAuthRepository);
    }
}
