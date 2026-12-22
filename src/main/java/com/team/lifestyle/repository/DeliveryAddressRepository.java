package com.team.lifestyle.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team.lifestyle.entity.DeliveryAddressEntity;

public interface DeliveryAddressRepository extends JpaRepository<DeliveryAddressEntity, Long> {

    // 기본 배송지 먼저, 그다음 최근 등록 순 (명세 F-MYP-06)
    @Query("select a from DeliveryAddressEntity a where a.memberId = :memberId "
            + "order by case when a.isDefault = 'Y' then 0 else 1 end, a.deliveryAddressId desc")
    List<DeliveryAddressEntity> findMine(@Param("memberId") Long memberId);

    long countByMemberId(Long memberId);

    // 기본 배송지 지정: 이 회원의 모든 배송지를 한 문장으로 Y/N 바꾼다
    // (해제 → 지정을 두 문장으로 하면, 동시에 두 요청이 오면 기본이 2개가 될 수 있다)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update DeliveryAddressEntity a "
            + "set a.isDefault = case when a.deliveryAddressId = :addressId then 'Y' else 'N' end "
            + "where a.memberId = :memberId")
    int setDefault(@Param("memberId") Long memberId, @Param("addressId") Long addressId);

    // 회원 탈퇴: 이 회원의 배송지 전부 삭제
    @Modifying
    @Query("delete from DeliveryAddressEntity a where a.memberId = :memberId")
    int deleteAllByMemberId(@Param("memberId") Long memberId);
}
