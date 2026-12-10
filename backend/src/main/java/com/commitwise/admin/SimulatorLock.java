package com.commitwise.admin;

import org.springframework.stereotype.Component;

/**
 * Single simulator-level operation lock shared by Simulator Reset, every
 * admin simulator write, and every TransactionService operation that
 * modifies simulator data. A reset can never race an in-progress
 * simulator transaction because both acquire this lock first. This is
 * process-level locking only (single Spring Boot instance); the
 * underlying per-store locks still protect their own arrays.
 */
@Component
public class SimulatorLock {

    private final Object lock = new Object();

    /** Runs the operation while holding the simulator lock. */
    public <T> T withLock(java.util.function.Supplier<T> operation) {
        synchronized (lock) {
            return operation.get();
        }
    }

    /** Void variant of {@link #withLock}. */
    public void withLockVoid(Runnable operation) {
        synchronized (lock) {
            operation.run();
        }
    }
}
