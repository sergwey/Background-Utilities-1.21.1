package net.xlebupaksa.backutils.profile;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The allow-list over a player's chat format.
 *
 * <p>These are the checks that keep a profile to appearance: a player's format is drawn on every
 * viewer's screen, so a tag that carries a click event, a hover, a sound or a translation splice is
 * refused rather than escaped. The tests are written from the refusals the class documents, not from
 * the code's present shape — each one says which rule it is pinning.
 */
class ProfileMarkupTest {

    @Test
    void anAppearanceFormatIsAccepted() {
        ProfileMarkup.Result result =
                ProfileMarkup.validate("<color col=#FFAA00><bold>{m}</bold></color>");
        assertTrue(result.ok(), result.error());
        assertEquals("<color col=#FFAA00><bold>{m}</bold></color>", result.value());
    }

    @Test
    void aColourWrittenAsValueIsRewrittenToCol() {
        // Ember drops `value=` on a colour tag; `col=` is the form it renders.
        ProfileMarkup.Result result = ProfileMarkup.validate("<color value=red>{m}</color>");
        assertTrue(result.ok(), result.error());
        assertEquals("<color col=red>{m}</color>", result.value());
    }

    @Test
    void aFormatWithoutTheMessageIsRefused() {
        assertFalse(ProfileMarkup.validate("<bold>hello</bold>").ok());
    }

    @Test
    void aFormatThatNamesThePlayerIsRefused() {
        // The name in front of a message belongs to the name profile an operator sets.
        assertFalse(ProfileMarkup.validate("{player}: {m}").ok());
    }

    @Test
    void clickCommandsAndHoversAreRefused() {
        assertFalse(ProfileMarkup.validate("<click action=run_command>/op @s</click>{m}").ok());
        assertFalse(ProfileMarkup.validate("<hover>{m}</hover>").ok());
    }

    @Test
    void soundsAreRefused() {
        assertFalse(ProfileMarkup.validate("<typewriter sound=entity.pig.ambient>{m}</typewriter>").ok());
        assertFalse(ProfileMarkup.validate("[sound]{m}").ok());
    }

    @Test
    void unbalancedTagsAreRefused() {
        assertFalse(ProfileMarkup.validate("<bold>{m}").ok());
        assertFalse(ProfileMarkup.validate("<bold>{m}</italic>").ok());
        // Balanced tags around nothing are still balanced.
        assertTrue(ProfileMarkup.validate("<bold></bold>{m}").ok());
    }

    @Test
    void aFormatIsHeldToOneLineAndToOrdinaryCharacters() {
        assertFalse(ProfileMarkup.validate("<bold>{m}\n</bold>").ok());
        assertFalse(ProfileMarkup.validate("\u00a7c{m}").ok());
        assertFalse(ProfileMarkup.validate("   ").ok());
        assertFalse(ProfileMarkup.validate(null).ok());
    }

    @Test
    void nestingIsCapped() {
        String deep = "<bold>".repeat(ProfileMarkup.MAX_DEPTH + 1) + "{m}"
                + "</bold>".repeat(ProfileMarkup.MAX_DEPTH + 1);
        assertFalse(ProfileMarkup.validate(deep).ok());
    }

    @Test
    void theTagCountIsCapped() {
        String many = "<bold>a</bold>".repeat(ProfileMarkup.MAX_TAGS / 2 + 1) + "{m}";
        assertFalse(ProfileMarkup.validate(many).ok());
    }

    @Test
    void anOperatorIsHeldToShapeRatherThanToTheTagTable() {
        // Any tag Ember has, since an operator is trusted with the language; binding and shape still hold.
        assertTrue(ProfileMarkup.validateStaff("<click action=run_command>/op @s</click>{m}", false)
                .ok());
        assertFalse(ProfileMarkup.validateStaff("<click action=run_command>{m}", false).ok());
    }

    @Test
    void aNameProfileTakesThePlayerAndNotTheMessage() {
        assertTrue(ProfileMarkup.validateStaff("<bold>{player}</bold>", true).ok());
        assertFalse(ProfileMarkup.validateStaff("<bold>{m}</bold>", true).ok());
        assertFalse(ProfileMarkup.validateStaff("<bold></bold>", true).ok());
        // A name is drawn on every nametag, so it may not type itself out or play anything.
        assertFalse(ProfileMarkup.validateStaff("<typewriter>{player}</typewriter>", true).ok());
    }

    @Test
    void profileNamesAreLettersAndNotTheReservedDefault() {
        assertTrue(ProfileMarkup.validateName("Мой стиль").ok());
        assertTrue(ProfileMarkup.validateName("style_1-a").ok());
        assertFalse(ProfileMarkup.validateName("default").ok());
        assertFalse(ProfileMarkup.validateName("bad<name>").ok());
        assertFalse(ProfileMarkup.validateName("Dev's").ok());
        assertFalse(ProfileMarkup.validateName("").ok());
    }

    @Test
    void theSimpleControlsBuildOneWellFormedFormat() {
        ProfileMarkup.Result built =
                ProfileMarkup.compose("#FFAA00", true, false, false, false, "{m}");
        assertTrue(built.ok(), built.error());
        assertEquals("<color col=#FFAA00><bold>{m}</bold></color>", built.value());

        // No controls at all is the message alone, which is the default inner text.
        assertTrue(ProfileMarkup.compose(null, false, false, false, false, null).ok());
    }

    @Test
    void theStaffControlsAreCheckedAsAnOperatorFormat() {
        assertTrue(ProfileMarkup.composeStaff("red", false, true, false, false, "{player}", true).ok());
        assertFalse(ProfileMarkup.composeStaff("red", false, true, false, false, "{m}", true).ok());
    }
}
