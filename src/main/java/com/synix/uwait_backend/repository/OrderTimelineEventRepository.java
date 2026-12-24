package com.synix.uwait_backend.repository;

import com.synix.uwait_backend.model.OrderTimelineEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OrderTimelineEventRepository extends JpaRepository<OrderTimelineEvent, Long> {
    List<OrderTimelineEvent> findByOrderIdOrderByCreatedAtAscIdAsc(Long orderId);
}

