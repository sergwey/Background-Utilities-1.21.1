package net.xlebupaksa.backutils.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * A screen with a floor on the logical size it is laid out in.
 *
 * <p>The mod's menus are laid out in pixels of the window's gui scale, so raising the gui scale
 * shrinks the canvas they have to share. Below roughly 640x360 logical pixels the admin screen's
 * header, its options column and its hints no longer fit: they run into each other and off the
 * right edge (seen at 1280x800 with gui scale 3: a 426x266 canvas).
 *
 * <p>This floor keeps the menus scaling with the gui scale as long as the canvas is at least
 * {@link #MIN_WIDTH}x{@link #MIN_HEIGHT}, and stops them shrinking further: below that the
 * screen is laid out in a larger virtual canvas and drawn scaled down to fit, the same way the
 * game itself caps the gui scale at "auto". Text stays readable and every layout keeps the shape
 * it was designed for.
 *
 * <p>Input is mapped the same way, so pointer coordinates are the virtual ones everywhere: in the
 * layout, in the widgets and in the vanilla screen code that handles them.
 */
public abstract class ScaledScreen extends Screen {

    /** The logical canvas the menus are designed to fit comfortably; see the class comment. */
    public static final int MIN_WIDTH = 640;
    public static final int MIN_HEIGHT = 360;

    /** 1.0 when the window's logical canvas is already big enough, smaller otherwise. */
    private float uiScale = 1.0F;

    protected ScaledScreen(Component title) {
        super(title);
    }

    /** {@return the factor between the window's logical pixels and the virtual canvas} */
    public final float uiScale() {
        return uiScale;
    }

    /**
     * Applies the floor to the canvas before a screen lays itself out. Called first thing from
     * {@code init()}: the game hands a screen the window's logical size, and below the floor that
     * size is raised to it (the drawing is then scaled down by {@link #uiScale()}).
     */
    protected final void clampCanvas() {
        if (this.minecraft == null) return;
        int logicalWidth = this.minecraft.getWindow().getGuiScaledWidth();
        int logicalHeight = this.minecraft.getWindow().getGuiScaledHeight();
        if (logicalWidth <= 0 || logicalHeight <= 0) return;
        float scale = Math.min(1.0F, Math.min(logicalWidth / (float) MIN_WIDTH, logicalHeight / (float) MIN_HEIGHT));
        uiScale = scale;
        if (scale < 1.0F) {
            this.width = Math.max(1, Math.round(logicalWidth / scale));
            this.height = Math.max(1, Math.round(logicalHeight / scale));
        }
    }

    @Override
    public void resize(Minecraft minecraft, int width, int height) {
        float scale = Math.min(1.0F, Math.min(width / (float) MIN_WIDTH, height / (float) MIN_HEIGHT));
        uiScale = scale;
        // Laid out in the virtual canvas: at least the minimum, scaled so it still fills the window.
        super.resize(minecraft, Math.round(width / scale), Math.round(height / scale));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (uiScale == 1.0F) {
            super.render(graphics, mouseX, mouseY, partialTick);
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().scale(uiScale, uiScale, 1.0F);
        // The mouse is passed as the window gave it, not in canvas pixels: ldlib2 maps it into the
        // canvas itself, inverting the pose it is drawn with (GUIContext.refreshLocalMouse), so a
        // pointer divided here would be divided a second time and land on the wrong element.
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return super.mouseClicked(mouseX / uiScale, mouseY / uiScale, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return super.mouseReleased(mouseX / uiScale, mouseY / uiScale, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return super.mouseDragged(mouseX / uiScale, mouseY / uiScale, button, dragX / uiScale, dragY / uiScale);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        super.mouseMoved(mouseX / uiScale, mouseY / uiScale);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return super.mouseScrolled(mouseX / uiScale, mouseY / uiScale, scrollX, scrollY);
    }

    /**
     * Runs drawing that a screen does <em>after</em> {@code super.render} in the canvas coordinates
     * it lays out in. By then the scaled pose has been popped, so anything drawn from the positions
     * of the elements (the item preview, the profile preview, the link under the editor) would land
     * at a different place than the element it belongs to whenever {@link #uiScale()} is below 1.
     */
    protected final void drawInCanvas(GuiGraphics graphics, Runnable draw) {
        if (uiScale == 1.0F) {
            draw.run();
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().scale(uiScale, uiScale, 1.0F);
        draw.run();
        graphics.pose().popPose();
    }

    /** Vanilla mouse handling in virtual coordinates: subclasses that run code of their own
     * before the screen's widgets do call these instead of {@code super.mouseClicked} and friends,
     * so a coordinate is never divided twice. */
    /**
     * Clips to a rectangle given in canvas coordinates. Used inside {@link #drawInCanvas}: the
     * game's scissor is handed screen coordinates, not pose-relative ones, so a rectangle taken
     * straight from canvas coordinates would clip a different spot than the one being drawn and
     * the preview vanished entirely behind it.
     */
    protected final void canvasScissor(GuiGraphics graphics, int x1, int y1, int x2, int y2) {
        if (uiScale == 1.0F) {
            graphics.enableScissor(x1, y1, x2, y2);
            return;
        }
        graphics.enableScissor(Math.round(x1 * uiScale), Math.round(y1 * uiScale),
                Math.round(x2 * uiScale), Math.round(y2 * uiScale));
    }

    protected final boolean screenMouseClicked(double x, double y, int button) {
        return super.mouseClicked(x, y, button);
    }

    protected final boolean screenMouseReleased(double x, double y, int button) {
        return super.mouseReleased(x, y, button);
    }

    protected final boolean screenMouseDragged(double x, double y, int button, double dragX, double dragY) {
        return super.mouseDragged(x, y, button, dragX, dragY);
    }

    protected final void screenMouseMoved(double x, double y) {
        super.mouseMoved(x, y);
    }

    protected final boolean screenMouseScrolled(double x, double y, double scrollX, double scrollY) {
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }
}
