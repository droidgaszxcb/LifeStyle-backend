package com.team.lifestyle.enums;

import java.util.Arrays;
import java.util.List;

// 색상 필터의 기본색 목록 (서버 상수). 화면 필터에는 이 이름들만 보여 준다
// 상품의 실제 색상 이름은 "라이트 블루 멜란지"처럼 자세할 수 있고(tblProductColor.colorName),
// 필터는 이름에 기본색이 "들어간" 상품을 찾는다 (예: 블루 → 블루, 라이트 블루, 데님 블루)
// 기본색을 더하거나 빼려면 여기만 고치면 된다
public enum ProductColor {
    BLACK("블랙"),
    WHITE("화이트"),
    GRAY("그레이"),
    CHARCOAL("차콜"),
    NAVY("네이비"),
    BLUE("블루"),
    GREEN("그린"),
    KHAKI("카키"),
    BEIGE("베이지"),
    IVORY("아이보리"),
    BROWN("브라운"),
    RED("레드"),
    PINK("핑크"),
    YELLOW("옐로우"),
    ORANGE("오렌지"),
    PURPLE("퍼플"),
    OAK("오크"),
    WALNUT("월넛");

    private final String displayName;

    ProductColor(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    // 화면에 보여 줄 색상 이름 목록 (정의한 순서대로)
    public static List<String> displayNames() {
        return Arrays.stream(values()).map(ProductColor::getDisplayName).toList();
    }

    // 필터에 쓸 수 있는 기본색인지 (상품 목록의 color 값 확인용)
    public static boolean isValid(String displayName) {
        return Arrays.stream(values()).anyMatch(color -> color.displayName.equals(displayName));
    }
}
