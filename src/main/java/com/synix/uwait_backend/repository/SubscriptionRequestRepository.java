package com.synix.uwait_backend.repository;

import com.synix.uwait_backend.model.SubscriptionRequest;
import com.synix.uwait_backend.model.RequestStatus;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.model.subscription.SubscriptionPlan;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;


import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface SubscriptionRequestRepository extends JpaRepository<SubscriptionRequest, Long> {

    List<SubscriptionRequest> findByStatus(RequestStatus status);

    List<SubscriptionRequest> findByShop(Shop shop);

    Page<SubscriptionRequest> findByShopOrderByRequestedAtDesc(Shop shop, Pageable pageable);

    Optional<SubscriptionRequest> findTopByShopOrderByRequestedAtDesc(Shop shop);

    /* 🔹 Find by Razorpay order id (used in callback/webhook) */
    Optional<SubscriptionRequest> findByRazorpayOrderId(String razorpayOrderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT sr FROM SubscriptionRequest sr WHERE sr.razorpayOrderId = :razorpayOrderId")
    Optional<SubscriptionRequest> findByRazorpayOrderIdForUpdate(@Param("razorpayOrderId") String razorpayOrderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT sr FROM SubscriptionRequest sr WHERE sr.id = :id")
    Optional<SubscriptionRequest> findByIdForUpdate(@Param("id") Long id);

    @Query("""
        SELECT sr FROM SubscriptionRequest sr
        WHERE sr.status = com.synix.uwait_backend.model.RequestStatus.PENDING
          AND (sr.nextCheckAt IS NULL OR sr.nextCheckAt <= :now)
        ORDER BY sr.requestedAt ASC
    """)
    List<SubscriptionRequest> findDuePendingRequests(@Param("now") LocalDateTime now, Pageable pageable);

    boolean existsByShopAndStatusAndIdNotAndRequestedAtAfter(
            Shop shop,
            RequestStatus status,
            Long id,
            LocalDateTime requestedAt
    );

    boolean existsByRazorpayPaymentIdAndStatus(String razorpayPaymentId, RequestStatus status);

    List<SubscriptionRequest> findByStatusAndRequestedAtBefore(RequestStatus status, LocalDateTime cutoff);

    List<SubscriptionRequest> findByShopOrderByRequestedAtDesc(Shop shop);


    void deleteByShop(Shop shop);

    Optional<SubscriptionRequest> findFirstByShopOrderByRequestedAtDesc(Shop shop);

    long countByStatus(RequestStatus status);

    List<SubscriptionRequest> findAllByOrderByRequestedAtDesc();

    @Query("""
    SELECT sr.requestedPlan, COUNT(sr), COALESCE(SUM(sr.amount), 0)
    FROM SubscriptionRequest sr
    WHERE sr.status = com.synix.uwait_backend.model.RequestStatus.SUCCESS
    GROUP BY sr.requestedPlan
""")
    List<Object[]> getRevenueGroupedByPlan();
}
