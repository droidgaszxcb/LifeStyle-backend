package com.team.lifestyle.dto;

// 태그 수정 결과 (F-ADM-14)
//   affectedProducts: 이 태그가 붙은 상품 수 (이름이나 사용 여부가 실제로 바뀌었을 때만, 아니면 0)
//   vectorSyncRequested: 그중 벡터를 다시 만들도록 표시한 상품 수 (아직 임베딩 전인 상품은 빠짐)
public record AdminTagUpdateDto(AdminTagDto tag, long affectedProducts, int vectorSyncRequested) {
}
