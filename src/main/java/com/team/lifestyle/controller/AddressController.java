package com.team.lifestyle.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.AddressCreateRequest;
import com.team.lifestyle.dto.AddressDto;
import com.team.lifestyle.dto.AddressUpdateRequest;
import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.service.AddressService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 회원 전용 (SecurityConfig: /api/** 나머지는 USER·ADMIN). 남의 배송지는 403
@RestController
@RequestMapping("/api/addresses")
@RequiredArgsConstructor
@Tag(name = "배송지", description = "배송지(주소록) 목록·등록·수정·삭제·기본 지정 API")
public class AddressController {

    private final AddressService addressService;

    @Operation(summary = "배송지 목록", description = "기본 배송지가 먼저, 그다음 최근 등록 순")
    @GetMapping
    public List<AddressDto> getAddresses(@Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return addressService.getAddresses(user.getMemberId());
    }

    @Operation(summary = "배송지 등록",
            description = "{ addressName, recipientName, recipientPhone, postalCode(숫자 5자리), address, detailAddress(선택), isDefault }. "
                    + "연락처는 010-1234-5678 모양으로 저장. 첫 배송지는 자동으로 기본. 최대 10개(넘으면 409)")
    @PostMapping
    public ResponseEntity<AddressDto> create(@RequestBody AddressCreateRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return ResponseEntity.status(HttpStatus.CREATED).body(addressService.create(user.getMemberId(), request));
    }

    @Operation(summary = "배송지 수정",
            description = "보낸 값만 바꾼다. detailAddress에 \"\"를 보내면 지운다. 지난 주문의 배송지는 그대로(주문에 복사돼 있음)")
    @PatchMapping("/{addressId}")
    public AddressDto update(@PathVariable("addressId") Long addressId, @RequestBody AddressUpdateRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return addressService.update(user.getMemberId(), addressId, request);
    }

    @Operation(summary = "배송지 삭제", description = "기본 배송지를 지우면 남은 것 중 가장 최근 배송지가 기본이 된다. 204")
    @DeleteMapping("/{addressId}")
    public ResponseEntity<Void> delete(@PathVariable("addressId") Long addressId,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        addressService.delete(user.getMemberId(), addressId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "기본 배송지 지정", description = "기존 기본을 해제하고 지정 (한 문장으로 처리해 기본은 항상 1개)")
    @PutMapping("/{addressId}/default")
    public AddressDto setDefault(@PathVariable("addressId") Long addressId,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomOAuth2User user) {
        return addressService.setDefault(user.getMemberId(), addressId);
    }
}
