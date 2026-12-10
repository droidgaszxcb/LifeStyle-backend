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
}
