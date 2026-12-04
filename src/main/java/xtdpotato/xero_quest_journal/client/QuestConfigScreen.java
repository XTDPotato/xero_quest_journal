package xtdpotato.xero_quest_journal.client;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.Util;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.core.QuestConfig;
import xtdpotato.xero_quest_journal.core.model.QuestUiTheme;

import static xtdpotato.xero_quest_journal.client.QuestSettingsIcons.Glyph.*;

/** Full-screen personal settings; server-owned controls retain their own permission checks. */
public final class QuestConfigScreen extends AnimatedQuestScreen {
    private static final List<String> TABS = List.of("general", "motion", "notifications", "appearance", "tasks", "tools");
    private static final List<QuestSettingsIcons.Glyph> TAB_ICONS =
            List.of(GENERAL, MOTION, NOTIFICATIONS, APPEARANCE, TASKS, TOOLS);
    private static final int NAV_TOP = 48;
    private static final int NAV_ROW = 25;
    private static final int LABEL = 0xFFF1EDE5;
    private static final int MUTED = 0xFFBAB8C0;
    static final String CONTROL_CSS = """
            button { color: #f1ede5; background-color: #32313a; border-color: #55515b; border-width: 1px; }
            button:hover { color: #fff5e1; background-color: #423b3e; border-color: #b18e60; }
            button:focus { border-color: #f2d29a; }
            button:disabled { color: #aaa7b0; background-color: #292831; border-color: #48454a; }
            """;
    private static final String NAV_CSS = """
            .config-nav { color: #d2cdd1; background-color: transparent; border-width: 0px; }
            .config-nav:hover { color: #fff5e1; background-color: #39343b; }
            .config-nav:selected { color: #f2d29a; background-color: #423a3a; }
            .config-nav:focus { border-width: 1px; border-color: #f2d29a; }
            """;
    private final Screen parent;
    private final SmoothScroll scroll = new SmoothScroll();
    private final List<AbstractWidget> bodyWidgets = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final UiCompositor tabSurface = new UiCompositor();
    private UiMotion tabMotion = new UiMotion(true, System.nanoTime());
    private record Row(Component label, int y) {}
    private record Area(int x, int y, int width) {}
    private ButtonStyleSheet styles;
    private String tab = "general";
    private Component status = Component.empty();
    private boolean saveFailed;
    private CompletableFuture<String> configPending;
    private Runnable acknowledge;
    private final QuestSettingsDraft draft = new QuestSettingsDraft();
    private int lastScroll;

    public QuestConfigScreen(Screen parent) {
        super(Component.translatable("screen.xero_quest_journal.config.title"));
        this.parent = parent;
    }
    static Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.config." + key, args);
    }
    private int frameLeft() { return Math.max(12, (width - 680) / 2); }
    private int right() { return width - frameLeft(); }
    private int navWidth() {
        return Math.min(180, Math.max(120, TABS.stream().mapToInt(value -> font.width(text("tab." + value)))
                .max().orElse(0) + 42));
    }
    private boolean compact() { return width < 540 || height < 240; }
    private int left() { return compact() ? frameLeft() : frameLeft() + navWidth() + 16; }
    private int sectionY() { return compact() ? NAV_TOP + NAV_ROW * 2 + 8 : NAV_TOP + 5; }
    private int bodyTop() { return sectionY() + 20; }
    private int bodyBottom() { return Math.max(bodyTop() + 1, height - 37); }
    private boolean stacked() { return right() - left() < 288; }
    private int rowHeight() { return stacked() ? 54 : 40; }
    private int controlWidth() {
        int available = right() - left() - 12;
        return Math.min(192, stacked() ? available : available * 43 / 100);
    }
    private int labelWidth() { return right() - left() - (stacked() ? 12 : 22 + controlWidth()); }
    private int tabMillis() { return popupAnimationMillis() == 0 ? 0 : 100; }
    private boolean changingTab() { return !tabMotion.settled(); }
    QuestSettingsDraft draft() { return draft; }
    void markChanged() { saveLocal(); }
    static ClientPreferences preferencesFor(Screen parent) {
        return parent instanceof QuestConfigScreen config ? config.draft.local : ClientPreferences.get();
    }

    private void confirmDiscard() {
        minecraft.setScreen(new QuestConfirmScreen(this, text("discard_prompt"), text("discard"),
                () -> closeTo(parent)));
    }

    @Override protected void init() {
        styles = ButtonStyleSheet.load();
        clearWidgets();
        bodyWidgets.clear();
        rows.clear();
        for (int i = 0; i < TABS.size(); i++) {
            String value = TABS.get(i);
            var icon = TAB_ICONS.get(i);
            int column = i % 3;
            int frameWidth = right() - frameLeft();
            int x = frameLeft() + (compact() ? column * frameWidth / 3 : 0);
            int y = NAV_TOP + (compact() ? i / 3 : i) * NAV_ROW;
            int tabWidth = compact() ? frameLeft() + (column + 1) * frameWidth / 3 - x - 4 : navWidth();
            var button = new StyledButton(x, y, tabWidth, 22,
                    text("tab." + value), ignored -> selectTab(value), styles,
                    "config-tab-" + value, "config-nav") {
                @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
                    boolean showIcon = !compact() || font.width(getMessage()) + 30 <= getWidth();
                    int inset = showIcon ? 25 : 7;
                    if (showIcon) icon.draw(g, getX() + 5, getY() + 4, 2, accent());
                    drawLabel(g, getMessage(), getX() + inset, getY() + 7, getWidth() - inset - 4, color);
                    if (selectionHighlighted()) {
                        if (compact()) g.fill(getX() + 2, getBottom() - 2, getRight() - 2, getBottom(), accent());
                        else g.fill(getX(), getY() + 2, getX() + 2, getBottom() - 2, accent());
                    }
                }
            };
            button.extraCss(NAV_CSS);
            button.setTooltip(Tooltip.create(button.getMessage()));
            button.setSelectionHighlighted(tab.equals(value));
            addRenderableWidget(button);
        }
        int count = switch (tab) {
            case "general" -> 5;
            case "motion" -> canAuthor() ? 4 : 3;
            case "notifications" -> 4;
            case "appearance" -> 6;
            case "tools" -> QuestReiShortcuts.available() ? 7 : 6;
            case "tasks" -> 4 + (draft.local.fixedQuestContextMenuPosition ? 2 : 0);
            default -> 2;
        };
        scroll.limit(count * rowHeight() - Math.max(1, bodyBottom() - bodyTop()));
        lastScroll = scroll.pixels();
        var config = draft.local;
        switch (tab) {
            case "general" -> {
                var area = row("default_view");
                body(new StyledChoiceButton<>(area.x(), area.y(), area.width(), 24, text("default_view"),
                        List.of("journal", "overview"), config.defaultView, value -> text("view." + value),
                        value -> { config.defaultView = value; saveLocal(); }, styles, "default-view"));
                toggle("inventory", config.inventoryButton, value -> config.inventoryButton = value);
                toggle("mail_inventory", config.mailboxInventoryButton, value -> config.mailboxInventoryButton = value);
                toggle("hud", config.trackingHud, value -> config.trackingHud = value);
                action("inventory_placement", "inventory-placement", () ->
                        minecraft.setScreen(new InventoryPlacementScreen(this)));
            }
            case "motion" -> {
                toggle("reduced_motion", config.reducedMotion, value -> config.reducedMotion = value);
                number("popup_duration", config.popupAnimationMillis, 50, 100, 2000,
                        value -> config.popupAnimationMillis = value, "popup-duration");
                action("animation.edit", "popup-animation-editor", () ->
                        minecraft.setScreen(new PopupAnimationEditorScreen(this)));
                if (canAuthor()) action("mailbox_animation.edit", "mailbox-animation-editor", () ->
                        minecraft.setScreen(new MailboxAnimationEditorScreen(this)));
            }
            case "notifications" -> {
                notificationSound(true, config.guideNotificationSound, value -> config.guideNotificationSound = value);
                notificationSound(false, config.mailNotificationSound, value -> config.mailNotificationSound = value);
                var timeSound = row("time_tick_sound");
                body(new StyledChoiceButton<>(timeSound.x(), timeSound.y(), timeSound.width(), 24,
                        text("time_tick_sound"), List.of("click", "note", "off"), config.timeTickSound,
                        value -> text("time_tick_sound." + value), value -> {
                            config.timeTickSound = value;
                            saveLocal();
                        }, styles, "time-tick-sound"));
                number("time_tick_volume", config.timeTickVolume, 5, 0, 100,
                        value -> config.timeTickVolume = value, "time-tick-volume");
                number("task_toast_icon_scale_label", config.taskToastIconScalePercent, 5, 10, 200,
                        value -> config.taskToastIconScalePercent = value, "task-toast-icon-scale");
                toggle("hud_auto_avoid_minimap", config.hudAutoAvoidMinimap,
                        value -> config.hudAutoAvoidMinimap = value);
                var corner = row("minimap_corner");
                var cornerChoice = body(new StyledChoiceButton<>(corner.x(), corner.y(), corner.width(), 24,
                        text("minimap_corner"), List.of("top_left", "top_right", "bottom_left", "bottom_right"),
                        config.minimapCorner, value -> text("minimap_corner." + value), value -> {
                            config.minimapCorner = value;
                            saveLocal();
                        }, styles, "hud-minimap-corner"));
                cornerChoice.setTooltip(Tooltip.create(text("minimap_corner_hint")));
                action("notification_layout", "notification-layout", () ->
                        minecraft.setScreen(new HudNotificationLayoutScreen(this)));
            }
            case "appearance" -> {
                var area = row("palette");
                body(new StyledChoiceButton<>(area.x(), area.y(), area.width(), 24, text("palette"),
                        JournalPalette.PRESETS, config.palette(), JournalPalette::label, value -> {
                            config.journalPalette = value.id();
                            saveLocal();
                        }, styles, "journal-palette")).swatches(value -> value.accent);
                number("journey_tab_underline", config.journeyTabUnderlineHeight, 1, 1, 5,
                        value -> config.journeyTabUnderlineHeight = value, "journey-tab-underline");
                number("tracking_marker_scale", config.trackingMarkerScalePercent, 5, 25, 200,
                        value -> config.trackingMarkerScalePercent = value, "tracking-marker-scale")
                        .setTooltip(Tooltip.create(text("tracking_marker_scale_hint")));
                var theme = action("theme", "theme", () -> minecraft.setScreen(new QuestUiThemeScreen(this)));
                theme.active = canAuthor();
                theme.setTooltip(Tooltip.create(text("author_required")));
                action("legendary_background", "legendary-background", () ->
                        minecraft.setScreen(new LegendaryBackgroundScreen(this)));
                action("legendary_background_reset", "legendary-background-reset", () -> {
                    var defaults = new ClientPreferences();
                    config.legendaryBackground = defaults.legendaryBackground;
                    config.legendaryBackgroundType = defaults.legendaryBackgroundType;
                    config.legendaryBackgroundMode = defaults.legendaryBackgroundMode;
                    config.legendaryBackgroundMusic = defaults.legendaryBackgroundMusic;
                    config.legendaryBackgroundScale = defaults.legendaryBackgroundScale;
                    config.legendaryBackgroundOffsetX = defaults.legendaryBackgroundOffsetX;
                    config.legendaryBackgroundOffsetY = defaults.legendaryBackgroundOffsetY;
                    saveLocal();
                }).setMessage(text("reset"));
            }
            case "tasks" -> {
                var pagination = switchControl("task_pagination", "task-pagination",
                        draft.pagination == null ? ClientQuestProgress.taskPagination() : draft.pagination, value -> {
                    draft.pagination = value;
                    saveLocal();
                });
                pagination.active = canAuthor() && configPending == null;
                pagination.setTooltip(Tooltip.create(text("task_pagination_hint")));
                pageSizeControl();
                toggle("quest_reward_sources", config.questRewardSources, value -> config.questRewardSources = value);
                var menuArea = row("context_menu_position");
                var menuPosition = body(new StyledChoiceButton<>(menuArea.x(), menuArea.y(), menuArea.width(), 24,
                        text("context_menu_position"), List.of("cursor", "fixed"),
                        config.fixedQuestContextMenuPosition ? "fixed" : "cursor",
                        value -> text("context_menu_position." + value), value -> {
                            config.fixedQuestContextMenuPosition = value.equals("fixed");
                            saveLocal();
                            rebuildBody();
                        }, styles, "quest-context-menu-position"));
                menuPosition.setTooltip(Tooltip.create(text("context_menu_position_hint")));
                if (config.fixedQuestContextMenuPosition) {
                    number("context_menu_x", config.questContextMenuXPercent, 5, 0, 100,
                            value -> config.questContextMenuXPercent = value, "quest-context-menu-x")
                            .setTooltip(Tooltip.create(text("context_menu_x_hint")));
                    number("context_menu_y", config.questContextMenuYPercent, 5, 0, 100,
                            value -> config.questContextMenuYPercent = value, "quest-context-menu-y")
                            .setTooltip(Tooltip.create(text("context_menu_y_hint")));
                }
            }
            case "tools" -> {
                action("keys", "keys", () -> minecraft.setScreen(new QuestSettingsKeysScreen(this)));
                action("script_guide", "script-guide", () -> minecraft.setScreen(new ScriptGuideScreen(this, null)));
                action("folder", "folder", () -> Util.getPlatform().openFile(QuestConfig.root().toFile()));
                action("ffmpeg", "ffmpeg-settings", () ->
                        FfmpegSetupScreen.open(this, ClientMediaManager::retryMissingFfmpeg));
                action("quest_lang", "quest-lang-editor", () -> minecraft.setScreen(new QuestLanguageScreen(this)))
                        .active = ClientQuestLanguage.supported(minecraft);
                action("collapsed_reset", "collapsed-reset", () -> {
                    config.collapsedJournalGroups = List.of();
                    saveLocal();
                }).setMessage(text("reset"));
                if (QuestReiShortcuts.available())
                    action("rei_shortcuts", "rei-shortcuts", () ->
                            minecraft.setScreen(new QuestReiShortcutScreen(this)));
            }
            default -> throw new IllegalStateException("Unknown settings tab " + tab);
        }
        if (scroll.maximum() > 0)
            addRenderableWidget(new ScrollRail(right() - 6, bodyTop(), bodyBottom() - bodyTop(), scroll));
        int resetWidth = Math.max(100, font.width(text("reset_all")) + 26);
        int buttonWidth = Math.min(100, (right() - frameLeft() - resetWidth - 12) / 2);
        addRenderableWidget(QuestSettingsIcons.command(right() - resetWidth, sectionY() - 7, resetWidth,
                text("reset_tab"), () -> reset(false), styles, "config-reset-tab", RESET_TAB));
        int footer = height - 29;
        addRenderableWidget(QuestSettingsIcons.command(frameLeft(), footer, buttonWidth,
                text("save"), this::save, styles, "config-save", SAVE));
        addRenderableWidget(QuestSettingsIcons.command(frameLeft() + buttonWidth + 6, footer, buttonWidth,
                Component.translatable("gui.cancel"), this::onClose, styles, "config-cancel", CANCEL));
        addRenderableWidget(QuestSettingsIcons.command(right() - resetWidth, footer, resetWidth,
                text("reset_all"), () -> minecraft.setScreen(new QuestConfirmScreen(this, text("reset_all_prompt"),
                        text("reset_all"), () -> reset(true))), styles, "config-reset-all", RESET_ALL));
    }

    private boolean canAuthor() {
        return ClientEditMode.enabled() && minecraft != null && minecraft.player != null
                && minecraft.player.hasPermissions(2);
    }
    private void selectTab(String value) {
        if (tab.equals(value)) return;
        tab = value;
        scroll.jump(0);
        setFocused(null);
        setDragging(false);
        tabMotion = new UiMotion(false, System.nanoTime());
        tabMotion.target(true, System.nanoTime(), tabMillis());
        init();
    }
    private void rebuildBody() {
        String focusId = getFocused() instanceof StyledButton button ? button.styleId() : null;
        setFocused(null);
        setDragging(false);
        init();
        if (focusId != null) children().stream().filter(child -> child instanceof StyledButton button
                && button.active && button.styleId().equals(focusId)).findFirst().ifPresent(this::setFocused);
    }
    private Area row(String label) {
        int y = bodyTop() + rows.size() * rowHeight() - lastScroll;
        rows.add(new Row(text(label), y));
        int controlWidth = controlWidth();
        return new Area(right() - 12 - controlWidth, y + (stacked() ? 25 : 8), controlWidth);
    }
    private <T extends AbstractWidget> T body(T widget) {
        if (widget instanceof StyledButton button) button.defaultCss(CONTROL_CSS);
        bodyWidgets.add(widget);
        return addRenderableWidget(widget);
    }
    private void notificationSound(boolean guide, String value, Consumer<String> update) {
        String key = guide ? "guide_notification_sound" : "mail_notification_sound";
        var area = row(key);
        var choice = body(new StyledChoiceButton<>(area.x(), area.y(), area.width(), 24, text(key),
                xtdpotato.xero_quest_journal.core.network.NotificationSoundNetwork.SOUNDS,
                value, sound -> text("notification_sound." + sound), sound -> {
                    update.accept(sound);
                    saveLocal();
                }, styles, key));
        String server = NotificationSounds.override(guide);
        if (!server.equals("local")) choice.setTooltip(Tooltip.create(text("notification_sound.override",
                text("notification_sound." + server))));
    }

    private static Component toggleValue(boolean value) {
        return Component.translatable(value ? "options.on" : "options.off");
    }
    private void toggle(String key, boolean value, Consumer<Boolean> update) {
        switchControl(key, "config-" + key, value, next -> {
            update.accept(next);
            saveLocal();
        });
    }
    private StyledButton switchControl(String key, String id, boolean value, Consumer<Boolean> update) {
        var area = row(key);
        class SettingSwitch extends StyledButton {
            private boolean checked = value;

            SettingSwitch() {
                super(area.x() + area.width() - 72, area.y(), 72, 24, Component.empty(),
                        button -> ((SettingSwitch) button).toggle(), styles, id);
                updateMessage();
            }

            private void updateMessage() {
                setMessage(text(key).copy().append(": ").append(toggleValue(checked)));
            }

            private void toggle() {
                checked = !checked;
                updateMessage();
                update.accept(checked);
            }

            @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
                int x = getRight() - 30, y = getY() + 7;
                g.fill(x, y, x + 23, y + 10, !active ? JournalOverlayArt.headerColor()
                        : checked ? accent() : JournalOverlayArt.edgeColor());
                int knob = x + (checked ? 14 : 2);
                g.fill(knob, y + 2, knob + 7, y + 8, checked && active
                        ? JournalOverlayArt.actionText(true, accent()) : JournalOverlayArt.TEXT);
                drawLabel(g, toggleValue(checked), getX() + 7, getY() + 8, 31, color);
            }
        }
        return body(new SettingSwitch());
    }
    private EditBox number(String key, int value, int step, int minimum, int maximum, IntConsumer update, String id) {
        var area = row(key);
        class NumberInput extends EditBox {
            private int current = value;

            NumberInput() {
                super(QuestConfigScreen.this.font, area.x() + 34, area.y() + 8, area.width() - 68, 11, text(key));
                setBordered(false);
                setMaxLength(4);
                setFilter(raw -> raw.isEmpty() || raw.matches("\\d{1,4}"));
                setValue(Integer.toString(value));
            }

            @Override public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
                int left = getX() - 4, top = getY() - 6;
                int fieldWidth = getWidth() + 8, fieldHeight = getHeight() + 9;
                g.fill(left, top, left + fieldWidth, top + fieldHeight, JournalOverlayArt.panelColor());
                g.renderOutline(left, top, fieldWidth, fieldHeight,
                        isFocused() ? accent() : JournalOverlayArt.edgeColor());
                super.renderWidget(g, mouseX, mouseY, delta);
            }

            private void commit(int adjustment) {
                int entered = getValue().isEmpty() ? current : Integer.parseInt(getValue());
                int next = Math.clamp(Math.clamp(entered, minimum, maximum) + adjustment, minimum, maximum);
                setValue(Integer.toString(next));
                if (next != current) {
                    current = next;
                    update.accept(next);
                    saveLocal();
                }
            }

            @Override public void setFocused(boolean focused) {
                if (isFocused() && !focused) commit(0);
                super.setFocused(focused);
            }

            @Override public boolean keyPressed(int keyCode, int scan, int modifiers) {
                if (isFocused() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
                    commit(0);
                    return true;
                }
                return super.keyPressed(keyCode, scan, modifiers);
            }
        }
        var input = new NumberInput();
        body(new StyledButton(area.x(), area.y(), 26, 24, Component.literal("-"), ignored -> input.commit(-step),
                styles, id + "-less")).setTooltip(Tooltip.create(text("decrease", text(key))));
        body(input);
        body(new StyledButton(area.x() + area.width() - 26, area.y(), 26, 24, Component.literal("+"),
                ignored -> input.commit(step), styles, id + "-more"))
                .setTooltip(Tooltip.create(text("increase", text(key))));
        return input;
    }
    private StyledButton action(String key, String id, Runnable action) {
        var area = row(key);
        StyledButton button = body(new StyledButton(area.x() + area.width() - 82, area.y(), 82, 24, text("open"),
                ignored -> { setFocused(null); action.run(); }, styles, id));
        button.setTooltip(Tooltip.create(text(key)));
        return button;
    }
    private void pageSizeControl() {
        int value = draft.pageSize == null ? ClientQuestProgress.tasksPerPage() : draft.pageSize;
        var input = number("tasks_per_page", value, 10, 10, 1000,
                next -> draft.pageSize = next, "task-page-size");
        input.setTooltip(Tooltip.create(text("tasks_per_page_hint")));
        input.setEditable(canAuthor());
        bodyWidgets.stream().filter(widget -> widget instanceof StyledButton button
                && button.styleId().startsWith("task-page-size-")).forEach(widget -> widget.active = canAuthor());
    }
    private void saveLocal() {
        saveFailed = false;
        status = text("unsaved");
    }
    private void reset(boolean all) {
        setFocused(null);
        if (all) TABS.forEach(value -> draft.reset(value, canAuthor()));
        else draft.reset(tab, canAuthor());
        saveLocal();
        scroll.jump(0);
        rebuildBody();
    }
    private void save() {
        if (configPending != null) return;
        setFocused(null);
        if (draft.pagination != null || draft.pageSize != null || draft.themeColors != null) {
            if (!canAuthor()) {
                saveFailed = true;
                status = text("author_required");
                return;
            }
            if (draft.pagination != null) {
                if (draft.pagination == ClientQuestProgress.taskPagination()) draft.pagination = null;
                else {
                    configPending = ClientQuestProgress.setTaskPagination(draft.pagination);
                    acknowledge = () -> draft.pagination = null;
                }
            }
            if (configPending == null && draft.pageSize != null) {
                if (draft.pageSize == ClientQuestProgress.tasksPerPage()) draft.pageSize = null;
                else {
                    configPending = ClientQuestProgress.setTasksPerPage(draft.pageSize);
                    acknowledge = () -> draft.pageSize = null;
                }
            }
            if (configPending == null && draft.themeColors != null) {
                var theme = ClientQuestProgress.uiTheme();
                if (draft.themeColors.equals(theme.colors())) draft.themeColors = null;
                else {
                    configPending = ClientQuestProgress.setUiTheme(new QuestUiTheme(draft.themeColors,
                            theme.overviewImage(), theme.journeyAppearance()));
                    acknowledge = () -> draft.themeColors = null;
                }
            }
            if (configPending != null) {
                saveFailed = false;
                status = text("server_saving");
                return;
            }
        }
        try { saveFailed = !draft.saveLocal(minecraft.options); }
        catch (RuntimeException failure) {
            xtdpotato.xero_quest_journal.XeroQuestJournal.LOGGER.warn("Could not save quest settings", failure);
            saveFailed = true;
        }
        if (saveFailed) status = text("local_save_failed");
        else closeTo(parent);
    }
    @Override public void tick() {
        if (styles != null) styles.refreshIfChanged();
        if (configPending != null && configPending.isDone()) {
            String result;
            try { result = configPending.join(); } catch (RuntimeException failure) { result = "config_save_failed"; }
            configPending = null;
            saveFailed = !result.equals("config_saved");
            if (saveFailed) status = text("server_save_failed");
            else {
                acknowledge.run();
                save();
            }
        }
    }

    static int accent() { return themeColor("accent", 0xFFF2D29A); }

    static int themeColor(String key, int fallback) { return JournalPalette.current().resolve(key, fallback); }

    private void drawLabel(GuiGraphics g, Component label, int x, int y, int maxWidth, int color) {
        if (font.width(label) <= maxWidth) g.drawString(font, label, x, y, color, false);
        else g.drawString(font, font.plainSubstrByWidth(label.getString(), Math.max(0, maxWidth - font.width("...")))
                + "...", x, y, color, false);
    }

    private void renderBody(GuiGraphics g, int mouseX, int mouseY, float delta) {
        var bounds = viewport(left(), bodyTop(), right(), bodyBottom());
        g.enableScissor(left(), bodyTop(), right(), bodyBottom());
        for (var row : rows) {
            var lines = font.split(row.label(), labelWidth());
            int labelY = row.y() + (stacked() ? 4 : (rowHeight() - Math.min(2, lines.size()) * font.lineHeight) / 2);
            for (int i = 0; i < Math.min(2, lines.size()); i++)
                g.drawString(font, lines.get(i), left(), labelY + i * font.lineHeight, LABEL, false);
            g.fill(left(), row.y() + rowHeight() - 1, right() - 12, row.y() + rowHeight(), JournalOverlayArt.edgeColor());
        }
        for (var widget : bodyWidgets) {
            if (!bounds.intersects(widget)) continue;
            boolean hover = bounds.contains(mouseX, mouseY) && !changingTab();
            widget.render(g, hover ? mouseX : -10000, hover ? mouseY : -10000, delta);
        }
        g.disableScissor();
    }

    private void updateScrollPosition() {
        int change = scroll.pixels() - lastScroll;
        if (change != 0) {
            bodyWidgets.forEach(widget -> widget.setY(widget.getY() - change));
            rows.replaceAll(row -> new Row(row.label(), row.y() - change));
            lastScroll = scroll.pixels();
        }
    }

    @Override protected void changeFocus(ComponentPath path) {
        super.changeFocus(path);
        if (getFocused() instanceof AbstractWidget widget && bodyWidgets.contains(widget)) {
            if (widget.getY() < bodyTop()) scroll.jump(lastScroll + widget.getY() - bodyTop());
            else if (widget.getBottom() > bodyBottom()) scroll.jump(lastScroll + widget.getBottom() - bodyBottom());
            updateScrollPosition();
        }
    }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        backdrop(g, 0xFF252329);
        scroll.advance();
        updateScrollPosition();
        tabMotion.advance(System.nanoTime(), tabMillis());
        if (getFocused() instanceof AbstractWidget widget && bodyWidgets.contains(widget)
                && !viewport(left(), bodyTop(), right(), bodyBottom()).intersects(widget)) {
            setFocused(null);
            setDragging(false);
        }
        g.fill(0, 0, width, 37, themeColor("header", JOURNAL_HEADER));
        int divider = JournalOverlayArt.edgeColor();
        g.fill(0, 36, width, 37, divider);
        SETTINGS.draw(g, frameLeft() + 2, 11, 2, accent());
        int titleX = frameLeft() + 26;
        int statusX = Math.max(left(), titleX + font.width(title) + 12);
        drawLabel(g, title, titleX, 14, Math.min(right(), statusX) - titleX - 4, accent());
        if (!compact()) g.fill(left() - 8, NAV_TOP, left() - 7, bodyBottom(), divider);
        g.fill(left() - 4, bodyTop(), right(), bodyBottom(), themeColor("panel", 0x38262530));
        drawLabel(g, text("tab." + tab), left(), sectionY(),
                right() - left() - Math.max(100, font.width(text("reset_all")) + 26) - 8, accent());
        g.fill(left(), bodyTop() - 1, right() - 12, bodyTop(), divider);
        if (changingTab()) {
            tabSurface.capture(g, () -> renderBody(g, -10000, -10000, delta));
            tabSurface.transformed(g, width, height, 0, bodyTop(), width, bodyBottom(), 1,
                    12 * (1 - tabMotion.eased()), 0, 0, tabMotion.eased());
        } else {
            tabSurface.close();
            renderBody(g, mouseX, mouseY, delta);
        }
        g.fill(0, height - 36, width, height, themeColor("header", JOURNAL_HEADER));
        g.fill(0, height - 36, width, height - 35, divider);
        if (right() - statusX > 16)
            drawLabel(g, status, statusX, 14, right() - statusX, saveFailed ? 0xFFFF9B8F : MUTED);
        for (var child : children()) if (child instanceof AbstractWidget widget && !bodyWidgets.contains(widget))
            widget.render(g, mouseX, mouseY, delta);
    }
    @Override protected int animationHeaderBottom() { return 37; }
    @Override protected int animationFooterTop() { return height - 36; }
    @Override protected Viewport widgetViewport(AbstractWidget widget) {
        return bodyWidgets.contains(widget) ? viewport(left(), bodyTop(), right(), bodyBottom()) : null;
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if (configPending != null) return true;
        if (changingTab() && y >= bodyTop() && y < bodyBottom()) return true;
        return super.mouseClicked(x, y, button);
    }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) {
        if (inputBlocked() || changingTab()) return true;
        if (scrollChoicePopup(x, y, h, v)) return true;
        if (x >= left() && x < right() && y >= bodyTop() && y < bodyBottom()) {
            scroll.wheel(v * 28);
            return true;
        }
        return super.mouseScrolled(x, y, h, v);
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (configPending != null) return true;
        if (!inputBlocked() && key == GLFW.GLFW_KEY_S && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0) {
            save();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
    @Override public void removed() {
        tabSurface.close();
        super.removed();
    }
    @Override public void onClose() {
        setFocused(null);
        if (configPending == null) confirmDiscard();
    }
    @Override public boolean isPauseScreen() { return false; }
}
