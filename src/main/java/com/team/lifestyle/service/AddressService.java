package com.team.lifestyle.service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.AddressCreateRequest;
import com.team.lifestyle.dto.AddressDto;
import com.team.lifestyle.dto.AddressUpdateRequest;
import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;
import com.team.lifestyle.entity.DeliveryAddressEntity;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.DeliveryAddressRepository;

import lombok.RequiredArgsConstructor;

// 배송지(주소록) 목록·등록·수정·삭제·기본 지정 (명세 F-MYP-06). memberId는 항상 로그인 세션에서 받는다
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AddressService {

    // 회원 한 명이 저장할 수 있는 배송지 수
    public static final int MAX_ADDRESSES = 10;

    private static final Pattern POSTAL_CODE = Pattern.compile("\\d{5}");
    // 숫자만 남긴 전화번호: 0으로 시작하는 9~11자리 (휴대폰·지역번호 모두). 형식만 검사 (명세: SMS 인증 없음)
    private static final Pattern PHONE_DIGITS = Pattern.compile("0\\d{8,10}");

    private final DeliveryAddressRepository deliveryAddressRepository;
    private final MemberService memberService;

    public List<AddressDto> getAddresses(Long memberId) {
        return deliveryAddressRepository.findMine(memberId).stream().map(AddressDto::from).toList();
    }

    // 등록. 첫 배송지이거나 isDefault=true이면 기본 배송지로 지정한다
    @Transactional
    public AddressDto create(Long memberId, AddressCreateRequest request) {
        List<FieldErrorDto> errors = new ArrayList<>();
        String addressName = required(request.addressName(), "addressName", "배송지명", 80, errors);
        String recipientName = required(request.recipientName(), "recipientName", "수령인", 100, errors);
        String recipientPhone = phone(request.recipientPhone(), errors);
        String postalCode = postalCode(request.postalCode(), errors);
        String address = required(request.address(), "address", "주소", 500, errors);
        String detailAddress = optional(request.detailAddress(), "detailAddress", "상세 주소", 500, errors);
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, errors);
        }

        // 같은 회원의 등록·수정·삭제·기본 지정은 차례로 (동시에 오면 기본 배송지가 2개가 되거나 10개를 넘을 수 있다)
        memberService.lockActive(memberId);
        long count = deliveryAddressRepository.countByMemberId(memberId);
        if (count >= MAX_ADDRESSES) {
            throw new BusinessException(ErrorCode.ADDRESS_LIMIT_EXCEEDED);
        }

        DeliveryAddressEntity saved = deliveryAddressRepository.saveAndFlush(DeliveryAddressEntity.create(
                memberId, addressName, recipientName, recipientPhone, postalCode, address, detailAddress));
        if (count == 0 || Boolean.TRUE.equals(request.isDefault())) {
            deliveryAddressRepository.setDefault(memberId, saved.getDeliveryAddressId());
        }
        return AddressDto.from(findMine(memberId, saved.getDeliveryAddressId()));
    }

    // 수정. 보낸 값만 바꾼다. 지난 주문의 배송지는 주문에 복사돼 있어서 바뀌지 않는다
    @Transactional
    public AddressDto update(Long memberId, Long addressId, AddressUpdateRequest request) {
        // 저장할 때 기본 여부까지 포함한 행 전체를 다시 쓴다 → 안 잠그면 동시에 한 기본 지정을 옛값으로 되돌릴 수 있다
        memberService.lockActive(memberId);
        DeliveryAddressEntity entity = findMine(memberId, addressId);

        List<FieldErrorDto> errors = new ArrayList<>();
        String addressName = request.addressName() == null ? null
                : required(request.addressName(), "addressName", "배송지명", 80, errors);
        String recipientName = request.recipientName() == null ? null
                : required(request.recipientName(), "recipientName", "수령인", 100, errors);
        String recipientPhone = request.recipientPhone() == null ? null : phone(request.recipientPhone(), errors);
        String postalCode = request.postalCode() == null ? null : postalCode(request.postalCode(), errors);
        String address = request.address() == null ? null
                : required(request.address(), "address", "주소", 500, errors);
        String detailAddress = optional(request.detailAddress(), "detailAddress", "상세 주소", 500, errors);
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, errors);
        }

        entity.update(addressName, recipientName, recipientPhone, postalCode, address, detailAddress,
                request.detailAddress() != null);
        return AddressDto.from(entity);
    }

    // 삭제. 기본 배송지를 지우면 남은 것 중 가장 최근 배송지를 기본으로 바꾼다 (회원당 기본 1개 유지)
    @Transactional
    public void delete(Long memberId, Long addressId) {
        memberService.lockActive(memberId);
        DeliveryAddressEntity entity = findMine(memberId, addressId);
        boolean wasDefault = entity.isDefaultAddress();
        deliveryAddressRepository.delete(entity);
        deliveryAddressRepository.flush();

        if (wasDefault) {
            deliveryAddressRepository.findMine(memberId).stream().findFirst()
                    .ifPresent(next -> deliveryAddressRepository.setDefault(memberId, next.getDeliveryAddressId()));
        }
    }

    // 기본 배송지 지정. 기존 기본은 같은 문장에서 해제된다
    @Transactional
    public AddressDto setDefault(Long memberId, Long addressId) {
        memberService.lockActive(memberId);
        findMine(memberId, addressId);
        deliveryAddressRepository.setDefault(memberId, addressId);
        return AddressDto.from(findMine(memberId, addressId));
    }

    // 없으면 404, 남의 배송지면 403
    private DeliveryAddressEntity findMine(Long memberId, Long addressId) {
        DeliveryAddressEntity entity = deliveryAddressRepository.findById(addressId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ADDRESS_NOT_FOUND));
        if (!entity.getMemberId().equals(memberId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return entity;
    }

    // 전화번호 정리: 숫자만 남겨 형식을 확인하고 010-1234-5678 모양으로 저장 (주문 배송지에서도 사용)
    public static String normalizePhone(String value) {
        if (value == null) {
            return null;
        }
        String digits = value.replaceAll("[\\s-]", "");
        if (!PHONE_DIGITS.matcher(digits).matches()) {
            return null;
        }
        if (digits.startsWith("02")) {
            // 서울 지역번호: 02-123-4567 / 02-1234-5678
            return "02-" + digits.substring(2, digits.length() - 4) + "-" + digits.substring(digits.length() - 4);
        }
        return digits.substring(0, 3) + "-" + digits.substring(3, digits.length() - 4) + "-"
                + digits.substring(digits.length() - 4);
    }

    // 아래 검사 도우미들은 주문 배송지 검사(OrderCreateService)도 같이 쓴다 (규칙이 항상 같도록)
    static String phone(String value, List<FieldErrorDto> errors) {
        if (value == null || value.isBlank()) {
            errors.add(new FieldErrorDto("recipientPhone", "연락처를 입력해 주세요."));
            return null;
        }
        String normalized = normalizePhone(value);
        if (normalized == null) {
            errors.add(new FieldErrorDto("recipientPhone", "연락처 형식이 올바르지 않습니다. (예: 010-1234-5678)"));
        }
        return normalized;
    }

    static String postalCode(String value, List<FieldErrorDto> errors) {
        String code = value == null ? "" : value.strip();
        if (!POSTAL_CODE.matcher(code).matches()) {
            errors.add(new FieldErrorDto("postalCode", "우편번호는 숫자 5자리입니다."));
            return null;
        }
        return code;
    }

    static String required(String value, String field, String label, int maxLength, List<FieldErrorDto> errors) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty()) {
            errors.add(new FieldErrorDto(field, label + particle(label, "을", "를") + " 입력해 주세요."));
            return null;
        }
        if (text.length() > maxLength) {
            errors.add(new FieldErrorDto(field, label + particle(label, "은", "는") + " " + maxLength + "자까지 입력할 수 있습니다."));
            return null;
        }
        return text;
    }

    // 비어 있으면 null (상세 주소 없음)
    static String optional(String value, String field, String label, int maxLength, List<FieldErrorDto> errors) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.strip();
        if (text.length() > maxLength) {
            errors.add(new FieldErrorDto(field, label + particle(label, "은", "는") + " " + maxLength + "자까지 입력할 수 있습니다."));
            return null;
        }
        return text;
    }

    // 받침이 있으면 withFinal(을·은), 없으면 withoutFinal(를·는): 주소를 / 배송지명을 / 수령인은
    private static String particle(String word, String withFinal, String withoutFinal) {
        char last = word.charAt(word.length() - 1);
        if (last < '가' || last > '힣') {
            return withFinal;
        }
        return (last - '가') % 28 == 0 ? withoutFinal : withFinal;
    }
}
