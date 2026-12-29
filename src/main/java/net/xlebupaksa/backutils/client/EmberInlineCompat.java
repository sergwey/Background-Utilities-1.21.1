package net.xlebupaksa.backutils.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.ModList;
import net.tysontheember.emberstextapi.compat.patchouli.PatchouliBypass;

/**
 * Decides whether a literal is one Ember's Text API and Inline both have something to say about.
 *
 * <p>The two mods meet on the same text through the same game pipeline, and they do not agree on how
 * to walk it: Ember parses its markup in a literal and hands the result over <em>one character at a
 * time</em>, while Inline matches its patterns in a whole string. A line that carries both therefore
 * renders Ember's markup and leaves every Inline pattern in it as raw text — the pattern is never a
 * string, only single characters.
 *
 * <p>{@link net.xlebupaksa.backutils.mixin.EmberInlineCompatMixin} hands such a line over as runs (a
 * whole span at a time) instead, which is what the matcher can recognise. This is the test that says
 * when it should step in, kept out of the mixin so both the check and its reasoning sit in one place.
 */
@OnlyIn(Dist.CLIENT)
public final class EmberInlineCompat {

    private EmberInlineCompat() {}

    /**
     * {@return true when the text is worth the compatibility path}
     *
     * <p>Only when Inline is installed (nothing to fix otherwise), when Ember's literal switch is off
     * (a field being read as raw text must stay raw), and when the text actually holds both kinds of
     * markup: an Ember tag with angle brackets and a square-bracket pattern.
     */
    public static boolean mixed(String text) {
        if (text == null || text.length() < 4) return false;
        if (!ModList.get().isLoaded("inline")) return false;
        if (PatchouliBypass.active()) return false;
        if (text.indexOf('<') < 0 || text.indexOf('>') < 0) return false;
        return hasBracketPattern(text);
    }

    /** {@return true when the text holds a {@code [something]} group with no angle brackets inside} */
    private static boolean hasBracketPattern(String text) {
        for (int open = text.indexOf('['); open >= 0; open = text.indexOf('[', open + 1)) {
            int close = text.indexOf(']', open + 1);
            if (close <= open + 1) continue;
            boolean clean = true;
            for (int i = open + 1; i < close; i++) {
                char c = text.charAt(i);
                if (c == '<' || c == '>' || c == '[') {
                    clean = false;
                    break;
                }
            }
            if (clean) return true;
        }
        return false;
    }
}
