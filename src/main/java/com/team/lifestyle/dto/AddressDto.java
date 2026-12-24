package com.team.lifestyle.dto;

import com.team.lifestyle.entity.DeliveryAddressEntity;

// 배송지 한 개 (주소록 화면, 주문서의 "배송지 불러오기")
public record AddressDto(
        Long addressId,
        String addressName,
        String recipientName,
        String recipientPhone,
        String postalCode,
        String address,
        String detailAddress,
        boolean isDefault) {

    public static AddressDto from(DeliveryAddressEntity entity) {
        return new AddressDto(
                entity.getDeliveryAddressId(),
                entity.getAddressName(),
                entity.getRecipientName(),
                entity.getRecipientPhone(),
                entity.getPostalCode(),
                entity.getAddress(),
                entity.getDetailAddress(),
                entity.isDefaultAddress());
    }
}
