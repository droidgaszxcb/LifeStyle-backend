package com.team.lifestyle.service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

import lombok.RequiredArgsConstructor;

// 관리자 회원 관리: 목록·상세(F-ADM-08), 상태 변경·이력(F-ADM-09)
// 정지된 회원의 기존 세션은 MemberStatusFilter가 다음 요청에서 끊는다 (로그인은 CustomOAuth2UserService가 막음)
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminMemberService {

    private static final int MAX_KEYWORD = 100;
    // tblMemberStatusHistory.reason VARCHAR(500)
    private static final int MAX_REASON = 500;

    private final AdminMemberQueryRepository adminMemberQueryRepository;
    private final MemberRepository memberRepository;
    private final MemberOAuthRepository memberOAuthRepository;
    private final MemberStatusHistoryRepository memberStatusHistoryRepository;

    // 회원 목록 (최근 가입 순). status·검색어(회원 번호, 이메일·이름·닉네임 일부) 선택
    public PageResponseDto<AdminMemberSummaryDto> getMembers(String status, String keyword, int page, int size) {
        MemberStatus memberStatus = parseStatus(status);
        String word = keyword == null || keyword.isBlank() ? null : keyword.strip();
        if (word != null && word.length() > MAX_KEYWORD) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "keyword", "검색어는 " + MAX_KEYWORD + "자까지 입력할 수 있습니다.");
        }
        Page<MemberEntity> members = adminMemberQueryRepository.search(memberStatus, word,
                PageResponseDto.toPageRequest(page, size, Sort.unsorted()));

        // 이번 페이지 회원들의 가입 방법을 한 번에 (회원마다 조회하면 N+1)
        List<Long> memberIds = members.getContent().stream().map(MemberEntity::getMemberId).toList();
        Map<Long, String> providers = memberIds.isEmpty() ? Map.of()
                : memberOAuthRepository.findByMember_MemberIdInOrderByMemberOauthIdAsc(memberIds).stream()
                        .collect(Collectors.toMap(o -> o.getMember().getMemberId(), MemberOAuthEntity::getProvider,
                                (first, second) -> first));

        return PageResponseDto.from(members, m -> AdminMemberSummaryDto.of(m, providers.get(m.getMemberId())));
    }

    // 회원 상세. 없으면 404
    public AdminMemberDetailDto getMember(Long memberId) {
        return toDetail(find(memberId));
    }

    // 상태 변경 기록 (최신순). 처리한 관리자 닉네임까지
    public List<AdminMemberHistoryDto> getStatusHistory(Long memberId) {
        find(memberId);
        List<MemberStatusHistoryEntity> histories =
                memberStatusHistoryRepository.findByMemberIdOrderByChangedAtDescMemberStatusHistoryIdDesc(memberId);
        Map<Long, String> nicknames = memberRepository.findAllById(histories.stream()
                        .map(MemberStatusHistoryEntity::getAdminId).distinct().toList())
                .stream()
                .filter(admin -> admin.getNickname() != null)
                .collect(Collectors.toMap(MemberEntity::getMemberId, MemberEntity::getNickname));

        return histories.stream().map(h -> new AdminMemberHistoryDto(h.getMemberStatusHistoryId(),
                h.getBeforeStatus(), h.getAfterStatus(), h.getReason(), h.getAdminId(),
                nicknames.get(h.getAdminId()), h.getChangedAt())).toList();
    }

    // 회원 상태 변경 (F-ADM-09): 활성 ↔ 정지. 정지는 사유 필수
    // 탈퇴 회원·관리자 계정·관리자 본인은 409, 이미 그 상태여도 409 (두 번 클릭)
    @Transactional
    public AdminMemberDetailDto changeStatus(Long adminId, Long memberId, AdminMemberStatusRequest request) {
        // 1) 입력 검사 (DB 조회 전에)
        MemberStatus target = parseTarget(request);
        String reason = parseReason(request, target);
        if (memberId.equals(adminId)) {
            throw notChangeable("memberId", "본인 계정의 상태는 바꿀 수 없습니다.");
        }

        // 2) 회원 행을 잠근다: 관리자 두 명이 동시에 바꾸거나, 그 순간 회원이 탈퇴해도 차례로 처리된다
        MemberEntity member = memberRepository.findForUpdate(memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
        MemberStatus before = member.getStatus();
        if (member.getRole() == MemberRole.ADMIN) {
            throw notChangeable("role", "관리자 계정은 정지할 수 없습니다.");
        }
        if (before == MemberStatus.WITHDRAWN) {
            throw notChangeable("status", "탈퇴한 회원은 상태를 바꿀 수 없습니다.");
        }
        if (before == target) {
            throw notChangeable("status", target == MemberStatus.SUSPENDED ? "이미 정지된 회원입니다." : "이미 활성 상태인 회원입니다.");
        }

        // 3) 상태 변경 + 기록 (엔티티 값만 바꾸면 트랜잭션이 끝날 때 UPDATE가 나간다)
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        member.changeStatus(target, now);
        memberStatusHistoryRepository.save(MemberStatusHistoryEntity.of(memberId, adminId, before, target, reason, now));
        return toDetail(member);
    }

    private MemberEntity find(Long memberId) {
        return memberRepository.findById(memberId).orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
    }

    private AdminMemberDetailDto toDetail(MemberEntity member) {
        Long memberId = member.getMemberId();
        String provider = memberOAuthRepository.findByMember_MemberIdOrderByMemberOauthIdAsc(memberId).stream()
                .findFirst().map(MemberOAuthEntity::getProvider).orElse(null);
        String suspendedReason = member.getStatus() != MemberStatus.SUSPENDED ? null
                : memberStatusHistoryRepository
                        .findFirstByMemberIdAndAfterStatusOrderByChangedAtDescMemberStatusHistoryIdDesc(
                                memberId, MemberStatus.SUSPENDED)
                        .map(MemberStatusHistoryEntity::getReason).orElse(null);
        boolean changeable = member.getRole() != MemberRole.ADMIN && member.getStatus() != MemberStatus.WITHDRAWN;
        return AdminMemberDetailDto.of(member, provider, suspendedReason, changeable);
    }

    // 목록 필터: 비었으면 전체, 없는 값이면 400
    private MemberStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return MemberStatus.valueOf(status.strip().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "status", "ACTIVE, SUSPENDED, WITHDRAWN 중 하나여야 합니다.");
        }
    }

    // 바꿀 상태: ACTIVE / SUSPENDED만 (탈퇴는 회원 본인만 할 수 있다)
    private MemberStatus parseTarget(AdminMemberStatusRequest request) {
        String value = request == null ? null : request.status();
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "status", "바꿀 상태를 보내 주세요.");
        }
        String code = value.strip().toUpperCase();
        if (code.equals(MemberStatus.ACTIVE.name())) {
            return MemberStatus.ACTIVE;
        }
        if (code.equals(MemberStatus.SUSPENDED.name())) {
            return MemberStatus.SUSPENDED;
        }
        throw new BusinessException(ErrorCode.INVALID_INPUT, "status", "ACTIVE(정지 해제) 또는 SUSPENDED(정지)만 보낼 수 있습니다.");
    }

    // 사유: 정지면 필수, 최대 500자. 비어 있으면 null로 저장
    private String parseReason(AdminMemberStatusRequest request, MemberStatus target) {
        String reason = request.reason() == null ? null : request.reason().strip();
        if (reason != null && reason.isEmpty()) {
            reason = null;
        }
        if (target == MemberStatus.SUSPENDED && reason == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "reason", "정지 사유를 입력해 주세요.");
        }
        if (reason != null && reason.length() > MAX_REASON) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "reason", "사유는 " + MAX_REASON + "자까지 입력할 수 있습니다.");
        }
        return reason;
    }

    private BusinessException notChangeable(String field, String message) {
        return new BusinessException(ErrorCode.MEMBER_STATUS_NOT_CHANGEABLE, field, message);
    }
}
