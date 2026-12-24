package com.team.lifestyle.rag.vector;

import com.team.lifestyle.dto.ProductDetailDto;
import com.team.lifestyle.service.ProductDetailService;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProductDocumentService {

    private final ProductDetailService productDetailService;


    //Document의 text에 들어갈 들을 만드는 매서드
    public String toText(ProductDetailDto p) {

        StringBuilder sb = new StringBuilder();
        sb.append("상품명: ").append(p.getProductName()).append("\n");
        sb.append("상위 카테고리: ").append(p.getCategory().parentCategoryName()).append("\n");
        sb.append("하위 카테고리: ").append(p.getCategory().categoryName()).append("\n");
        sb.append("브랜드명: ").append(p.getBrand().brandName()).append("\n");
        sb.append("색상: ").append(p.getColors().stream()
                .map(c -> c.colorName()).collect(Collectors.joining(", "))).append("\n");
        sb.append("소재: ").append(p.getMaterials().stream()
                .map(m -> m.name()).collect(Collectors.joining(", "))).append("\n");
        sb.append(p.getTagGroups().stream()
                .map(tg -> tg.groupName() + ": " + tg.tags().stream().map(t -> t.tagName())
                        .collect(Collectors.joining(", "))).collect(Collectors.joining("\n"))).append("\n");
        sb.append("설명: ").append(p.getDescription()).append("\n");
        return sb.toString();
    }

    // 상품 번호로 만드는 벡터 번호. 같은 상품이면 항상 같아서 다시 저장하면 덮어쓴다
    public static String documentId(Long productId) {
        return UUID.nameUUIDFromBytes(("product: " + productId).getBytes(StandardCharsets.UTF_8)).toString();
    }

    public Document toDocument(Long productId) {
        ProductDetailDto p = productDetailService.getProduct(productId, null);

        String id = documentId(productId);
        String text = toText(p);
        Map<String, Object> metadata = Map.of(
                "productId", p.getProductId(),
                "category", p.getCategory().categoryName(),
                "topCategory", p.getCategory().parentCategoryName());

        return Document.builder().id(id).text(text).metadata(metadata).build();
    }

    }


