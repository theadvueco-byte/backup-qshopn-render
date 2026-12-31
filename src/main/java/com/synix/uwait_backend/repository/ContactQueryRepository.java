package com.synix.uwait_backend.repository;

import com.synix.uwait_backend.model.supports.ContactQuery;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ContactQueryRepository extends JpaRepository<ContactQuery, Long> {
    List<ContactQuery> findAllByOrderByCreatedAtDesc();
}

