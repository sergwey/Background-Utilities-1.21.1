package net.xlebupaksa.backutils.ui;

import com.lowdragmc.lowdraglib2.gui.ColorPattern;
import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.gui.util.DrawerHelper;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.xlebupaksa.backutils.client.RawText;

/**
 * A text field that shows what it holds, character for character.
 *
 * <p>The library's field builds a component out of its text and lets the game's text pipeline draw and
 * measure it. That pipeline is where a markup mod reads the text: Ember parses tags, Inline swaps its
 * patterns for rendered icons. A field holding markup therefore showed the formatted words rather than
 * the markup — or an icon where a pattern was typed, which cannot be edited because the characters are
 * not on the screen any more.
 *
 * <p>Here the field draws its own characters as plain glyphs and measures them the same way, so what is
 * shown is the raw text and the caret and the selection land where the pointer is. The formatted view
 * is the preview under the fields, not the field itself.
 */
@OnlyIn(Dist.CLIENT)
public class RawTextField extends TextField {

    /** How far the text is scrolled left to keep the caret in view; the library's own copy of this is private. */
    private float rawOffset;

    /** The sequence drawn last, kept so its layout can be reused while the text stands. */
    private String sequenceText;
    private FormattedCharSequence sequence;

    public RawTextField() {
        super();
    }

    private float scale() {
        return getTextFieldStyle().fontSize() / 9.0F;
    }

    private FormattedCharSequence sequence(String text) {
        if (sequence == null || !text.equals(sequenceText)) {
            sequenceText = text;
            sequence = RawText.sequence(text);
        }
        return sequence;
    }

    /** {@return how wide the field draws a piece of its text}, in the field's own pixels */
    private float width(Font font, String text) {
        return RawText.width(font, text) * scale();
    }

    @Override
    public int getCursorUnderMouseX(double mouseX) {
        String text = getRawText();
        if (text.isEmpty()) return 0;
        Font font = getFont();
        // The library hands this the mouse after its own world-to-element pass, which under a scaled
        // canvas (ScaledScreen) divides it once more than the field's own coordinates ever were: a
        // click landed a whole text-width off and the caret jumped to the end. Passing it back through
        // the forward transform puts it in the canvas space getContentX() is measured in — and is a
        // no-op at scale 1.
        float canvasX = getWorldMouse((float) mouseX, 0.0F).x;
        float offset = canvasX - getContentX() + rawOffset;
        if (offset <= 0.0F) return 0;
        if (offset >= width(font, text)) return text.length();
        float passed = 0.0F;
        for (int i = 0; i < text.length(); ) {
            int next = i + Character.charCount(text.codePointAt(i));
            float glyph = width(font, text.substring(i, next));
            // The right half of a character puts the caret after it, the left half before it.
            if (offset - passed - glyph / 2.0F <= 0.0F) return i;
            passed += glyph;
            i = next;
        }
        return text.length();
    }

    @Override
    public void drawBackgroundAdditional(GUIContext guiContext) {
        TextFieldStyle style = getTextFieldStyle();
        Font font = getFont();
        String text = getRawText();
        boolean empty = text.isEmpty();
        String shown = empty ? style.placeholder().getString() : text;

        float scale = scale();
        float fontSize = style.fontSize();
        float x = getContentX();
        float y = getContentY();
        float lineY = y + (getContentHeight() - fontSize) / 2.0F;

        float textWidth = width(font, shown);
        float content = getContentWidth();
        float cursorX = width(font, text.substring(0, Mth.clamp(getCursorPos(), 0, text.length())));

        if (!isFocused()) {
            rawOffset = 0.0F;
        } else {
            float rel = cursorX - rawOffset;
            if (rel > content - 1.0F || rel < 0.0F) rawOffset = Math.max(cursorX - content + 1.0F, 0.0F);
            rawOffset = Mth.clamp(rawOffset, 0.0F, Math.max(textWidth - content + 1.0F, 0.0F));
        }

        int color = empty ? ColorPattern.LIGHT_GRAY.color : style.textColor();
        RenderSystem.depthMask(false);
        guiContext.pose.pushPose();
        guiContext.pose.translate(x - rawOffset, lineY, 0.0F);
        guiContext.pose.scale(scale, scale, 1.0F);
        LDLibFonts.drawText(guiContext.graphics, font, sequence(shown), 0.0F, 0.0F, color,
                !empty && style.textShadow());
        guiContext.pose.popPose();
        RenderSystem.depthMask(true);

        if (isFocused() && getSelectionStart() != getSelectionEnd()) {
            int min = Math.min(getSelectionStart(), getSelectionEnd());
            int max = Math.max(getSelectionStart(), getSelectionEnd());
            float minX = width(font, text.substring(0, Mth.clamp(min, 0, text.length()))) - rawOffset;
            float maxX = width(font, text.substring(0, Mth.clamp(max, 0, text.length()))) - rawOffset;
            DrawerHelper.drawSolidRect(guiContext.graphics, RenderType.guiTextHighlight(),
                    x + minX, lineY, maxX - minX, fontSize, -16776961);
        }
        if (isFocused() && Util.getMillis() % 1000L < 500L) {
            DrawerHelper.drawSolidRect(guiContext.graphics, x + cursorX - rawOffset, lineY, 1.0F,
                    fontSize, style.cursorColor());
        }
    }
}
