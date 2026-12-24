package com.team.lifestyle.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 회원 주소록. 주문은 배송지를 복사해 두므로(tblOrder), 여기서 고치거나 지워도 지난 주문은 그대로다
@Entity
@Getter
@NoArgsConstructor
@Table(name = "tblDeliveryAddress")
public class DeliveryAddressEntity {

    @Id
    @SequenceGenerator(name = "seqDeliveryAddress", sequenceName = "seqDeliveryAddress", allocationSize = 1)
    @GeneratedValue(generator = "seqDeliveryAddress", strategy = GenerationType.SEQUENCE)
    private Long deliveryAddressId;

    private Long memberId;

    private String addressName;

    private String recipientName;

    private String recipientPhone;

    private String postalCode;

    private String address;

    private String detailAddress;

    // 'Y' = 기본 배송지 (회원당 1개, 서버가 지킨다)
    private String isDefault;

    public static DeliveryAddressEntity create(Long memberId, String addressName, String recipientName,
            String recipientPhone, String postalCode, String address, String detailAddress) {
        DeliveryAddressEntity entity = new DeliveryAddressEntity();
        entity.memberId = memberId;
        entity.addressName = addressName;
        entity.recipientName = recipientName;
        entity.recipientPhone = recipientPhone;
        entity.postalCode = postalCode;
        entity.address = address;
        entity.detailAddress = detailAddress;
        entity.isDefault = "N";
        return entity;
    }

    // null인 값은 그대로 둔다 (detailAddress는 Service가 빈 문자열이면 지우도록 정리해서 넘긴다)
    public void update(String addressName, String recipientName, String recipientPhone, String postalCode,
            String address, String detailAddress, boolean changeDetailAddress) {
        if (addressName != null) {
            this.addressName = addressName;
        }
        if (recipientName != null) {
            this.recipientName = recipientName;
        }
        if (recipientPhone != null) {
            this.recipientPhone = recipientPhone;
        }
        if (postalCode != null) {
            this.postalCode = postalCode;
        }
        if (address != null) {
            this.address = address;
        }
        if (changeDetailAddress) {
            this.detailAddress = detailAddress;
        }
    }

    public boolean isDefaultAddress() {
        return "Y".equals(isDefault);
    }
}
