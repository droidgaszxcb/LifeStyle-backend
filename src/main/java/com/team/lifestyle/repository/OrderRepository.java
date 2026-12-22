package com.team.lifestyle.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team.lifestyle.entity.OrderEntity;
import com.team.lifestyle.enums.OrderStatus;

public interface OrderRepository extends JpaRepository<OrderEntity, Long> {

    // 내 주문 전체 (최신순). 같은 시각이면 주문 번호 큰 것(나중 주문)이 먼저
    // 메서드 이름만으로 Spring Data JPA가 쿼리를 만든다:
    //   where memberId = ? order by createdAt desc, orderId desc  + 페이지(limit/offset) + 전체 개수(count)
    Page<OrderEntity> findByMemberIdOrderByCreatedAtDescOrderIdDesc(Long memberId, Pageable pageable);

    // 내 주문 중 한 상태만 (주문 내역의 상태 탭)
    Page<OrderEntity> findByMemberIdAndOrderStatusOrderByCreatedAtDescOrderIdDesc(
            Long memberId, OrderStatus orderStatus, Pageable pageable);

    // 지금 상태가 allowed 중 하나일 때만 CANCELED로 바꾼다. 바뀐 줄 수(0 또는 1)를 돌려준다
    // 같은 주문을 두 번 동시에 취소해도 DB가 한 줄씩 차례로 처리해서, 두 번째는 0이 된다 (중복 처리 방지)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update OrderEntity o set o.orderStatus = :canceled, o.cancelledAt = :now "
            + "where o.orderId = :orderId and o.orderStatus in :allowed")
    int cancelIfStatusIn(@Param("orderId") Long orderId, @Param("allowed") Collection<OrderStatus> allowed,
            @Param("canceled") OrderStatus canceled, @Param("now") LocalDateTime now);

    // 관리자 배송 상태 변경: 지금 상태가 from일 때만 to로. 바뀐 줄 수(0 또는 1)
    // 두 번 눌러도, 그 사이 회원이 취소해도 두 번째 요청은 0이 돼서 단계를 건너뛰지 않는다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update OrderEntity o set o.orderStatus = :to where o.orderId = :orderId and o.orderStatus = :from")
    int changeStatusIf(@Param("orderId") Long orderId, @Param("from") OrderStatus from, @Param("to") OrderStatus to);

    // 같은 결제 요청(requestId)으로 이미 만든 주문 (UNIQUE(memberId, requestKey))
    Optional<OrderEntity> findByMemberIdAndRequestKey(Long memberId, String requestKey);

    // 회원 탈퇴 가능 여부: 진행 중(주문 완료·배송 준비·배송 중)인 주문이 있는지
    boolean existsByMemberIdAndOrderStatusIn(Long memberId, Collection<OrderStatus> statuses);

    // 회원 탈퇴: 지난 주문에 복사해 둔 받는 사람·주소를 비운다 (주문 금액·상품 기록은 남김)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update OrderEntity o set o.recipientName = null, o.recipientPhone = null, o.postalCode = null, "
            + "o.address = null, o.detailAddress = null, o.deliveryRequest = null where o.memberId = :memberId")
    int clearShippingByMemberId(@Param("memberId") Long memberId);
}
