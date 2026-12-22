package com.team.lifestyle.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.AddressCreateRequest;
import com.team.lifestyle.dto.AddressDto;
import com.team.lifestyle.dto.CartItemDto;
import com.team.lifestyle.entity.OrderEntity;
import com.team.lifestyle.entity.OrderItemEntity;
import com.team.lifestyle.entity.OrderStatusHistoryEntity;
import com.team.lifestyle.entity.PaymentEntity;
import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.OrderPath;
import com.team.lifestyle.enums.OrderStatus;
import com.team.lifestyle.enums.ProductOptionStatus;
import com.team.lifestyle.enums.ProductSaleStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.CartItemRepository;
import com.team.lifestyle.repository.OrderItemRepository;
import com.team.lifestyle.repository.OrderRepository;
import com.team.lifestyle.repository.OrderStatusHistoryRepository;
import com.team.lifestyle.repository.PaymentRepository;
import com.team.lifestyle.repository.ProductOptionRepository;
import com.team.lifestyle.repository.ProductRepository;

import lombok.RequiredArgsConstructor;

// 결제하기의 "저장" 부분만 맡는다. 검사·중복 요청 처리는 OrderCreateService가 먼저 끝내고 부른다
// 왜 따로 뺐냐면: 같은 요청이 동시에 오면 여기서 UNIQUE 위반으로 실패하는데,
//   그 실패는 트랜잭션 "밖"(OrderCreateService)에서 잡아야 기존 주문을 다시 조회해서 돌려줄 수 있다
@Service
@RequiredArgsConstructor
public class OrderPlacer {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final PaymentRepository paymentRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final ProductOptionRepository productOptionRepository;
    private final ProductRepository productRepository;
    private final CartItemRepository cartItemRepository;
    private final AddressService addressService;
    private final MemberService memberService;

    // 한 트랜잭션: 중간에 하나라도 실패하면(재고 부족 등) 주문·재고·장바구니가 전부 처음으로 돌아간다
    // items: 지금 가격으로 계산된 줄들 (요청 순서 그대로, 전부 구매 가능한 것만 들어온다)
    @Transactional
    public Long place(Long memberId, OrderCreateService.Command command, List<CartItemDto> items, LocalDateTime now) {
        long totalAmount = items.stream().mapToLong(item -> item.unitPrice() * item.quantity()).sum();

        // 0) 회원을 잠그고 활성인지 확인: 탈퇴와 동시에 오면 한쪽만 된다 (탈퇴가 먼저면 404, 주문이 먼저면 탈퇴가 409)
        memberService.lockActive(memberId);

        // 1) 주문을 "제일 먼저" 저장하고 바로 DB에 보낸다(flush)
        //    같은 requestId가 동시에 오면 두 번째 요청은 여기서 UNIQUE(memberId, requestKey)에 막힌다
        //    → 재고를 빼기 전에 막히므로, 결제 버튼을 두 번 눌러도 재고는 한 번만 빠진다
        OrderEntity order = orderRepository.saveAndFlush(OrderEntity.create(memberId, command.requestKey(),
                command.requestHash(), totalAmount, command.recipientName(), command.recipientPhone(),
                command.postalCode(), command.address(), command.detailAddress(), command.deliveryRequest(), now));
        Long orderId = order.getOrderId();

        // 2) 재고 차감: 옵션 번호 순서로 (주문 취소와 같은 순서 → 서로 기다리다 멈추는 일을 줄임)
        List<Integer> byOptionId = IntStream.range(0, items.size()).boxed()
                .sorted((a, b) -> items.get(a).optionId().compareTo(items.get(b).optionId()))
                .toList();
        for (int index : byOptionId) {
            CartItemDto item = items.get(index);
            int changed = productOptionRepository.deductStock(item.optionId(), item.quantity(),
                    ProductOptionStatus.ON_SALE, ProductOptionStatus.SOLD_OUT, ProductSaleStatus.ON_SALE);
            if (changed == 0) {
                // 주문서를 연 뒤 다른 사람이 먼저 샀거나 판매 상태가 바뀜 → 예외 → 전체 되돌림
                throw new BusinessException(ErrorCode.OUT_OF_STOCK, "items[" + index + "].quantity",
                        item.productName() + " (" + item.optionName() + ") 재고가 부족하거나 판매 상태가 바뀌었습니다.");
            }
        }
        // 살 수 있는 옵션이 하나도 안 남은 상품은 품절로
        List<Long> productIds = items.stream().map(CartItemDto::productId).filter(Objects::nonNull).distinct().toList();
        // 먼저 상품을 잠근다: 다른 옵션을 산 주문이 동시에 있으면 그 주문이 끝난 뒤의 재고를 보고 판단한다
        productRepository.lockAll(productIds);
        productRepository.closeSoldOut(productIds, ProductSaleStatus.ON_SALE, ProductSaleStatus.SOLD_OUT,
                ProductOptionStatus.ON_SALE, now);

        // 3) 주문 상품: 주문 당시 상품명·옵션명·단가를 복사 (나중에 상품이 바뀌어도 주문 기록은 그대로)
        orderItemRepository.saveAll(items.stream()
                .map(item -> OrderItemEntity.create(orderId, item.optionId(), item.productName(), item.optionName(),
                        item.unitPrice(), item.quantity()))
                .toList());

        // 4) 모의 결제 + 상태 기록 첫 줄 (없음 → ORDERED)
        paymentRepository.save(PaymentEntity.paid(orderId, totalAmount, command.paymentMethod(), now));
        orderStatusHistoryRepository.save(OrderStatusHistoryEntity.of(orderId, memberId, MemberRole.USER,
                null, OrderStatus.ORDERED, null, null, now));

        // 5) 장바구니에서 왔으면 산 항목만 지운다 (바로 구매면 장바구니는 그대로)
        if (command.path() == OrderPath.CART) {
            List<Long> cartItemIds = items.stream().map(CartItemDto::cartItemId).filter(Objects::nonNull).toList();
            if (!cartItemIds.isEmpty()) {
                cartItemRepository.deleteMine(memberId, cartItemIds);
            }
        }

        // 6) 배송지 저장을 골랐으면 주소록에도
        if (command.saveAddress()) {
            saveAddress(memberId, command);
        }
        return orderId;
    }

    // 똑같은 주소가 이미 있으면 새로 만들지 않는다 (매번 체크하고 주문해도 주소록이 쌓이지 않게)
    private void saveAddress(Long memberId, OrderCreateService.Command command) {
        AddressDto same = OrderCreateService.findSameAddress(addressService.getAddresses(memberId), command);
        if (same != null) {
            if (command.setDefault() && !same.isDefault()) {
                addressService.setDefault(memberId, same.addressId());
            }
            return;
        }
        addressService.create(memberId, new AddressCreateRequest(command.addressName(), command.recipientName(),
                command.recipientPhone(), command.postalCode(), command.address(), command.detailAddress(),
                command.setDefault()));
    }
}
