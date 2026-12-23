package net.xlebupaksa.backutils.data;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The guard the tickers run their database work through: a failure is a line in the log, not an
 * exception leaving the tick and taking the server down with it.
 */
class DbGuardTest {

    @Test
    void aFailingSweepIsSwallowed() {
        AtomicInteger ran = new AtomicInteger();
        assertDoesNotThrow(() -> DbGuard.tick("a sweep that fails", () -> {
            ran.incrementAndGet();
            throw new RuntimeException("the database has stopped answering");
        }));
        assertEquals(1, ran.get(), "the work was tried before it was given up on");
    }

    @Test
    void theWorkStillRunsWhenItSucceeds() {
        AtomicInteger ran = new AtomicInteger();
        DbGuard.tick("a sweep that works", ran::incrementAndGet);
        assertEquals(1, ran.get());
    }
}
