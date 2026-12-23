package net.xlebupaksa.backutils.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.IItemDecorator;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.xlebupaksa.backutils.item.ItemBehaviour;

/**
 * Draws an item behaviour trigger's cooldown over the slot, the way the game shades an ender pearl.
 *
 * <p>The shade is taken from the stack's own marker rather than from the game's item cooldowns. The
 * game's are keyed by the item type, so putting one sword on cooldown shaded every sword of the kind in
 * the inventory — which is why the display was taken out when the cooldown moved onto the stack. This
 * asks the stack, so only the stack that ran its trigger is shaded, and only while its own marker says
 * the trigger is not ready yet.
 *
 * <p>Registered for every item because any item can be given a behaviour in the item editor; the stack
 * answers for itself, and a stack with no marker costs one component lookup.
 */
public final class BehaviourCooldownDecorator implements IItemDecorator {

    private static final BehaviourCooldownDecorator INSTANCE = new BehaviourCooldownDecorator();

    private BehaviourCooldownDecorator() {}

    /** Registers the decorator on the mod bus, for all items. */
    public static void onRegisterDecorations(RegisterItemDecorationsEvent event) {
        for (Item item : BuiltInRegistries.ITEM) {
            event.register(item, INSTANCE);
        }
    }

    @Override
    public boolean render(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return false;
        double now = minecraft.level.getGameTime()
                + minecraft.getTimer().getGameTimeDeltaPartialTick(true);
        float fraction = ItemBehaviour.cooldownFraction(stack, now);
        if (fraction <= 0.0F) return false;
        // The same shade over the same part of the slot the game draws for its own cooldown.
        int top = y + Mth.floor(16.0F * (1.0F - fraction));
        int bottom = top + Mth.ceil(16.0F * fraction);
        graphics.fill(RenderType.guiOverlay(), x, top, x + 16, bottom, Integer.MAX_VALUE);
        return false;
    }
}
