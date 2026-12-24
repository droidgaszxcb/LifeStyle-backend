package com.team.lifestyle.rag.recommend;

public record QueryAnalysis(
        boolean searchable, //우리가 파는 물건인지
        String topCategory, //의류, 가구, 전체
        String searchQuery, //오타를 문맥에 맞게 고치기
        Long minPrice, //최소 가격(원). 없으면 null
        Long maxPrice) { //최대 가격(원). 없으면 null

    // 의류나 가구가 아니면 null, 필터에 넣을 값
    public String categoryFilter() {
        return "의류".equals(topCategory) || "가구".equals(topCategory) ? topCategory : null;
    }

    // 가격 조건에 맞는지 검사
    public boolean matchesPrice(long price) {
        return (minPrice == null || price >= minPrice) && (maxPrice == null || price <= maxPrice);
    }

}
