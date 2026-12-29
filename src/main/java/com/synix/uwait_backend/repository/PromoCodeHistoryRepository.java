package com.synix.uwait_backend.repository;

import com.synix.uwait_backend.model.PromoCode;
import com.synix.uwait_backend.model.PromoCodeHistory;
import com.synix.uwait_backend.model.PromoHistoryAction;
import com.synix.uwait_backend.model.PromoScope;
import com.synix.uwait_backend.model.Shop;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PromoCodeHistoryRepository extends JpaRepository<PromoCodeHistory, Long> {

    List<PromoCodeHistory> findByPromoCodeOrderByCreatedAtDesc(PromoCode promoCode);

    List<PromoCodeHistory> findByShopOrderByCreatedAtDesc(Shop shop);

    @Query("SELECT h FROM PromoCodeHistory h JOIN FETCH h.promoCode p WHERE p.scope = :scope ORDER BY h.createdAt DESC")
    List<PromoCodeHistory> findAllByScope(@Param("scope") PromoScope scope);

    @Query("SELECT h FROM PromoCodeHistory h JOIN FETCH h.promoCode p ORDER BY h.createdAt DESC")
    List<PromoCodeHistory> findAllRecent();

    long countByPromoCodeAndActionAndActorEmailIgnoreCase(
            PromoCode promoCode,
            PromoHistoryAction action,
            String actorEmail
    );

    List<PromoCodeHistory> findByOrderIdAndAction(Long orderId, PromoHistoryAction action);

    void deleteByPromoCode(PromoCode promoCode);
}

