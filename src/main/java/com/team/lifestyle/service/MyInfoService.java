package com.team.lifestyle.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;
import com.team.lifestyle.dto.MyInfoDto;
import com.team.lifestyle.dto.MyInfoUpdateRequest;
import com.team.lifestyle.entity.MemberEntity;
import com.team.lifestyle.entity.MemberOAuthEntity;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;
import com.team.lifestyle.enums.OrderStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.CartItemRepository;
import com.team.lifestyle.repository.DeliveryAddressRepository;
import com.team.lifestyle.repository.MemberOAuthRepository;
import com.team.lifestyle.repository.MemberRepository;
import com.team.lifestyle.repository.OrderRepository;
import com.team.lifestyle.repository.WishlistRepository;

import lombok.RequiredArgsConstructor;

// 마이페이지 내 정보: 조회(F-MYP-01), 수정(F-MYP-02), 탈퇴(F-MYP-05)
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MyInfoService {

    // 이 상태의 주문이 하나라도 있으면 탈퇴할 수 없다 (프론트 activeOrderStatuses와 같음)
    static final Set<OrderStatus> ACTIVE_ORDER_STATUSES =
            EnumSet.of(OrderStatus.ORDERED, OrderStatus.PREPARING, OrderStatus.SHIPPING);

    private final MemberRepository memberRepository;
    private final MemberOAuthRepository memberOAuthRepository;
    private final OrderRepository orderRepository;
    private final CartItemRepository cartItemRepository;
    private final WishlistRepository wishlistRepository;
    private final DeliveryAddressRepository deliveryAddressRepository;

    public MyInfoDto getMyInfo(Long memberId) {
        return MyInfoDto.of(findActive(memberId), provider(memberId));
    }

    // 수정: 이메일·이름·닉네임·휴대전화·생년월일·마케팅 수신. 소셜 계정은 못 바꾼다
    @Transactional
    public MyInfoDto update(Long memberId, MyInfoUpdateRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        List<FieldErrorDto> errors = new ArrayList<>();
        MemberRules.Profile input = MemberRules.profile(request.email(), request.name(), request.nickname(),
                request.phone(), request.birthDate(), errors);
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, errors);
        }

        // 회원 행을 잠근다: 저장할 때 상태까지 포함한 행 전체를 다시 쓰므로,
        // 안 잠그면 그사이 관리자가 한 정지나 탈퇴를 읽어 둔 옛 상태(ACTIVE)로 되돌려 버린다
        MemberEntity member = memberRepository.findForUpdate(memberId)
                .filter(m -> m.getStatus() == MemberStatus.ACTIVE)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
        // 닉네임을 바꿀 때만 중복 확인 (내 닉네임을 그대로 보내는 건 괜찮다)
        boolean nicknameChanged = !input.nickname().equals(member.getNickname());
        if (nicknameChanged && memberRepository.existsByNickname(input.nickname())) {
            throw duplicateNickname();
        }

        member.updateProfile(input.email(), input.name(), input.nickname(), input.phone(), input.birthDate(),
                request.marketingAgreed(), LocalDateTime.now());
        // 위에서 확인한 뒤 같은 순간에 다른 사람이 같은 닉네임을 먼저 저장했으면 DB 고유키가 막는다
        try {
            memberRepository.saveAndFlush(member);
        } catch (DataIntegrityViolationException e) {
            throw duplicateNickname();
        }
        return MyInfoDto.of(member, provider(memberId));
    }

    // 탈퇴: 진행 중 주문이 있으면 409. 소셜 연결·배송지·찜·장바구니 삭제, 개인정보 비우기,
    // 지난 주문의 받는 사람·주소 비우기, AI 사용 기록의 회원 번호 비우기. 리뷰는 남기고 작성자는 '탈퇴한 회원'으로 보인다
    @Transactional
    public void withdraw(Long memberId) {
        // 회원 행을 잠근다: 탈퇴 버튼을 두 번 눌러도 두 번째는 잠금이 풀린 뒤 이미 탈퇴한 상태를 보고 404
        MemberEntity member = memberRepository.findForUpdate(memberId)
                .filter(m -> m.getStatus() == MemberStatus.ACTIVE)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));

        if (member.getRole() == MemberRole.ADMIN) {
            throw new BusinessException(ErrorCode.WITHDRAW_NOT_ALLOWED, "role", "관리자 계정은 탈퇴할 수 없습니다.");
        }
        if (orderRepository.existsByMemberIdAndOrderStatusIn(memberId, ACTIVE_ORDER_STATUSES)) {
            throw new BusinessException(ErrorCode.WITHDRAW_NOT_ALLOWED, "orders",
                    "진행 중인 주문(주문 완료·배송 준비·배송 중)이 있어 탈퇴할 수 없습니다. 배송 완료나 취소 뒤 다시 시도해 주세요.");
        }

        // 회원 행 먼저 바꾸고 저장한다 (아래 일괄 UPDATE가 영속성 컨텍스트를 비우기 전에)
        member.withdraw(LocalDateTime.now());
        memberRepository.saveAndFlush(member);

        memberOAuthRepository.deleteAllByMemberId(memberId);
        deliveryAddressRepository.deleteAllByMemberId(memberId);
        wishlistRepository.deleteAllByMemberId(memberId);
        cartItemRepository.deleteAllByMemberId(memberId);
        orderRepository.clearShippingByMemberId(memberId);
        memberRepository.clearAiUsageMember(memberId);
    }

    // 세션의 회원이 지금도 활성 상태인지 (정지·탈퇴했는데 세션이 남아 있는 경우 404)
    private MemberEntity findActive(Long memberId) {
        return memberRepository.findById(memberId)
                .filter(m -> m.getStatus() == MemberStatus.ACTIVE)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
    }

    private String provider(Long memberId) {
        List<MemberOAuthEntity> links = memberOAuthRepository.findByMember_MemberIdOrderByMemberOauthIdAsc(memberId);
        return links.isEmpty() ? null : links.get(0).getProvider();
    }

    private static BusinessException duplicateNickname() {
        return new BusinessException(ErrorCode.DUPLICATE_NICKNAME, "nickname", "이미 사용 중인 닉네임입니다.");
    }
}
