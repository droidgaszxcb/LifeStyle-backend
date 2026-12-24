package com.team.lifestyle.service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.CartAddRequest;
import com.team.lifestyle.dto.CartDto;
import com.team.lifestyle.dto.CartItemDto;
import com.team.lifestyle.dto.CartQuantityRequest;
import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;
import com.team.lifestyle.entity.CartItemEntity;
import com.team.lifestyle.entity.ProductColorEntity;
import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.entity.ProductOptionEntity;
import com.team.lifestyle.entity.SizeEntity;
import com.team.lifestyle.enums.CartItemStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.repository.CartItemRepository;
import com.team.lifestyle.repository.ProductColorRepository;
import com.team.lifestyle.repository.ProductOptionRepository;
import com.team.lifestyle.repository.ProductQueryRepository;
import com.team.lifestyle.repository.ProductRepository;
import com.team.lifestyle.repository.SizeRepository;

import lombok.RequiredArgsConstructor;

// 장바구니 담기·조회·수량 변경·삭제 (명세 F-CRT-01~04, 06). memberId는 항상 로그인 세션에서 받는다
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CartService {

    // 한 옵션당 최대 수량 (명세 F-CRT-03: 1~99)
    public static final int MAX_QUANTITY = 99;
    // 한 번에 지울 수 있는 항목 수
    private static final int MAX_DELETE_IDS = 100;

    private final CartItemRepository cartItemRepository;
    private final ProductOptionRepository productOptionRepository;
    private final ProductRepository productRepository;
    private final ProductQueryRepository productQueryRepository;
    private final ProductColorRepository productColorRepository;
    private final SizeRepository sizeRepository;
    private final ProductService productService;

    // 내 장바구니 전체 (최근 담은 순). 품절·판매 중지·삭제된 항목도 지우기 전까지 보여 준다
    public CartDto getCart(Long memberId) {
        List<CartItemDto> items = toDtos(cartItemRepository.findByMemberIdOrderByCreatedAtDescCartItemIdDesc(memberId));
        int totalQuantity = items.stream().mapToInt(CartItemDto::quantity).sum();
        return new CartDto(items, totalQuantity);
    }

    // 담기. 같은 옵션이 이미 있으면 수량을 합친다. 품절·판매 중지·삭제·재고 초과는 거부
    @Transactional
    public CartItemDto add(Long memberId, CartAddRequest request) {
        List<FieldErrorDto> errors = new ArrayList<>();
        if (request.optionId() == null) {
            errors.add(new FieldErrorDto("optionId", "옵션을 선택해 주세요."));
        }
        validateQuantity(request.quantity(), errors);
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, errors);
        }

        ProductOptionEntity option = productOptionRepository.findById(request.optionId())
                .orElseThrow(() -> new BusinessException(ErrorCode.OPTION_NOT_FOUND));
        ProductEntity product = productRepository.findById(option.getProductId()).orElse(null);

        int already = cartItemRepository.findByMemberIdAndProductOptionId(memberId, option.getProductOptionId())
                .map(CartItemEntity::getQuantity)
                .orElse(0);
        int total = already + request.quantity();
        if (total > MAX_QUANTITY) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "quantity",
                    "한 옵션은 " + MAX_QUANTITY + "개까지 담을 수 있습니다. (장바구니에 이미 " + already + "개)");
        }
        checkPurchasable(product, option, total, already);

        // 위에서 확인한 뒤 다른 요청이 먼저 담았을 수도 있어서, 한도는 DB에서 한 번 더 지킨다
        int maxQuantity = Math.min(option.getStock(), MAX_QUANTITY);
        int changed = cartItemRepository.addOrMerge(memberId, option.getProductOptionId(), request.quantity(),
                maxQuantity, LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        if (changed == 0) {
            throw new BusinessException(ErrorCode.OUT_OF_STOCK, "quantity", "남은 재고는 " + option.getStock() + "개입니다.");
        }

        CartItemEntity saved = cartItemRepository.findByMemberIdAndProductOptionId(memberId, option.getProductOptionId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CART_ITEM_NOT_FOUND));
        return toDtos(List.of(saved)).get(0);
    }

    // 수량 변경 (1~99). 지금 살 수 있는 상태인지·재고를 다시 확인한다 (줄이는 것도 같은 기준)
    @Transactional
    public CartItemDto changeQuantity(Long memberId, Long cartItemId, CartQuantityRequest request) {
        CartItemEntity item = cartItemRepository.findById(cartItemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CART_ITEM_NOT_FOUND));
        if (!item.getMemberId().equals(memberId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }

        List<FieldErrorDto> errors = new ArrayList<>();
        validateQuantity(request.quantity(), errors);
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, errors);
        }

        ProductOptionEntity option = productOptionRepository.findById(item.getProductOptionId()).orElse(null);
        ProductEntity product = option == null ? null : productRepository.findById(option.getProductId()).orElse(null);
        checkPurchasable(product, option, request.quantity(), null);

        item.changeQuantity(request.quantity());
        return toDtos(List.of(item)).get(0);
    }

    // 여러 항목 삭제 (?ids=1,2,3). 내 항목만 지우고, 없거나 남의 번호는 그냥 지나간다
    @Transactional
    public void delete(Long memberId, List<Long> ids) {
        List<Long> distinctIds = ids == null ? List.of() : ids.stream().filter(id -> id != null).distinct().toList();
        if (distinctIds.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "ids", "지울 항목을 선택해 주세요.");
        }
        if (distinctIds.size() > MAX_DELETE_IDS) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "ids", "한 번에 " + MAX_DELETE_IDS + "개까지 지울 수 있습니다.");
        }
        cartItemRepository.deleteMine(memberId, distinctIds);
    }

    private void validateQuantity(Integer quantity, List<FieldErrorDto> errors) {
        if (quantity == null || quantity < 1 || quantity > MAX_QUANTITY) {
            errors.add(new FieldErrorDto("quantity", "수량은 1~" + MAX_QUANTITY + "개여야 합니다."));
        }
    }

    // already: 담기에서 장바구니에 이미 있던 수량 (안내 문구용, 수량 변경이면 null)
    private void checkPurchasable(ProductEntity product, ProductOptionEntity option, int quantity, Integer already) {
        CartItemStatus status = CartItemStatus.of(product, option, quantity);
        if (status == CartItemStatus.AVAILABLE) {
            return;
        }
        if (status == CartItemStatus.NOT_ENOUGH_STOCK) {
            String message = "남은 재고는 " + option.getStock() + "개입니다.";
            if (already != null && already > 0) {
                message += " (장바구니에 이미 " + already + "개)";
            }
            throw new BusinessException(ErrorCode.OUT_OF_STOCK, "quantity", message);
        }
        throw new BusinessException(ErrorCode.NOT_PURCHASABLE, "optionId", status.getMessage());
    }

    // 화면용 한 줄을 만들 때 필요한 값: 장바구니 번호(바로 구매면 null), 옵션, 수량
    public record Line(Long cartItemId, Long optionId, int quantity) {
    }

    // 장바구니 항목들 → 화면용 한 줄들
    private List<CartItemDto> toDtos(List<CartItemEntity> items) {
        return describe(items.stream()
                .map(item -> new Line(item.getCartItemId(), item.getProductOptionId(), item.getQuantity()))
                .toList());
    }

    // 옵션·수량 → 지금 가격과 판매 상태가 담긴 한 줄들. 장바구니와 주문서가 같이 쓴다 (판단 기준이 항상 같도록)
    // 옵션·상품·색상·사이즈·이미지를 종류별로 한 번씩만 조회한다
    public List<CartItemDto> describe(List<Line> items) {
        if (items.isEmpty()) {
            return List.of();
        }
        Map<Long, ProductOptionEntity> options = byId(
                productOptionRepository.findAllById(ids(items, Line::optionId)),
                ProductOptionEntity::getProductOptionId);
        List<Long> productIds = ids(options.values(), ProductOptionEntity::getProductId);
        Map<Long, ProductEntity> products = byId(productQueryRepository.findAllWithBrand(productIds),
                ProductEntity::getProductId);
        Map<Long, String> colorNames = productColorRepository.findAllById(ids(options.values(), ProductOptionEntity::getProductColorId))
                .stream().collect(Collectors.toMap(ProductColorEntity::getProductColorId, ProductColorEntity::getColorName));
        Map<Long, String> sizeNames = sizeRepository.findAllById(ids(options.values(), ProductOptionEntity::getSizeId))
                .stream().collect(Collectors.toMap(SizeEntity::getSizeId, SizeEntity::getSizeName));
        Map<Long, String> imageUrls = productService.findMainImageUrls(productIds);

        return items.stream().map(item -> {
            ProductOptionEntity option = options.get(item.optionId());
            ProductEntity product = option == null ? null : products.get(option.getProductId());
            CartItemStatus status = CartItemStatus.of(product, option, item.quantity());
            Long basePrice = product == null ? null : product.getBasePrice();
            Long adjustment = option == null || option.getPriceAdjustment() == null ? 0L : option.getPriceAdjustment();
            return new CartItemDto(
                    item.cartItemId(),
                    product == null ? null : product.getProductId(),
                    product == null ? null : product.getProductName(),
                    product == null || product.getBrand() == null ? null : product.getBrand().getBrandName(),
                    product == null ? null : imageUrls.get(product.getProductId()),
                    item.optionId(),
                    option == null ? null : option.getOptionName(),
                    option == null ? null : colorNames.get(option.getProductColorId()),
                    option == null ? null : sizeNames.get(option.getSizeId()),
                    basePrice,
                    adjustment,
                    basePrice == null ? null : basePrice + adjustment,
                    item.quantity(),
                    option == null || option.getStock() == null ? 0 : option.getStock(),
                    status,
                    status == CartItemStatus.AVAILABLE);
        }).toList();
    }

    // null(사이즈 없는 가구 옵션 등)은 빼고 중복 없이
    private static <T> List<Long> ids(Collection<T> rows, Function<T, Long> getter) {
        Set<Long> ids = rows.stream().map(getter).filter(id -> id != null).collect(Collectors.toCollection(LinkedHashSet::new));
        return List.copyOf(ids);
    }

    private static <T> Map<Long, T> byId(List<T> rows, Function<T, Long> getter) {
        return rows.stream().collect(Collectors.toMap(getter, Function.identity()));
    }
}
