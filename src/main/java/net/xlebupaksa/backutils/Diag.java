package net.xlebupaksa.backutils;

/**
 * Development diagnostics: lines written to the console only when the game is started with
 * {@code -Dbackutils.devlog=true}.
 *
 * <p>Why a flag rather than ordinary logging: these lines say what a feature did on this side of
 * the wire — a zone's music started for this client, an effect was placed, the server told someone
 * to play a zone — which is exactly what is needed while testing and exactly the noise a server
 * log should never carry in production. The switch is read once, so the cost of a call when it is
 * off is one boolean test.
 *
 * <p>The prefix is {@code [devlog]} so the fast-test harness can pick these lines out of the log
 * with a regex and not depend on any other line's wording.
 */
public final class Diag {

    /** The system property that turns these lines on. */
    public static final String PROPERTY = "backutils.devlog";

    private static final boolean ON = Boolean.parseBoolean(System.getProperty(PROPERTY, "false"));

    private Diag() {}

    /** {@return true when {}-style devlog lines are being written} */
    public static boolean on() {
        return ON;
    }

    /** Writes one {@code [devlog]} line when the flag is on; {@code {}} placeholders, as the logger takes. */
    public static void log(String format, Object... args) {
        if (!ON) return;
        BackUtils.LOGGER.info("[devlog] " + format, args);
    }
}
