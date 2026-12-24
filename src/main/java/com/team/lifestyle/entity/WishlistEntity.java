package com.team.lifestyle.entity;

import java.time.LocalDateTime;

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
@Table(name = "tblWishlist")
public class WishlistEntity {

    @Id
    @SequenceGenerator(name = "seqWishlist", sequenceName = "seqWishlist", allocationSize = 1)
    @GeneratedValue(generator = "seqWishlist", strategy = GenerationType.SEQUENCE)
    private Long wishlistId;

    private Long memberId;
    private Long productId;
    private LocalDateTime createdAt;
}
