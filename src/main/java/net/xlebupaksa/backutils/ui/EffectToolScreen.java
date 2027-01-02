package net.xlebupaksa.backutils.ui;

import com.lowdragmc.lowdraglib2.gui.ColorPattern;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Selector;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Slider;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.xlebupaksa.backutils.client.BackUtilsClientConfig;
import net.xlebupaksa.backutils.client.EffectToolSlot;
import net.xlebupaksa.backutils.client.PhotonFx;
import net.xlebupaksa.backutils.item.EffectToolConfig;
import net.xlebupaksa.backutils.item.EffectToolItem;
import net.xlebupaksa.backutils.item.EffectToolPlacement;
import net.xlebupaksa.backutils.network.EffectToolConfigPayload;
import net.xlebupaksa.backutils.network.EffectToolFeedbackPayload;
import net.xlebupaksa.backutils.network.EffectToolNetwork;
import org.joml.Vector2f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The effect tool's own screen: everything the spec's list holds, written onto the tool in the slot
 * it was opened over.
 *
 * <p>An edit is sent to the server rather than written here, because the stack this screen reads is
 * the client's copy of one the server owns. The screen says what it asked for and then says what
 * came back — stored, refused, or unanswered after a wait — and it never calls a change written on
 * its own authority, since only the server knows whether it was stored at all.
 *
 * <p>Built once and kept, the way the menu and the profile editor are, with the captions written
 * again on every open so a language change reaches it.
 *
 * <p>The tool is found again by where it was hovered rather than by its stack: closing the inventory
 * leaves the <em>menu</em> in place, and a stack taken from a closing screen is not the one in the
 * player's hand. The place is an {@link EffectToolSlot.Address} rather than a bare index, because an
 * index means different things in the client's menu and the server's. When the address names no tool
 * the screen says so and edits nothing, rather than writing settings to whatever is in the hand at
 * the time.
 *
 * <p>Ranges are not checked here: every value goes through {@link EffectToolConfig#of}, which clamps
 * it, the caption above each box states the range so a correction can be seen, and the server clamps
 * the same values once more before it stores them.
 */
@OnlyIn(Dist.CLIENT)
public final class EffectToolScreen extends ScaledScreen {

    private static final int PANEL_WIDTH = 360;
    private static final int PAD = 10;
    private static final int GAP = 5;
    private static final int ROW = 16;
    private static final int LABEL_WIDTH = 118;
    /** Room for "z" beside a pair of boxes: three of them share the width the panel has left. */
    private static final int AXIS_WIDTH = 8;
    /** Rows the effect list under the path box shows before it starts scrolling. */
    private static final int EFFECT_ROWS = 8;
    private static final int EFFECT_ROW_H = 14;
    private static final int EFFECT_POPUP_BG = 0xF0141A24;

    /**
     * How wide the number box and the switch beside it are, in the two rows that have both.
     *
     * <p>Fixed rather than left to each control, because the two boxes being the same width is what
     * puts the two switches in the same column: a switch is read as belonging to the box beside it,
     * and only stays in one place if the box does.
     */
    private static final int SWITCH_BOX_WIDTH = 62;
    private static final int SWITCH_WIDTH = 22;

    /**
     * How long an edit may wait for the server before the screen stops saying it was sent. Long
     * enough for a slow connection to answer, short enough that a player who is not going to hear
     * anything is told so while they are still looking at the screen.
     */
    private static final long ANSWER_NANOS = 2_000_000_000L;

    private static final int PANEL_BG = 0xF0101016;
    private static final int MUTED = 0xFF9AA3B2;
    private static final int PLAIN = 0xFFE2E8F0;
    private static final int WARNING = 0xFFFF8080;
    private static final int GOOD = 0xFF8FD98F;

    /** The two words the distance field shows at the ends of its slider. */
    private static final String RENDER_DISTANCE_UNLIMITED =
            "backutils.effect_tool.render_distance.unlimited";
    private static final String RENDER_DISTANCE_PERSONAL =
            "backutils.effect_tool.render_distance.personal";

    private static EffectToolScreen instance;

    /** Everything built once, kept so {@link #init} can write the held tool's values into it. */
    private static final class Built {

        /** One caption and the key behind it, so {@link #applyTexts} can write it out again. */
        private record Caption(TextElement element, String key) {}

        ModularUI ui;
        UIElement root;
        UIElement panel;
        Selector<String> mode;
        Selector<String> autoRotate;
        TextField lifetime;
        Toggle infinite;
        TextField distance;
        Toggle reach;
        TextField path;
        /** The drawing distance, at the end of the list because it is about the world, not the effect. */
        Slider.Horizontal renderDistance;
        /**
         * The value beside the slider: a number, or one of the two words at the ends of its range.
         *
         * <p>A field rather than a label, and a fixed width rather than one that follows the text:
         * the words and the numbers are not the same width, and a control that resizes moves the
         * slider's track under the cursor exactly when a player is trying to reach an end. It is also
         * the only way to ask for an exact distance, since a track this short cannot resolve four
         * thousand of them.
         */
        TextField renderDistanceValue;
        TextField[] scale = new TextField[3];
        TextField[] rotation = new TextField[3];
        TextField[] offset = new TextField[3];
        Toggle forceDeath;
        TextField delay;
        Label status;
        Button apply;

        final List<Caption> captions = new ArrayList<>();
    }

    private final Built built;

    /** The mode chosen by the player, since the selector holds a name and the config an enum. */
    private EffectToolConfig.Mode chosenMode = EffectToolConfig.Mode.NONE;
    /** The auto-rotation chosen by the player, held as an enum for the same reason. */
    private EffectToolConfig.AutoRotate chosenAutoRotate = EffectToolConfig.AutoRotate.DEFAULT;
    /** The slot the tool was hovered in, searched again on every write. */
    private EffectToolSlot.Address source;

    /**
     * The tool that was hovered when this screen was opened, which is what it is about.
     *
     * <p>Kept beside the address rather than looked up again, because the address is a place and the place
     * does not survive this screen: opening it closes the container it was opened from, so a lookup that
     * answered a moment ago answers with an empty slot — or with the player's inventory menu, which is not
     * where the tool was. A screen that said "No effect tool is held." to an operator who had just held W on
     * one was reading the place instead of the tool.
     */
    private ItemStack opened = ItemStack.EMPTY;
    /** True while an edit waits for the server, with the time it was sent to measure that wait. */
    private boolean waitingForAnswer;
    private long askedAt;
    /** Every effect this client has, from its own resources; the list the path box offers. */
    private List<String> clientEffects = List.of();
    /** The list of effects showing under the path box, or null when it is closed. */
    private UIElement effectsPopup;
    /** The effects the list is showing now, which Enter picks the first of. */
    private List<String> effectMatches = List.of();
    /** The height the list was last laid out at, so it can be kept on screen when placed. */
    private float effectsPopupHeight;

    private EffectToolScreen(Built built) {
        super(Component.translatable("backutils.effect_tool.screen.title"));
        this.built = built;
    }

    /**
     * A selector that refuses to open while the current mode cannot use auto-rotation.
     *
     * <p>The base selector opens on a mouse-down listener of its own, so disabling the element
     * alone does not make it read-only. This guard is in front of that listener and is what makes
     * the dimmed row inert as well as grey.
     */
    private static final class AutoRotateSelector extends Selector<String> {
        @Override
        protected void onMouseDown(UIEvent event) {
            if (instance != null
                    && EffectToolPlacement.supportsAutoRotate(instance.chosenMode)) {
                super.onMouseDown(event);
            }
        }
    }

    /**
     * Opens the screen on a tool, named by the address the server is told about.
     *
     * <p>The tool travels with the address because an address is only a place. What the screen is about is the
     * stack that was hovered, and it holds that from the moment it opens: the place it was taken from is gone
     * by then — this screen has closed the container — and asking the place again is how the screen came to
     * say there was no tool at all to an operator who had just held W on one.
     *
     * <p>A null address is not a failure to open: it is a tool the server cannot be told about, which
     * is what the creative screen's item list holds, and the screen says so rather than doing nothing
     * and leaving the hold looking broken.
     */
    public static void open(EffectToolSlot.Address address, ItemStack tool) {
        if (Minecraft.getInstance().player == null) return;
        EffectToolScreen screen = screen();
        screen.source = address;
        screen.opened = tool == null ? ItemStack.EMPTY : tool;
        // A wait belongs to the edit that started it, and this is a different opening: an answer that
        // never arrived last time would otherwise be reported against an edit this one never sent.
        screen.waitingForAnswer = false;
        Minecraft.getInstance().setScreen(screen);
    }

    private static EffectToolScreen screen() {
        if (instance == null) {
            Built built = new Built();
            build(built);
            built.ui = ModularUI.of(UI.of(built.root));
            // Screens do not tick their UI by default.
            built.ui.setTickWhileRending(true);
            instance = new EffectToolScreen(built);
        }
        return instance;
    }

    // ------------------------------------------------------------------
    // Building
    // ------------------------------------------------------------------

    private static void build(Built built) {
        Label title = new Label();
        translated(built, title, "backutils.effect_tool.screen.title");
        title.textStyle(t -> t.fontSize(12f).textColor(PLAIN).textShadow(false)
                .textAlignVertical(Vertical.CENTER).adaptiveWidth(true));

        // The selector's entries are the mode keys, which its own default provider renders as
        // translatable components: the captions and the settings are the same strings. What comes
        // back is a key as well, so it is read back by key — reading it as a name would answer
        // nothing, and nothing is what would then be stored.
        built.mode = new Selector<>();
        built.mode.layout(l -> l.flex(1).height(ROW));
        built.mode.setCandidates(EffectToolConfig.Mode.ALL.stream()
                .map(EffectToolConfig.Mode::key).toList());
        built.mode.setOnValueChanged(key -> {
            if (instance == null) return;
            instance.chosenMode = EffectToolConfig.Mode.byKey(key).result()
                    .orElse(EffectToolConfig.Mode.NONE);
            instance.refreshAutoRotateAvailability();
            instance.refreshStatus();
        });

        // The three modes that attach to an entity or the player read this value; the block modes
        // and an unchosen tool show it disabled rather than hiding it, so the setting stays where
        // the operator expects it.
        built.autoRotate = new AutoRotateSelector();
        built.autoRotate.layout(l -> l.flex(1).height(ROW));
        built.autoRotate.setCandidates(EffectToolConfig.AutoRotate.ALL.stream()
                .map(EffectToolConfig.AutoRotate::key).toList());
        built.autoRotate.setOnValueChanged(key -> {
            if (instance == null) return;
            instance.chosenAutoRotate = EffectToolConfig.AutoRotate.byKey(key).result()
                    .orElse(EffectToolConfig.AutoRotate.DEFAULT);
            instance.refreshStatus();
        });
        built.lifetime = field(SWITCH_BOX_WIDTH);
        built.infinite = toggle(value -> {
            if (instance == null) return;
            built.lifetime.setDisplay(!value);
            if (value) {
                built.lifetime.setText(String.valueOf(EffectToolConfig.INFINITE_LIFETIME), false);
            }
            instance.refreshStatus();
        });
        built.distance = field(SWITCH_BOX_WIDTH);
        built.reach = toggle(value -> {
            if (instance == null) return;
            built.distance.setDisplay(!value);
            if (value) {
                built.distance.setText(String.valueOf(EffectToolConfig.PLAYER_REACH), false);
            }
            instance.refreshStatus();
        });

        // The path box is its own list: clicking it drops the effects this client has underneath it,
        // and what is typed in the box filters them. One control instead of a box with a library
        // dropdown beside it — the popup is drawn here, under the box it belongs to, rather than
        // relying on a dialog the library floats over the screen.
        built.path = field(0);
        built.path.setTextResponder(value -> {
            if (instance == null) return;
            instance.refreshStatus();
            instance.refreshEffectMatches();
        });
        built.path.addEventListener("mouseDown", event -> {
            if (event.button == 0 && instance != null) instance.openEffects();
        });
        built.path.addEventListener("keyDown", event -> {
            if (instance == null) return;
            if (event.keyCode == GLFW.GLFW_KEY_ESCAPE && instance.effectsPopup != null) {
                instance.closeEffects();
                event.stopPropagation();
            } else if (event.keyCode == GLFW.GLFW_KEY_ENTER && instance.effectsPopup != null
                    && !instance.effectMatches.isEmpty()) {
                instance.pickEffect(instance.effectMatches.getFirst());
                event.stopPropagation();
            }
        });

        UIElement scaleRow = tripletRow(built, "backutils.effect_tool.label.scale", built.scale, null);
        UIElement rotationRow = tripletRow(built, "backutils.effect_tool.label.rotation",
                built.rotation, "backutils.effect_tool.tip.rotation");
        UIElement offsetRow = tripletRow(built, "backutils.effect_tool.label.offset",
                built.offset, "backutils.effect_tool.tip.offset");

        UIElement renderDistanceRow;

        built.forceDeath = toggle(value -> {
            if (instance != null) instance.refreshStatus();
        });
        built.delay = field(62);

        // The one control of its kind on this screen, and the last of the effect's own settings: how
        // far away the effect is still drawn. The slider's own value is a position on the track rather
        // than a distance — see distanceFor for why the two are not the same thing — and the two ends
        // are words rather than numbers, as writeRenderDistance says.
        built.renderDistance = new Slider.Horizontal();
        built.renderDistance.setRange(0.0F, 1.0F);
        // A wheel notch is one block, wherever the handle is. The step only carries the direction: the
        // square below means a fixed fraction of the track is not a fixed distance, so what is added
        // is the change of position one block is worth here — which is what makes the wheel usable
        // near the small distances as well as the large ones.
        built.renderDistance.sliderStyle(style -> style.sliderStep(1.0F));
        built.renderDistance.setClampNormalizedValue(step -> {
            if (step == 0.0F) return 0.0F;
            float current = built.renderDistance.getNormalizedValue();
            int present = distanceFor(current);
            int wanted = step > 0.0F ? present + 1 : present - 1;
            return positionFor(wanted) - current;
        });
        built.renderDistance.setValue(1.0F, false);
        built.renderDistance.layout(l -> l.flex(1).height(14));

        built.renderDistanceValue = new RawTextField();
        built.renderDistanceValue.layout(l -> l.width(92).height(14));
        built.renderDistanceValue.setText("", false);
        // ldlib2's own error state: a validator that refuses the text paints it in the error colour —
        // red by default, the same red the Photon editor uses — and, which is the half that matters,
        // does not adopt it. Text the field has not adopted is text Apply cannot read, so a typo is
        // shown as a typo instead of quietly becoming the last value that happened to be valid.
        built.renderDistanceValue.setTextValidator(EffectToolScreen::acceptableDistance);
        built.renderDistanceValue.setTextResponder(text -> {
            // A typed number moves the handle without rewriting the text, so the cursor does not jump
            // while the field is being written in. A word is one of the two ends, and typing it moves
            // the slider there rather than leaving the handle where it was.
            if (word(RENDER_DISTANCE_UNLIMITED, text)) {
                built.renderDistance.setValue(1.0F, false);
            } else if (word(RENDER_DISTANCE_PERSONAL, text)) {
                built.renderDistance.setValue(0.0F, false);
            } else {
                int typed = numberOr(text, -1);
                if (typed >= 0) built.renderDistance.setValue(positionFor(typed), false);
            }
            refreshApply(built);
            if (instance != null) instance.refreshStatus();
        });

        // Set after the field, because the listener writes into it: a value set before it exists is
        // the one way this control could be built with nothing beside it.
        built.renderDistance.setOnValueChanged(value -> {
            writeRenderDistance(built, distanceFor(value));
            if (instance != null) instance.refreshStatus();
        });
        writeRenderDistance(built, EffectToolConfig.UNLIMITED_RENDER_DISTANCE);

        renderDistanceRow = controlRow(built, "backutils.effect_tool.label.render_distance",
                built.renderDistance, built.renderDistanceValue,
                "backutils.effect_tool.tip.render_distance");

        built.status = new Label();
        built.status.setText("", false);
        built.status.textStyle(t -> t.fontSize(9f).textColor(MUTED).textShadow(false)
                .textAlignVertical(Vertical.CENTER).adaptiveWidth(true));
        built.status.layout(l -> l.widthPercent(100).height(12));

        built.apply = new Button();
        translated(built, built.apply.text, "backutils.effect_tool.button.apply");
        built.apply.layout(l -> l.width(72).height(14));
        built.apply.setOnClick(e -> {
            if (instance != null) instance.apply();
        });

        Button close = new Button();
        translated(built, close.text, "backutils.effect_tool.button.close");
        close.layout(l -> l.width(72).height(14));
        close.setOnClick(e -> EffectToolScreen.close());

        UIElement buttons = new UIElement();
        buttons.layout(l -> l.widthPercent(100).height(ROW)
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(GAP));
        buttons.addChildren(built.apply, close);

        built.panel = new UIElement();
        built.panel.style(s -> s.background(new ColorRectTexture(PANEL_BG)));
        built.panel.layout(l -> l.width(PANEL_WIDTH).height(panelHeight())
                .paddingAll(PAD).flexDirection(FlexDirection.COLUMN).gapAll(GAP));
        built.panel.addChildren(title,
                labelled(built, "backutils.effect_tool.label.mode", built.mode),
                labelled(built, "backutils.effect_tool.label.auto_rotate", built.autoRotate),
                switchRow(built, "backutils.effect_tool.label.lifetime", built.lifetime,
                        built.infinite, "backutils.effect_tool.tip.lifetime"),
                switchRow(built, "backutils.effect_tool.label.distance", built.distance, built.reach,
                        "backutils.effect_tool.tip.distance"),
                pathRow(built),
                scaleRow, rotationRow, offsetRow,
                labelled(built, "backutils.effect_tool.label.force_death", built.forceDeath),
                labelled(built, "backutils.effect_tool.label.delay", built.delay,
                        "backutils.effect_tool.tip.delay"),
                renderDistanceRow,
                built.status, buttons);

        built.root = new UIElement();
        built.root.layout(l -> l.flexDirection(FlexDirection.COLUMN)
                .justifyContent(AlignContent.CENTER)
                .alignItems(AlignItems.CENTER));
        built.root.addChild(built.panel);

        // A click anywhere but the box or the list closes the list, the way any dropdown on a page.
        built.root.addEventListener("mouseDown", event -> {
            if (instance == null || instance.effectsPopup == null) return;
            if (contains(built.path, event.target) || contains(instance.effectsPopup, event.target)) return;
            instance.closeEffects();
        });
    }

    /** {@return true when {@code node} is {@code ancestor} or hangs below it} */
    private static boolean contains(UIElement ancestor, UIElement node) {
        for (UIElement at = node; at != null; at = at.getParent()) {
            if (at == ancestor) return true;
        }
        return false;
    }

    /** {@return the height of the panel}, as the sum of the rows it shows */
    private static int panelHeight() {
        int rows = 14            // title
                + 8 * ROW        // mode, auto-rotate, lifetime, distance, path, scale, rotation,
                                 // offset
                + 3 * ROW        // force death, delay, render distance
                + 12             // status
                + ROW;           // buttons
        return PAD * 2 + rows + GAP * 12;
    }

    /** {@return a text box of the given width}, or of whatever the row has left at zero */
    private static TextField field(int width) {
        TextField field = new RawTextField();
        field.setText("", false);
        // Blank rather than the library's "Empty": an effect path not chosen yet is not a value.
        field.textFieldStyle(s -> s.placeholder(Component.empty()));
        if (width > 0) {
            field.layout(l -> l.width(width).height(14));
        } else {
            field.layout(l -> l.flex(1).height(14));
        }
        field.setTextResponder(value -> {
            if (instance != null) instance.refreshStatus();
        });
        return field;
    }

    private static Toggle toggle(Consumer<Boolean> apply) {
        Toggle toggle = new Toggle();
        toggle.setOn(false, false);
        toggle.layout(l -> l.width(SWITCH_WIDTH).height(12));
        toggle.setText("", false);
        toggle.setOnToggleChanged(apply::accept);
        return toggle;
    }

    /**
     * Writes a distance into the field beside the slider.
     *
     * <p>Both ends are words, and the field takes them as text like any other value. The top is
     * "unlimited", which is what every tool written before this setting existed does — the client's
     * own view decides what is drawn — and the bottom is "personal", which is not a distance of zero
     * blocks but a statement about who may be told about the effect at all: the entity it was aimed
     * at in entity mode, and the placer everywhere else, wherever either stands. Everything
     * between is a distance in blocks, and a bare number is read as one because the caption beside it
     * says what.
     *
     * <p>Written with the field's own notify flag off: this is the control speaking, and the field's
     * responder must not read its own text back and move the handle it is standing beside.
     */
    private static void writeRenderDistance(Built built, int distance) {
        if (built.renderDistanceValue == null) return;
        if (distance >= EffectToolConfig.UNLIMITED_RENDER_DISTANCE) {
            built.renderDistanceValue.setText(
                    Component.translatable(RENDER_DISTANCE_UNLIMITED).getString(), false);
        } else if (distance <= EffectToolConfig.PERSONAL_RENDER_DISTANCE) {
            built.renderDistanceValue.setText(
                    Component.translatable(RENDER_DISTANCE_PERSONAL).getString(), false);
        } else {
            built.renderDistanceValue.setText(String.valueOf(distance), false);
        }
        // A write from the slider is always text the field accepts, so this is also what takes the
        // red away and gives Apply back after a typo.
        refreshApply(built);
    }

    /**
     * Enables Apply only while the screen holds a tool and nothing on it is in error.
     *
     * <p>The distance field is the one control that can hold text it refuses, and a red field beside
     * a working Apply is what this is for: the button goes with the field rather than the click being
     * refused afterwards. {@link #apply} refuses anyway — a button is not a guard.
     */
    private static void refreshApply(Built built) {
        if (built.apply == null) return;
        boolean held = instance != null && !instance.tool().isEmpty();
        built.apply.setActive(held && !built.renderDistanceValue.isError());
    }

    /** {@return one row of a caption and a control beside it} */
    private static UIElement labelled(Built built, String key, UIElement control) {
        return controlRow(built, key, control, new UIElement().layout(l -> l.flex(1)));
    }

    private static UIElement labelled(Built built, String key, UIElement control, String tipKey) {
        return controlRow(built, key, control, new UIElement().layout(l -> l.flex(1)), tipKey);
    }

    /**
     * {@return the path box's row}, the caption and the box taking all the room the row has
     *
     * <p>A row of its own rather than {@link #labelled}: that one leaves half the row to an empty
     * spacer, for the controls that are meant to be half-width. The box here is the list's anchor,
     * and the list is as wide as the box, so every pixel the box has is a pixel of effect id that
     * can be read.
     */
    private static UIElement pathRow(Built built) {
        UIElement row = new UIElement();
        row.layout(l -> l.widthPercent(100).height(ROW)
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(GAP));
        Label label = new Label();
        translated(built, label, "backutils.effect_tool.label.path");
        label.textStyle(t -> t.fontSize(9f).textColor(PLAIN).textShadow(false)
                .textAlignVertical(Vertical.CENTER).adaptiveWidth(false));
        label.layout(l -> l.width(LABEL_WIDTH).height(ROW));
        row.addChildren(label, built.path);
        return row;
    }

    /**
     * {@return a row of a caption, a number box and the switch that decides whether it means anything}
     *
     * <p>The box keeps its place whether or not it is being used. The two rows this is for — the
     * lifetime and the distance — each have a switch that says the number beside it is not the answer,
     * and the number was taken out of the row when that switch was on. A control that goes away takes
     * its width with it and pulls the switch back against the caption, so the switch read as part of
     * the caption rather than as part of the row, and the two rows' switches stood in different
     * columns depending on which of them was switched on.
     *
     * <p>Holding the boxes instead of the fields is what fixes both: the widths no longer depend on
     * which controls are showing, so the switches stand in one column in every combination, and a
     * caption is never the thing a switch is next to.
     */
    private static UIElement switchRow(Built built, String key, TextField box, Toggle toggle,
                                       String tipKey) {
        // The switch is pushed to the right edge of the row: it is a column of its own, the same
        // one the other rows' last control stands in, rather than whatever the caption's length
        // happened to leave.
        UIElement trailing = new UIElement();
        trailing.layout(l -> l.flex(1).height(ROW).flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER).justifyContent(AlignContent.FLEX_END));
        trailing.addChild(holding(toggle, SWITCH_WIDTH));
        return controlRow(built, key, holding(box, SWITCH_BOX_WIDTH), trailing, tipKey);
    }

    /** {@return a fixed-width cell around a control}, so a row's columns do not move with it */
    private static UIElement holding(UIElement control, int width) {
        UIElement cell = new UIElement();
        cell.layout(l -> l.width(width).height(ROW));
        cell.addChild(control);
        return cell;
    }

    /** {@return the three boxes of a scale, a rotation or an offset} */
    private static UIElement tripletRow(Built built, String key, TextField[] boxes, String tipKey) {
        UIElement row = new UIElement();
        row.layout(l -> l.widthPercent(100).height(ROW)
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(2));

        Label label = new Label();
        translated(built, label, key);
        label.textStyle(t -> t.fontSize(9f).textColor(PLAIN).textShadow(false)
                .textAlignVertical(Vertical.CENTER).adaptiveWidth(false));
        label.layout(l -> l.width(LABEL_WIDTH).height(ROW));
        if (tipKey != null) label.style(s -> s.tooltips(Component.translatable(tipKey)));
        row.addChild(label);

        String[] axes = {"x", "y", "z"};
        for (int i = 0; i < 3; i++) {
            Label axis = new Label();
            // Not a translation: the axis of a coordinate is the same letter in every language, and
            // an item's own name is built from the tooltip keys rather than from these.
            axis.setText(axes[i], false);
            axis.textStyle(t -> t.fontSize(8f).textColor(MUTED).textShadow(false)
                    .textAlignVertical(Vertical.CENTER).adaptiveWidth(true));
            axis.layout(l -> l.width(AXIS_WIDTH).height(ROW));

            boxes[i] = new RawTextField();
            boxes[i].setText("0", false);
            boxes[i].layout(l -> l.flex(1).height(14));
            boxes[i].setTextResponder(value -> {
                if (instance != null) instance.refreshStatus();
            });
            row.addChildren(axis, boxes[i]);
        }
        return row;
    }

    /** {@return one row of a caption, a control and whatever follows it} */
    private static UIElement controlRow(Built built, String key, UIElement control,
                                        UIElement trailing) {
        return controlRow(built, key, control, trailing, null);
    }

    private static UIElement controlRow(Built built, String key, UIElement control,
                                        UIElement trailing, String tipKey) {
        Label label = new Label();
        translated(built, label, key);
        // Fixed width rather than the width of the text: a caption that grows pushes the controls
        // of its row out of the column the other rows keep (the toggles stood in two different
        // places). The ranges that used to lengthen the captions are in their tooltips now.
        label.textStyle(t -> t.fontSize(9f).textColor(PLAIN).textShadow(false)
                .textAlignVertical(Vertical.CENTER).adaptiveWidth(false));
        label.layout(l -> l.width(LABEL_WIDTH).height(ROW));
        if (tipKey != null) label.style(s -> s.tooltips(Component.translatable(tipKey)));

        UIElement row = new UIElement();
        row.layout(l -> l.widthPercent(100).height(ROW)
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(GAP));
        row.addChildren(label, control, trailing);
        return row;
    }

    /**
     * Sets a caption from a translation key and remembers the pair, so {@link #applyTexts} can put
     * the text back: ldlib2 keeps whatever string it was given as a literal, and the tree here is
     * built once and kept for the life of the client.
     */
    private static void translated(Built built, TextElement element, String key) {
        element.setText(Text.of(key), false);
        built.captions.add(new Built.Caption(element, key));
    }

    private static void applyTexts(Built built) {
        for (Built.Caption caption : built.captions) {
            caption.element().setText(Text.of(caption.key()), false);
        }
        // The value beside the slider is a word at either end: a language change has to reach it too,
        // and the number in between is written from the position the slider stands at.
        if (built.renderDistance != null && built.renderDistance.getValue() != null) {
            writeRenderDistance(built, distanceFor(built.renderDistance.getValue()));
        }
    }

    // ------------------------------------------------------------------
    // Reading and writing the tool
    // ------------------------------------------------------------------

    /**
     * {@return the tool this screen is about}, which is the one that was hovered when it was opened
     *
     * <p>While the address still names a tool, that stack is the answer and is remembered: a tool the server
     * has just written to, or one that was moved into another slot, is the tool the operator is looking at, and
     * the boxes follow it. When the address names nothing — the container it came from is long closed — the
     * tool that was hovered is still the tool this screen is about, and forgetting it is what a screen that
     * says "No effect tool is held." was doing.
     */
    private ItemStack tool() {
        Player player = Minecraft.getInstance().player;
        if (player == null) return ItemStack.EMPTY;

        ItemStack live = EffectToolSlot.stackAt(player, source);
        if (live.getItem() instanceof EffectToolItem) {
            opened = live;
            return live;
        }
        return opened;
    }

    /** Writes the tool's values into the boxes, or says why there is nothing to write. */
    private void load() {
        ItemStack stack = tool();
        if (stack.isEmpty()) {
            built.apply.setActive(false);
            chosenMode = EffectToolConfig.Mode.NONE;
            refreshAutoRotateAvailability();
            // The controls stay where they are, showing what they last held. They used to be hidden
            // outright, and that is the wrong failure: a screen with every field gone, one red line
            // and a live-looking Apply reads as a broken screen rather than as a slot with no tool in
            // it, and an operator cannot tell the two apart. Apply is what is taken away, because
            // that is the only part of this that could have changed anything.
            setStatus(Text.of("backutils.effect_tool.status.no_tool"), WARNING);
            return;
        }

        built.apply.setActive(true);
        showFields();

        EffectToolConfig config = EffectToolItem.configOf(stack);
        chosenMode = config.mode();
        built.mode.setSelected(config.mode().key(), false);
        chosenAutoRotate = config.autoRotate();
        built.autoRotate.setSelected(config.autoRotate().key(), false);

        built.infinite.setOn(config.isInfinite(), false);
        built.lifetime.setDisplay(!config.isInfinite());
        built.lifetime.setText(String.valueOf(config.lifetimeTicks()), false);

        built.reach.setOn(config.usesPlayerReach(), false);
        built.distance.setDisplay(!config.usesPlayerReach());
        built.distance.setText(String.valueOf(config.maxDistance()), false);

        built.path.setText(config.effectPath(), false);
        writeTriplet(built.scale, config.scale());
        writeTriplet(built.rotation, config.rotation());
        writeTriplet(built.offset, config.offset());
        built.forceDeath.setOn(config.forceDeath(), false);
        built.delay.setText(String.valueOf(config.delayTicks()), false);
        built.renderDistance.setValue(positionFor(config.renderDistance()), false);
        writeRenderDistance(built, config.renderDistance());

        refreshAutoRotateAvailability();
        refreshStatus();
    }

    private static void writeTriplet(TextField[] boxes, EffectToolConfig.Triplet triplet) {
        String[] values = triplet.asText().split(" ");
        for (int i = 0; i < boxes.length; i++) {
            boxes[i].setText(i < values.length ? values[i] : "0", false);
        }
    }

    /** {@return the values in one row of boxes}, taking what each box holds as it stands */
    private static EffectToolConfig.Triplet readTriplet(TextField[] boxes, boolean[] kept) {
        return new EffectToolConfig.Triplet(
                number(boxes[0].getText(), kept),
                number(boxes[1].getText(), kept),
                number(boxes[2].getText(), kept));
    }

    /** {@return true when a switch is on}, a switch being able to hold no value before it is set */
    private static boolean on(Toggle toggle) {
        return Boolean.TRUE.equals(toggle.getValue());
    }

    /**
     * {@return the number a box holds}, or zero while it is mid-typing or empty
     *
     * <p>An unreadable box is one the player is still writing in, so it is reported to the caller
     * rather than quietly becoming zero.
     */
    private static double number(String text, boolean[] kept) {
        if (text == null || text.isBlank()) {
            kept[0] = true;
            return 0.0D;
        }
        try {
            return Double.parseDouble(text.trim());
        } catch (NumberFormatException midTyping) {
            kept[0] = true;
            return 0.0D;
        }
    }

    /** {@return the whole number a box holds}, or the fallback while it is mid-typing or empty */
    private static int whole(String text, int fallback, boolean[] kept) {
        if (text == null || text.isBlank()) {
            kept[0] = true;
            return fallback;
        }
        try {
            return (int) Math.round(Double.parseDouble(text.trim()));
        } catch (NumberFormatException midTyping) {
            kept[0] = true;
            return fallback;
        }
    }

    /**
     * {@return the number a field holds, or {@code fallback} when it holds anything else}
     *
     * <p>Separate from {@link #whole} because the distance field is allowed to hold a word: the two
     * ends of its range show "unlimited" and "personal", and neither is a number a player typed. A
     * field that holds a word is not a field being typed in, so nothing is reported as kept.
     */
    private static int numberOr(String text, int fallback) {
        if (text == null || text.isBlank()) return fallback;
        try {
            return Math.round(Float.parseFloat(text.trim()));
        } catch (NumberFormatException notANumber) {
            return fallback;
        }
    }

    /**
     * {@return true when the distance field may hold this text}
     *
     * <p>Handed to the field rather than asked afterwards. ldlib2 validates as the player types,
     * paints text it refuses in the field's error colour — red by default, which is the red the
     * Photon editor shows for a value it cannot use — and, the half that matters, does not adopt it.
     * An unreadable entry therefore cannot be what {@link #readRenderDistance} or Apply reads, which
     * is what stops a mistyped word counting as the previous value.
     *
     * <p>Blank is allowed: a field being cleared on the way to another number is not a mistake, and
     * Apply reads the slider while the field holds nothing.
     */
    private static boolean acceptableDistance(String text) {
        if (text == null || text.isBlank()) return true;
        if (word(RENDER_DISTANCE_UNLIMITED, text) || word(RENDER_DISTANCE_PERSONAL, text)) {
            return true;
        }
        try {
            int value = Integer.parseInt(text.trim());
            return value >= EffectToolConfig.PERSONAL_RENDER_DISTANCE
                    && value <= EffectToolConfig.UNLIMITED_RENDER_DISTANCE;
        } catch (NumberFormatException notAWholeNumber) {
            return false;
        }
    }

    /** {@return true when the text is the word one of the distance keys names} */
    private static boolean word(String key, String text) {
        return text != null
                && text.trim().equalsIgnoreCase(Component.translatable(key).getString());
    }

    /**
     * {@return the distance the row holds}, typed into the field when it is a number, and the distance
     * the slider's position stands for while it is a word
     */
    private static int readRenderDistance(Built built) {
        return numberOr(built.renderDistanceValue.getText(),
                distanceFor(built.renderDistance.getValue()));
    }

    /**
     * {@return the distance a position on the track stands for}
     *
     * <p>The track is a square rather than a straight line, because a straight line cannot be used:
     * four thousand four hundred and forty-four values across a hundred-odd pixels is about forty
     * blocks to a pixel, so nothing below a hundred can be dragged at and the two ends are a few
     * pixels of guesswork. Squaring the position puts the first hundred blocks in the first fifteenth
     * of the track, where a hand can reach them, and leaves the long distances — which all look the
     * same at that range — to the rest of it. The field beside it is still the exact answer.
     *
     * @param position the slider's own value, from 0 at the personal end to 1 at the unlimited one
     */
    private static int distanceFor(float position) {
        if (position <= 0.0F) return EffectToolConfig.PERSONAL_RENDER_DISTANCE;
        if (position >= 1.0F) return EffectToolConfig.UNLIMITED_RENDER_DISTANCE;
        double squared = (double) position * position;
        return (int) Math.round(EffectToolConfig.UNLIMITED_RENDER_DISTANCE * squared);
    }

    /**
     * {@return where on the track a distance sits}, the inverse of {@link #distanceFor}
     *
     * <p>Asked whenever the value comes from somewhere other than the track itself — a tool being
     * loaded, or a number typed into the field — so the handle lands where the distance is, rather
     * than at the number the distance happens to look like on a straight line.
     */
    private static float positionFor(int distance) {
        int clamped = Math.max(EffectToolConfig.PERSONAL_RENDER_DISTANCE,
                Math.min(EffectToolConfig.UNLIMITED_RENDER_DISTANCE, distance));
        if (clamped <= EffectToolConfig.PERSONAL_RENDER_DISTANCE) return 0.0F;
        if (clamped >= EffectToolConfig.UNLIMITED_RENDER_DISTANCE) return 1.0F;
        return (float) Math.sqrt((double) clamped / EffectToolConfig.UNLIMITED_RENDER_DISTANCE);
    }

    /**
     * Sends every box to the server, clamped.
     *
     * <p>The tool's own stored values are read first, so a field that cannot be read keeps what the
     * tool already had rather than being zeroed by a stray character.
     *
     * <p>Nothing is written here: the tool this screen holds is the client's copy of the server's,
     * and a value written into it would be gone at the next sync of the slot. The server is asked to
     * store the edit, and the answer replaces the status line when it arrives.
     */
    private void apply() {
        ItemStack stack = tool();
        if (stack.isEmpty()) {
            load();
            return;
        }
        if (built.renderDistanceValue.isError()) {
            // The field is showing text it refuses, and text it never adopted is not a value this can
            // store: the edit stops here rather than storing everything else around a typo.
            setStatus(Text.of("backutils.effect_tool.status.bad_distance"), WARNING);
            return;
        }

        EffectToolConfig old = EffectToolItem.configOf(stack);
        // Boxes the player is part-way through typing in are not numbers yet: they keep what the
        // tool had, and the status line says so rather than reporting a change that did not happen.
        boolean[] kept = {false};
        // The lifetime and the distance are sentinels rather than text: their boxes are hidden
        // while the switch beside them is on, so the switch is the value.
        int lifetime = on(built.infinite)
                ? EffectToolConfig.INFINITE_LIFETIME
                : whole(built.lifetime.getText(), old.lifetimeTicks(), kept);
        int distance = on(built.reach)
                ? EffectToolConfig.PLAYER_REACH
                : whole(built.distance.getText(), old.maxDistance(), kept);
        // The field validated itself as it was typed, so by here it holds either a number the tool can
        // use, one of the two words, or nothing; readRenderDistance answers for all three.
        int renderDistance = readRenderDistance(built);

        EffectToolConfig wanted = EffectToolConfig.of(
                chosenMode,
                chosenAutoRotate,
                lifetime,
                distance,
                built.path.getText(),
                readTriplet(built.scale, kept),
                readTriplet(built.rotation, kept),
                readTriplet(built.offset, kept),
                on(built.forceDeath),
                whole(built.delay.getText(), old.delayTicks(), kept),
                renderDistance);

        if (source == null) {
            setStatus(Text.of("backutils.effect_tool.status.not_here"), WARNING);
            return;
        }

        waitingForAnswer = true;
        askedAt = System.nanoTime();
        setStatus(kept[0] ? Text.of("backutils.effect_tool.status.kept")
                : Text.of("backutils.effect_tool.status.sent"), kept[0] ? WARNING : MUTED);

        try {
            EffectToolNetwork.send(new EffectToolConfigPayload(source.where(), source.containerId(),
                    source.slot(), wanted));
        } catch (RuntimeException unreachable) {
            // A server that never negotiated this channel, or none at all: nothing was asked of it,
            // so the screen must not sit waiting for an answer to a question never sent.
            waitingForAnswer = false;
            setStatus(Text.of("backutils.effect_tool.status.unreachable"), WARNING);
        }
    }

    /**
     * Takes the server's answer to an edit.
     *
     * <p>Static because the answer arrives for the screen rather than from it: an answer that
     * outlives the screen it was asked from is one nobody is waiting to read.
     */
    public static void onServerAnswer(EffectToolFeedbackPayload.Reason reason) {
        EffectToolScreen screen = instance;
        if (screen != null) screen.handleAnswer(reason);
    }

    /** Brings the boxes in step with the tool, then says what the server did with the edit. */
    private void handleAnswer(EffectToolFeedbackPayload.Reason reason) {
        waitingForAnswer = false;
        // The server sends the slot before its answer, so a reload here reads what it stored. The
        // status goes on after the reload, which has a status of its own; a slot that holds no tool
        // has already been reported by the reload, and that report is the more useful one.
        boolean present = !tool().isEmpty();
        load();
        if (present) setStatus(Text.of(reason.key()), reason.stored() ? GOOD : WARNING);
    }

    /** {@return every box the screen owns}, so a missing tool can hide them all at once */
    private List<TextField> allFields() {
        List<TextField> fields = new ArrayList<>();
        fields.add(built.lifetime);
        fields.add(built.distance);
        fields.add(built.path);
        fields.addAll(List.of(built.scale));
        fields.addAll(List.of(built.rotation));
        fields.addAll(List.of(built.offset));
        fields.add(built.delay);
        fields.add(built.renderDistanceValue);
        return fields;
    }

    /**
     * Puts everything back where a tool's settings go.
     *
     * <p>Only ever asked for, never the reverse: the controls are built visible and stay that way, so
     * a screen looking at nothing still shows what it last held rather than a blank panel. This is the
     * one place the set is assembled, which is what keeps a control added later from being the one
     * that is forgotten here.
     */
    private void showFields() {
        for (TextField box : allFields()) box.setDisplay(true);
        built.mode.setDisplay(true);
        built.autoRotate.setDisplay(true);
        built.renderDistance.setDisplay(true);
        refreshAutoRotateAvailability();
        // The list belongs to the path box and shows only while it is open; a screen that stops
        // showing a tool must not leave it hanging over the panel.
        closeEffects();
    }

    /**
     * Enables the auto-rotation dropdown only for the modes whose attachment can use it.
     *
     * <p>It stays on screen when it does not apply: hiding it would move the rows below it every
     * time the mode changed, and an operator comparing modes would have to hunt for the setting.
     * The dimming and the disabled state are what say it is not part of this mode.
     */
    private void refreshAutoRotateAvailability() {
        boolean available = EffectToolPlacement.supportsAutoRotate(chosenMode);
        built.autoRotate.setActive(available);
        built.autoRotate.style(style -> style.opacity(available ? 1.0F : 0.4F));
        if (!available && built.autoRotate.isOpen()) built.autoRotate.hide();
    }

    /**
     * Reads the effects this client has, which is the list the path box offers under itself.
     *
     * <p>The list comes from the client's own resources through {@link PhotonFx#listEffects()}, so
     * what an operator can pick is exactly what this client could draw; a client without Photon has
     * none and is left with a path box that is still typable. A tool that names no effect yet is
     * offered the first one this client has, because the path is the one setting a tool cannot work
     * without: what is written is visible in the box, and Apply is still the operator's to press.
     */
    private void refreshEffects() {
        List<String> candidates = new ArrayList<>();
        for (ResourceLocation id : PhotonFx.listEffects()) {
            candidates.add(id.toString());
        }
        clientEffects = candidates;
        if (candidates.isEmpty() || tool().isEmpty()) {
            closeEffects();
            return;
        }

        String current = built.path.getText();
        if (current == null || current.isBlank()) {
            current = candidates.getFirst();
            built.path.setText(current, false);
        }
        if (effectsPopup != null) refreshEffectMatches();
    }

    /**
     * Shows the effects this client has under the path box, or keeps the list already showing and
     * narrows it to what the box holds.
     */
    private void openEffects() {
        if (clientEffects.isEmpty() || tool().isEmpty()) return;
        if (effectsPopup == null) {
            ModularUI mui = built.ui;
            if (mui == null) return;
            effectsPopup = new UIElement();
            effectsPopup.style(s -> s.background(new ColorRectTexture(EFFECT_POPUP_BG)).zIndex(60));
            effectsPopup.layout(l -> l.positionType(TaffyPosition.ABSOLUTE).paddingAll(2));
            mui.ui.rootElement.addChild(effectsPopup);
            // A click on the box offers everything this client has; what is typed afterwards is
            // what narrows it. Filtering by the text already in the box would open the list on the
            // one effect the tool holds and hide every other.
            showEffects(clientEffects);
            return;
        }
        refreshEffectMatches();
    }

    /**
     * Fills the list with the effects whose id holds what the box holds.
     *
     * <p>The matching is done here, on the client, because the list itself is the client's: the
     * server never knows which effects this screen can draw. An empty box offers every effect, which
     * is what makes a click on it the whole catalogue.
     */
    private void refreshEffectMatches() {
        if (effectsPopup == null) return;
        String typed = built.path.getText();
        String query = typed == null ? "" : typed.trim().toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<>();
        for (String id : clientEffects) {
            if (query.isEmpty() || id.toLowerCase(Locale.ROOT).contains(query)) matches.add(id);
        }
        showEffects(matches);
    }

    /** Lays the list out with the effects given, scrolling past {@link #EFFECT_ROWS} of them. */
    private void showEffects(List<String> matches) {
        if (effectsPopup == null) return;
        effectMatches = List.copyOf(matches);
        effectsPopup.clearAllChildren();
        UIElement list = new UIElement();
        list.layout(l -> l.widthPercent(100).flexDirection(FlexDirection.COLUMN).gapAll(1));
        if (matches.isEmpty()) {
            Label none = new Label();
            translated(built, none, "backutils.effect_tool.effects.no_match");
            none.textStyle(t -> t.fontSize(9f).textColor(MUTED).textShadow(false)
                    .textAlignVertical(Vertical.CENTER).adaptiveWidth(true));
            none.layout(l -> l.widthPercent(100).height(EFFECT_ROW_H));
            list.addChild(none);
        } else {
            for (String id : matches) list.addChild(effectRow(id));
        }

        int shown = Math.min(Math.max(matches.size(), 1), EFFECT_ROWS);
        effectsPopupHeight = 4.0F + shown * (EFFECT_ROW_H + 1);
        if (matches.size() > EFFECT_ROWS) {
            ScrollerView view = new ScrollerView();
            view.layout(l -> l.widthPercent(100).height(EFFECT_ROWS * (EFFECT_ROW_H + 1)));
            view.verticalScroller.headButton.setDisplay(false);
            view.verticalScroller.tailButton.setDisplay(false);
            view.horizontalScroller.headButton.setDisplay(false);
            view.horizontalScroller.tailButton.setDisplay(false);
            view.viewPort.style(s -> s.background(IGuiTexture.EMPTY));
            view.addScrollViewChild(list);
            effectsPopup.addChild(view);
        } else {
            effectsPopup.addChild(list);
        }
        positionEffectsPopup();
    }

    /** {@return one clickable effect of the list} */
    private UIElement effectRow(String id) {
        Button row = new Button();
        row.setText(id, false);
        row.layout(l -> l.widthPercent(100).height(EFFECT_ROW_H));
        row.buttonStyle(s -> s.baseTexture(IGuiTexture.EMPTY).hoverTexture(ColorPattern.T_GRAY.rectTexture()));
        row.setOnClick(event -> pickEffect(id));
        return row;
    }

    /** Puts the chosen effect into the box and closes the list. */
    private void pickEffect(String id) {
        closeEffects();
        built.path.setText(id, true);
        refreshStatus();
    }

    /** Closes the effect list, if it is showing. */
    private void closeEffects() {
        if (effectsPopup == null) return;
        UIElement parent = effectsPopup.getParent();
        if (parent != null) parent.removeChild(effectsPopup);
        effectsPopup = null;
        effectMatches = List.of();
        effectsPopupHeight = 0.0F;
    }

    /**
     * Places the list under the path box, at the box's own left edge and no wider than it, and keeps
     * it on screen: the list is drawn above the panel, and on a short window its lower rows would
     * otherwise fall off the bottom.
     */
    private void positionEffectsPopup() {
        if (effectsPopup == null) return;
        ModularUI mui = built.ui;
        if (mui == null) return;
        UIElement root = mui.ui.rootElement;
        UIElement box = built.path;
        float bottom = box.getPositionY() + box.getSizeHeight();
        Vector2f start = root.worldToLocalLayoutOffset(
                box.localToWorld(new Vector2f(box.getPositionX(), bottom + 1.0F)));
        Vector2f end = root.worldToLocalLayoutOffset(
                box.localToWorld(new Vector2f(box.getPositionX() + box.getSizeWidth(), bottom + 1.0F)));
        float width = Math.max(80.0F, end.x - start.x);
        float height = effectsPopupHeight;
        float left = Math.max(0.0F, Math.min(start.x, mui.getScreenWidth() - width));
        float top = Math.max(0.0F, Math.min(start.y, mui.getScreenHeight() - height));
        effectsPopup.layout(l -> l.left(left).top(top).width(width).height(height));
    }

    private void refreshStatus() {
        if (tool().isEmpty()) {
            setStatus(Text.of("backutils.effect_tool.status.no_tool"), WARNING);
            return;
        }
        if (source == null) {
            // The tool is known and its settings are on screen, and there is nowhere to write them: that is the
            // creative screen's item list, which holds pictures of tools rather than tools the server keeps.
            setStatus(Text.of("backutils.effect_tool.status.not_here"), WARNING);
            return;
        }
        setStatus(chosenMode == EffectToolConfig.Mode.NONE
                ? Text.of("backutils.effect_tool.status.choose_mode")
                : Text.of("backutils.effect_tool.status.ready"), MUTED);
    }

    private void setStatus(String text, int colour) {
        built.status.setText(text, false);
        built.status.textStyle(t -> t.fontSize(9f).textColor(colour).textShadow(false)
                .textAlignVertical(Vertical.CENTER).adaptiveWidth(true));
    }

    // ------------------------------------------------------------------
    // Screen
    // ------------------------------------------------------------------

    /** Closes the screen without going through the inventory again. */
    private static void close() {
        EffectToolScreen screen = instance;
        if (screen == null) return;
        Minecraft.getInstance().setScreen(null);
    }

    @Override
    public void init() {
        clampCanvas();
        closeEffects();
        applyTexts(built);
        int panelWidth = Math.min(PANEL_WIDTH, Math.max(200, this.width - 20));
        int panelHeight = Math.min(panelHeight(), Math.max(120, this.height - 20));

        built.root.layout(l -> l.width(this.width).height(this.height)
                .flexDirection(FlexDirection.COLUMN)
                .justifyContent(AlignContent.CENTER)
                .alignItems(AlignItems.CENTER));
        built.panel.layout(l -> l.width(panelWidth).height(panelHeight).paddingAll(PAD)
                .flexDirection(FlexDirection.COLUMN).gapAll(GAP));

        built.ui.setScreenAndInit(this);
        addRenderableWidget(built.ui.getWidget());
        super.init();
        setFocused(built.ui.getWidget());

        load();
        // After the load, so the list is filled in from the tool as it stands rather than from
        // whatever the boxes held when the screen was last open.
        refreshEffects();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /**
     * Closes the effect list on Escape before the screen hears the key: the key that closes a list
     * is not the key that throws away the edits made in the boxes beside it.
     */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && effectsPopup != null) {
            closeEffects();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** Paints the dim behind the panel and nothing else, so the blurred world never shows. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int alpha = (int) Math.round(Math.max(0.0D, Math.min(1.0D,
                BackUtilsClientConfig.getMenuBackgroundOpacity())) * 255.0D);
        graphics.fill(0, 0, this.width, this.height, (alpha << 24) | 0x00101016);
    }

    /**
     * The tool can be moved while this is open, so the boxes follow it once a frame at most, and an
     * edit that is never answered stops being reported as sent.
     */
    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        positionEffectsPopup();
        if (waitingForAnswer && System.nanoTime() - askedAt > ANSWER_NANOS) {
            waitingForAnswer = false;
            setStatus(Text.of("backutils.effect_tool.status.no_answer"), WARNING);
        }
        if (tool().isEmpty() && built.apply.isActive()) load();
    }
}
