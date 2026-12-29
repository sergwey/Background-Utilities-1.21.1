package net.xlebupaksa.backutils.ui;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ColorSelector;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * A colour selector whose square picks the colour under the pointer on a scaled canvas.
 *
 * <p>The library's selector maps the pointer through its draw pose before taking the fraction across
 * the colour square. Under {@link ScaledScreen} the pose carries the canvas scale, and the event
 * coordinate it is given is already in canvas pixels — so it is divided a second time, and a click in
 * the top left corner of the square planted the marker a square's width down and to the right.
 *
 * <p>The library's own listeners are private and stay registered, so this one is added after them on
 * the same elements and writes the right colour over theirs. The hue, saturation and brightness it
 * starts from are its own copy, kept from the last value the selector was properly given: the
 * library's wrong listener has already changed the selector's state by the time this one runs.
 */
@OnlyIn(Dist.CLIENT)
public class RawColorSelector extends ColorSelector {

    private float trackedHue;
    private float trackedSaturation;
    private float trackedBrightness;
    private float trackedAlpha = 1.0F;
    /** Set while this selector is writing its own colour, so its own change is not read back. */
    private boolean picking;

    public RawColorSelector() {
        super();
        remember();
        // The library's hue slider (and the hex field) change its colour without going through
        // setValue, so this selector's copy of the hue has to hear about it - otherwise picking in
        // the square afterwards would put the hue back to the colour the profile already had.
        registerValueListener(value -> {
            if (!picking) remember();
        });
        UIElement surface = find(colorPreview, "__color-selector_color-preview_display__");
        if (surface != null) {
            surface.addEventListener("mouseDown", this::pickFromSurface);
            surface.addEventListener("dragSourceUpdate", this::pickFromSurface);
        }
        UIElement alphaBar = find(alphaSlider, "__color-selector_alpha-slider_bar__");
        if (alphaBar != null) {
            alphaBar.addEventListener("mouseDown", this::pickAlpha);
            alphaBar.addEventListener("dragSourceUpdate", this::pickAlpha);
        }
    }

    private static UIElement find(UIElement root, String className) {
        for (UIElement child : root.getChildren()) {
            if (child.hasClass(className)) return child;
        }
        return null;
    }

    /** Keeps this selector's copy of the colour up to date whenever a value is set the proper way. */
    @Override
    public ColorSelector setValue(Integer value, boolean notify) {
        ColorSelector out = super.setValue(value, notify);
        if (!picking) remember();
        return out;
    }

    private void remember() {
        int colour = getColor();
        float[] hsb = ColorUtils.RGBtoHSB(colour);
        trackedHue = hsb[0] * 360.0F;
        trackedSaturation = hsb[1];
        trackedBrightness = hsb[2];
        trackedAlpha = ColorUtils.alpha(colour);
    }

    private void pickFromSurface(UIEvent event) {
        UIElement surface = find(colorPreview, "__color-selector_color-preview_display__");
        if (surface == null || !isActiveInHierarchy()) return;
        float nx = Mth.clamp((event.x - surface.getPositionX()) / Math.max(1.0F, surface.getSizeWidth()), 0.0F, 1.0F);
        float ny = Mth.clamp((event.y - surface.getPositionY()) / Math.max(1.0F, surface.getSizeHeight()), 0.0F, 1.0F);
        float hue = trackedHue;
        float saturation = trackedSaturation;
        float brightness = trackedBrightness;
        String mode = hsbButton.text.getText().getString();
        if ("S".equals(mode)) {
            hue = nx * 360.0F;
            brightness = 1.0F - ny;
        } else if ("B".equals(mode)) {
            hue = nx * 360.0F;
            saturation = 1.0F - ny;
        } else {
            saturation = nx;
            brightness = 1.0F - ny;
        }
        picking = true;
        try {
            setColor(ColorUtils.HSBtoRGB(hue / 360.0F, saturation, brightness, trackedAlpha), true);
        } finally {
            picking = false;
        }
        // Listeners added later run first in ldlib2 (it adds them to the front of the list), so this
        // one runs before the selector's own and is the one that has to stop it: otherwise the
        // library's listener runs afterwards and writes its mis-scaled colour over this one.
        if ("mouseDown".equals(event.type)) event.target.startDrag(null, null);
        event.stopImmediatePropagation();
    }

    private void pickAlpha(UIEvent event) {
        UIElement bar = find(alphaSlider, "__color-selector_alpha-slider_bar__");
        if (bar == null || !isActiveInHierarchy()) return;
        float nx = Mth.clamp((event.x - bar.getPositionX()) / Math.max(1.0F, bar.getSizeWidth()), 0.0F, 1.0F);
        picking = true;
        try {
            setColor(ColorUtils.HSBtoRGB(trackedHue / 360.0F, trackedSaturation, trackedBrightness, nx), true);
        } finally {
            picking = false;
        }
        if ("mouseDown".equals(event.type)) event.target.startDrag(null, null);
        event.stopImmediatePropagation();
    }
}
