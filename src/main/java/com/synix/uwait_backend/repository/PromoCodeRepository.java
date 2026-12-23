package com.synix.uwait_backend.repository;

import com.synix.uwait_backend.model.PromoCode;
import com.synix.uwait_backend.model.PromoKind;
import com.synix.uwait_backend.model.PromoScope;
import com.synix.uwait_backend.model.Shop;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PromoCodeRepository extends JpaRepository<PromoCode, Long> {

    Optional<PromoCode> findByCodeIgnoreCaseAndScopeAndShop(String code, PromoScope scope, Shop shop);

    Optional<PromoCode> findByCodeIgnoreCaseAndScopeAndShopIsNull(String code, PromoScope scope);

    List<PromoCode> findByScopeOrderByCreatedAtDesc(PromoScope scope);

    List<PromoCode> findByScopeAndKindOrderByCreatedAtDesc(PromoScope scope, PromoKind kind);

    List<PromoCode> findByShopOrderByCreatedAtDesc(Shop shop);

    List<PromoCode> findByShopAndKindOrderByCreatedAtDesc(Shop shop, PromoKind kind);

    boolean existsByCodeIgnoreCaseAndScopeAndShop(String code, PromoScope scope, Shop shop);

    boolean existsByCodeIgnoreCaseAndScopeAndShopIsNull(String code, PromoScope scope);
}

