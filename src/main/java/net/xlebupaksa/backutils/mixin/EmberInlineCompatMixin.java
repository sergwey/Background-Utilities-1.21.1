package net.xlebupaksa.backutils.mixin;

import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.tysontheember.emberstextapi.immersivemessages.api.MarkupParser;
import net.tysontheember.emberstextapi.immersivemessages.api.TextSpan;
import net.tysontheember.emberstextapi.immersivemessages.effects.Effect;
import net.tysontheember.emberstextapi.immersivemessages.effects.animation.ObfuscateEffect;
import net.tysontheember.emberstextapi.immersivemessages.effects.animation.TypewriterEffect;
import net.tysontheember.emberstextapi.immersivemessages.effects.visual.ScrollEffect;
import net.tysontheember.emberstextapi.util.StyleUtil;
import net.xlebupaksa.backutils.client.EmberInlineCompat;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Lets Ember's Text API and Inline format the same line.
 *
 * <p>Both mods parse text on its way to the screen, at two different points of the same pipeline.
 * Ember parses its markup in a literal component and visits the result in its own loop, calling the
 * consumer once per <em>character</em> (so that a gradient or an animation can colour each one).
 * Inline does not parse components at all: it matches its patterns in the whole string a consumer is
 * handed. After Ember has finished, Inline only ever sees one character at a time — {@code [item:diamond]}
 * is never a string of its own, so it is drawn as the raw characters it was typed as.
 *
 * <p>This mixin steps in before Ember's, only for a line that is worth it (see
 * {@link EmberInlineCompat}): it parses the markup the way Ember does and hands the result to the
 * consumer as one string per span. Inline now finds its patterns, and the font draws the same
 * characters with the same styles Ember would have given them.
 *
 * <p>Lines that use Ember's per-character effects (typewriter, obfuscate, scroll) are left to Ember:
 * those effects track each character's place in the line, which a whole-run hand-over cannot carry.
 * Every other line takes Ember's own path, untouched.
 */
@Mixin(value = PlainTextContents.LiteralContents.class, priority = 500)
public abstract class EmberInlineCompatMixin {

    @Shadow
    @Final
    private String text;

    @Inject(method = "visit(Lnet/minecraft/network/chat/FormattedText$StyledContentConsumer;Lnet/minecraft/network/chat/Style;)Ljava/util/Optional;",
            at = @At("HEAD"), cancellable = true)
    private <T> void backutils$handOverAsRuns(FormattedText.StyledContentConsumer<T> consumer, Style style,
                                              CallbackInfoReturnable<Optional<T>> cir) {
        if (!EmberInlineCompat.mixed(this.text)) return;

        // Worked out in full before anything is handed to the consumer: if anything here fails,
        // Ember's own path still runs and the line renders exactly as it did without this mixin.
        List<Style> styles = new ArrayList<>();
        List<String> contents = new ArrayList<>();
        try {
            List<TextSpan> spans = MarkupParser.parse(this.text);
            if (spans == null || spans.isEmpty()) return;
            boolean formats = false;
            for (TextSpan span : spans) {
                List<Effect> effects = span.getEffects();
                boolean hasEffects = effects != null && !effects.isEmpty();
                if (hasEffects) {
                    for (Effect effect : effects) {
                        if (effect instanceof TypewriterEffect || effect instanceof ObfuscateEffect
                                || effect instanceof ScrollEffect) {
                            // Ember's per-character effects: left to Ember.
                            return;
                        }
                    }
                    formats = true;
                }
                if (Boolean.TRUE.equals(span.getBold()) || Boolean.TRUE.equals(span.getItalic())
                        || Boolean.TRUE.equals(span.getUnderline()) || Boolean.TRUE.equals(span.getStrikethrough())
                        || Boolean.TRUE.equals(span.getObfuscated()) || span.getFont() != null
                        || span.getColor() != null || span.getItemId() != null || span.getEntityId() != null
                        || span.getClickAction() != null || span.getHoverAction() != null) {
                    formats = true;
                }
            }
            // Ember only takes a literal over when the parse leaves something to format.
            if (!formats && !MarkupParser.containsLangTag(this.text)) return;

            for (TextSpan span : spans) {
                String content = span.getContent();
                if (content == null || content.isEmpty()) {
                    if (span.getItemId() == null && span.getEntityId() == null) continue;
                    content = " ";
                }
                styles.add(StyleUtil.applyTextSpanFormatting(style, span));
                contents.add(content);
            }
        } catch (Throwable failed) {
            return;
        }

        // Ember's own guard: nothing to hand over means Ember's path is the one to take.
        if (styles.isEmpty()) return;

        for (int i = 0; i < styles.size(); i++) {
            Optional<T> stopped = consumer.accept(styles.get(i), contents.get(i));
            if (stopped.isPresent()) {
                cir.setReturnValue(stopped);
                return;
            }
        }
        cir.setReturnValue(Optional.empty());
    }
}
