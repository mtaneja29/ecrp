package io.github.mtaneja29.ecrp.service;

import java.util.concurrent.Semaphore;

import org.springframework.stereotype.Component;

/**
 * Lets only one upload, scan or clear run at a time. The lock lives in memory, so it
 * covers a single running copy of the app.
 */
@Component
public class DataLock {

    // one permit: whoever holds it may change the data
    private final Semaphore permit = new Semaphore(1);

    /** Takes the lock, or fails straight away instead of making the user wait. */
    public void acquire() {
        if (!permit.tryAcquire()) {
            throw new DataBusyException();
        }
    }

    /** Only call this after acquire() succeeded. */
    public void release() {
        permit.release();
    }
}
