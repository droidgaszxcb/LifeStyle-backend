package com.team.lifestyle.RAG;

import com.team.lifestyle.entity.ProductEntity;
import com.team.lifestyle.enums.ProductSaleStatus;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import java.util.List;


public interface VectorProductRepository extends Repository<ProductEntity, Long> {

    @Query("select p.productId from ProductEntity p where p.saleStatus in :statuses order by p.productId")
    List<Long> findIdBySaleStatus(@Param("statuses") List<ProductSaleStatus> statuses);
}
