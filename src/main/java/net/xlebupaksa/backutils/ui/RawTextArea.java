package net.xlebupaksa.backutils.ui;

import com.lowdragmc.lowdraglib2.gui.ColorPattern;
import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
import com.lowdragmc.lowdraglib2.gui.ui.data.Cursor;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextArea;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.gui.util.DrawerHelper;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.joml.Vector2f;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.xlebupaksa.backutils.client.LiteralDrawing;
import net.xlebupaksa.backutils.client.RawText;

/**
 * A text area that shows what it holds, character for character — the multi-line other half of
 * {@link RawTextField}, and written for the same reason.
 *
 * <p>Every place the library would turn a line into a component — the lines themselves, the selection,
 * the caret, and the width a click is measured against — is drawn or measured from the raw characters
 * here instead, so the lore or a note holding {@code [item:...]} or markup shows the text that was
 * typed, and the caret lands where the pointer is.
 */
@OnlyIn(Dist.CLIENT)
public class RawTextArea extends TextArea {

    /** The sequences drawn last, per line index, kept while the line text stands. */
    private String[] sequenceTexts = new String[0];
    private FormattedCharSequence[] sequences = new FormattedCharSequence[0];

    public RawTextArea() {
        super();
    }

    private FormattedCharSequence sequence(int line, String text) {
        if (line >= sequences.length) {
            int size = Math.max(line + 1, sequences.length * 2);
            String[] texts = new String[size];
            FormattedCharSequence[] seqs = new FormattedCharSequence[size];
            System.arraycopy(sequenceTexts, 0, texts, 0, sequenceTexts.length);
            System.arraycopy(sequences, 0, seqs, 0, sequences.length);
            sequenceTexts = texts;
            sequences = seqs;
        }
        if (sequences[line] == null || !text.equals(sequenceTexts[line])) {
            sequenceTexts[line] = text;
            sequences[line] = RawText.sequence(text);
        }
        return sequences[line];
    }

    /** {@return how wide the area draws a piece of a line}, in the area's own pixels */
    private static float width(Font font, String text, float scale) {
        return RawText.width(font, text) * scale;
    }

    @Override
    public Cursor getCursorUnderMouse(double mouseX, double mouseY) {
        // The library's mouse arrives divided one time too many under a scaled canvas; the forward
        // transform brings it back to the canvas coordinates the area's own are in (see RawTextField).
        Vector2f canvas = getWorldMouse((float) mouseX, (float) mouseY);
        mouseX = canvas.x;
        mouseY = canvas.y;
        float x = contentView.getContentX();
        float y = contentView.getContentY();
        float scale = scale();
        Font font = getFont();
        float relY = (float) (mouseY - y + getScrollY()) - 2.0F;
        int line = Mth.clamp((int) Math.floor(relY / lineHeight()), 0, Math.max(0, lines.size() - 1));
        if (lines.isEmpty()) return new Cursor(0, 0);
        String lineText = lines.get(line);
        float relX = (float) (mouseX - x + getScrollX());
        if (relX <= 0.0F) return new Cursor(line, 0);
        if (relX >= width(font, lineText, scale)) return new Cursor(line, lineText.length());
        float passed = 0.0F;
        for (int i = 0; i < lineText.length(); ) {
            int next = i + Character.charCount(lineText.codePointAt(i));
            float glyph = width(font, lineText.substring(i, next), scale);
            if (relX - passed - glyph / 2.0F <= 0.0F) return new Cursor(line, i);
            passed += glyph;
            i = next;
        }
        return new Cursor(line, lineText.length());
    }

    @Override
    protected void drawLines(GUIContext guiContext, Font font, ResourceLocation textFont, float scale,
                             float x, float y, int firstVisibleLine, int lastVisibleLine) {
        TextAreaStyle style = getTextAreaStyle();
        float scrollX = getScrollX();
        float scrollY = getScrollY();
        float lineHeight = lineHeight();
        for (int line = firstVisibleLine; line <= lastVisibleLine && line < lines.size(); ++line) {
            String text = lines.get(line);
            if (text.isEmpty()) continue;
            float lineY = y + line * lineHeight - scrollY;
            guiContext.pose.pushPose();
            guiContext.pose.translate(x - scrollX, lineY, 0.0F);
            guiContext.pose.scale(scale, scale, 1.0F);
            LDLibFonts.drawText(guiContext.graphics, font, sequence(line, text), 0.0F, 0.0F,
                    style.textColor(), style.textShadow());
            guiContext.pose.popPose();
        }
        if (lines.size() == 1 && lines.get(0).isEmpty()) {
            drawPlaceHolder(guiContext, font, scale, x, y);
        }
    }

    @Override
    protected void drawPlaceHolder(GUIContext guiContext, Font font, float scale, float x, float y) {
        String placeholder = getTextAreaStyle().placeholder().getString();
        if (placeholder.isEmpty()) return;
        guiContext.pose.pushPose();
        guiContext.pose.translate(x, y, 0.0F);
        guiContext.pose.scale(scale, scale, 1.0F);
        LDLibFonts.drawText(guiContext.graphics, font, RawText.sequence(placeholder), 0.0F, 0.0F,
                ColorPattern.LIGHT_GRAY.color, false);
        guiContext.pose.popPose();
    }

    @Override
    protected void drawSelection(GUIContext guiContext, Font font, ResourceLocation textFont, float scale,
                                 float x, float y, int firstVisibleLine, int lastVisibleLine) {
        if (!isFocused() || !hasSelection()) return;
        int startLine = getSelStartLine();
        int startCol = getSelStartCol();
        int endLine = getSelEndLine();
        int endCol = getSelEndCol();
        if (startLine > endLine || (startLine == endLine && startCol > endCol)) {
            int l = startLine; startLine = endLine; endLine = l;
            int c = startCol; startCol = endCol; endCol = c;
        }
        float scrollX = getScrollX();
        float scrollY = getScrollY();
        float lineHeight = lineHeight();
        float fontSize = getTextAreaStyle().fontSize();
        float maxWidth = getContentWidth();
        for (int line = startLine; line <= endLine; ++line) {
            if (line < firstVisibleLine || line > lastVisibleLine || line < 0 || line >= lines.size()) continue;
            String text = lines.get(line);
            int from = line == startLine ? startCol : 0;
            int to = line == endLine ? endCol : text.length();
            from = Mth.clamp(from, 0, text.length());
            to = Mth.clamp(to, 0, text.length());
            float minX = width(font, text.substring(0, from), scale) - scrollX;
            float lineY = y + line * lineHeight - scrollY;
            if (line == endLine) {
                if (from == to) continue;
                float maxX = width(font, text.substring(0, to), scale) - scrollX;
                DrawerHelper.drawSolidRect(guiContext.graphics, RenderType.guiTextHighlight(),
                        x + minX, lineY, maxX - minX, fontSize, -16776961);
            } else {
                DrawerHelper.drawSolidRect(guiContext.graphics, RenderType.guiTextHighlight(),
                        x + minX, lineY, maxWidth - minX, fontSize, -16776961);
            }
        }
    }

    @Override
    protected void drawCursor(GUIContext guiContext, Font font, ResourceLocation textFont, float scale,
                              float x, float y) {
        if (!isVisible() || !isFocused() || !isDisplayed()
                || (isActive() && Util.getMillis() % 1000L >= 500L)) return;
        int line = getCursorLine();
        if (line < 0 || line >= lines.size()) return;
        String text = lines.get(line);
        float cursorX = width(font, text.substring(0, Mth.clamp(getCursorCol(), 0, text.length())), scale);
        float cursorY = y + line * lineHeight() - getScrollY();
        DrawerHelper.drawSolidRect(guiContext.graphics, x + cursorX - getScrollX(), cursorY, 1.0F,
                getTextAreaStyle().fontSize(), getTextAreaStyle().cursorColor());
    }

    /**
     * Measures the scroll ranges with Ember's parsing off, as the editor's own lore field does: the
     * bars are ranged against the characters drawn, not against their parsed width.
     */
    @Override
    protected void updateScrollers() {
        LiteralDrawing.begin();
        try {
            super.updateScrollers();
        } finally {
            LiteralDrawing.end();
        }
    }
}
