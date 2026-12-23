package net.xlebupaksa.backutils.data;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The placeholders an action line is stored with, and the underline a viewer's own name carries.
 *
 * <p>Plain Java, no game: this is the half of the profile text the data layer needs to render a
 * line it is about to store.
 */
class ProfilePlaceholdersTest {

    @Test
    void onlyTheActingViewersNameIsUnderlined() {
        assertEquals("Dev", ProfilePlaceholders.underlined("Dev", false));
        assertEquals("<u>Dev</u>", ProfilePlaceholders.underlined("Dev", true));
    }

    @Test
    void aPossessiveIsNothingWhenThereIsNoName() {
        assertEquals("Dev's", ProfilePlaceholders.possessive("Dev"));
        assertEquals("", ProfilePlaceholders.possessive(null));
        assertEquals("", ProfilePlaceholders.possessive("  "));
    }

    @Test
    void thePlaceholdersAreTheOnesTheChatFormatsName() {
        assertEquals("{player}", ProfilePlaceholders.PLAYER_PLACEHOLDER);
        assertEquals("{player_possessive}", ProfilePlaceholders.POSSESSIVE_PLACEHOLDER);
    }
}
