package net.xlebupaksa.backutils.client;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Text drawn and measured as the characters it is, with none of the game's text pipeline in between.
 *
 * <p>A field an operator types markup into has to show that markup, and show it as it was typed. Two
 * things rewrite a component on its way to the screen: Ember's Text API parses markup in any literal
 * component (its bypass, {@link LiteralDrawing}, is what keeps it out of the fields), and Inline's
 * matchers replace {@code [item:...]} and its other patterns with a rendered icon wherever a string is
 * handed to the game's text iterator. So the field showed an icon where the operator had written a
 * pattern, and one with a mistake in it collapsed to a dot — the text was no longer the text that was
 * typed, and the pattern could not be corrected because its characters were gone from the screen.
 *
 * <p>The way past both is to skip that iterator for the field's own text. A {@link FormattedCharSequence}
 * is just a sink of (index, style, codepoint); the font draws the glyphs it is handed without asking
 * any parser what the string means. The sequence below hands out the string's own code points in a
 * plain style, so nothing matches and nothing is parsed. The width comes from the same sequence, so
 * the characters the field measures are the characters it draws — which is also what the caret and
 * the selection are placed by.
 */
@OnlyIn(Dist.CLIENT)
public final class RawText {

    private RawText() {}

    /** {@return the text as a drawable sequence of plain glyphs, with no markup or matcher applied} */
    public static FormattedCharSequence sequence(String text) {
        return sink -> {
            int index = 0;
            for (int i = 0; i < text.length(); ) {
                int codepoint = text.codePointAt(i);
                if (!sink.accept(i, Style.EMPTY, codepoint)) return false;
                i += Character.charCount(codepoint);
                index++;
            }
            return true;
        };
    }

    /** {@return how wide the game will draw this text, in font pixels, with no matcher applied} */
    public static float width(Font font, String text) {
        if (text.isEmpty()) return 0.0F;
        return font.getSplitter().stringWidth(sequence(text));
    }
}
