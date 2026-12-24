package com.team.lifestyle.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 카테고리마다 상품 입력 양식에 보여 줄 태그 분류와 필수 여부 (F-ADM-15)
// 예: 티셔츠 → 스타일(필수), 계절(필수), 핏(선택), 상황(선택)
@Entity
@Getter
@NoArgsConstructor
@Table(name = "tblCategoryTagGroup")
public class CategoryTagGroupEntity {

    @Id
    @SequenceGenerator(name = "seqCategoryTagGroup", sequenceName = "seqCategoryTagGroup", allocationSize = 1)
    @GeneratedValue(generator = "seqCategoryTagGroup", strategy = GenerationType.SEQUENCE)
    private Long categoryTagGroupId;

    private Long categoryId;
    private Long tagGroupId;
    private String isRequired;

    public static CategoryTagGroupEntity of(Long categoryId, Long tagGroupId, boolean required) {
        CategoryTagGroupEntity entity = new CategoryTagGroupEntity();
        entity.categoryId = categoryId;
        entity.tagGroupId = tagGroupId;
        entity.isRequired = required ? "Y" : "N";
        return entity;
    }
}
