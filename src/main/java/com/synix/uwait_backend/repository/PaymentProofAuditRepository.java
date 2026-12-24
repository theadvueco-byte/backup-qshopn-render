package com.synix.uwait_backend.repository;

import com.synix.uwait_backend.model.PaymentProofAudit;
import com.synix.uwait_backend.model.PaymentProofFlow;
import com.synix.uwait_backend.model.VerificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PaymentProofAuditRepository extends JpaRepository<PaymentProofAudit, Long> {

    long countByFlow(PaymentProofFlow flow);

    long countByStatus(VerificationStatus status);

    long countByFlowAndStatus(PaymentProofFlow flow, VerificationStatus status);

    Optional<PaymentProofAudit> findTopByOrderIdOrderByCreatedAtDesc(Long orderId);

    List<PaymentProofAudit> findTop20ByOrderByCreatedAtDesc();
}

