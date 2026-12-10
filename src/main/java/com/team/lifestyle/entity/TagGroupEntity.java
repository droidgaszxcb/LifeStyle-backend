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
}
