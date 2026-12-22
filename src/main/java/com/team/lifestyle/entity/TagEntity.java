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
@Table(name = "tblTag")
public class TagEntity {

    @Id
    @SequenceGenerator(name = "seqTag", sequenceName = "seqTag", allocationSize = 1)
    @GeneratedValue(generator = "seqTag", strategy = GenerationType.SEQUENCE)
    private Long tagId;

    private Long tagGroupId;
    private String tagName;
    private String enabled;

    // 관리자 태그 등록 (F-ADM-14). 새 태그는 바로 사용 중
    public static TagEntity create(Long tagGroupId, String tagName) {
        TagEntity tag = new TagEntity();
        tag.tagGroupId = tagGroupId;
        tag.tagName = tagName;
        tag.enabled = "Y";
        return tag;
    }

    // 관리자 태그 수정·사용 중지 (F-ADM-14). 사용 중지해도 상품 연결은 남긴다 (다시 켜면 그대로 보임)
    public void update(String tagName, boolean enabled) {
        this.tagName = tagName;
        this.enabled = enabled ? "Y" : "N";
    }
}
