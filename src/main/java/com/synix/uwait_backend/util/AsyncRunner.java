package com.synix.uwait_backend.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Runs slow work (such as sending an OTP email) in the background so the API can answer the user at once.
 * Failures are written to the log because nobody is waiting for the result.
 */
public final class AsyncRunner {

    private static final Logger log = LoggerFactory.getLogger(AsyncRunner.class);

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "async-runner");
        t.setDaemon(true);
        return t;
    });

    private AsyncRunner() {}

    public static void run(String taskName, Runnable task) {
        EXECUTOR.submit(() -> {
            try {
                task.run();
            } catch (Exception e) {
                log.error("Background task '{}' failed: {}", taskName, e.getMessage(), e);
            }
        });
    }
}