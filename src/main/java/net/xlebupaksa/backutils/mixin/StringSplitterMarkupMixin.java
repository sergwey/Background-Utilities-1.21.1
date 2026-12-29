package net.xlebupaksa.backutils.mixin;

import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.FormattedText;
import net.xlebupaksa.backutils.client.MarkupWidth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Measures a line carrying Ember's markup with Inline's patterns taken into account.
 *
 * <p>Ahead of Ember's own measurement (same methods, lower priority number so this one runs first):
 * see {@link MarkupWidth} for what is wrong with summing the characters of a markup line while
 * Inline is installed. Whenever {@link MarkupWidth#measure} answers null this does nothing and
 * Ember's measurement — and for a line without markup, the ordinary one — stands untouched.
 */
@Mixin(value = StringSplitter.class, priority = 500)
public abstract class StringSplitterMarkupMixin {

    @Shadow
    @Final
    @Mutable
    private StringSplitter.WidthProvider widthProvider;

    @Inject(method = "stringWidth(Lnet/minecraft/network/chat/FormattedText;)F", at = @At("HEAD"), cancellable = true)
    private void backutils$measureMarkupWithInline(FormattedText text, CallbackInfoReturnable<Float> cir) {
        Float width = MarkupWidth.measure(this.widthProvider, text.getString());
        if (width != null) cir.setReturnValue(width);
    }

    @Inject(method = "stringWidth(Ljava/lang/String;)F", at = @At("HEAD"), cancellable = true)
    private void backutils$measureMarkupWithInline(String text, CallbackInfoReturnable<Float> cir) {
        Float width = MarkupWidth.measure(this.widthProvider, text);
        if (width != null) cir.setReturnValue(width);
    }
}
