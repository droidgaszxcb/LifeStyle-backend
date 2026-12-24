package com.team.lifestyle.dto;

// PATCH /api/addresses/{addressId} 본문. 보낸 값만 바꾼다 (빼면 그대로)
// detailAddress는 ""를 보내면 지운다. 기본 배송지는 PUT /api/addresses/{addressId}/default로 바꾼다
public record AddressUpdateRequest(
        String addressName,
        String recipientName,
        String recipientPhone,
        String postalCode,
        String address,
        String detailAddress) {
}
