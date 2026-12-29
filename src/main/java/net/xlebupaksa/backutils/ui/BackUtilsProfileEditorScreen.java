package net.xlebupaksa.backutils.ui;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ColorSelector;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Selector;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.xlebupaksa.backutils.client.LiteralDrawing;
import net.xlebupaksa.backutils.client.BackUtilsClientConfig;
import net.xlebupaksa.backutils.data.MarkupWrap;
import net.xlebupaksa.backutils.network.AdminProfileCache;
import net.xlebupaksa.backutils.network.AdminProfileEditPayload;
import net.xlebupaksa.backutils.network.AdminProfileFeedbackCache;
import net.xlebupaksa.backutils.network.AdminProfileNetwork;
import net.xlebupaksa.backutils.network.ProfileEditPayload;
import net.xlebupaksa.backutils.network.ProfileFeedbackCache;
import net.xlebupaksa.backutils.network.ProfileListCache;
import net.xlebupaksa.backutils.network.ProfileListPayload;
import net.xlebupaksa.backutils.network.ProfileNetwork;
import net.xlebupaksa.backutils.profile.ProfileMarkup;
import net.xlebupaksa.backutils.profile.ProfileSound;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

/**
 * The window a profile is written in.
 *
 * <h2>Two ways to say the same thing</h2>
 * The simple controls — a colour, four style switches, the text the message goes inside — are
 * composed into markup on the server, so they always produce something the sanitizer accepts.
 * Advanced mode <b>replaces</b> them with the raw format: a format is either written by the
 * controls or written by hand, so the two never show at once.
 *
 * <h2>What a profile does not touch</h2>
 * Only the message. The name before it and the separator after it come from the name profile an
 * administrator sets and from the server's chat settings, which is why the server refuses
 * {@code {player}}.
 *
 * <h2>Why the widget render is wrapped</h2>
 * Ember's Text API parses every {@code Component.literal} it draws, text fields included.
 * {@link LiteralDrawing} is the library's nestable, thread-local switch for editors that draw raw
 * markup, honoured by the literal renderer and the width splitter, so the widget tree is rendered
 * with it on and the preview with it off.
 *
 * <h2>Why the preview is cached</h2>
 * The preview is markup drawn as markup, so its rows are the one part of this window Ember parses
 * — and the parse is what its effects hang off, which {@link DrawnRows} explains at length: a
 * literal rebuilt inside the draw call gives a rainbow or a typewriter a new identity sixty times
 * a second and it never gets anywhere, while the message the profile will actually write does
 * animate. The rows are therefore built once per change and kept, keyed on everything the preview
 * reads so no change can quietly go unshown; see {@link #rebuildPreviewIfStale}.
 */
@OnlyIn(Dist.CLIENT)
public final class BackUtilsProfileEditorScreen extends ScaledScreen {

    private static final int PANEL_WIDTH = 470;

    private static final int PAD = 10;
    private static final int GAP = 4;
    private static final int ROW = 16;
    private static final int LINE = 10;
    private static final int LABEL_WIDTH = 84;
    /** The free-text sound field beside the palette dropdown, for an operator. */
    private static final int SOUND_FIELD_WIDTH = 120;
    /** The picker is square: its colour surface takes its height from its width. */
    private static final int PICKER = 100;
    /** Room under the surface for the picker's hex field and its Copy button. */
    private static final int PICKER_EXTRA = 20;
    private static final int SIMPLE_BLOCK_HEIGHT = PICKER + PICKER_EXTRA + GAP + ROW;
    private static final int PREVIEW_LINES = 2;

    private static final int PANEL_BG = 0xF0101016;
    private static final int MUTED = 0xFF9AA3B2;
    private static final int PLAIN = 0xFFE2E8F0;
    private static final int WARNING = 0xFFFF8080;
    private static final int GOOD = 0xFF8FD98F;

    private static final String DOCS_URL = "https://tysontheember.dev/embers-text-api/markup/syntax/";

    /** Translation keys shown only in advanced mode, above the raw field, for a player's own chat profile. */
    private static final List<String> INSTRUCTIONS_SELF = List.of(
            "backutils.editor.help.self.message",
            "backutils.editor.help.self.restrictions");

    private static final List<String> INSTRUCTIONS_ADMIN_CHAT = List.of(
            "backutils.editor.help.admin_chat.message",
            "backutils.editor.help.admin_chat.restrictions");

    private static final List<String> INSTRUCTIONS_ADMIN_NAME = List.of(
            "backutils.editor.help.admin_name.message",
            "backutils.editor.help.admin_name.restrictions");

    /**
     * The most lines any of the three blocks holds. The strip is built once for whichever block the
     * window is showing, and its height and the documentation link below it are sized from this, so a
     * block that grows a line still fits instead of drawing its link over its own last line.
     */
    private static final int INSTRUCTION_LINES = Math.max(INSTRUCTIONS_SELF.size(),
            Math.max(INSTRUCTIONS_ADMIN_CHAT.size(), INSTRUCTIONS_ADMIN_NAME.size()));

    private static BackUtilsProfileEditorScreen instance;

    private static final class Built {

        /** One caption and the key behind it, so {@link #applyTexts} can write it out again. */
        private record Caption(TextElement element, String key) {}

        ModularUI ui;
        UIElement root;
        UIElement panel;
        Label title;
        TextField nameField;
        /** The controls advanced mode replaces: styles and text on the left, the picker on the right. */
        UIElement simpleBlock;
        Toggle boldToggle;
        Toggle italicToggle;
        Toggle underlineToggle;
        Toggle strikeToggle;
        ColorSelector picker;
        Label colourValue;
        Button colourNone;
        /** One row, two possible contents: a chat profile's sound, or a name's text. */
        UIElement extraRow;
        Label extraLabel;
        Selector<String> soundSelector;
        /** Any sound id at all, for an operator; the dropdown beside it is the palette. */
        TextField soundField;
        TextField innerField;
        Toggle advancedToggle;
        UIElement instructionsRow;
        Label[] instructions;
        UIElement advancedFieldRow;
        TextField advancedField;
        UIElement previewRow;
        Label status;
        /**
         * Every caption in the tree with the key it came from. The tree outlives a language change
         * while ldlib2 flattens a string into a literal as it is set, so the keys are kept to write
         * the captions again on every open.
         */
        final List<Caption> captions = new ArrayList<>();
    }

    private final Built built;

    private boolean adminMode;
    private boolean returnToAdmin = true;
    private boolean nameMode;
    private String target = "";

    private ProfileListPayload.Row editing;
    private String colour = "";
    private boolean bold;
    private boolean italic;
    private boolean underline;
    private boolean strikethrough;
    private boolean advanced;
    private String sound = "";
    /** The last feedback revision acted on, so each answer is handled once. */
    private int feedbackRevision = -1;
    private int paletteRevision = -1;
    /** The colour the picker was last seen holding, so a change can be noticed. */
    private int lastPickerColour;
    /** Set once the form has been sent, so a second click cannot send it twice. */
    private boolean sent;

    private int linkX;
    private int linkY;
    private int linkWidth;
    private int linkHeight;
    /** The link's flat text, and the width it is drawn at, kept rather than resolved per frame. */
    private String docsText;
    private int docsTextWidth;
    /** Whether the last link component was built for a hovered link, which is all that recolours it. */
    private boolean docsHovered;
    /** The link as it was last drawn, built when the hover state changes rather than every frame. */
    private Component docsLink;

    /**
     * Everything the preview was built from, so the {@code equals} a record writes is what decides
     * whether it has to be built again.
     *
     * @param advanced   which way of writing the format the preview reads
     * @param nameMode   the kind of profile, and so which of the two placeholders is substituted
     * @param target     the player an operator is editing for, whose name stands in for the sample
     * @param colour     the simple controls' colour
     * @param bold       the simple controls' weight
     * @param italic     the simple controls' slant
     * @param underline  the simple controls' underline
     * @param strike     the simple controls' strikethrough
     * @param inner      the text a displayed name wraps
     * @param rawFormat  the format in the advanced field, as typed
     * @param staff      whether the format is checked by an operator's rules
     * @param sampleName the localised stand-in for {@code {player}}, which the language can change
     * @param sampleBody the localised stand-in for {@code {m}}, likewise
     */
    private record PreviewKey(boolean advanced, boolean nameMode, String target, String colour,
                              boolean bold, boolean italic, boolean underline, boolean strike,
                              String inner, String rawFormat, boolean staff, String sampleName,
                              String sampleBody) {}

    /** One drawn preview row: the sequence vanilla's splitter made of the line, kept not rebuilt. */
    private record PreviewRow(FormattedCharSequence row) {}

    private final List<PreviewRow> previewRows = new ArrayList<>();

    /** The inputs the rows were built from, or null while nothing has been built. */
    private PreviewKey previewKey;
    /** The space the rows were wrapped into, so a resized window wraps them again. */
    private int previewWidth = -1;
    /**
     * The font the rows were measured with. A resource reload can put a different one behind
     * {@code Minecraft.font}, and the same text is a different width in a different font.
     */
    private Font previewFont;

    private BackUtilsProfileEditorScreen(Built built) {
        super(Component.translatable("backutils.editor.screen.title"));
        this.built = built;
    }

    public static void open(ProfileListPayload.Row existing) {
        BackUtilsProfileEditorScreen screen = screen();
        screen.adminMode = false;
        screen.nameMode = false;
        screen.target = "";
        screen.load(existing);
        Minecraft.getInstance().setScreen(screen);
    }

    public static void openFor(String player, boolean names, ProfileListPayload.Row existing,
                               boolean backToAdmin) {
        BackUtilsProfileEditorScreen screen = screen();
        screen.adminMode = true;
        screen.nameMode = names;
        screen.target = player == null ? "" : player;
        screen.returnToAdmin = backToAdmin;
        screen.load(existing);
        Minecraft.getInstance().setScreen(screen);
    }

    private static BackUtilsProfileEditorScreen screen() {
        if (instance == null) {
            Built built = new Built();
            build(built);
            built.ui = ModularUI.of(UI.of(built.root));
            built.ui.setTickWhileRending(true);
            instance = new BackUtilsProfileEditorScreen(built);
        }
        return instance;
    }

    // ------------------------------------------------------------------
    // Building
    // ------------------------------------------------------------------

    private static void build(Built built) {
        built.title = text(Text.of("backutils.editor.title.new_profile"), PLAIN, 12f, LINE + 4);

        built.nameField = new RawTextField();
        built.nameField.setText("", false);
        built.nameField.layout(l -> l.flex(1).height(14));
        built.nameField.textFieldStyle(s ->
                s.placeholder(Component.translatable("backutils.editor.field.name")));
        built.nameField.setTextResponder(value -> {
            if (instance != null) instance.refreshStatus();
        });
        UIElement nameRow = row(built, "backutils.editor.label.name", built.nameField);

        built.boldToggle = styleToggle(value -> setStyle(StylePart.BOLD, value));
        built.italicToggle = styleToggle(value -> setStyle(StylePart.ITALIC, value));
        built.underlineToggle = styleToggle(value -> setStyle(StylePart.UNDERLINE, value));
        built.strikeToggle = styleToggle(value -> setStyle(StylePart.STRIKE, value));

        // The picker on the left, the switches on the right, stacked so they line up with it.
        UIElement left = new UIElement();
        left.layout(l -> l.width(PICKER).height(SIMPLE_BLOCK_HEIGHT)
                .flexDirection(FlexDirection.COLUMN).gapAll(GAP));

        built.picker = new RawColorSelector();
        built.picker.layout(l -> l.width(PICKER).height(PICKER + PICKER_EXTRA));
        // The picker arrives with a hex field, three RGB rows and an alpha bar under the colour square.
        // The alpha bar and the RGB rows go: there is no room for a full-height picker plus four more
        // rows, and a transparent chat colour is an invisible message. The hex field stays, because a
        // typed value cannot silently fail to register the way a drag can.
        built.picker.alphaSlider.setVisible(false);
        built.picker.alphaSlider.layout(l -> l.height(0));
        List<UIElement> pickerRows = built.picker.textContainer.getChildren();
        for (int i = 1; i < pickerRows.size(); i++) {
            UIElement row = pickerRows.get(i);
            row.setVisible(false);
            row.layout(l -> l.height(0));
        }
        built.picker.setColor(0xFFFFFFFF, false);
        built.picker.setOnColorChangeListener((IntConsumer) argb -> {
            if (instance != null) instance.onColourPicked(argb);
        });

        built.colourValue = text("", MUTED, 9f, ROW);
        Button none = new Button();
        translated(built, none.text, "backutils.editor.button.none");
        none.layout(l -> l.width(50).height(14));
        none.setOnClick(e -> {
            if (instance != null) instance.clearColour();
        });
        built.colourNone = none;

        UIElement colourControls = new UIElement();
        colourControls.layout(l -> l.width(PICKER).height(ROW)
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(2));
        colourControls.addChildren(none, built.colourValue);

        left.addChildren(built.picker, colourControls);

        UIElement styles = new UIElement();
        styles.layout(l -> l.flex(1).height(SIMPLE_BLOCK_HEIGHT)
                .flexDirection(FlexDirection.COLUMN).justifyContent(AlignContent.CENTER).gapAll(GAP));
        styles.addChildren(labelled(built, built.boldToggle, "backutils.editor.label.bold"),
                labelled(built, built.italicToggle, "backutils.editor.label.italic"),
                labelled(built, built.underlineToggle, "backutils.editor.label.underline"),
                labelled(built, built.strikeToggle, "backutils.editor.label.strike"));

        built.simpleBlock = new UIElement();
        built.simpleBlock.layout(l -> l.widthPercent(100).height(SIMPLE_BLOCK_HEIGHT)
                .flexDirection(FlexDirection.ROW).gapAll(GAP));
        built.simpleBlock.addChildren(left, styles);

        built.soundSelector = new Selector<>();
        built.soundSelector.layout(l -> l.flex(1).height(14));
        built.soundSelector.setOnValueChanged(value -> {
            if (instance == null) return;
            instance.sound = "none".equals(value) ? "" : value;
            instance.refreshStatus();
        });

        // The text a displayed name is made of: {player} for the account name, or anything else, with
        // the colour and the switches around it.
        built.innerField = new RawTextField();
        built.innerField.setText(ProfileMarkup.PLAYER, false);
        built.innerField.layout(l -> l.flex(1).height(14));
        built.innerField.textFieldStyle(s ->
                s.placeholder(Component.literal(ProfileMarkup.PLAYER)));
        built.innerField.setTextResponder(value -> {
            if (instance != null) instance.refreshStatus();
        });

        // Only for an operator: the dropdown holds the palette vetted for players, which is no limit on
        // markup that can reach any sound id.
        built.soundField = new RawTextField();
        built.soundField.setText("", false);
        built.soundField.layout(l -> l.width(SOUND_FIELD_WIDTH).height(14));
        built.soundField.textFieldStyle(s ->
                s.placeholder(Component.translatable("backutils.editor.field.sound")));
        built.soundField.setTextResponder(value -> {
            if (instance == null) return;
            instance.sound = value == null ? "" : value.trim();
            instance.refreshStatus();
        });

        built.extraLabel = text(Text.of("backutils.editor.label.sound"), PLAIN, 9f, ROW);
        built.extraLabel.layout(l -> l.width(LABEL_WIDTH).height(ROW));

        built.extraRow = new UIElement();
        built.extraRow.layout(l -> l.widthPercent(100).height(ROW)
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(GAP));
        built.extraRow.addChildren(built.extraLabel, built.soundSelector, built.soundField,
                built.innerField);

        built.advancedToggle = new Toggle();
        built.advancedToggle.setOn(false, false);
        built.advancedToggle.layout(l -> l.width(20).height(12));
        built.advancedToggle.setText("", false);
        built.advancedToggle.setOnToggleChanged(value -> {
            if (instance != null) instance.onAdvancedToggled(value);
        });
        UIElement advancedRow = row(built, "backutils.editor.label.advanced_mode",
                built.advancedToggle);

        // As many labels as the longest block, so whichever block is shown has one per line, and
        // plain ones, because drawing the explanation of markup through Ember would parse it.
        built.instructions = new Label[INSTRUCTION_LINES];
        built.instructionsRow = new UIElement();
        built.instructionsRow.layout(l -> l.widthPercent(100).height(instructionHeight()));
        UIElement instructionColumn = new UIElement();
        instructionColumn.layout(l -> l.widthPercent(100).heightPercent(100)
                .flexDirection(FlexDirection.COLUMN));
        for (int i = 0; i < built.instructions.length; i++) {
            Label label = text("", MUTED, 8f, LINE);
            label.layout(l -> l.widthPercent(100).height(LINE));
            built.instructions[i] = label;
            instructionColumn.addChild(label);
        }
        // The link is drawn in render(), because a line that opens a browser needs a click handler and
        // ldlib2's labels have none. The space for it is reserved here.
        UIElement linkSpace = new UIElement();
        linkSpace.layout(l -> l.widthPercent(100).height(LINE + 6));
        instructionColumn.addChild(linkSpace);
        built.instructionsRow.addChild(instructionColumn);

        built.advancedField = new RawTextField();
        built.advancedField.setText("", false);
        built.advancedField.layout(l -> l.widthPercent(100).height(14));
        built.advancedField.textFieldStyle(s ->
                s.placeholder(Component.literal("<grad colors=#ff5555,#5555ff>{m}</grad>")));
        built.advancedField.setTextResponder(value -> {
            if (instance != null) instance.refreshStatus();
        });
        built.advancedFieldRow = new UIElement();
        built.advancedFieldRow.layout(l -> l.widthPercent(100).height(ROW));
        built.advancedFieldRow.addChild(built.advancedField);

        Label previewCaption = translated(built, "backutils.editor.label.preview",
                MUTED, 8f, LINE);
        previewCaption.layout(l -> l.widthPercent(100).height(LINE));

        built.previewRow = new UIElement();
        built.previewRow.layout(l -> l.widthPercent(100).height(PREVIEW_LINES * LINE + 4));

        built.status = text("", MUTED, 9f, ROW);
        UIElement statusRow = new UIElement();
        statusRow.layout(l -> l.widthPercent(100).height(ROW));
        statusRow.addChild(built.status);

        UIElement buttons = new UIElement();
        buttons.layout(l -> l.widthPercent(100).height(ROW)
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(GAP));
        Button save = new Button();
        translated(built, save.text, "backutils.editor.button.save");
        // Wide enough for "Сохранить", and the width AdminConfigTab's own Save button uses.
        save.layout(l -> l.width(64).height(14));
        save.setOnClick(e -> {
            if (instance != null) instance.save();
        });
        Button cancel = new Button();
        translated(built, cancel.text, "backutils.editor.button.cancel");
        cancel.layout(l -> l.width(60).height(14));
        cancel.setOnClick(e -> {
            if (instance != null) instance.onClose();
        });
        buttons.addChildren(save, cancel);

        built.panel = new UIElement();
        built.panel.style(s -> s.background(new ColorRectTexture(PANEL_BG)));
        built.panel.layout(l -> l.width(PANEL_WIDTH).height(panelHeightFor(false, true, false))
                .paddingAll(PAD).flexDirection(FlexDirection.COLUMN).gapAll(GAP));
        built.panel.addChildren(built.title, nameRow, built.simpleBlock, built.extraRow, advancedRow,
                built.instructionsRow, built.advancedFieldRow, previewCaption, built.previewRow,
                statusRow, buttons);

        // The full-screen root centres the panel and keeps it centred when the window is resized.
        built.root = new UIElement();
        built.root.layout(l -> l.flexDirection(FlexDirection.COLUMN)
                .justifyContent(AlignContent.CENTER)
                .alignItems(AlignItems.CENTER));
        built.root.addChild(built.panel);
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

    /** {@return a caption label from a key}, written again like every other caption */
    private static Label translated(Built built, String key, int colour, float size, int height) {
        Label label = text(Text.of(key), colour, size, height);
        built.captions.add(new Built.Caption(label, key));
        return label;
    }

    /**
     * Writes every remembered caption in the language the client is set to now. The language is
     * chosen on another screen, which replaces this one, so doing it here reaches every change
     * without a restart.
     */
    private static void applyTexts(Built built) {
        for (Built.Caption caption : built.captions) {
            caption.element().setText(Text.of(caption.key()), false);
        }
        // The link is not a caption, being drawn rather than held as a widget, so its text is
        // resolved here too: this is the one place that reaches every language change, and the
        // width and the component both follow from it.
        if (instance != null) instance.resolveDocsText();
    }

    private static int instructionHeight() {
        return INSTRUCTION_LINES * LINE + LINE + 6;
    }

    /** A labelled switch, with the toggle's own text cleared: it draws across the label beside it. */
    private static Toggle styleToggle(java.util.function.Consumer<Boolean> apply) {
        Toggle toggle = new Toggle();
        toggle.setOn(false, false);
        toggle.setText("", false);
        toggle.layout(l -> l.width(20).height(12));
        toggle.setOnToggleChanged(apply::accept);
        return toggle;
    }

    private static UIElement labelled(Built built, Toggle toggle, String key) {
        Label label = translated(built, key, PLAIN, 9f, ROW);
        label.layout(l -> l.width(48).height(ROW));

        UIElement holder = new UIElement();
        holder.layout(l -> l.height(ROW).flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER).gapAll(2));
        holder.addChildren(toggle, label);
        return holder;
    }

    private enum StylePart { BOLD, ITALIC, UNDERLINE, STRIKE }

    private static void setStyle(StylePart part, boolean value) {
        if (instance == null) return;
        switch (part) {
            case BOLD -> instance.bold = value;
            case ITALIC -> instance.italic = value;
            case UNDERLINE -> instance.underline = value;
            case STRIKE -> instance.strikethrough = value;
        }
        instance.refreshStatus();
    }

    private static UIElement row(Built built, String key, UIElement control) {
        Label name = translated(built, key, PLAIN, 9f, ROW);
        name.layout(l -> l.width(LABEL_WIDTH).height(ROW));

        UIElement element = new UIElement();
        element.layout(l -> l.widthPercent(100).height(ROW)
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(GAP));
        element.addChildren(name, control);
        return element;
    }

    private static Label text(String value, int colour, float size, int height) {
        Label label = new Label();
        label.setText(value, false);
        label.textStyle(t -> t.fontSize(size).textColor(colour).textShadow(false)
                .textAlignHorizontal(Horizontal.LEFT).textAlignVertical(Vertical.CENTER)
                .adaptiveWidth(true));
        label.layout(l -> l.height(height));
        return label;
    }

    // ------------------------------------------------------------------
    // Loading a profile into the form
    // ------------------------------------------------------------------

    private void load(ProfileListPayload.Row existing) {
        // A different profile, so the preview is built again whatever the key says: the two are
        // compared field by field, and identical controls around a different format would otherwise
        // be read as no change at all.
        markPreviewStale();
        editing = existing;
        colour = "";
        bold = false;
        italic = false;
        underline = false;
        strikethrough = false;
        advanced = false;
        sound = "";
        sent = false;
        paletteRevision = -1;
        // Only answers that arrive after this point belong to this sitting. A staff edit is
        // answered on its own channel, so the sitting follows that one instead.
        feedbackRevision = adminMode
                ? AdminProfileFeedbackCache.revision()
                : ProfileFeedbackCache.revision();

        // Which placeholder the controls wrap, and so which shape of format they reproduce: a chat
        // format carries {m}, a displayed name carries {player} or whatever the box holds.
        String placeholder = nameMode ? ProfileMarkup.PLAYER : ProfileMarkup.MESSAGE;

        String format = existing == null ? "" : existing.format();
        ProfileMarkup.Simple simple = existing == null
                ? null : ProfileMarkup.splitSimple(format, placeholder);
        // A simple profile is one the controls can reproduce exactly. What the splitter does not
        // recognise is a format with its own tags inside the text, which opens in advanced mode.
        if (simple != null && !nameMode && !placeholder.equals(simple.inner())) simple = null;

        applyMode();
        applyTitle(existing);

        if (existing == null) {
            built.nameField.setText("", false);
            built.advancedField.setText("", false);
            built.innerField.setText(ProfileMarkup.PLAYER, false);
        } else {
            built.nameField.setText(existing.name(), false);
            if (simple != null) {
                colour = simple.colour();
                bold = simple.bold();
                italic = simple.italic();
                underline = simple.underline();
                strikethrough = simple.strike();
                built.advancedField.setText(format, false);
                if (nameMode) built.innerField.setText(simple.inner(), false);
            } else {
                // Written by hand, or by an administrator through /profile: showing it as toggles would
                // rewrite it into something it is not.
                advanced = true;
                built.advancedField.setText(format, false);
                if (nameMode) built.innerField.setText(ProfileMarkup.PLAYER, false);
            }
            sound = existing.sound() == null ? "" : existing.sound();
        }

        applyColour();
        applyStyleToggles();
        applyAdvancedVisibility();
        applyPalette();
        refreshStatus();
    }

    /** Points the window at what it is editing, and gives a name the box its own text is written in. */
    private void applyMode() {
        built.advancedField.textFieldStyle(s -> s.placeholder(Component.literal(nameMode
                ? "<bold>{player}</bold>"
                : "<grad colors=#ff5555,#5555ff>{m}</grad>")));

        List<String> lines = instructionLines();
        for (int i = 0; i < built.instructions.length; i++) {
            built.instructions[i].setText(i < lines.size() ? lines.get(i) : "", false);
        }
        applyExtraRow();
    }

    /**
     * Shows the one control the shared row carries, and takes the other out of the tree rather than
     * merely hiding it.
     *
     * <p>The dropdown is the one that has to leave rather than be switched off: it holds a scrollable
     * list, and an element left in the tree for a box it cannot fill is laid out again on every pass
     * the library's own layout makes - the tree dirtied from inside the frame's layout, which the
     * library then reports as a layout dirty more than ten times in that frame. Taken out, it is
     * neither measured nor re-dirtied, and it keeps its own place in the row for when it comes back,
     * so the row reads as it always did.
     *
     * <p>The two plain fields are only switched when their display moves, for the same reason: every
     * style write is work the layout follows.
     */
    private void applyExtraRow() {
        boolean sound = hasSound();
        // The text is what a displayed name is made of, so it is offered wherever the controls are;
        // in advanced mode the tags say it instead, by hand.
        boolean text = nameMode && !advanced;
        if (!sound) this.sound = "";

        boolean shown = sound || text;
        built.extraLabel.setText(sound
                ? Text.of("backutils.editor.label.sound")
                : Text.of("backutils.editor.label.text"), false);
        // In the tree only while the row carries it, and back in its own place - after the caption and
        // before the fields - so nothing the row shows moves.
        if (sound != (built.soundSelector.getParent() == built.extraRow)) {
            if (sound) {
                built.extraRow.addChildAt(built.soundSelector, 1);
            } else {
                built.extraRow.removeChild(built.soundSelector);
            }
        }
        // The free-text sound is the operator's half of the row: the dropdown offers the palette, this
        // offers the rest of the game's sounds.
        setShown(built.soundField, sound && unrestricted());
        setShown(built.innerField, text);
        built.extraRow.setVisible(shown);
        built.extraRow.layout(l -> l.widthPercent(100).height(shown ? ROW : 0)
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(GAP));
    }

    /** Writes a display only when it moves, so a row put back as it already stands costs nothing. */
    private static void setShown(UIElement element, boolean display) {
        if (element.isDisplayed() != display) element.setDisplay(display);
    }

    private boolean hasSound() {
        return !nameMode;
    }

    /**
     * {@return true when the checks are the operators' permissive ones}
     *
     * <p>An operator editing somebody else's profile or their own; the server checks again on the way
     * in, and this copy answers while the value is typed.
     */
    private boolean unrestricted() {
        return adminMode || canManageNames();
    }

    private static boolean canManageNames() {
        net.minecraft.client.player.LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return false;
        net.xlebupaksa.backutils.data.ProfileOptions options =
                player.getData(net.xlebupaksa.backutils.data.ModAttachments.OPTIONS.get());
        // An operator counts, for the reason the menu's own copy of this gives: they can already rename
        // anyone through the administrator menu, so refusing them a name profile of their own is a rule
        // that only looks like one.
        return net.xlebupaksa.backutils.client.Operators.isOperator()
                || (options != null && options.canManageNames());
    }

    private static List<String> instructionLinesFor(boolean admin, boolean names) {
        if (!admin) return INSTRUCTIONS_SELF;
        return names ? INSTRUCTIONS_ADMIN_NAME : INSTRUCTIONS_ADMIN_CHAT;
    }

    private List<String> instructionLines() {
        List<String> keys = instructionLinesFor(adminMode, nameMode);
        List<String> lines = new ArrayList<>(keys.size());
        for (String key : keys) {
            lines.add(Text.of(key));
        }
        return lines;
    }

    private void applyTitle(ProfileListPayload.Row existing) {
        if (!adminMode) {
            built.title.setText(existing == null
                    ? Text.of("backutils.editor.title.new_profile")
                    : Text.of("backutils.editor.title.editing", existing.name()), false);
            return;
        }

        String kind = nameMode
                ? Text.of("backutils.editor.title.name_profile")
                : Text.of("backutils.editor.title.chat_profile");
        built.title.setText(existing == null
                ? Text.of("backutils.editor.title.new_profile_for",
                        kind.toLowerCase(Locale.ROOT), target)
                : Text.of("backutils.editor.title.editing_profile_for",
                        kind, existing.name(), target), false);
    }

    private void applyStyleToggles() {
        built.boldToggle.setOn(bold, false);
        built.italicToggle.setOn(italic, false);
        built.underlineToggle.setOn(underline, false);
        built.strikeToggle.setOn(strikethrough, false);
    }

    private void applyColour() {
        int argb = 0xFFFFFFFF;
        if (!colour.isBlank()) {
            try {
                String hex = colour.startsWith("#") ? colour.substring(1) : colour;
                argb = 0xFF000000 | Integer.parseInt(hex, 16);
            } catch (NumberFormatException ignored) {
                // A name, not a hex: the picker shows white and the label names the colour.
            }
        }
        built.picker.setColor(argb, false);
        // Recorded as well as set, or the first poll would take it for a choice just made.
        lastPickerColour = argb;
        updateColourLabel();
    }

    private void onColourPicked(int argb) {
        colour = String.format(Locale.ROOT, "#%06x", argb & 0xFFFFFF);
        updateColourLabel();
        refreshStatus();
    }

    private void clearColour() {
        colour = "";
        updateColourLabel();
        refreshStatus();
    }

    private void updateColourLabel() {
        if (built.colourValue == null) return;
        // Nothing to clear and nothing to show: the row stays empty instead of a "None" button
        // beside the word "none". Once a colour is picked the hex value appears and the button
        // that removes it comes back.
        boolean none = colour.isBlank();
        built.colourValue.setText(none ? "" : colour, false);
        if (built.colourNone != null) setShown(built.colourNone, !none);
    }

    /**
     * Fills the sound list from the palette the server sent, "none" first: a profile without a sound
     * still styles the text. A staff edit takes the palette that came with the list it is editing.
     */
    private void applyPalette() {
        // Filled only while the row carries the dropdown: filling a list nothing can open is work for a
        // widget the tree does not hold, and the list it would fill is rebuilt on every pass the
        // dropdown is measured in - see applyExtraRow.
        if (built.soundSelector.getParent() != built.extraRow) return;

        List<String> candidates = new ArrayList<>();
        candidates.add("none");
        candidates.addAll(adminMode ? AdminProfileCache.sounds() : ProfileListCache.sounds());
        built.soundSelector.setCandidates(candidates);
        built.soundSelector.setSelected(sound == null || sound.isBlank() ? "none" : sound, false);
        // The field and the dropdown say the same thing, so switching between them loses nothing.
        built.soundField.setText(sound == null ? "" : sound, false);
    }

    private void onAdvancedToggled(boolean value) {
        advanced = value;
        if (value) {
            // Seeded from the controls, so switching modes starts from what the toggles already say
            // rather than a blank field.
            ProfileMarkup.Result composed = compose();
            if (composed.ok()) built.advancedField.setText(composed.value(), false);
        }
        applyAdvancedVisibility();
        refreshStatus();
    }

    private ProfileMarkup.Result compose() {
        if (unrestricted()) {
            return ProfileMarkup.composeStaff(colour, bold, italic, underline, strikethrough,
                    currentInner(), nameMode);
        }
        return ProfileMarkup.compose(colour, bold, italic, underline, strikethrough,
                currentInner());
    }

    /** Shows one way of writing the format and hides the other; advanced mode replaces the controls. */
    private void applyAdvancedVisibility() {
        // Hidden AND collapsed: the window is sized for the mode it is in, so a hidden row that kept
        // its height would push the buttons past the bottom edge. The shared row is the exception,
        // because the dropdown it can hold cannot be measured into nothing — see applyExtraRow.
        built.simpleBlock.setVisible(!advanced);
        built.simpleBlock.layout(l -> l.widthPercent(100)
                .height(advanced ? 0 : SIMPLE_BLOCK_HEIGHT)
                .flexDirection(FlexDirection.ROW).gapAll(GAP));
        built.instructionsRow.setVisible(advanced);
        built.advancedFieldRow.setVisible(advanced);
        built.instructionsRow.layout(l -> l.widthPercent(100)
                .height(advanced ? instructionHeight() : 0));
        built.advancedFieldRow.layout(l -> l.widthPercent(100).height(advanced ? ROW : 0));
        built.advancedToggle.setOn(advanced, false);
        applyExtraRow();
        layoutPanel();
    }

    // ------------------------------------------------------------------
    // The form's contents
    // ------------------------------------------------------------------

    private String currentName() {
        return editing != null ? editing.name() : currentNewName();
    }

    private String currentNewName() {
        String text = built.nameField.getText();
        return text == null ? "" : text.trim();
    }

    /**
     * {@return the text the formatting wraps}
     *
     * <p>A chat format wraps the message, so the controls write {@code {m}}; a displayed name wraps
     * text the administrator writes.
     */
    private String currentInner() {
        if (!nameMode) return ProfileMarkup.DEFAULT_INNER;
        String text = built.innerField.getText();
        return text == null || text.isBlank() ? ProfileMarkup.PLAYER : text.trim();
    }

    private String currentAdvanced() {
        String text = built.advancedField.getText();
        return text == null ? "" : text.trim();
    }

    private ProfileMarkup.Result currentFormat() {
        if (advanced) {
            return unrestricted()
                    ? ProfileMarkup.validateStaff(currentAdvanced(), nameMode)
                    : ProfileMarkup.validate(currentAdvanced());
        }
        return compose();
    }

    /**
     * Substitutes stand-ins for the placeholders so the preview reads as what will be drawn. A name
     * preview puts the account name in place of {@code {player}}.
     */
    private String previewText() {
        ProfileMarkup.Result format = currentFormat();
        String text = format.ok() ? format.value() : (advanced ? currentAdvanced() : currentInner());
        String who = target.isBlank()
                ? Text.of("backutils.editor.preview.sample_player")
                : target;
        return text.replace(ProfileMarkup.PLAYER, who)
                .replace(ProfileMarkup.MESSAGE, Text.of("backutils.editor.preview.sample_message"));
    }

    /** True once Save was pressed: a fresh profile has no name yet, and the red "give it a name"
     * from the first frame reads as an error already made. */
    private boolean saveAttempted;

    private void refreshStatus() {
        if (built.status == null || built.nameField == null) return;

        // Every way of changing what the preview is made of is meant to come through here: a switch,
        // a colour, the box a format is typed in. A path that misses this is still covered, because
        // the preview's key is compared on every frame rather than trusted to a setter, but saying
        // it here is what keeps the two from drifting apart when a control is added.
        markPreviewStale();

        String problem = localProblem();
        if (problem != null && !(blankNameNotYetSaved())) {
            setStatus(problem, WARNING);
            return;
        }
        if (problem != null) {
            // Nameless and not yet saved: say nothing rather than shout.
            setStatus("", MUTED);
            return;
        }
        if (editing != null && !currentNewName().equals(editing.name())) {
            setStatus(Text.of("backutils.editor.status.renamed", currentNewName()), GOOD);
            return;
        }
        String rewritten = storedForm();
        setStatus(rewritten == null
                ? Text.of("backutils.editor.status.looks_good")
                : rewritten, GOOD);
    }

    private String storedForm() {
        if (!advanced) return null;
        String typed = currentAdvanced();
        ProfileMarkup.Result format = currentFormat();
        if (!format.ok() || format.value().equals(typed)) return null;
        return Text.of("backutils.editor.status.stored_as", format.value());
    }

    /** A name that is only empty: the one problem that is not a mistake until Save is pressed. */
    private boolean blankNameNotYetSaved() {
        return !saveAttempted && currentNewName().isBlank();
    }

    private String localProblem() {
        ProfileMarkup.Result name = ProfileMarkup.validateName(currentNewName());
        if (!name.ok()) return name.error();

        ProfileMarkup.Result format = currentFormat();
        if (!format.ok()) return format.error();

        if (!hasSound()) return null;
        return unrestricted()
                ? ProfileSound.checkStaff(sound)
                : ProfileSound.check(sound, ProfileListCache.sounds());
    }

    private void setStatus(String message, int colour) {
        built.status.setText(fit(message), false);
        built.status.textStyle(t -> t.fontSize(9f).textColor(colour).textShadow(false)
                .textAlignVertical(Vertical.CENTER).adaptiveWidth(true));
    }

    private String fit(String text) {
        if (text == null || text.isEmpty()) return "";
        int available = Math.round(built.panel.getSizeWidth()) - PAD * 2;
        if (available <= 0) available = PANEL_WIDTH - PAD * 2;

        Font font = Minecraft.getInstance().font;
        if (font.width(text) <= available) return text;

        String suffix = "...";
        int room = Math.max(0, available - font.width(suffix));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (font.width(out.toString() + c) > room) break;
            out.append(c);
        }
        return out + suffix;
    }

    // ------------------------------------------------------------------
    // Sending
    // ------------------------------------------------------------------

    private void save() {
        if (sent) return;
        saveAttempted = true;

        String problem = localProblem();
        if (problem != null) {
            setStatus(problem, WARNING);
            return;
        }

        int flags = (bold ? ProfileEditPayload.FLAG_BOLD : 0)
                | (italic ? ProfileEditPayload.FLAG_ITALIC : 0)
                | (underline ? ProfileEditPayload.FLAG_UNDERLINE : 0)
                | (strikethrough ? ProfileEditPayload.FLAG_STRIKE : 0)
                | (advanced ? ProfileEditPayload.FLAG_ADVANCED : 0);

        String inner = advanced ? currentAdvanced() : currentInner();
        String name = currentName();
        String newName = currentNewName();

        sent = true;
        setStatus(Text.of("backutils.editor.status.saving"), MUTED);

        if (adminMode) {
            // A different payload, not a flag on the player's own: that one carries no target, which is
            // what makes it safe for everyone to send, while this one names the player and the server
            // refuses it below staff permission.
            AdminProfileNetwork.send(editing == null
                    ? AdminProfileEditPayload.create(nameMode, target, newName, colour, flags,
                            inner, sound)
                    : AdminProfileEditPayload.update(nameMode, target, name, newName, colour, flags,
                            inner, sound));
            return;
        }

        ProfileNetwork.send(editing == null
                ? ProfileEditPayload.create(newName, colour, flags, inner, sound)
                : ProfileEditPayload.update(name, newName, colour, flags, inner, sound));
    }

    /**
     * Reads the server's answer on the client tick: switching screens mid-render leaves the frame half
     * drawn.
     */
    @Override
    public void tick() {
        LiteralDrawing.begin();
        try {
            super.tick();
        } finally {
            LiteralDrawing.end();
        }
        pollColour();
        pollPalette();
        checkFeedback();
    }

    /** Picks up a palette that arrived after the window opened. */
    private void pollPalette() {
        if (!adminMode || !hasSound()) return;
        int revision = AdminProfileCache.profilesRevision();
        if (revision == paletteRevision) return;
        paletteRevision = revision;
        applyPalette();
    }

    /**
     * Picks up a colour chosen in the picker, read from the widget every tick rather than trusted to
     * its change callback: a colour that fails to arrive there would never be recorded.
     */
    private void pollColour() {
        if (built.picker == null) return;
        int argb = built.picker.getColor();
        if (argb == lastPickerColour) return;
        lastPickerColour = argb;
        onColourPicked(argb);
    }

    /**
     * Reads the answer on the channel for the kind of edit this window was opened in, so a background
     * edit cannot close a window waiting for something else.
     */
    private void checkFeedback() {
        if (adminMode) {
            checkAdminFeedback();
            return;
        }

        if (ProfileFeedbackCache.revision() == feedbackRevision) return;
        feedbackRevision = ProfileFeedbackCache.revision();

        boolean ok = ProfileFeedbackCache.ok();
        if (ok && sent) {
            // Back to the list, which the server has already re-sent with this change in it.
            sent = false;
            BackUtilsMenuScreen.open();
            return;
        }
        if (!ok) {
            sent = false;
            setStatus(ProfileFeedbackCache.message(), WARNING);
        }
    }

    /**
     * The same for a staff edit, read only when the answer is about <i>this</i> profile; the revision
     * is left untouched otherwise, so an answer about somebody else's is not lost.
     */
    private void checkAdminFeedback() {
        if (AdminProfileFeedbackCache.revision() == feedbackRevision) return;
        if (!AdminProfileFeedbackCache.about(nameMode, target)) return;

        feedbackRevision = AdminProfileFeedbackCache.revision();
        if (AdminProfileFeedbackCache.ok()) {
            if (sent) {
                sent = false;
                // Back to the menu it came from, which re-reads both lists from the server: the counts
                // beside a name changed too.
                if (returnToAdmin) {
                    BackUtilsAdminScreen.open();
                } else {
                    BackUtilsMenuScreen.open();
                }
            }
            return;
        }
        sent = false;
        setStatus(AdminProfileFeedbackCache.message(), WARNING);
    }

    // ------------------------------------------------------------------
    // Screen
    // ------------------------------------------------------------------

    private void layoutPanel() {
        int panelWidth = Math.min(PANEL_WIDTH, Math.max(200, this.width - 20));
        int wanted = panelHeightFor(advanced, hasSound(), nameMode && !advanced);
        int panelHeight = Math.min(wanted, Math.max(120, this.height - 20));

        built.root.layout(l -> l.width(this.width).height(this.height)
                .flexDirection(FlexDirection.COLUMN)
                .justifyContent(AlignContent.CENTER)
                .alignItems(AlignItems.CENTER));
        built.panel.layout(l -> l.width(panelWidth).height(panelHeight).paddingAll(PAD)
                .flexDirection(FlexDirection.COLUMN).gapAll(GAP));
    }

    /** {@return the window's height in a mode, as the sum of the rows it shows} */
    private static int panelHeightFor(boolean advanced, boolean sound, boolean text) {
        int rows = (LINE + 4)                                  // title
                + ROW                                          // profile name
                + (advanced ? 0 : SIMPLE_BLOCK_HEIGHT)         // the controls
                + (sound || text ? ROW : 0)                    // sound, or the name's text
                + ROW                                          // advanced mode
                + (advanced ? instructionHeight() : 0)         // instructions
                + (advanced ? ROW : 0)                         // the raw format
                + LINE                                         // Preview caption
                + (PREVIEW_LINES * LINE + 4)                   // the preview
                + ROW                                          // status
                + ROW;                                         // the buttons
        return PAD * 2 + rows + GAP * 10;
    }

    @Override
    public void init() {
        clampCanvas();
        // The tree is built once and kept, so the captions resolved as it was built are written
        // again here: without that they would hold the language the window was first opened in.
        applyTexts(built);
        // The title is one of several keys rather than one fixed caption, so it is resolved the way
        // loading the profile resolves it.
        applyTitle(editing);

        // Rebuilt on every open: the caption labels are captions, but the sample the preview
        // substitutes and the link's text are strings resolved once each, and the language is chosen
        // on a screen that replaces this one.
        markPreviewStale();
        resolveDocsText();

        layoutPanel();

        // Text measurement and rendering both have to see the raw string, or the caret and the text
        // disagree about how long the format is.
        LiteralDrawing.begin();
        try {
            built.ui.setScreenAndInit(this);
        } finally {
            LiteralDrawing.end();
        }

        addRenderableWidget(built.ui.getWidget());
        super.init();
        setFocused(built.ui.getWidget());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int alpha = (int) Math.round(Math.max(0.0D, Math.min(1.0D,
                BackUtilsClientConfig.getMenuBackgroundOpacity())) * 255.0D);
        graphics.fill(0, 0, this.width, this.height, (alpha << 24) | 0x00101016);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // The widget tree is drawn with markup parsing off, so a format being typed is visible as the
        // characters it is made of. Below it the preview and the link are markup on purpose.
        LiteralDrawing.begin();
        try {
            super.render(graphics, mouseX, mouseY, partialTick);
        } finally {
            LiteralDrawing.end();
        }

        drawInCanvas(graphics, () -> {
            drawPreview(graphics);
            drawDocsLink(graphics, Math.round(mouseX / uiScale()), Math.round(mouseY / uiScale()));
        });
    }

    private void drawPreview(GuiGraphics graphics) {
        Font font = Minecraft.getInstance().font;
        int x = Math.round(built.previewRow.getPositionX());
        int y = Math.round(built.previewRow.getPositionY());
        int width = Math.round(built.previewRow.getSizeWidth());

        rebuildPreviewIfStale(font, Math.max(40, width));
        for (int i = 0; i < previewRows.size(); i++) {
            // The chat draws each of its own rows with this call, on the rows the same splitter made
            // of the same string: see rebuildPreviewIfStale.
            graphics.drawString(font, previewRows.get(i).row(), x, y + i * LINE, PLAIN, false);
        }
    }

    /**
     * Rebuilds the preview's rows - the rows the chat line itself is drawn on - when anything the
     * preview is made of has changed.
     *
     * <p>The key is every input {@link #previewText} and {@link #currentFormat} read, in one record:
     * the format is only composed and validated when one of them differs, and the rows only then
     * either. Everything is compared rather than the fields marked dirty as they are written, because
     * a setter that forgot to do it would leave a stale preview on screen, which is a worse fault than
     * the work this saves - and because the comparison is what the banner beside the log already does.
     *
     * <h2>Why the rows are the chat's own</h2>
     * The line a player sees is <b>one literal</b> - the format with the message in it and its written
     * breaks made real - which Ember parses in one piece and vanilla's splitter then cuts into rows.
     * That is what happens here: {@link #previewBody} builds the literal the way
     * {@code ChatHandler.composeMessage} builds it, {@link Font#split} cuts it, and every row is drawn
     * with the call the chat draws its rows with. Rows built one literal at a time by this window
     * answered differently for a row holding nothing but tags: parsed on its own such a row has no text
     * to format, Ember gives up on the markup and draws the characters of the tags themselves, where
     * the chat's parse of the whole line spent those tags and draws nothing on that row. Nothing here
     * decides which rows draw markup; the parse of the line decides, exactly as it does in chat.
     *
     * <p>A line is more than its format, and what is not the format is not shown. The name and the
     * separator the server puts in front of the message are not part of one, so they are absent; the
     * typewriter the chat wraps a line in when its profile has a sound is not added, so a profile types
     * itself out in chat and does not here; {@code {m}} and {@code {player}} stand as the localised
     * sample; only {@link #PREVIEW_LINES} rows are drawn; and an operator's format without {@code {m}}
     * is shown as written, where the chat appends the message to it - which {@code ProfileMarkup} names
     * at the check that allows that. The width is this window's and not the chat's, so a row too wide
     * for the panel is cut where the panel ends; a <em>written</em> break is a break in both, and that
     * row count is what the preview mirrors.
     *
     * <p>The rows are kept, not rebuilt: the same sequences are drawn on every frame, which is what
     * lets the state behind an effect outlive one. Ember hangs its effects off what its parse of a
     * literal produced - an id per {@code LiteralContents}, animation tracks keyed on the literal's own
     * text - so a literal rebuilt every frame is a rainbow or a typewriter that starts again every
     * frame. That parse happens once, here, when the rows are built - see {@link DrawnRows}.
     */
    private void rebuildPreviewIfStale(Font font, int width) {
        PreviewKey key = previewKey();
        // The width is compared the way the banner compares the space it wraps into: a window made
        // wider or narrower wraps the same text differently, and this row is sized from the panel.
        // The font is compared with it, because the wrap is the answer to a measurement.
        if (previewKey != null && previewKey.equals(key) && previewWidth == width
                && previewFont == font) {
            return;
        }

        previewRows.clear();
        List<FormattedCharSequence> rows = font.split(Component.literal(previewBody()), width);
        // The preview is two lines: only the rows that are drawn are kept, so the rest are neither
        // held nor drawn.
        for (int i = 0; i < Math.min(PREVIEW_LINES, rows.size()); i++) {
            previewRows.add(new PreviewRow(rows.get(i)));
        }
        previewKey = key;
        previewWidth = width;
        previewFont = font;
    }

    /**
     * {@return the literal the chat line is drawn from}, the format with the sample text in it and
     * every written break made real.
     *
     * <p>A written {@code \n} is a real break in a chat profile's text, because {@code ChatHandler}
     * makes it one on the server before the line is sent and the chat display draws the rows vanilla's
     * splitter makes of it. A displayed name is drawn on one row wherever the game draws it - above the
     * player, in the tab list - so a break written in one is not a break, and making it one here would
     * draw a row the game never draws.
     */
    private String previewBody() {
        String text = previewText();
        return nameMode ? text : MarkupWrap.withLineBreaks(text);
    }

    /** {@return everything {@link #previewText} is made of, so a change to any of it is visible} */
    private PreviewKey previewKey() {
        return new PreviewKey(advanced, nameMode, target, colour, bold, italic, underline,
                strikethrough, built.innerField.getText(), built.advancedField.getText(),
                unrestricted(), Text.of("backutils.editor.preview.sample_player"),
                Text.of("backutils.editor.preview.sample_message"));
    }

    /**
     * Throws the built preview away, so the next frame builds it again.
     *
     * <p>Called wherever a window forgets what it was showing: a profile loaded, a control worked, a
     * format typed. The key is what is dropped rather than the rows, because {@code render} puts the
     * frame together before the preview is drawn: clearing the rows would draw an empty preview for
     * that frame, where dropping the key rebuilds them in the same one.
     */
    private void markPreviewStale() {
        previewKey = null;
    }

    private void drawDocsLink(GuiGraphics graphics, int mouseX, int mouseY) {
        if (!advanced) {
            linkWidth = 0;
            return;
        }

        Font font = Minecraft.getInstance().font;
        int x = Math.round(built.instructionsRow.getPositionX());
        int y = Math.round(built.instructionsRow.getPositionY()) + INSTRUCTION_LINES * LINE + 2;

        boolean hovered = mouseX >= x && mouseX < x + docsTextWidth
                && mouseY >= y && mouseY < y + LINE;
        // The one thing that changes how the link is drawn is whether the pointer is on it, so the
        // component is built when that flips rather than sixty times a second.
        if (docsLink == null || hovered != docsHovered) {
            docsHovered = hovered;
            docsLink = Component.translatable("backutils.editor.label.docs_link").withStyle(style -> style
                    .withColor(hovered ? ChatFormatting.WHITE : ChatFormatting.AQUA)
                    .withUnderlined(true));
        }
        graphics.drawString(font, docsLink, x, y, PLAIN, false);

        linkX = x;
        linkY = y;
        linkWidth = docsTextWidth;
        linkHeight = LINE;
    }

    /**
     * Resolves the link's flat text and how wide it is drawn, at every open rather than every frame,
     * and drops the component built from that text so the next frame builds one in the language now
     * in force. Both were resolved twice a frame before: the text is a translation lookup and the
     * width walks every glyph of it.
     */
    private void resolveDocsText() {
        if (built.instructionsRow == null) return;
        docsText = Text.of("backutils.editor.label.docs_link");
        docsTextWidth = Minecraft.getInstance().font.width(docsText);
        docsLink = null;
    }


    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return virtualMouseClicked(mouseX / uiScale(), mouseY / uiScale(), button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return virtualMouseReleased(mouseX / uiScale(), mouseY / uiScale(), button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return virtualMouseScrolled(mouseX / uiScale(), mouseY / uiScale(), scrollX, scrollY);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        virtualMouseMoved(mouseX / uiScale(), mouseY / uiScale());
    }

    private boolean virtualMouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && linkWidth > 0
                && mouseX >= linkX && mouseX < linkX + linkWidth
                && mouseY >= linkY && mouseY < linkY + linkHeight) {
            // Vanilla's own handling, so the browser prompt and the "always allow" behaviour are the
            // ones the player already knows from chat links.
            handleComponentClicked(Style.EMPTY
                    .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, DOCS_URL))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                            Component.translatable("backutils.editor.tooltip.docs_link"))));
            return true;
        }

        LiteralDrawing.begin();
        try {
            return screenMouseClicked(mouseX, mouseY, button);
        } finally {
            LiteralDrawing.end();
        }
    }

    private boolean virtualMouseReleased(double mouseX, double mouseY, int button) {
        LiteralDrawing.begin();
        try {
            return screenMouseReleased(mouseX, mouseY, button);
        } finally {
            LiteralDrawing.end();
        }
    }

    private boolean virtualMouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        LiteralDrawing.begin();
        try {
            return screenMouseScrolled(mouseX, mouseY, scrollX, scrollY);
        } finally {
            LiteralDrawing.end();
        }
    }

    private void virtualMouseMoved(double mouseX, double mouseY) {
        LiteralDrawing.begin();
        try {
            screenMouseMoved(mouseX, mouseY);
        } finally {
            LiteralDrawing.end();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        LiteralDrawing.begin();
        try {
            return super.keyPressed(keyCode, scanCode, modifiers);
        } finally {
            LiteralDrawing.end();
        }
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        LiteralDrawing.begin();
        try {
            return super.charTyped(codePoint, modifiers);
        } finally {
            LiteralDrawing.end();
        }
    }

    @Override
    public void onClose() {
        // Closing goes back to the list the window was opened from rather than leaving the player in
        // the world: this window is a step in a menu, not a screen of its own.
        sent = false;
        if (adminMode && returnToAdmin) {
            BackUtilsAdminScreen.open();
            return;
        }
        BackUtilsMenuScreen.open();
    }
}
