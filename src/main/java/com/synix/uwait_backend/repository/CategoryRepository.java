package com.synix.uwait_backend.repository;

import com.synix.uwait_backend.model.Category;
import com.synix.uwait_backend.model.Shop;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    List<Category> findByShopId(UUID shopId);

    @Query("""
SELECT c FROM Category c
WHERE c.shop.id = :shopId
  AND (:search IS NULL OR LOWER(c.name) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')))
""")
    Page<Category> findOwnerCategoriesPaged(
            @Param("shopId") UUID shopId,
            @Param("search") String search,
            Pageable pageable
    );



    long countByShopId(UUID id);

    long countByShop(Shop shop);

}

