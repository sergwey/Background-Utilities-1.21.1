package net.xlebupaksa.backutils.clientchest;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * The chest's button on the creative inventory screen: the bottom left corner of the screen, drawn as
 * the chest it is.
 *
 * <p>The bottom left rather than beside the panel, because it is the player's library and not part of
 * the creative menu: it is in the same place whatever screen is open, and the corner itself is where it
 * stands — unless an item-search mod is installed and keeps that corner for its own buttons, in which
 * case the chest button steps past them. It moves on its own rather than being parked at a fixed
 * distance from the corner for the sake of mods that may not be there.
 *
 * <p>A chest rather than a word. A chest is recognised at a glance, and a button this size is too
 * small for a label — which is what the label was doing before, drawn across the button beside it.
 *
 * <p>Only on the creative screen: that is where a page and the player's inventory can trade items both
 * ways. Outside creative the command still opens the library, save-only, so an inventory stack can be
 * copied into a page but nothing can be taken out.
 */
public final class ChestCreativeButton {

    /** How far the button sits from the bottom of the screen when the corner is its own. */
    private static final int BOTTOM = 4;

    /**
     * How far from the bottom it sits beside an item-search mod's buttons: those end two pixels
     * from the bottom edge, and the chest lines up with them rather than hovering a little higher.
     */
    private static final int SEARCH_MOD_BOTTOM = 2;

    /** How far from the left edge the corner is: where the button stands when nothing else is there. */
    private static final int CORNER = 4;

    /**
     * How much room an item-search mod keeps for its own buttons in that corner.
     *
     * <p>EMI and JEI both draw two columns of their own buttons in the bottom left of the creative
     * screen, over anything the corner already holds. The chest button steps past them by this much
     * when one of those mods is installed, and stands in the corner itself when none is.
     */
    private static final int SEARCH_MOD_COLUMNS = 40;

    /** The item-search mods that draw in the bottom left corner of the creative screen. */
    private static final String[] SEARCH_MODS = {"emi", "jei", "rei"};

    /** The button's size: half again a slot, so the chest in it reads at a glance. */
    private static final int SIZE = 30;

    /** The item drawn on it. Its own stack, never modified: only its picture is wanted. */
    private static final ItemStack ICON = new ItemStack(Items.CHEST, 1);

    /** Half again the size an item is drawn at in a slot, which is half again the button's own size. */
    private static final float ICON_SCALE = 1.5F;

    private ChestCreativeButton() {}

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof CreativeModeInventoryScreen screen)) return;
        // The bottom left of the screen rather than of the panel: the panel is centred, and the corner
        // is where a button that belongs to the player rather than to the menu belongs.
        boolean searchMod = searchModInTheWay();
        int left = searchMod ? CORNER + SEARCH_MOD_COLUMNS : CORNER;
        int bottom = searchMod ? SEARCH_MOD_BOTTOM : BOTTOM;
        event.addListener(new ChestButton(left, screen.height - bottom - SIZE));
    }

    /** {@return true when an item-search mod is installed and keeps the bottom left corner busy} */
    static boolean searchModInTheWay() {
        for (String id : SEARCH_MODS) {
            if (ModList.get().isLoaded(id)) return true;
        }
        return false;
    }

    /** A vanilla-looking button with an item in it, and the tooltip that says what the item is for. */
    private static final class ChestButton extends Button {

        private ChestButton(int x, int y) {
            super(x, y, SIZE, SIZE, Component.empty(), button -> ChestScreen.open(),
                    Button.DEFAULT_NARRATION);
            this.setTooltip(Tooltip.create(
                    Component.translatable("backutils.client_chest.button.tooltip")));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
            // Half again, and centred: an item draws itself at sixteen pixels whatever pose it is
            // given, so the picture is scaled rather than the item.
            float drawn = 16 * ICON_SCALE;
            graphics.pose().pushPose();
            graphics.pose().translate(this.getX() + (SIZE - drawn) / 2,
                    this.getY() + (SIZE - drawn) / 2, 0.0F);
            graphics.pose().scale(ICON_SCALE, ICON_SCALE, 1.0F);
            graphics.renderItem(ICON, 0, 0);
            graphics.pose().popPose();
        }
    }
}
