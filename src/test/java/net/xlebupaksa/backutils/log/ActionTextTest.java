package net.xlebupaksa.backutils.log;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * What a typed line counts as: an action, a silent action, or ordinary chat.
 *
 * <p>The asterisk rule is deliberately conservative — a stray asterisk is far more common than an
 * intentional action — and the caret rule stricter still, since {@code ^_^} is an emoticon rather
 * than a silent action called {@code _}.
 */
class ActionTextTest {

    @Test
    void aBalancedPairOfAsterisksIsAnAction() {
        assertEquals("waves at Bob", ActionText.stripAsterisks("*waves at Bob*"));
        assertEquals("waves at Bob", ActionText.stripAsterisks("  * waves at Bob *  "));
    }

    @Test
    void aStrayAsteriskIsOrdinaryChat() {
        assertNull(ActionText.stripAsterisks("*"));
        assertNull(ActionText.stripAsterisks("**"));
        assertNull(ActionText.stripAsterisks("*waves* at *Bob*"));
        assertNull(ActionText.stripAsterisks("waves*"));
        assertNull(ActionText.stripAsterisks("no asterisks here"));
        assertNull(ActionText.stripAsterisks(null));
    }

    @Test
    void aCaretPairNeedsALetterInIt() {
        assertEquals("hides the key", ActionText.stripCarets("^hides the key^"));
        assertNull(ActionText.stripCarets("^_^"));
        assertNull(ActionText.stripCarets("^12^"));
        assertNull(ActionText.stripCarets("^ ^"));
        assertNull(ActionText.stripCarets("^hides^ and ^more^"));
    }

    @Test
    void theTemplateKeepsOneActionOnOneLine() {
        assertEquals("{player} waves", ActionText.template("waves"));
        assertEquals("{player} waves then sits", ActionText.template("waves\nthen sits"));
    }
}
