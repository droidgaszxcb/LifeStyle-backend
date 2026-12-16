package com.team.lifestyle.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor
@Table(name = "tblTagGroup")
public class TagGroupEntity {

    @Id
    @SequenceGenerator(name = "seqTagGroup", sequenceName = "seqTagGroup", allocationSize = 1)
    @GeneratedValue(generator = "seqTagGroup", strategy = GenerationType.SEQUENCE)
    private Long tagGroupId;

    private Long categoryId;
    private String groupName;

    // 관리자 태그 분류 추가 (F-ADM-14)
    public static TagGroupEntity create(Long categoryId, String groupName) {
        TagGroupEntity group = new TagGroupEntity();
        group.categoryId = categoryId;
        group.groupName = groupName;
        return group;
    }

    // 관리자 태그 분류 이름 수정 (F-ADM-14)
    public void rename(String groupName) {
        this.groupName = groupName;
    }
}
