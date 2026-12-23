package net.xlebupaksa.backutils.data;

import net.xlebupaksa.backutils.BackUtils;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs the database work a tick asked for so that a failure is a line in the log rather than a dead
 * server.
 *
 * <p>An exception thrown out of a {@code ServerTickEvent} handler reaches the server's tick loop and
 * takes the whole server down with it, which is a strange price to pay for a row that would not
 * read. Every database call a tick makes therefore goes through here: the failure is logged and the
 * sweep is left until the next one.
 *
 * <p>The log is throttled per caller. A database that has stopped answering fails on every sweep,
 * and a line per twenty ticks would bury the one error that says why, so a caller repeats its
 * message at most once every {@value #QUIET_MILLIS} milliseconds while it keeps failing.
 */
public final class DbGuard {

    /** How long a caller stays quiet after reporting a failure. */
    private static final long QUIET_MILLIS = 30_000L;

    private static final Map<String, Long> LAST_REPORTED = new ConcurrentHashMap<>();

    private DbGuard() {}

    /** The work a tick wanted done. */
    @FunctionalInterface
    public interface Work {
        void run();
    }

    /**
     * Runs {@code work}, logging a failure instead of letting it leave the tick.
     *
     * @param what names the caller in the log, and is what the throttle is keyed on
     */
    public static void tick(String what, Work work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            long now = System.currentTimeMillis();
            Long last = LAST_REPORTED.get(what);
            if (last != null && now - last < QUIET_MILLIS) return;
            LAST_REPORTED.put(what, now);
            BackUtils.LOGGER.error("Background Utils: {} failed; the server carries on and it is tried "
                    + "again on the next sweep.", what, e);
        }
    }
}
