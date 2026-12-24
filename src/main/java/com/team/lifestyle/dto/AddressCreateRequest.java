package com.team.lifestyle.dto;

// POST /api/addresses 본문. isDefault를 빼거나 false로 보내도 첫 배송지는 자동으로 기본이 된다
public record AddressCreateRequest(
        String addressName,
        String recipientName,
        String recipientPhone,
        String postalCode,
        String address,
        String detailAddress,
        Boolean isDefault) {
}
