package com.team.lifestyle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.team.lifestyle.dto.AddressCreateRequest;
import com.team.lifestyle.dto.AddressDto;
import com.team.lifestyle.dto.AddressUpdateRequest;
import com.team.lifestyle.entity.DeliveryAddressEntity;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.DeliveryAddressRepository;
import com.team.lifestyle.support.TestEntities;

@ExtendWith(MockitoExtension.class)
class AddressServiceTest {

    private static final Long ME = 2L;
    private static final Long OTHER = 3L;

    @Mock
    private DeliveryAddressRepository deliveryAddressRepository;

    @Mock
    private MemberService memberService;

    @InjectMocks
    private AddressService addressService;

    private DeliveryAddressEntity address(Long id, Long memberId, String isDefault) {
        return TestEntities.create(DeliveryAddressEntity.class, "deliveryAddressId", id, "memberId", memberId,
                "addressName", "집", "recipientName", "김민준", "recipientPhone", "010-1000-0001",
                "postalCode", "04001", "address", "서울특별시 마포구 테스트로 1", "detailAddress", "101동", "isDefault", isDefault);
    }

    private AddressCreateRequest validRequest(Boolean isDefault) {
        return new AddressCreateRequest(" 회사 ", "김민준", "01012345678", "13501", "경기도 성남시 분당구 샘플로 33", "  ", isDefault);
    }

    @Test
    @DisplayName("전화번호는 숫자만 남겨 형식을 확인하고 하이픈 모양으로 바꾼다")
    void normalizePhone() {
        assertEquals("010-1234-5678", AddressService.normalizePhone("01012345678"));
        assertEquals("010-1234-5678", AddressService.normalizePhone("010 1234 5678"));
        assertEquals("011-123-4567", AddressService.normalizePhone("0111234567"));
        assertEquals("02-123-4567", AddressService.normalizePhone("021234567"));
        assertEquals("02-1234-5678", AddressService.normalizePhone("02-1234-5678"));
        assertEquals("031-123-4567", AddressService.normalizePhone("0311234567"));
        assertNull(AddressService.normalizePhone("1012345678"));
        assertNull(AddressService.normalizePhone("010-12-34"));
        assertNull(AddressService.normalizePhone("010-abcd-5678"));
    }

    @Test
    @DisplayName("필수값이 비었거나 형식이 틀리면 필드 오류를 모두 모아 400, 저장하지 않는다")
    void createValidates() {
        AddressCreateRequest request = new AddressCreateRequest("", null, "123", "1234", " ", null, null);

        BusinessException e = assertThrows(BusinessException.class, () -> addressService.create(ME, request));

        assertEquals(ErrorCode.INVALID_INPUT, e.getErrorCode());
        assertEquals(List.of("addressName", "recipientName", "recipientPhone", "postalCode", "address"),
                e.getErrors().stream().map(f -> f.field()).toList());
        // 받침에 맞는 조사: 배송지명을 / 수령인을 / 주소를
        assertEquals("배송지명을 입력해 주세요.", e.getErrors().get(0).message());
        assertEquals("주소를 입력해 주세요.", e.getErrors().get(4).message());
        verify(deliveryAddressRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("10개를 넘게 저장하면 409")
    void createOverLimit() {
        when(deliveryAddressRepository.countByMemberId(ME)).thenReturn(10L);

        BusinessException e = assertThrows(BusinessException.class, () -> addressService.create(ME, validRequest(false)));

        assertEquals(ErrorCode.ADDRESS_LIMIT_EXCEEDED, e.getErrorCode());
        verify(deliveryAddressRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("첫 배송지는 isDefault를 안 보내도 기본이 된다 (값은 앞뒤 공백 정리, 빈 상세 주소는 null)")
    void firstAddressBecomesDefault() {
        when(deliveryAddressRepository.countByMemberId(ME)).thenReturn(0L);
        when(deliveryAddressRepository.saveAndFlush(any())).thenAnswer(invocation -> {
            DeliveryAddressEntity entity = invocation.getArgument(0);
            assertEquals("회사", entity.getAddressName());
            assertEquals("010-1234-5678", entity.getRecipientPhone());
            assertNull(entity.getDetailAddress());
            org.springframework.test.util.ReflectionTestUtils.setField(entity, "deliveryAddressId", 20L);
            return entity;
        });
        when(deliveryAddressRepository.findById(20L)).thenReturn(Optional.of(address(20L, ME, "Y")));

        AddressDto result = addressService.create(ME, validRequest(null));

        verify(deliveryAddressRepository).setDefault(ME, 20L);
        assertEquals(true, result.isDefault());
    }

    @Test
    @DisplayName("이미 배송지가 있고 isDefault=false이면 기본을 바꾸지 않는다")
    void secondAddressNotDefault() {
        when(deliveryAddressRepository.countByMemberId(ME)).thenReturn(2L);
        when(deliveryAddressRepository.saveAndFlush(any())).thenAnswer(invocation -> {
            DeliveryAddressEntity entity = invocation.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(entity, "deliveryAddressId", 21L);
            return entity;
        });
        when(deliveryAddressRepository.findById(21L)).thenReturn(Optional.of(address(21L, ME, "N")));

        addressService.create(ME, validRequest(false));

        verify(deliveryAddressRepository, never()).setDefault(anyLong(), anyLong());
    }

    @Test
    @DisplayName("남의 배송지는 수정·삭제·기본 지정 모두 403, 없는 배송지는 404")
    void othersAddress() {
        when(deliveryAddressRepository.findById(5L)).thenReturn(Optional.of(address(5L, OTHER, "Y")));
        when(deliveryAddressRepository.findById(99L)).thenReturn(Optional.empty());

        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BusinessException.class,
                () -> addressService.update(ME, 5L, new AddressUpdateRequest("집", null, null, null, null, null))).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BusinessException.class,
                () -> addressService.delete(ME, 5L)).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BusinessException.class,
                () -> addressService.setDefault(ME, 5L)).getErrorCode());
        assertEquals(ErrorCode.ADDRESS_NOT_FOUND, assertThrows(BusinessException.class,
                () -> addressService.setDefault(ME, 99L)).getErrorCode());
        verify(deliveryAddressRepository, never()).delete(any());
        verify(deliveryAddressRepository, never()).setDefault(anyLong(), anyLong());
    }

    @Test
    @DisplayName("수정은 보낸 값만 바꾸고, 상세 주소에 빈 문자열을 보내면 지운다")
    void updatePartial() {
        DeliveryAddressEntity entity = address(1L, ME, "Y");
        when(deliveryAddressRepository.findById(1L)).thenReturn(Optional.of(entity));

        AddressDto result = addressService.update(ME, 1L,
                new AddressUpdateRequest(null, "이서준", "010 2222 3333", null, null, ""));

        assertEquals("집", result.addressName());
        assertEquals("이서준", result.recipientName());
        assertEquals("010-2222-3333", result.recipientPhone());
        assertEquals("04001", result.postalCode());
        assertNull(result.detailAddress());
    }

    @Test
    @DisplayName("수정에서 보낸 값이 비었거나 형식이 틀리면 400이고 바꾸지 않는다")
    void updateValidates() {
        DeliveryAddressEntity entity = address(1L, ME, "Y");
        when(deliveryAddressRepository.findById(1L)).thenReturn(Optional.of(entity));

        BusinessException e = assertThrows(BusinessException.class,
                () -> addressService.update(ME, 1L, new AddressUpdateRequest(" ", null, "010", null, null, null)));

        assertEquals(List.of("addressName", "recipientPhone"), e.getErrors().stream().map(f -> f.field()).toList());
        assertEquals("집", entity.getAddressName());
    }

    @Test
    @DisplayName("기본 배송지를 지우면 남은 것 중 가장 최근 배송지가 기본이 된다")
    void deleteDefaultPromotesNext() {
        DeliveryAddressEntity entity = address(1L, ME, "Y");
        when(deliveryAddressRepository.findById(1L)).thenReturn(Optional.of(entity));
        when(deliveryAddressRepository.findMine(ME)).thenReturn(List.of(address(7L, ME, "N"), address(2L, ME, "N")));

        addressService.delete(ME, 1L);

        verify(deliveryAddressRepository).delete(entity);
        verify(deliveryAddressRepository).setDefault(ME, 7L);
    }

    @Test
    @DisplayName("기본이 아닌 배송지를 지우면 기본은 그대로")
    void deleteNonDefault() {
        DeliveryAddressEntity entity = address(2L, ME, "N");
        when(deliveryAddressRepository.findById(2L)).thenReturn(Optional.of(entity));

        addressService.delete(ME, 2L);

        verify(deliveryAddressRepository).delete(entity);
        verify(deliveryAddressRepository, never()).setDefault(anyLong(), anyLong());
    }

    @Test
    @DisplayName("등록은 회원을 잠근 다음에 개수를 센다 (동시에 와도 기본 배송지 1개, 최대 10개)")
    void createLocksMemberFirst() {
        when(deliveryAddressRepository.countByMemberId(ME)).thenReturn(10L);

        assertThrows(BusinessException.class, () -> addressService.create(ME, validRequest(false)));

        InOrder order = inOrder(memberService, deliveryAddressRepository);
        order.verify(memberService).lockActive(ME);
        order.verify(deliveryAddressRepository).countByMemberId(ME);
    }

    @Test
    @DisplayName("수정도 회원을 잠근 다음에 배송지를 읽는다 (동시에 한 기본 지정을 되돌리지 않게)")
    void updateLocksMemberFirst() {
        when(deliveryAddressRepository.findById(20L)).thenReturn(Optional.of(address(20L, ME, "Y")));

        addressService.update(ME, 20L, new AddressUpdateRequest("회사", null, null, null, null, null));

        InOrder order = inOrder(memberService, deliveryAddressRepository);
        order.verify(memberService).lockActive(ME);
        order.verify(deliveryAddressRepository).findById(20L);
    }
}
