package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import com.team.lifestyle.dto.AdminMemberDetailDto;
import com.team.lifestyle.dto.AdminMemberHistoryDto;
import com.team.lifestyle.dto.AdminMemberStatusRequest;
import com.team.lifestyle.dto.AdminMemberSummaryDto;
import com.team.lifestyle.dto.PageResponseDto;
import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.entity.MemberOAuthEntity;
import com.team.lifestyle.entity.MemberStatusHistoryEntity;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.AdminMemberQueryRepository;
import com.team.lifestyle.repository.MemberOAuthRepository;
import com.team.lifestyle.repository.MemberRepository;
import com.team.lifestyle.repository.MemberStatusHistoryRepository;
import com.team.lifestyle.support.TestEntities;

@ExtendWith(MockitoExtension.class)
class AdminMemberServiceTest {

    private static final Long ADMIN = 1L;

    @Mock private AdminMemberQueryRepository adminMemberQueryRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private MemberOAuthRepository memberOAuthRepository;
    @Mock private MemberStatusHistoryRepository memberStatusHistoryRepository;

    @InjectMocks
    private AdminMemberService adminMemberService;

    private MemberEntity member(Long memberId, MemberRole role, MemberStatus status) {
        return TestEntities.create(MemberEntity.class, "memberId", memberId, "nickname", "회원" + memberId,
                "name", "김민준", "email", "user" + memberId + "@example.com", "role", role, "status", status,
                "marketingAgreed", "Y", "createdAt", LocalDateTime.of(2026, 11, 1, 10, 0));
    }

    private MemberOAuthEntity oauth(MemberEntity member, String provider) {
        return TestEntities.create(MemberOAuthEntity.class, "member", member, "provider", provider);
    }

    private String fieldMessage(BusinessException e) {
        return e.getErrors().get(0).message();
    }

    // ── 목록·상세·이력 ──

    @Test
    @DisplayName("목록: 회원마다 가입 방법을 붙이고, 탈퇴해서 소셜 연결이 없으면 null")
    void getMembers() {
        PageRequest firstPage = PageRequest.of(0, 20);
        MemberEntity active = member(2L, MemberRole.USER, MemberStatus.ACTIVE);
        MemberEntity withdrawn = TestEntities.create(MemberEntity.class, "memberId", 13L, "role", MemberRole.USER,
                "status", MemberStatus.WITHDRAWN);
        when(adminMemberQueryRepository.search(MemberStatus.ACTIVE, "user", firstPage))
                .thenReturn(new PageImpl<>(List.of(active, withdrawn), firstPage, 2));
        when(memberOAuthRepository.findByMember_MemberIdInOrderByMemberOauthIdAsc(List.of(2L, 13L)))
                .thenReturn(List.of(oauth(active, "GOOGLE")));

        PageResponseDto<AdminMemberSummaryDto> result = adminMemberService.getMembers("active", " user ", 1, 20);

        assertEquals("GOOGLE", result.getItems().get(0).provider());
        assertNull(result.getItems().get(1).provider());
        assertNull(result.getItems().get(1).email());
    }

    @Test
    @DisplayName("목록: 없는 상태·너무 긴 검색어는 DB 조회 없이 400")
    void getMembersInvalid() {
        assertEquals("status", assertThrows(BusinessException.class,
                () -> adminMemberService.getMembers("DELETED", null, 1, 20)).getErrors().get(0).field());
        assertEquals("keyword", assertThrows(BusinessException.class,
                () -> adminMemberService.getMembers(null, "a".repeat(101), 1, 20)).getErrors().get(0).field());
        verifyNoInteractions(adminMemberQueryRepository, memberOAuthRepository);
    }

    @Test
    @DisplayName("상세: 정지 회원은 최근 정지 사유, 일반 회원은 상태 변경 가능 / 관리자는 변경 불가")
    void getMember() {
        MemberEntity suspended = member(14L, MemberRole.USER, MemberStatus.SUSPENDED);
        when(memberRepository.findById(14L)).thenReturn(Optional.of(suspended));
        when(memberOAuthRepository.findByMember_MemberIdOrderByMemberOauthIdAsc(14L)).thenReturn(List.of(oauth(suspended, "KAKAO")));
        when(memberStatusHistoryRepository.findFirstByMemberIdAndAfterStatusOrderByChangedAtDescMemberStatusHistoryIdDesc(
                14L, MemberStatus.SUSPENDED)).thenReturn(Optional.of(MemberStatusHistoryEntity.of(
                        14L, ADMIN, MemberStatus.ACTIVE, MemberStatus.SUSPENDED, "부적절한 리뷰 반복", LocalDateTime.now())));

        AdminMemberDetailDto detail = adminMemberService.getMember(14L);
        assertEquals("KAKAO", detail.provider());
        assertEquals("부적절한 리뷰 반복", detail.suspendedReason());
        assertTrue(detail.statusChangeable());
        assertTrue(detail.marketingAgreed());

        when(memberRepository.findById(ADMIN)).thenReturn(Optional.of(member(ADMIN, MemberRole.ADMIN, MemberStatus.ACTIVE)));
        when(memberOAuthRepository.findByMember_MemberIdOrderByMemberOauthIdAsc(ADMIN)).thenReturn(List.of());
        AdminMemberDetailDto admin = adminMemberService.getMember(ADMIN);
        assertFalse(admin.statusChangeable());
        assertNull(admin.suspendedReason());
    }

    @Test
    @DisplayName("상세·이력: 없는 회원 404")
    void notFound() {
        when(memberRepository.findById(999L)).thenReturn(Optional.empty());
        assertEquals(ErrorCode.MEMBER_NOT_FOUND,
                assertThrows(BusinessException.class, () -> adminMemberService.getMember(999L)).getErrorCode());
        assertEquals(ErrorCode.MEMBER_NOT_FOUND,
                assertThrows(BusinessException.class, () -> adminMemberService.getStatusHistory(999L)).getErrorCode());
    }

    @Test
    @DisplayName("이력: 처리한 관리자 닉네임을 붙인다 (최신순 그대로)")
    void getStatusHistory() {
        when(memberRepository.findById(14L)).thenReturn(Optional.of(member(14L, MemberRole.USER, MemberStatus.ACTIVE)));
        LocalDateTime t = LocalDateTime.of(2026, 12, 2, 10, 0);
        when(memberStatusHistoryRepository.findByMemberIdOrderByChangedAtDescMemberStatusHistoryIdDesc(14L)).thenReturn(List.of(
                MemberStatusHistoryEntity.of(14L, ADMIN, MemberStatus.SUSPENDED, MemberStatus.ACTIVE, null, t.plusDays(1)),
                MemberStatusHistoryEntity.of(14L, ADMIN, MemberStatus.ACTIVE, MemberStatus.SUSPENDED, "도배", t)));
        when(memberRepository.findAllById(List.of(ADMIN))).thenReturn(List.of(member(ADMIN, MemberRole.ADMIN, MemberStatus.ACTIVE)));

        List<AdminMemberHistoryDto> history = adminMemberService.getStatusHistory(14L);

        assertEquals(MemberStatus.ACTIVE, history.get(0).afterStatus());
        assertEquals("회원1", history.get(0).adminNickname());
        assertEquals("도배", history.get(1).reason());
    }

    // ── 상태 변경 ──

    @Test
    @DisplayName("정지: 상태·수정 시각을 바꾸고, 처리한 관리자·사유(앞뒤 공백 제거)를 기록")
    void suspend() {
        MemberEntity target = member(2L, MemberRole.USER, MemberStatus.ACTIVE);
        when(memberRepository.findForUpdate(2L)).thenReturn(Optional.of(target));
        when(memberOAuthRepository.findByMember_MemberIdOrderByMemberOauthIdAsc(2L)).thenReturn(List.of());
        when(memberStatusHistoryRepository.findFirstByMemberIdAndAfterStatusOrderByChangedAtDescMemberStatusHistoryIdDesc(
                2L, MemberStatus.SUSPENDED)).thenReturn(Optional.empty());

        AdminMemberDetailDto result = adminMemberService.changeStatus(ADMIN, 2L,
                new AdminMemberStatusRequest("suspended", "  같은 상품 주문·취소 반복 "));

        assertEquals(MemberStatus.SUSPENDED, result.status());
        assertEquals(MemberStatus.SUSPENDED, target.getStatus());
        assertTrue(target.getUpdatedAt() != null);
        ArgumentCaptor<MemberStatusHistoryEntity> saved = ArgumentCaptor.forClass(MemberStatusHistoryEntity.class);
        verify(memberStatusHistoryRepository).save(saved.capture());
        assertEquals(ADMIN, saved.getValue().getAdminId());
        assertEquals(MemberStatus.ACTIVE, saved.getValue().getBeforeStatus());
        assertEquals("같은 상품 주문·취소 반복", saved.getValue().getReason());
    }

    @Test
    @DisplayName("해제: 사유 없이도 되고, 빈 사유는 null로 저장")
    void reactivate() {
        MemberEntity target = member(14L, MemberRole.USER, MemberStatus.SUSPENDED);
        when(memberRepository.findForUpdate(14L)).thenReturn(Optional.of(target));
        when(memberOAuthRepository.findByMember_MemberIdOrderByMemberOauthIdAsc(14L)).thenReturn(List.of());

        AdminMemberDetailDto result = adminMemberService.changeStatus(ADMIN, 14L, new AdminMemberStatusRequest("ACTIVE", " "));

        assertEquals(MemberStatus.ACTIVE, result.status());
        assertNull(result.suspendedReason());
        ArgumentCaptor<MemberStatusHistoryEntity> saved = ArgumentCaptor.forClass(MemberStatusHistoryEntity.class);
        verify(memberStatusHistoryRepository).save(saved.capture());
        assertNull(saved.getValue().getReason());
    }

    @Test
    @DisplayName("변경 불가 409: 관리자 계정·탈퇴 회원·이미 같은 상태(두 번 클릭), 기록 없음")
    void notChangeable() {
        assertEquals("관리자 계정은 정지할 수 없습니다.", conflict(MemberRole.ADMIN, MemberStatus.ACTIVE, "SUSPENDED"));
        assertEquals("탈퇴한 회원은 상태를 바꿀 수 없습니다.", conflict(MemberRole.USER, MemberStatus.WITHDRAWN, "ACTIVE"));
        assertEquals("이미 정지된 회원입니다.", conflict(MemberRole.USER, MemberStatus.SUSPENDED, "SUSPENDED"));
        assertEquals("이미 활성 상태인 회원입니다.", conflict(MemberRole.USER, MemberStatus.ACTIVE, "ACTIVE"));
        verify(memberStatusHistoryRepository, never()).save(any());
    }

    private String conflict(MemberRole role, MemberStatus current, String target) {
        when(memberRepository.findForUpdate(7L)).thenReturn(Optional.of(member(7L, role, current)));
        BusinessException e = assertThrows(BusinessException.class,
                () -> adminMemberService.changeStatus(ADMIN, 7L, new AdminMemberStatusRequest(target, "사유")));
        assertEquals(ErrorCode.MEMBER_STATUS_NOT_CHANGEABLE, e.getErrorCode());
        return fieldMessage(e);
    }

    @Test
    @DisplayName("입력 오류 400·본인 409는 DB 조회 없이: 본문 없음, WITHDRAWN, 정지 사유 없음, 사유 500자 초과, 본인")
    void invalidRequest() {
        assertThrows(BusinessException.class, () -> adminMemberService.changeStatus(ADMIN, 2L, null));
        assertEquals("status", assertThrows(BusinessException.class, () -> adminMemberService.changeStatus(ADMIN, 2L,
                new AdminMemberStatusRequest("WITHDRAWN", "x"))).getErrors().get(0).field());
        assertEquals("reason", assertThrows(BusinessException.class, () -> adminMemberService.changeStatus(ADMIN, 2L,
                new AdminMemberStatusRequest("SUSPENDED", "   "))).getErrors().get(0).field());
        assertEquals("reason", assertThrows(BusinessException.class, () -> adminMemberService.changeStatus(ADMIN, 2L,
                new AdminMemberStatusRequest("SUSPENDED", "가".repeat(501)))).getErrors().get(0).field());
        BusinessException self = assertThrows(BusinessException.class, () -> adminMemberService.changeStatus(ADMIN, ADMIN,
                new AdminMemberStatusRequest("SUSPENDED", "테스트")));
        assertEquals(ErrorCode.MEMBER_STATUS_NOT_CHANGEABLE, self.getErrorCode());

        verifyNoInteractions(memberRepository, memberStatusHistoryRepository);
    }
}
