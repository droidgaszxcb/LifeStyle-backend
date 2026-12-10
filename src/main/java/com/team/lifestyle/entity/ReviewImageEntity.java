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
@Table(name = "tblReviewImage")
public class ReviewImageEntity {

    @Id
    @SequenceGenerator(name = "seqReviewImage", sequenceName = "seqReviewImage", allocationSize = 1)
    @GeneratedValue(generator = "seqReviewImage", strategy = GenerationType.SEQUENCE)
    private Long reviewImageId;

    private Long reviewId;
    private String imagePath;
    private Integer sortOrder;

    public static ReviewImageEntity create(Long reviewId, String imagePath, int sortOrder) {
        ReviewImageEntity image = new ReviewImageEntity();
        image.reviewId = reviewId;
        image.imagePath = imagePath;
        image.sortOrder = sortOrder;
        return image;
    }
}
