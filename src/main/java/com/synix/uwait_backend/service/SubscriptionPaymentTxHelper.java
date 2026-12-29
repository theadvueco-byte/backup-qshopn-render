package com.synix.uwait_backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.function.Supplier;

/**
 * Executes short database operations in isolated REQUIRES_NEW transactions so
 * external Razorpay HTTP calls never hold DB connections/locks and AOP proxies
 * are never bypassed by self-invocation.
 */
@Service
public class SubscriptionPaymentTxHelper {

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void runInNewTransaction(Runnable action) {
        action.run();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public <T> T callInNewTransaction(Supplier<T> action) {
        return action.get();
    }
}

