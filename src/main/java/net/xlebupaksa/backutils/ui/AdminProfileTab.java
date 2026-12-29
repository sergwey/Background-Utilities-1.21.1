package net.xlebupaksa.backutils.ui;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollDisplay;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollerMode;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.math.Rect;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.xlebupaksa.backutils.data.MarkupUtil;
import net.xlebupaksa.backutils.data.MarkupWrap;
import net.xlebupaksa.backutils.data.ProfileOptions;
import net.xlebupaksa.backutils.network.AdminPlayerListPayload;
import net.xlebupaksa.backutils.network.AdminProfileCache;
import net.xlebupaksa.backutils.network.AdminProfileEditPayload;
import net.xlebupaksa.backutils.network.AdminProfileFeedbackCache;
import net.xlebupaksa.backutils.network.AdminProfileNetwork;
import net.xlebupaksa.backutils.network.ProfileListPayload;
import net.xlebupaksa.backutils.profile.ProfileMarkup;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One half of the background menu's profile tab: either the chat profiles or the name profiles. */
@OnlyIn(Dist.CLIENT)
public final class AdminProfileTab {

    private static final int ROW_IDLE = 0x44101016;
    private static final int ROW_HOVER = 0x883A4658;
    private static final int ROW_IN_USE = 0x664E7FB8;
    private static final int MUTED = 0xFF9AA3B2;
    private static final int PLAIN = 0xFFE2E8F0;
    private static final int WARNING = 0xFFFF8080;
    private static final int GOOD = 0xFF8FD98F;

    private static final int LINE_STEP = 10;
    /** The height of the strip with Back, the scope and New profile on it. */
    private static final int BAR_HEIGHT = 16;
    /**
     * Widths that hold the Russian captions: {@code "< Назад"} and {@code "Новый профиль"} are
     * wider than {@code "< Back"} and {@code "New profile"} at the same font size.
     */
    private static final int BACK_WIDTH = 50;
    private static final int CREATE_WIDTH = 88;
    /** One player's line, inside its own padded row. */
    private static final int PLAYER_ROW_HEIGHT = 14;
    private static final int FILTER_HEIGHT = 14;
    private static final int STATUS_HEIGHT = 10;
    private static final int GAP = 4;

    private static final long DOUBLE_CLICK_NANOS = 400_000_000L;
    private static final long DELETE_CONFIRM_NANOS = 5_000_000_000L;

    /** What {@code {m}} and {@code {player}} are replaced with in a preview line. */
    private static String messageSample() {
        return Text.of("backutils.profiles.message.sample");
    }

    /** A profile row: what it says, its Delete button, and whether it is the one in use. */
    private static final class ProfileRow {
        final UIElement element;
        final ProfileListPayload.Row data;
        final Button deleteButton;

        ProfileRow(UIElement element, ProfileListPayload.Row data, Button deleteButton) {
            this.element = element;
            this.data = data;
            this.deleteButton = deleteButton;
        }
    }

    /**
     * One profile row's preview: the rows the chat line itself is drawn on, drawn the way the chat draws
     * them.
     *
     * <p>A preview built as one literal per row answers differently from the chat line for a row holding
     * nothing but tags: parsed on its own such a row has no text to format, so Ember gives up on the markup
     * and draws the characters of the tags, where the chat's parse of the whole line spends them. The rows
     * here are the ones vanilla's own splitter made of the chat's body — see {@link #previewRows} — and each
     * is drawn with the call the chat draws a row with, so the two cannot come to disagree about a profile.
     * The rows are kept, not rebuilt: the sequences drawn this frame are the ones drawn on the next.
     */
    private static final class PreviewLabel extends UIElement {

        private final List<FormattedCharSequence> rows;

        PreviewLabel(List<FormattedCharSequence> rows) {
            this.rows = rows;
        }

        /** {@return the height needed to show every row}, which the row around it is sized from */
        int contentHeight() {
            return Math.max(LINE_STEP, rows.size() * LINE_STEP);
        }

        @Override
        public void drawContents(GUIContext guiContext) {
            Font font = Minecraft.getInstance().font;
            float x = getPositionX();
            float y = getPositionY();
            // Same reason as MarkupLabel's: a row scrolled out of the viewport still costs a draw
            // call every frame unless the viewport's own scissor is asked first.
            Rect clip = guiContext.scissorStack.isEmpty() ? null : guiContext.scissorStack.top();
            if (clip != null && (y + contentHeight() <= clip.up || y >= clip.down)) return;

            for (int i = 0; i < rows.size(); i++) {
                float lineY = y + i * LINE_STEP;
                if (clip != null && (lineY + LINE_STEP <= clip.up || lineY >= clip.down)) continue;
                // The call the chat draws each of its own rows with, on the rows the same splitter made.
                guiContext.graphics.drawString(font, rows.get(i),
                        Math.round(x), Math.round(lineY), PLAIN, true);
            }
        }
    }

    /** True for the Names half, false for Chat. */
    private final boolean names;

    /** The player this panel is fixed to, or "" when it browses every player. */
    private String fixedTarget = "";

    /** Whether the strip with Back, the scope and Create is drawn; a window may show those itself. */
    private boolean barShown = true;
    /** Whether a blank "+" row is drawn after the profiles, and what starting the editor means here. */
    private boolean createRow;
    private Runnable createAction;
    /** The last player-and-count line written, for a window that shows it in a corner of its own. */
    private String scopeValue = "";

    /** Which menu opened the editor on these profiles, and therefore where closing it goes. */
    private final boolean forAdmin;

    private final UIElement root = new UIElement();
    private final UIElement bar = new UIElement();
    private final Button back = new Button();
    private final Label scope = new Label();
    private final Button create = new Button();
    private final TextField filter = new RawTextField();
    private final ScrollerView list = new ScrollerView();
    private final Label status = new Label();

    /** The player whose profiles are showing, or "" while the player list is. */
    private String player = "";
    /** The player a profiles request is outstanding for, so it is asked for once. */
    private String requested = "";
    /** Every row currently drawn, for the background repaint. */
    private final List<UIElement> rowElements = new ArrayList<>();
    /** The profile rows, which are the ones that can be tinted as in use. */
    private final List<ProfileRow> profileRows = new ArrayList<>();

    private int builtPlayersRevision = -1;
    private int builtProfilesRevision = -1;
    private int builtFeedbackRevision = -1;

    /** The row whose Delete button is armed, or "" when none is. */
    private String armed = "";
    private long armedAt;
    /** The profile last clicked, for the double-click shortcut. */
    private String lastClick = "";
    private long lastClickAt;

    /** The width the list is drawn at, which is what the rows wrap to. */
    private int listWidth = 200;

    /** A panel that browses every player, for the background menu. */
    public AdminProfileTab(boolean names) {
        this.names = names;
        this.forAdmin = true;
        build();
    }

    /** Points a fixed panel at a player, on every open: the panel is reused and the target changes. */
    public void setTarget(String target) {
        String wanted = target == null ? "" : target;
        if (wanted.equals(fixedTarget) && !wanted.isEmpty()) return;

        fixedTarget = wanted;
        player = wanted;
        requested = "";
        armed = "";
        builtProfilesRevision = -1;
        filter.setText("", false);
        applyScope();
        if (player.isEmpty()) rebuildPlayers(); else rebuildCurrent();
    }

    /**
     * Hides the strip with Back, the scope line and Create.
     *
     * <p>For a window that draws those elsewhere: the menu shows the player and the count in its own
     * corner, and a second copy on the panel's first line would be the same fact twice.
     */
    public void setBarShown(boolean shown) {
        barShown = shown;
        if (shown) {
            if (!root.hasChild(bar)) root.addChildAt(bar, 0);
            bar.setDisplay(true);
        } else {
            // Taken out of the tree rather than only hidden: a line the window draws elsewhere must
            // not stay in the layout as an empty gap, or be drawn a second time beside its copy.
            root.removeChild(bar);
        }
    }

    /** {@return the player-and-count line this panel would show}, for a window that shows it itself */
    public String scopeText() {
        return scopeValue;
    }

    /**
     * Shows a blank row with a "+" after the profiles in the list.
     *
     * <p>The action belongs to the calling window: where the editor returns to is the window's
     * business, and this panel is also used inside the administrator's menu, which returns elsewhere.
     */
    public void setCreateRow(boolean shown, Runnable action) {
        createRow = shown;
        createAction = action;
        if (!player.isEmpty()) rebuildCurrent();
    }

    /**
     * Writes this panel's own captions again in the language the client is set to now. The menu
     * that holds one is built once and kept, so a caption flattened as it was built would hold
     * whichever language was in force then for the rest of the session.
     */
    public void relabel() {
        back.setText(Text.of("backutils.profiles.back"), false);
        create.setText(Text.of("backutils.profiles.new.profile"), false);
        // The filter's hint and the scope line are keys as well, and both are written there.
        applyScope();
    }

    // ------------------------------------------------------------------
    // Building
    // ------------------------------------------------------------------

    private void build() {
        back.setText(Text.of("backutils.profiles.back"), false);
        back.layout(l -> l.width(BACK_WIDTH).height(14));
        back.setOnClick(e -> showPlayers());

        scope.setText("", false);
        scope.textStyle(t -> t.fontSize(9f).textColor(MUTED).textShadow(false)
                .textAlignVertical(Vertical.CENTER).adaptiveWidth(true));
        scope.layout(l -> l.flex(1).height(BAR_HEIGHT));

        create.setText(Text.of("backutils.profiles.new.profile"), false);
        create.layout(l -> l.width(CREATE_WIDTH).height(14));
        create.setOnClick(e -> create());

        bar.layout(l -> l.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER)
                .gapAll(GAP));
        bar.addChildren(back, scope, create);

        filter.setText("");
        filter.layout(l -> l.height(FILTER_HEIGHT));
        filter.setTextResponder(text -> rebuildCurrent());

        list.scrollerStyle(s -> s
                .mode(ScrollerMode.VERTICAL)
                .verticalScrollDisplay(ScrollDisplay.ALWAYS)
                .horizontalScrollDisplay(ScrollDisplay.NEVER)
                .adaptiveWidth(false)
                .adaptiveHeight(false));
        list.viewContainer(v -> v.getLayout().gapAll(1));

        status.setText("", false);
        status.textStyle(t -> t.fontSize(9f).textColor(MUTED).textShadow(false)
                .textAlignVertical(Vertical.CENTER).adaptiveWidth(true));

        root.layout(l -> l.flexDirection(FlexDirection.COLUMN).gapAll(GAP));
        root.addChildren(bar, filter, list, status);

        // The panel opens on the player list, so the open-player controls start hidden rather than drawn.
        applyScope();
    }

    /** {@return the element to mount as this tab's content} */
    public UIElement root() {
        return root;
    }

    /** Sizes everything to the room the tab content has. */
    public void layout(int width, int height) {
        int w = Math.max(80, width);
        int h = Math.max(60, height);
        listWidth = w;

        // The list takes what is left: the other strips are fixed line counts and this one scrolls.
        // A hidden bar gives its line and its gap back to the list rather than leaving a hole.
        int barHeight = barShown ? BAR_HEIGHT : 0;
        int gaps = barShown ? 3 : 2;
        int listHeight = Math.max(20, h - barHeight - FILTER_HEIGHT - STATUS_HEIGHT - GAP * gaps);

        root.layout(l -> l.width(w).height(h).flexDirection(FlexDirection.COLUMN).gapAll(GAP));
        bar.layout(l -> l.width(w).height(BAR_HEIGHT).flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER).gapAll(GAP));
        filter.layout(l -> l.width(w).height(FILTER_HEIGHT));
        list.layout(l -> l.width(w).height(listHeight));
        status.layout(l -> l.width(w).height(STATUS_HEIGHT));
    }

    // ------------------------------------------------------------------
    // Following the server
    // ------------------------------------------------------------------

    /** Brings the panel up to date with the server, rebuilding only when a revision changed. */
    public void sync() {
        if (player.isEmpty()) {
            if (AdminProfileCache.playersRevision() != builtPlayersRevision) rebuildPlayers();
        } else if (AdminProfileCache.holds(names, player)) {
            requested = "";
            if (AdminProfileCache.profilesRevision() != builtProfilesRevision) rebuildProfiles();
        } else {
            // The rebuild follows the revision the reply sets.
            ask();
        }
        showFeedback();
    }

    /** Asks for the open player's profiles, unless they are already on their way. */
    private void ask() {
        if (player.equals(requested)) return;
        requested = player;
        AdminProfileNetwork.requestProfiles(names, player);
    }

    // ------------------------------------------------------------------
    // Walking between the two scopes
    // ------------------------------------------------------------------

    /** Opens a player: their profiles replace the player list. */
    private void showProfiles(String target) {
        player = target;
        requested = "";
        armed = "";
        filter.setText("", false);
        // Rebuilt from whatever is held, even when that is nothing yet.
        builtProfilesRevision = -1;
        applyScope();
        ask();
        rebuildCurrent();
    }

    /** Goes back to the player list. */
    private void showPlayers() {
        player = "";
        requested = "";
        armed = "";
        filter.setText("", false);
        applyScope();
        rebuildPlayers();
    }

    /** Shows or hides the controls that only make sense once a player is open. */
    private void applyScope() {
        boolean inside = !player.isEmpty();
        // A fixed panel has nobody to go back to and no player to choose, so Back and Create are
        // hidden: they are the browsing it does not do.
        boolean browsing = fixedTarget.isEmpty();
        boolean showBack = inside && browsing;
        boolean showCreate = inside && browsing;

        bar.setDisplay(barShown);
        back.setVisible(showBack);
        back.layout(l -> l.width(showBack ? BACK_WIDTH : 0).height(14));
        create.setVisible(showCreate);
        create.layout(l -> l.width(showCreate ? CREATE_WIDTH : 0).height(14));
        // A hidden button still leaves its gap: with both hidden, the strip's only child is the scope
        // line, and it has to start where the other tabs' first line starts.
        bar.layout(l -> l.gapAll(showBack || showCreate ? GAP : 0));
        filter.textFieldStyle(s -> s.placeholder(Component.translatable(
                inside ? "backutils.profiles.search.profiles"
                        : "backutils.profiles.search.players")));
        setScopeText();
    }

    private void setScopeText() {
        if (player.isEmpty()) {
            int count = AdminProfileCache.players(names).size();
            scopeValue = Text.of(count == 1 ? "backutils.profiles.player.count"
                    : "backutils.profiles.player.count.plural", count);
            scope.setText(scopeValue, false);
            return;
        }
        if (!AdminProfileCache.holds(names, player)) {
            // Nothing about this player's profiles is known yet. A fixed panel is under a header that
            // already says who, so it has nothing to add until the count arrives.
            scopeValue = fixedTarget.isEmpty() ? player : "";
            scope.setText(scopeValue, false);
            return;
        }
        // The default entry is listed too (see rebuildProfiles): a "no profiles" line under a list
        // that shows one profile is a contradiction.
        int count = AdminProfileCache.profiles().size() + 1;
        String countText = Text.of(count == 1 ? "backutils.profiles.profile.count"
                : "backutils.profiles.profile.count.plural", count);
        // A fixed panel sits under a header that already names the player, so the name is not
        // repeated here: that is the duplicate the opening player's header used to show twice.
        scopeValue = fixedTarget.isEmpty() ? player + "  -  " + countText : countText;
        scope.setText(scopeValue, false);
    }

    // ------------------------------------------------------------------
    // The lists
    // ------------------------------------------------------------------

    private void rebuildCurrent() {
        if (player.isEmpty()) rebuildPlayers(); else rebuildProfiles();
    }

    private void rebuildPlayers() {
        builtPlayersRevision = AdminProfileCache.playersRevision();
        clearRows();
        setScopeText();

        String needle = filterText();
        List<AdminPlayerListPayload.Player> all = AdminProfileCache.players(names);
        if (all.isEmpty()) {
            list.addScrollViewChild(muted(Text.of("backutils.profiles.no.players.yet")));
            return;
        }

        int shown = 0;
        for (AdminPlayerListPayload.Player entry : all) {
            if (!needle.isEmpty()
                    && !entry.name().toLowerCase(Locale.ROOT).contains(needle)) continue;
            list.addScrollViewChild(buildPlayerRow(entry));
            shown++;
        }
        if (shown == 0) {
            list.addScrollViewChild(muted(Text.of("backutils.profiles.no.player.match")));
        }
    }

    private void rebuildProfiles() {
        clearRows();
        if (!AdminProfileCache.holds(names, player)) {
            // Either the request is out or it was refused: better to say so than to show stale data.
            list.addScrollViewChild(muted(Text.of("backutils.profiles.loading")));
            setScopeText();
            return;
        }
        builtProfilesRevision = AdminProfileCache.profilesRevision();

        List<ProfileListPayload.Row> all = new ArrayList<>();
        // default is listed although it is the absence of a profile: it is still a choice to offer.
        all.add(new ProfileListPayload.Row(ProfileOptions.DEFAULT_PROFILE, placeholder(), "",
                AdminProfileCache.profiles().stream()
                        .noneMatch(ProfileListPayload.Row::active)));
        all.addAll(AdminProfileCache.profiles());

        String needle = filterText();
        int shown = 0;
        for (ProfileListPayload.Row row : all) {
            if (!needle.isEmpty() && !matches(row, needle)) continue;
            list.addScrollViewChild(buildProfileRow(row));
            shown++;
        }
        if (shown == 0) {
            list.addScrollViewChild(muted(Text.of("backutils.profiles.no.profile.match")));
        }
        if (createRow) list.addScrollViewChild(buildCreateRow());
        setScopeText();
    }

    /** {@return the blank entry at the end of the list, whose only content is the "+" to make one} */
    private UIElement buildCreateRow() {
        Button add = new Button();
        add.setText("+", false);
        add.layout(l -> l.width(16).height(12));
        add.setOnClick(e -> {
            if (createAction != null) createAction.run(); else create();
        });

        UIElement row = new UIElement();
        row.layout(l -> l.widthPercent(100).height(16).paddingAll(2)
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER));
        row.addChild(add);
        return row;
    }

    private void clearRows() {
        list.clearAllScrollViewChildren();
        rowElements.clear();
        profileRows.clear();
        // The armed confirmation's button is gone, so the next Delete asks again instead.
        armed = "";
    }

    /** {@return true when this profile answers the filter, by name or by what it draws} */
    private boolean matches(ProfileListPayload.Row row, String needle) {
        if (row.name().toLowerCase(Locale.ROOT).contains(needle)) return true;
        String preview = MarkupUtil.strip(previewOf(row)).toLowerCase(Locale.ROOT);
        return preview.contains(needle);
    }

    /** {@return the placeholder a preview substitutes, which is what this kind of profile wraps} */
    private String placeholder() {
        return names ? ProfileMarkup.PLAYER : ProfileMarkup.MESSAGE;
    }

    /** {@return the profile's text with the placeholders filled in, as the preview shows it} */
    private String previewOf(ProfileListPayload.Row row) {
        String sample = names && !player.isEmpty() ? player : messageSample();
        return row.format()
                .replace(ProfileMarkup.PLAYER, player.isEmpty()
                        ? Text.of("backutils.profiles.player.placeholder") : player)
                .replace(ProfileMarkup.MESSAGE, sample);
    }

    /**
     * {@return the rows a profile's preview is drawn on}, which are the rows the chat line is drawn on
     *
     * <p>The body is the chat's own and is cut the way the chat's display cuts a line. A chat profile's text
     * breaks where it asks to — the chat line draws vanilla's own rows — so a written {@code \n} is a real
     * break there, the tags open across it are reopened under it and a row left holding nothing but tags has
     * its characters carried to a row that has text, all of which {@link MarkupWrap#withLineBreaks} does; the
     * splitter then makes the rows of it, and those rows are what is drawn. A displayed name is drawn on one
     * row wherever the game draws it, above the player and in the tab list, so a break written in one is not
     * a break and its text is handed over as it stands. Two rows are kept, which is the room this row has.
     */
    private List<FormattedCharSequence> previewRows(String text) {
        String body = names ? text : MarkupWrap.withLineBreaks(text);
        List<FormattedCharSequence> rows = Minecraft.getInstance().font.split(
                Component.literal(body), Math.max(40, listWidth - 160));
        return rows.size() > 2 ? rows.subList(0, 2) : rows;
    }

    // ------------------------------------------------------------------
    // The rows
    // ------------------------------------------------------------------

    private UIElement buildPlayerRow(AdminPlayerListPayload.Player entry) {
        Label name = new Label();
        name.setText(entry.name(), false);
        name.textStyle(t -> t.fontSize(9f).textColor(PLAIN).textShadow(false)
                .textAlignVertical(Vertical.CENTER).adaptiveWidth(true));
        // An explicit height, because an ldlib2 label defaults to nine pixels rather than to its line.
        name.layout(l -> l.height(PLAYER_ROW_HEIGHT));

        Label detail = new Label();
        // The state, then only the counts that are not zero: "online - 0 chat, 0 name" spends a
        // third of the row saying nothing on a player with no profiles.
        StringBuilder detailLine = new StringBuilder("  ").append(Text.of(entry.online()
                ? "backutils.profiles.online" : "backutils.profiles.offline"));
        if (entry.chatCount() > 0) {
            detailLine.append("  -  ")
                    .append(Text.of("backutils.profiles.player.chat_count", entry.chatCount()));
        }
        if (entry.nameCount() > 0) {
            detailLine.append("  -  ")
                    .append(Text.of("backutils.profiles.player.name_count", entry.nameCount()));
        }
        detail.setText(detailLine.toString(), false);
        detail.textStyle(t -> t.fontSize(9f).textColor(MUTED).textShadow(false)
                .textAlignVertical(Vertical.CENTER).adaptiveWidth(true));
        detail.layout(l -> l.height(PLAYER_ROW_HEIGHT));

        UIElement row = new UIElement();
        row.layout(l -> l.widthPercent(100).height(PLAYER_ROW_HEIGHT + 4).paddingAll(2)
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER));
        row.style(s -> s.background(new ColorRectTexture(ROW_IDLE)));
        row.addChildren(name, detail);

        rowElements.add(row);
        row.addEventListener(UIEvents.MOUSE_ENTER, e ->
                row.style(s -> s.background(new ColorRectTexture(ROW_HOVER))), true);
        row.addEventListener(UIEvents.MOUSE_LEAVE, e -> paint(), true);
        row.addEventListener(UIEvents.MOUSE_DOWN, e -> {
            if (e.button != 0) return;
            showProfiles(entry.name());
        });
        return row;
    }

    /** The same profile row the player's own Profiles tab builds: three buttons, name, preview. */
    private UIElement buildProfileRow(ProfileListPayload.Row row) {
        boolean isDefault = ProfileOptions.DEFAULT_PROFILE.equals(row.name());

        // The widths hold the Russian labels, which are wider than the English ones at this size.
        UIElement buttons = new UIElement();
        buttons.layout(l -> l.height(LINE_STEP * 2 + 6)
                .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(4));

        Button use = rowButton(Text.of("backutils.profiles.use"), 40, () -> use(row));
        // A profile that is already in use has nothing to switch to: shown, but not pressable.
        use.setActive(!row.active());
        if (row.active()) use.textStyle(t -> t.textColor(MUTED));   // shown as spent, not just inert
        Button edit = rowButton(Text.of("backutils.profiles.edit"), 46, () -> edit(row));
        Button delete = rowButton(Text.of("backutils.profiles.del"), 46,
                () -> delete(row, isDefault));

        buttons.addChild(use);
        if (!isDefault) buttons.addChildren(edit, delete);

        Label name = new Label();
        name.setText(row.name()
                + (row.active() ? Text.of("backutils.profiles.in.use") : "")
                + (row.sound() == null || row.sound().isBlank() ? "" : "  -  " + row.sound()), false);
        name.textStyle(t -> t.fontSize(9f).textColor(row.active() ? PLAIN : MUTED)
                .textShadow(false).adaptiveWidth(true));
        name.layout(l -> l.widthPercent(100).height(LINE_STEP));

        // Drawn the way the chat draws its own line, so Ember renders the format here as it will in chat; a
        // name preview substitutes the player's own account name, which is what makes it a preview. See
        // PreviewLabel for why the rows are the chat's own rather than one literal per row.
        PreviewLabel preview = new PreviewLabel(previewRows(previewOf(row)));

        UIElement column = new UIElement();
        column.layout(l -> l.flex(1).flexDirection(FlexDirection.COLUMN));
        column.addChildren(name, preview);

        UIElement element = new UIElement();
        element.layout(l -> l.widthPercent(100)
                .height(Math.max(LINE_STEP * 2 + 6, LINE_STEP + preview.contentHeight() + 6))
                .paddingAll(2).flexDirection(FlexDirection.ROW).gapAll(GAP));
        element.addChildren(buttons, column);

        ProfileRow state = new ProfileRow(element, row, delete);
        profileRows.add(state);
        rowElements.add(element);

        element.addEventListener(UIEvents.MOUSE_ENTER, e ->
                element.style(s -> s.background(new ColorRectTexture(ROW_HOVER))), true);
        element.addEventListener(UIEvents.MOUSE_LEAVE, e -> paint(), true);
        // On the text side rather than the row, so confirming a delete does not also switch profiles.
        column.addEventListener(UIEvents.MOUSE_DOWN, e -> {
            if (e.button != 0) return;
            onClickRow(row);
        });
        return element;
    }

    private static Button rowButton(String text, int width, Runnable action) {
        Button button = new Button();
        button.setText(text, false);
        button.layout(l -> l.width(width).height(12));
        button.setOnClick(e -> action.run());
        return button;
    }

    private static Label muted(String text) {
        Label label = new Label();
        label.setText(text, false);
        label.textStyle(t -> t.fontSize(9f).textColor(MUTED).textShadow(false).adaptiveWidth(true));
        return label;
    }

    /** Repaints every row: the profile in use is tinted, the rest go back to idle. */
    private void paint() {
        for (UIElement element : rowElements) {
            element.style(s -> s.background(new ColorRectTexture(ROW_IDLE)));
        }
        for (ProfileRow row : profileRows) {
            if (row.data.active()) {
                row.element.style(s -> s.background(new ColorRectTexture(ROW_IN_USE)));
            }
        }
    }

    /** A click on a profile: once to acknowledge, twice to make it the player's own. */
    private void onClickRow(ProfileListPayload.Row row) {
        long now = System.nanoTime();
        boolean doubleClick = row.name().equals(lastClick)
                && now - lastClickAt < DOUBLE_CLICK_NANOS;
        lastClick = row.name();
        lastClickAt = now;

        // Reaching for another row cancels an armed delete on this one.
        if (!armed.isEmpty() && !armed.equals(row.name())) disarm();

        if (doubleClick) use(row);
    }

    // ------------------------------------------------------------------
    // The three buttons
    // ------------------------------------------------------------------

    private void use(ProfileListPayload.Row row) {
        if (row.active()) {
            setStatus(Text.of("backutils.profiles.already.in.use", row.name()), false, false);
            return;
        }
        AdminProfileNetwork.send(AdminProfileEditPayload.use(names, player, row.name()));
    }

    /** Opens the editor on this profile. It is the same window a player's own tab opens. */
    private void edit(ProfileListPayload.Row row) {
        if (ProfileOptions.DEFAULT_PROFILE.equals(row.name())) return;
        BackUtilsProfileEditorScreen.openFor(player, names, row, forAdmin);
    }

    private void create() {
        if (player.isEmpty()) return;
        BackUtilsProfileEditorScreen.openFor(player, names, null, forAdmin);
    }

    /**
     * Removes a profile on a second click of that row's own button, so there is no doubt about
     * which profile the confirmation refers to.
     */
    private void delete(ProfileListPayload.Row row, boolean isDefault) {
        if (isDefault) return;

        long now = System.nanoTime();
        if (!row.name().equals(armed) || now - armedAt > DELETE_CONFIRM_NANOS) {
            disarm();
            armed = row.name();
            armedAt = now;
            buttonFor(row.name()).setText(Text.of("backutils.profiles.confirm.delete"), false);
            return;
        }

        disarm();
        AdminProfileNetwork.send(AdminProfileEditPayload.delete(names, player, row.name()));
    }

    /** {@return the Delete button of the row with this name, or a detached one when it is gone} */
    private Button buttonFor(String name) {
        for (ProfileRow row : profileRows) {
            if (row.data.name().equals(name)) return row.deleteButton;
        }
        return new Button();
    }

    private void disarm() {
        if (armed.isEmpty()) return;
        buttonFor(armed).setText(Text.of("backutils.profiles.del"), false);
        armed = "";
    }

    // ------------------------------------------------------------------
    // Status
    // ------------------------------------------------------------------

    /**
     * Shows the server's last answer, once, and only an answer about this kind: the two panels sit
     * side by side, so a refusal about a name profile would read as being about the chat list.
     */
    private void showFeedback() {
        if (AdminProfileFeedbackCache.revision() == builtFeedbackRevision) return;
        if (AdminProfileFeedbackCache.names() != names) return;

        builtFeedbackRevision = AdminProfileFeedbackCache.revision();
        setStatus(AdminProfileFeedbackCache.message(), !AdminProfileFeedbackCache.ok(),
                AdminProfileFeedbackCache.ok());
    }

    private void setStatus(String text, boolean bad, boolean good) {
        // Cut to the room the strip has: a label draws as wide as its text whatever box it is given.
        String fitted = MarkupWrap.truncate(text, Math.max(40, listWidth),
                t -> Minecraft.getInstance().font.width(t));
        status.setText(fitted, false);
        status.textStyle(t -> t.fontSize(9f)
                .textColor(bad ? WARNING : good ? GOOD : MUTED).textShadow(false)
                .textAlignVertical(Vertical.CENTER).adaptiveWidth(true));
    }

    /** {@return the filter text, lower case, for matching} */
    private String filterText() {
        String text = filter.getText();
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
    }
}
