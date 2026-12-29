package net.xlebupaksa.backutils.client;

import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Style;
import net.minecraft.util.StringDecomposer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.ModList;
import net.tysontheember.emberstextapi.compat.patchouli.PatchouliBypass;
import net.tysontheember.emberstextapi.immersivemessages.api.MarkupParser;
import net.tysontheember.emberstextapi.immersivemessages.api.TextSpan;
import net.tysontheember.emberstextapi.util.GlyphAdvance;
import net.tysontheember.emberstextapi.util.MarkupStripper;
import net.tysontheember.emberstextapi.util.StyleUtil;

import java.util.List;

/**
 * Width of a line that carries both Ember's Text API markup and Inline patterns.
 *
 * <p>Ember measures a line with markup by parsing it and adding up its own characters
 * ({@code StringSplitterMixin.measureMarkup}). Inline is not part of that sum: its patterns are
 * measured as the characters they were typed as — {@code [item:diamond_sword]} counts as twenty
 * characters — while the line is <em>drawn</em> through the normal path, where Inline replaces the
 * pattern with an 8-pixel glyph. A line that holds a few patterns is therefore drawn short and
 * measured long: the tab list sizes its column from the measured width, and one player with such a
 * name stretches the whole list across the screen.
 *
 * <p>This measures the same spans the way drawing walks them: each span's text is decomposed as a
 * string, so Inline's matcher gets to replace its patterns and every glyph reports its real width.
 */
@OnlyIn(Dist.CLIENT)
public final class MarkupWidth {

    private MarkupWidth() {}

    /**
     * {@return the width of a markup line, or null when Ember's own measurement should stand}
     *
     * <p>Null whenever Ember's measurement cannot differ from drawing: no Inline installed (there
     * are no patterns to substitute), Ember's literal switch off (the text is read raw), no markup
     * or no square-bracket group to match in the first place.
     */
    public static Float measure(StringSplitter.WidthProvider provider, String raw) {
        if (raw == null || raw.length() < 4) return null;
        if (!ModList.get().isLoaded("inline")) return null;
        if (PatchouliBypass.active()) return null;
        if (raw.indexOf('[') < 0 || raw.indexOf('<') < 0 || raw.indexOf('>') < 0) return null;
        if (!MarkupStripper.containsMarkup(raw)) return null;
        try {
            List<TextSpan> spans = MarkupParser.parse(raw);
            if (spans == null || spans.isEmpty()) return null;
            float total = 0.0F;
            for (TextSpan span : spans) {
                Float glyphAdvance = GlyphAdvance.of(span);
                if (glyphAdvance != null) {
                    total += glyphAdvance;
                    continue;
                }
                String content = span.getContent();
                if (content == null || content.isEmpty()) continue;
                Style style = StyleUtil.applyTextSpanFormatting(Style.EMPTY, span);
                float[] sum = {0.0F};
                StringDecomposer.iterateFormatted(content, 0, style, style, (index, glyphStyle, codePoint) -> {
                    sum[0] += provider.getWidth(codePoint, glyphStyle);
                    return true;
                });
                total += sum[0];
            }
            return total;
        } catch (Throwable failed) {
            // Ember's own measurement stands rather than a frame that throws.
            return null;
        }
    }
}
