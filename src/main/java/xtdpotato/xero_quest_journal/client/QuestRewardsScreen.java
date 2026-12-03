package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.LevelResource;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.core.io.QuestAuthoring;
import xtdpotato.xero_quest_journal.core.io.AtomicFiles;
import xtdpotato.xero_quest_journal.core.io.QuestRepository;
import xtdpotato.xero_quest_journal.core.QuestConfig;
import xtdpotato.xero_quest_journal.core.model.QuestDefinition;
import xtdpotato.xero_quest_journal.core.model.LootDefinition;
import xtdpotato.xero_quest_journal.core.model.QuestRewardQuality;
import xtdpotato.xero_quest_journal.core.runtime.QuestRewards;
import xtdpotato.xero_quest_journal.core.runtime.RewardEffect;
import xtdpotato.xero_quest_journal.core.mailbox.MailboxRuntime;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

/** Reward-only drafts never replace task conditions or completion snapshots. */
public final class QuestRewardsScreen extends AnimatedQuestScreen {
    private static final int ROWS_TOP = 79;
    @Override protected int animationHeaderBottom() { return 68; }
    @Override protected int animationFooterTop() { return height - 56; }

    private final Screen parent;
    private final String questId;
    private final String expectedHash;
    private final List<QuestDefinition.Reward> originalRewards;
    private final String originalMode;
    private final BiConsumer<List<QuestDefinition.Reward>, String> draftSaved;
    private final boolean customNode;
    private boolean itemsOnly;
    private java.util.function.Consumer<List<MailboxRuntime.Attachment>> mailSaved;
    private final List<Draft> rewards = new ArrayList<>();
    private String mode;
    private boolean tableMode;
    private static final int SUMMARY_HEIGHT = 32;
    private final java.util.Set<Draft> expanded = new java.util.HashSet<>();
    private int[] rowOffsets = {0};
    private int dragReward = -1, dropSlot;
    private double dragY;
    private long dragFrame;
    private int editingReward = -1;
    private Draft editDraft;
    private int scroll;
    private final SmoothScroll motion = new SmoothScroll();
    private boolean listDragging, listMoved;
    private double listStartX, listStartY, listStartScroll;
    private String error;
    private boolean scrollbarDragging;
    private double thumbOffset;
    private ButtonStyleSheet styles;
    private CompletableFuture<QuestAuthoring.Result> pending;
    private final java.util.Set<AbstractWidget> rowWidgets = new java.util.HashSet<>();
    private final java.util.Set<AbstractWidget> dialogWidgets = new java.util.LinkedHashSet<>();
    private boolean renderingDialog, renderingBase;

    public QuestRewardsScreen(Screen parent, String questId) throws Exception {
        super(text("rewards.edit"));
        this.parent = parent;
        this.questId = questId;
        this.draftSaved = null;
        this.customNode = false;
        String source = QuestRepository.source(questId);
        var quest = QuestRepository.parseDefinition(QuestRepository.fileOf(questId), source);
        expectedHash = QuestRepository.fingerprint(source);
        originalRewards = List.copyOf(quest.rewards());
        originalMode = quest.rewardMode();
        quest.rewards().stream().filter(QuestRewardsScreen::displayableReward)
                .forEach(reward -> rewards.add(new Draft(reward)));
        mode = quest.rewardMode();
    }

    public QuestRewardsScreen(Screen parent, List<QuestDefinition.Reward> initial, String mode,
                              BiConsumer<List<QuestDefinition.Reward>, String> saved) {
        this(parent, initial, mode, saved, false);
    }
    public QuestRewardsScreen(Screen parent, List<QuestDefinition.Reward> initial, String mode,
                              BiConsumer<List<QuestDefinition.Reward>, String> saved, boolean customNode) {
        super(text(customNode ? "graph.custom_rewards" : "rewards.edit"));
        this.parent = parent;
        this.questId = "";
        this.expectedHash = "";
        this.originalRewards = List.copyOf(initial);
        this.originalMode = mode;
        this.draftSaved = saved;
        this.customNode = customNode;
        initial.stream().filter(reward -> customNode || displayableReward(reward))
                .forEach(reward -> rewards.add(new Draft(reward)));
        this.mode = mode;
    }
    private static Component text(String key) {
        return Component.translatable("screen.xero_quest_journal." + key);
    }

    public QuestRewardsScreen itemsOnly() {
        itemsOnly = true;
        return this;
    }

    public static QuestRewardsScreen mail(Screen parent, List<MailboxRuntime.Attachment> initial,
                                          java.util.function.Consumer<List<MailboxRuntime.Attachment>> saved) {
        var screen = new QuestRewardsScreen(parent, initial.stream()
                .map(a -> new QuestDefinition.Reward(
                        a.type(), a.item(), a.count(), a.quality(), a.background())).toList(),
                "manual", (values, mode) -> {}, true);
        screen.mailSaved = saved;
        screen.rowHeight = 126;
        for (int i = 0; i < initial.size(); i++) {
            screen.rewards.get(i).hidden = initial.get(i).hidden();
            screen.rewards.get(i).hidePopup = initial.get(i).hidePopup();
        }
        return screen;
    }

    private int rowHeight = 48;
    private int tableColumns() { return Math.clamp(panelWidth() / 72, 1, 12); }
    private int tableCellSize() {
        return Math.max(48, Math.min(72, panelWidth() / tableColumns()));
    }
    private int contentRows() {
        int columns = tableColumns();
        return tableMode ? (rewards.size() + columns - 1) / columns : rewards.size();
    }
    private int viewportHeight() { return Math.max(1, height - ROWS_TOP - 52); }
    private int contentHeight() { return tableMode ? contentRows() * rowHeight : rowOffsets[rewards.size()]; }
    private int maxScroll() { return Math.max(0, contentHeight() - viewportHeight()); }
    private int rowY(int index) { return ROWS_TOP + rowOffsets[index] - scroll; }
    private boolean visibleRow(int index) {
        return rowY(index + 1) > ROWS_TOP && rowY(index) < ROWS_TOP + viewportHeight();
    }
    private int panelWidth() { return Math.max(1, Math.min(780, width - 40)); }
    private int left() { return (width - panelWidth()) / 2; }
    private Viewport rowsViewport() {
        return new Viewport(left(), ROWS_TOP, left() + panelWidth(), ROWS_TOP + viewportHeight());
    }
    @Override protected Viewport widgetViewport(AbstractWidget widget) {
        if (editingReward >= 0) {
            if (renderingBase && dialogWidgets.contains(widget) || !renderingBase && !dialogWidgets.contains(widget))
                return viewport(0, 0, 0, 0);
        }
        return rowWidgets.contains(widget) ? rowsViewport() : null;
    }
    private int thumbHeight() {
        return Math.clamp(viewportHeight() * viewportHeight() / Math.max(1, contentHeight()), 1, viewportHeight());
    }
    private int thumbTop() {
        return ROWS_TOP + (viewportHeight() - thumbHeight())
                * scroll / Math.max(1, maxScroll());
    }

    private void scrollTo(double y) {
        motion.jump((y - ROWS_TOP - thumbOffset) * maxScroll()
                / Math.max(1, viewportHeight() - thumbHeight()));
        moveRows();
    }

    @Override
    protected void init() {
        clearWidgets();
        rowWidgets.clear();
        dialogWidgets.clear();
        styles = ButtonStyleSheet.load();
        rowHeight = mailSaved != null ? 126 : tableMode
                ? tableCellSize()
                : 118;
        rowOffsets = new int[rewards.size() + 1];
        for (int i = 0; i < rewards.size(); i++)
            rowOffsets[i + 1] = rowOffsets[i] + SUMMARY_HEIGHT + (expanded.contains(rewards.get(i)) ? rowHeight : 0);
        int x = left(), w = panelWidth();
        motion.limit(maxScroll());
        motion.jump(scroll);
        scroll = motion.pixels();
        int addWidth = Math.min(144, Math.max(96, w / 3));
        int addX = x + w - addWidth;
        if (!customNode) addRenderableWidget(new StyledChoiceButton<>(x, 42,
                Math.min(170, Math.max(80, addX - x - 152)), 22,
                text("create.reward_mode"), List.of("default", "manual", "automatic"), mode,
                value -> text("reward_mode." + value), value -> mode = value, styles, "rewards-mode")
                .extraCss(QuestConfigScreen.CONTROL_CSS))
                .active = pending == null;
        if (mailSaved == null) {
            Component label = text(tableMode ? "rewards.view_list" : "rewards.view_table");
            var view = new StyledButton(addX - 30, 42, 24, 22, label, ignored -> {
                tableMode = !tableMode;
                init();
            }, styles, "rewards-view-mode") {
                @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
                    int x = getX() + 6, y = getY() + 5;
                    int ink = active ? QuestConfigScreen.accent() : color;
                    for (int row = 0; row < 3; row++) {
                        int top = y + row * 4;
                        if (tableMode) {
                            g.fill(x, top, x + 2, top + 2, ink);
                            g.fill(x + 4, top, x + 12, top + 2, ink);
                        } else {
                            for (int col = 0; col < 3; col++)
                                g.fill(x + col * 4, top, x + col * 4 + 3, top + 3, ink);
                        }
                    }
                }
            };
            view.setTooltip(Tooltip.create(label));
            addRenderableWidget(view.extraCss(QuestConfigScreen.CONTROL_CSS)).active = pending == null;
        }
        if (!tableMode) {
            action("rewards-expand-all", "rewards.expand_all", addX - 142, 42, 54, () -> {
                expanded.addAll(rewards);
                init();
            }).active &= expanded.size() < rewards.size();
            action("rewards-collapse-all", "rewards.collapse_all", addX - 84, 42, 54, () -> {
                expanded.clear();
                init();
            }).active &= !expanded.isEmpty();
        }
        action("rewards-add", "add_rewards", addX, 42, addWidth, () -> {
            var draft = new Draft(new QuestDefinition.Reward("item", "minecraft:diamond", 1));
            if (tableMode) {
                editingReward = rewards.size();
                editDraft = draft;
            } else {
                rewards.add(draft);
                expanded.add(draft);
            }
            init();
            if (!tableMode) {
                motion.jump(rowOffsets[rewards.size()] - viewportHeight());
                moveRows();
            }
        }).active = pending == null && rewards.size() < 128;
        if (tableMode) {
            int columns = tableColumns();
            int cellWidth = Math.max(1, w / columns);
            for (int index = 0; index < rewards.size(); index++) {
                int rewardIndex = index;
                int column = index % columns, row = index / columns;
                int bx = x + column * cellWidth;
                int by = ROWS_TOP + row * rowHeight - scroll;
                var tile = new StyledButton(bx, by, cellWidth, rowHeight, Component.empty(),
                        ignored -> editReward(rewardIndex), styles, "rewards-tile-" + index, "toolbar-button");
                tile.setTooltip(Tooltip.create(rewardTileTooltip(rewards.get(index))));
                addRenderableWidget(tile);
                rowWidgets.add(tile);
            }
        } else for (int row = 0; row < rewards.size(); row++) {
            int index = row;
            Draft draft = rewards.get(index);
            int headerY = rowY(index);
            int y = headerY + SUMMARY_HEIGHT;
            int firstWidget = children().size();
            boolean open = expanded.contains(draft);
            Component summary = text("reward_type." + draft.type).copy().append("  ")
                    .append(rewardTileTooltip(draft));
            var toggle = new StyledButton(x + 30, headerY + 4, w - 60, 24, summary, ignored -> {
                if (!expanded.add(draft)) expanded.remove(draft);
                init();
            }, styles, "rewards-toggle-" + index) {
                @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
                    String label = font.plainSubstrByWidth(getMessage().getString(), getWidth() - 51);
                    int tx = getX() + 46;
                    g.drawString(font, label, tx, getY() + 8, color, false);
                    int cx = getX() + 10, cy = getY() + 12;
                    for (int i = -3; i <= 3; i++) {
                        int dx = open ? i : 2 - Math.abs(i);
                        int dy = open ? 2 - Math.abs(i) : i;
                        g.fill(cx + dx, cy + dy, cx + dx + 1, cy + dy + 1, QuestConfigScreen.accent());
                    }
                    QuestIcons.render(g, QuestRewardsScreen.icon(draft.type, draft.item), getX() + 23, getY() + 4, 16);
                }
            };
            toggle.setTooltip(Tooltip.create(summary));
            addRenderableWidget(toggle.extraCss(QuestConfigScreen.CONTROL_CSS)).active = pending == null;
            button("rewards-remove-" + index, "\u00d7", "delete", x + w - 26, headerY + 6, 22, () -> {
                expanded.remove(draft);
                rewards.remove(index);
                init();
            });
            if (open) {
            int actionLeft = x + w - 58;
            int typeWidth = Math.max(90, Math.min(260, actionLeft - x - 42));
            addRenderableWidget(new StyledChoiceButton<>(x + 34, y + 8, typeWidth, 22,
                    text("rewards.type"), itemsOnly ? List.of("item")
                    : mailSaved != null ? QuestRewards.TYPES.stream()
                            .filter(type -> !type.equals("mail") && !type.equals("loot_choice")).toList()
                            : QuestRewards.TYPES.stream().filter(type -> !type.equals("loot_choice")
                            || draft.type.equals("loot_choice")).toList(),
                    draft.type, value -> text("reward_type." + value),
                    value -> {
                        draft.type = value;
                        draft.item = defaultTarget(value);
                        draft.count = "1";
                        draft.level = "1";
                        draft.particles = true;
                        draft.quality = "auto";
                        draft.background = "";
                        init();
                    }, styles, "rewards-type-" + index,
                    value -> icon(value, defaultTarget(value)))).active = pending == null;
            if (draft.type.equals("item")) {
                var picker = button("rewards-pick-" + index, "...", "item_picker.title", actionLeft, y + 8, 24,
                        () -> minecraft.setScreen(QuestScreen.pickResource(this, draft.item, true,
                                value -> draft.item = value)));
                picker.active &= pending == null;
            } else if (draft.type.equals("loot")) {
                var lootMode = new StyledChoiceButton<>(x + 34, y + 64, Math.min(190, w / 3), 20,
                        text("rewards.loot_mode"), List.of("default", "random", "choice"), draft.lootMode,
                        value -> text("rewards.loot_mode." + value), value -> {
                            draft.lootMode = value;
                            init();
                        }, styles, "rewards-loot-mode-" + index);
                lootMode.active = pending == null;
                lootMode.setTooltip(Tooltip.create(text("rewards.loot_mode_hint")));
                addRenderableWidget(lootMode);
                var pickLoot = button("rewards-pick-" + index, "...", "loot.title", actionLeft, y + 8, 24,
                        () -> minecraft.setScreen(new QuestLootScreen(this, draft.item,
                                value -> {
                                    draft.item = value;
                                    init();
                                })));
                pickLoot.active &= pending == null;
            } else if (draft.type.equals("mail")) {
                button("rewards-pick-" + index, "...", "mailbox.template_pick", actionLeft, y + 8, 24,
                        () -> {
                            ClientMailbox.requestTemplates();
                            minecraft.setScreen(new QuestValuePickerScreen(this,
                                    text("mailbox.template_pick").getString(), "mail_templates",
                                    () -> ClientMailbox.templates().stream()
                                            .map(mail -> new QuestValuePickerScreen.Option(
                                                    mail.id(), mail.subject())).toList(),
                                    draft.item, value -> { draft.item = value; init(); }));
                        });
            } else {
                if (taskReward(draft.type)) {
                    addRenderableWidget(new EditorIconButton(actionLeft, y + 7, text("task_picker.title"),
                            () -> selectTask(draft), styles, "rewards-pick-" + index, "choose").dark())
                            .active = pending == null;
                } else if (draft.type.equals("command") || draft.type.equals("function")
                        || draft.type.equals("script")) {
                    int editX = actionLeft;
                    if (draft.type.equals("function") || draft.type.equals("script")) {
                        var folder = new EditorIconButton(actionLeft - 28, y + 8,
                                text("rewards.reward_open_folder"), () -> openRewardFolder(draft),
                                styles, "rewards-open-folder-" + index, "folder");
                        folder.active = pending == null;
                        folder.setTooltip(Tooltip.create(text("rewards.reward_open_folder_hint")));
                        addRenderableWidget(folder);
                        editX -= 28;
                    }
                    var edit = new EditorIconButton(editX, y + 8,
                            text("rewards.edit_source"), () -> editSource(draft),
                            styles, "rewards-edit-source-" + index, "edit");
                    edit.active = pending == null;
                    addRenderableWidget(edit);
                }
            }
            int countWidth = Math.max(68, Math.min(100, w / 8));
            int countX = x + w - countWidth - 40;
            int targetX = x + 34;
            int targetWidth = Math.max(48, countX - targetX - 8);
            String targetValue = draft.type.equals("loot") ? lootTableName(draft.item) : draft.item;
            var item = new SuggestedEditBox(this, font, targetX, y + 36, targetWidth, 22,
                    text("rewards.target"), draft.type);
            if (draft.type.equals("item") || taskReward(draft.type)) item.withoutMenu();
            item.setMaxLength(8192);
            item.setValue(targetValue);
            item.setHint(text("rewards.target"));
            if (!draft.type.equals("loot")) item.setResponder(value -> draft.item = value);
            item.setEditable(pending == null && !sourceReward(draft.type) && !draft.type.equals("loot"));
            addRenderableWidget(item);
            EditBox count = new SuggestedEditBox(this, font, countX, y + 36, countWidth, 22,
                    text("create.reward_count"), "count");
            count.setMaxLength(7);
            count.setValue(draft.count);
            count.setHint(text("create.reward_count"));
            count.setTooltip(Tooltip.create(text("create.reward_count")));
            count.setResponder(value -> draft.count = value);
            count.setEditable(pending == null);
            addRenderableWidget(count);
            if (draft.type.equals("effect")) {
                var level = new SuggestedEditBox(this, font, x + 34, y + 64, 76, 20,
                        text("rewards.effect_level"), "count");
                level.setHint(text("rewards.effect_level"));
                level.setTooltip(Tooltip.create(text("rewards.effect_level")));
                level.setMaxLength(3);
                level.setValue(draft.level);
                level.setResponder(value -> draft.level = value);
                addRenderableWidget(level);
                addRenderableWidget(Checkbox.builder(text("rewards.effect_particles"), font)
                        .pos(x + 122, y + 64).selected(draft.particles)
                        .onValueChange((box, value) -> draft.particles = value).build());
            }
            if (draft.type.equals("item")) {
                int qualityWidth = qualityWidth(w);
                addRenderableWidget(new StyledChoiceButton<>(x + 34, y + 64, qualityWidth, 20,
                        text("rewards.quality"), QuestRewardQuality.VALUES, draft.quality,
                        value -> text("rewards.quality." + (value.isBlank() ? "auto" : value)),
                        value -> {
                            draft.quality = value;
                            draft.background = "";
                            init();
                        }, styles, "rewards-quality-" + index)).active = pending == null;
                if (mailSaved == null) {
                    int colorX = colorX(x, w);
                    int colorWidth = Math.max(60, x + w - 40 - colorX);
                    var background = new SuggestedEditBox(this, font, colorX, y + 64,
                            Math.max(44, colorWidth - 16), 20, text("rewards.background"), "color");
                    background.setMaxLength(7);
                    background.setHint(text("rewards.background"));
                    background.setValue(draft.background);
                    background.setTooltip(Tooltip.create(text("rewards.background")));
                    background.setResponder(value -> draft.background = value);
                    background.setEditable(pending == null);
                    addRenderableWidget(background);
                }
            }
            if (mailSaved != null) {
                addRenderableWidget(Checkbox.builder(text("mailbox.reward_visible"), font)
                        .pos(x + 34, y + 94)
                        .maxWidth((w - 54) / 2).selected(!draft.hidden)
                        .onValueChange((box, value) -> { draft.hidden = !value; init(); }).build());
                var popup = addRenderableWidget(Checkbox.builder(text("mailbox.reward_popup"), font)
                        .pos(x + w / 2, y + 94)
                        .maxWidth((w - 54) / 2)
                        .selected(!draft.hidden && !draft.hidePopup && (draft.type.equals("item") || draft.type.equals("loot")))
                        .onValueChange((box, value) -> draft.hidePopup = !value).build());
                popup.active = !draft.hidden && (draft.type.equals("item") || draft.type.equals("loot"));
            } else {
                var displayed = Checkbox.builder(text("rewards.displayed"), font)
                        .pos(x + 34, y + 92).selected(draft.displayed)
                        .onValueChange((box, value) -> { draft.displayed = value; }).build();
                displayed.active = pending == null;
                displayed.setTooltip(Tooltip.create(text("rewards.displayed_hint")));
                addRenderableWidget(displayed);
                var claimMode = new StyledChoiceButton<>(x + Math.min(310, w / 3), y + 90,
                        Math.max(190, Math.min(260, w / 3)), 20, text("rewards.claim_mode"),
                        List.of("default", "manual", "automatic"), draft.claimMode,
                        value -> text("rewards.claim_mode." + value),
                        value -> draft.claimMode = value, styles, "rewards-claim-mode-" + index);
                claimMode.active = pending == null;
                claimMode.setTooltip(Tooltip.create(text("rewards.claim_mode_hint")));
                addRenderableWidget(claimMode);
            }
            }
            children().subList(firstWidget, children().size()).stream()
                    .filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast).forEach(widget -> {
                        rowWidgets.add(widget);
                        if (widget instanceof StyledChoiceButton<?> choice)
                            choice.extraCss(QuestConfigScreen.CONTROL_CSS);
                    });
        }
        int footerWidth = Math.min(120, (w - 8) / 2);
        action("rewards-cancel", "cancel", x + w - 2 * footerWidth - 8, height - 30, footerWidth, this::onClose);
        action("rewards-save", pending == null ? "save" : "saving",
                x + w - footerWidth, height - 30, footerWidth, this::save);
        if (editingReward >= 0 && editDraft != null) {
            int start = children().size();
            for (var child : children()) if (child instanceof AbstractWidget widget) widget.active = false;
            initRewardDialog();
            for (var child : children().subList(start, children().size()))
                if (child instanceof AbstractWidget widget) dialogWidgets.add(widget);
        }
    }

    private static boolean taskReward(String type) {
        return List.of("unlock", "lock", "complete").contains(type);
    }

    private void selectTask(Draft draft) {
        boolean single = draft.type.equals("complete");
        var picker = new QuestTaskPickerScreen(this, draft.item, single ? "" : questId,
                ids -> draft.item = String.join(", ", ids));
        minecraft.setScreen(single ? picker.singleSelectionOnly() : picker);
    }

    private Component rewardTileTooltip(Draft draft) {
        String target = displayTarget(draft.type, draft.item);
        return Component.literal(QuestIcons.displayName(target) + " ×" + draft.count);
    }

    private static boolean displayableReward(QuestDefinition.Reward reward) {
        return reward != null && !(reward.type().equals("item") && reward.item().isBlank());
    }

    private static String displayTarget(String type, String target) {
        if (type.equals("loot")) {
            try {
                var table = LootRewardTooltip.table(target);
                if (table != null) return LootDefinition.title(table.id(), table.name()).getString();
            } catch (RuntimeException ignored) {
            }
        }
        return target == null || target.isBlank() ? icon(type, target == null ? "" : target) : target;
    }

    private static String lootTableName(String target) {
        try {
            var table = LootRewardTooltip.table(target);
            if (table != null && !table.name().isBlank()) return LootDefinition.title(table.id(), table.name()).getString();
        } catch (RuntimeException ignored) {
        }
        return text("loot.inline_table").getString();
    }

    private void editReward(int index) {
        if (pending != null || index < 0 || index >= rewards.size()) return;
        editingReward = index;
        editDraft = new Draft(rewards.get(index));
        init();
    }

    private int dialogWidth() { return Math.min(420, width - 32); }
    private int dialogHeight() { return Math.min(212, height - 24); }
    private int dialogLeft() { return (width - dialogWidth()) / 2; }
    private int dialogTop() { return (height - dialogHeight()) / 2; }

    private void initRewardDialog() {
        int x = dialogLeft() + 18, y = dialogTop() + 40, w = dialogWidth() - 36;
        var type = new StyledChoiceButton<>(x, y, Math.min(220, w - 4), 22,
                text("rewards.type"), itemsOnly ? List.of("item")
                        : QuestRewards.TYPES.stream().filter(rewardType -> !rewardType.equals("loot_choice")
                        || editDraft.type.equals("loot_choice")).toList(),
                editDraft.type, value -> text("reward_type." + value), value -> {
                    editDraft.type = value;
                    editDraft.item = defaultTarget(value);
                    editDraft.count = "1";
                    editDraft.level = "1";
                    editDraft.particles = true;
                    editDraft.quality = "auto";
                    editDraft.background = "";
                    editDraft.lootMode = "default";
                    init();
                }, styles, "rewards-dialog-type");
        addRenderableWidget(type.extraCss(QuestConfigScreen.CONTROL_CSS));
        y += 30;

        if (editDraft.type.equals("item")) {
            addRenderableWidget(new StyledButton(x, y, w - 94, 22,
                    Component.literal(QuestIcons.displayName(editDraft.item)),
                    ignored -> minecraft.setScreen(QuestScreen.pickResource(this, editDraft.item, true,
                            value -> { editDraft.item = value; init(); })),
                    styles, "rewards-dialog-item", "toolbar-button").leadingIcon(editDraft.item)
                    .extraCss(QuestConfigScreen.CONTROL_CSS));
            var count = dialogField(editDraft.count, x + w - 86, y, 86, 22, "create.reward_count");
            count.setMaxLength(7);
            count.setResponder(value -> editDraft.count = value);
            addRenderableWidget(count);
            y += 30;
            var quality = new StyledChoiceButton<>(x, y, Math.min(180, w / 2 - 4), 20,
                    text("rewards.quality"), QuestRewardQuality.VALUES, editDraft.quality,
                    value -> text("rewards.quality." + (value.isBlank() ? "auto" : value)),
                    value -> { editDraft.quality = value; editDraft.background = ""; init(); },
                    styles, "rewards-dialog-quality");
            addRenderableWidget(quality.extraCss(QuestConfigScreen.CONTROL_CSS));
            var background = dialogField(editDraft.background, x + w / 2, y, w - w / 2, 20,
                    "rewards.background");
            background.setMaxLength(7);
            background.setResponder(value -> editDraft.background = value);
            addRenderableWidget(background);
        } else if (editDraft.type.equals("loot")) {
            var target = dialogField(lootTableName(editDraft.item), x, y, w - 72, 22, "rewards.target");
            target.setEditable(false);
            addRenderableWidget(target);
            var inspect = new EditorIconButton(x + w - 66, y, text("rewards.details"),
                    () -> minecraft.setScreen(LootTablePopupScreen.inspect(this, editDraft.value())),
                    styles, "rewards-dialog-loot-inspect", "visual");
            inspect.setTooltip(Tooltip.create(text("rewards.details")));
            addRenderableWidget(inspect);
            button("rewards-dialog-loot-pick", "...", "loot.title", x + w - 32, y, 32,
                    () -> minecraft.setScreen(new QuestLootScreen(this, editDraft.item, value -> {
                        editDraft.item = value;
                        init();
                    })));
            y += 30;
            var lootMode = new StyledChoiceButton<>(x, y, Math.min(220, w - 90), 20,
                    text("rewards.loot_mode"), List.of("default", "random", "choice"), editDraft.lootMode,
                    value -> text("rewards.loot_mode." + value),
                    value -> editDraft.lootMode = value, styles, "rewards-dialog-loot-mode");
            lootMode.setTooltip(Tooltip.create(text("rewards.loot_mode_hint")));
            addRenderableWidget(lootMode.extraCss(QuestConfigScreen.CONTROL_CSS));
            var count = dialogField(editDraft.count, x + w - 82, y, 82, 20, "create.reward_count");
            count.setResponder(value -> editDraft.count = value);
            addRenderableWidget(count);
        } else {
            boolean pickTask = taskReward(editDraft.type);
            var target = dialogField(editDraft.item, x, y, w - (pickTask ? 30 : 0), 22, "rewards.target");
            target.setResponder(value -> editDraft.item = value);
            addRenderableWidget(target);
            if (pickTask) addRenderableWidget(new EditorIconButton(x + w - 24, y - 1,
                    text("task_picker.title"), () -> selectTask(editDraft), styles,
                    "rewards-dialog-task-pick", "choose").dark());
            y += 30;
            var count = dialogField(editDraft.count, x, y, 86, 20, "create.reward_count");
            count.setResponder(value -> editDraft.count = value);
            addRenderableWidget(count);
            if (editDraft.type.equals("effect")) {
                var level = dialogField(editDraft.level, x + 94, y, 70, 20, "rewards.effect_level");
                level.setMaxLength(3);
                level.setResponder(value -> editDraft.level = value);
                addRenderableWidget(level);
                addRenderableWidget(Checkbox.builder(text("rewards.effect_particles"), font)
                        .pos(x + 172, y).maxWidth(w - 172).selected(editDraft.particles)
                        .onValueChange((box, value) -> editDraft.particles = value).build());
            }
        }
        int footerY = dialogTop() + dialogHeight() - 32;
        addRenderableWidget(Checkbox.builder(text("rewards.displayed"), font)
                .pos(x, footerY - 30).maxWidth(w / 2).selected(editDraft.displayed)
                .onValueChange((box, value) -> editDraft.displayed = value).build());
        addRenderableWidget(new StyledChoiceButton<>(x + w / 2, footerY - 30, w - w / 2, 20,
                text("rewards.claim_mode"), List.of("default", "manual", "automatic"), editDraft.claimMode,
                value -> text("rewards.claim_mode." + value), value -> editDraft.claimMode = value,
                styles, "rewards-dialog-claim-mode").extraCss(QuestConfigScreen.CONTROL_CSS));
        int buttonWidth = Math.min(120, (w - 8) / 2);
        action("rewards-dialog-cancel", "cancel", x + w - 2 * buttonWidth - 8,
                footerY, buttonWidth, this::closeRewardDialog);
        action("rewards-dialog-apply", "dialog.confirm", x + w - buttonWidth, footerY, buttonWidth, () -> {
            if (editingReward == rewards.size()) {
                rewards.add(editDraft);
                scroll = maxScroll();
            } else {
                rewards.set(editingReward, editDraft);
            }
            closeRewardDialog();
        });
    }

    private EditBox dialogField(String value, int x, int y, int w, int h, String label) {
        var field = new SuggestedEditBox(this, font, x, y, w, h, text(label), "reward-dialog");
        field.withoutMenu();
        field.setMaxLength(8192);
        field.setValue(value == null ? "" : value);
        field.setHint(text(label));
        field.setTooltip(Tooltip.create(text(label)));
        return field;
    }

    private void closeRewardDialog() {
        editingReward = -1;
        editDraft = null;
        init();
    }

    private StyledButton button(String id, String symbol, String tooltip, int x, int y, int w, Runnable action) {
        var button = new StyledButton(x, y, w, 20, Component.literal(symbol),
                ignored -> action.run(), styles, id).extraCss(QuestConfigScreen.CONTROL_CSS);
        button.setTooltip(Tooltip.create(text(tooltip)));
        button.active = pending == null;
        return addRenderableWidget(button);
    }

    private StyledButton action(String id, String label, int x, int y, int w, Runnable run) {
        var button = new StyledButton(x, y, w, 22, text(label), ignored -> run.run(), styles, id)
                .extraCss(QuestConfigScreen.CONTROL_CSS);
        button.active = pending == null;
        return addRenderableWidget(button);
    }

    private static boolean sourceReward(String type) {
        return type.equals("command") || type.equals("function") || type.equals("script");
    }

    private static int qualityWidth(int panelWidth) { return Math.min(136, Math.max(112, panelWidth / 3)); }
    private static int colorX(int left, int panelWidth) { return left + 34 + qualityWidth(panelWidth) + 10; }

    private void editSource(Draft draft) {
        try {
            if (draft.type.equals("command")) {
                minecraft.setScreen(new QuestRewardTextEditorScreen(this,
                        text("reward_type.command"), draft.item, null,
                        value -> CompletableFuture.completedFuture(
                                !value.isBlank() && !value.contains("\n") && !value.contains("\r")),
                        value -> {
                            draft.item = value;
                            init();
                        }));
                return;
            }
            if (draft.type.equals("script")) {
                var server = minecraft.getSingleplayerServer();
                var player = minecraft.player;
                if (server == null || player == null) {
                    error = "create.error.permission";
                    return;
                }
                minecraft.setScreen(new QuestScriptFileScreen(this, draft.item,
                        xtdpotato.xero_quest_journal.core.model.QuestScriptReference.Kind.REWARD_FILE));
                return;
            }
            ResourceLocation id = ResourceLocation.tryParse(draft.item);
            var server = minecraft.getSingleplayerServer();
            if (id == null || server == null) {
                error = "create.error.reward";
                return;
            }
            Path file = findFunctionFile(server.getWorldPath(LevelResource.DATAPACK_DIR), id);
            if (file == null || !Files.isRegularFile(file)) {
                error = "create.error.reward";
                return;
            }
            String source = Files.readString(file);
            minecraft.setScreen(new QuestRewardTextEditorScreen(this,
                    text("reward_type.function"), source, file,
                    value -> CompletableFuture.supplyAsync(() -> {
                                try {
                                    AtomicFiles.write(file, value, true);
                                    return true;
                                } catch (Exception failure) {
                                    return false;
                                }
                            }, server)
                            .thenCompose(written -> written
                                    ? server.reloadResources(server.getPackRepository().getSelectedIds())
                                    .thenApply(ignored -> true)
                                    : CompletableFuture.completedFuture(false)),
                    value -> init()));
        } catch (Exception failure) {
            error = "create.error.reward";
        }
    }

    private static Path findFunctionFile(Path datapacks, ResourceLocation id) {
        if (datapacks == null || !Files.isDirectory(datapacks)) return null;
        String suffix = "/data/" + id.getNamespace() + "/function/" + id.getPath() + ".mcfunction";
        try (var paths = Files.walk(datapacks)) {
            return paths.filter(Files::isRegularFile)
                    .filter(path -> {
                        Path normalized = path.toAbsolutePath().normalize();
                        String value = normalized.toString().replace('\\', '/');
                        return value.endsWith(suffix);
                    })
                    .findFirst().orElse(null);
        } catch (Exception failure) {
            return null;
        }
    }

    private void openRewardFolder(Draft draft) {
        try {
            Path folder;
            if (draft.type.equals("script")) {
                Path root = QuestConfig.root().resolve("scripts").toAbsolutePath().normalize();
                Path script = root.resolve(draft.item).normalize();
                if (!script.startsWith(root)) {
                    error = "create.error.reward";
                    return;
                }
                folder = script.getParent() == null ? root : script.getParent();
                Files.createDirectories(folder);
            } else {
                var server = minecraft.getSingleplayerServer();
                ResourceLocation id = ResourceLocation.tryParse(draft.item);
                if (server == null || id == null) {
                    error = "create.error.reward";
                    return;
                }
                Path datapacks = server.getWorldPath(LevelResource.DATAPACK_DIR);
                Path file = findFunctionFile(datapacks, id);
                if (file != null) folder = file.toAbsolutePath().normalize().getParent();
                else {
                    folder = datapacks.resolve("xero_quest_journal/data")
                            .resolve(id.getNamespace()).resolve("function");
                    Path parentPath = Path.of(id.getPath()).getParent();
                    if (parentPath != null) folder = folder.resolve(parentPath);
                    folder = folder.toAbsolutePath().normalize();
                    Files.createDirectories(folder);
                }
            }
            Util.getPlatform().openFile(folder.toFile());
        } catch (Exception failure) {
            error = "create.error.save";
        }
    }

    private void save() {
        if (pending != null) return;
        if (minecraft.player == null || !minecraft.player.hasPermissions(2)
                || draftSaved == null && minecraft.getSingleplayerServer() == null) {
            error = "create.error.permission";
            return;
        }
        try {
            List<QuestDefinition.Reward> values = rewards.stream().map(draft -> draft.value()).toList();
            if (values.stream().anyMatch(reward -> !QuestRewards.valid(reward))) {
                error = "create.error.reward";
                return;
            }
            if (draftSaved != null) {
                if (mailSaved != null) mailSaved.accept(rewards.stream().map(draft -> {
                    var reward = draft.value();
                    return new MailboxRuntime.Attachment(reward.type(), reward.item(),
                            reward.count(), false, draft.hidden, draft.hidePopup,
                            reward.quality(), reward.background());
                }).toList());
                else draftSaved.accept(values, mode);
                minecraft.setScreen(parent);
                return;
            }
            var server = minecraft.getSingleplayerServer();
            var player = minecraft.player.getUUID();
            String rewardMode = mode;
            pending = CompletableFuture.supplyAsync(() -> {
                String hash = expectedHash;
                try {
                    String latestSource = QuestRepository.source(questId);
                    String latestHash = QuestRepository.fingerprint(latestSource);
                    if (!hash.equals(latestHash)) {
                        var latest = QuestRepository.parseDefinition(QuestRepository.fileOf(questId), latestSource);
                        if (!latest.rewards().equals(originalRewards) || !latest.rewardMode().equals(originalMode))
                            return new QuestAuthoring.Result("", "screen.xero_quest_journal.create.error.conflict");
                        hash = latestHash;
                    }
                } catch (Exception failure) {
                    return new QuestAuthoring.Result("", "screen.xero_quest_journal.create.error.save");
                }
                return QuestAuthoring.editRewards(server.getPlayerList().getPlayer(player), questId, hash, values, rewardMode);
            }, server);
            error = null;
            init();
        } catch (IllegalArgumentException invalid) {
            error = "create.error.reward";
        }
    }

    @Override
    public void tick() {
        if (pending == null || !pending.isDone()) return;
        QuestAuthoring.Result result;
        try {
            result = pending.join();
        } catch (Exception failure) {
            result = new QuestAuthoring.Result("", "screen.xero_quest_journal.create.error.save");
        }
        pending = null;
        if (result.successful()) {
            minecraft.setScreen(parent);
        } else {
            error = result.error().replace("screen.xero_quest_journal.", "");
            init();
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (scrollChoicePopup(x, y, horizontal, vertical)) return true;
        if (editingReward >= 0) return true;
        if (pending == null && rowsViewport().contains(x, y)) {
            motion.wheel(vertical * (tableMode ? rowHeight : 44));
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (clickChoicePopup(x, y, button)) return true;
        if (editingReward >= 0) {
            if (!dialogBounds().contains(x, y)) return true;
            return super.mouseClicked(x, y, button);
        }
        if (button == 0 && pending == null && !tableMode && rowsViewport().contains(x, y)
                && x < left() + 28) {
            for (int index = 0; index < rewards.size(); index++) {
                if (y < rowY(index) || y >= rowY(index) + SUMMARY_HEIGHT) continue;
                dragReward = index;
                dragY = y;
                dragFrame = System.nanoTime();
                motion.freeze();
                updateDrop();
                return true;
            }
        }
        if (button == 0 && pending == null && maxScroll() > 0
                && x >= left() + panelWidth() && x < left() + panelWidth() + 9
                && y >= ROWS_TOP && y < ROWS_TOP + viewportHeight()) {
            scrollbarDragging = true;
            thumbOffset = y >= thumbTop() && y < thumbTop() + thumbHeight()
                    ? y - thumbTop() : thumbHeight() / 2.0;
            scrollTo(y);
            return true;
        }
        if (button == 0 && pending == null && rowsViewport().contains(x, y)
                && !(getChildAt(x, y).orElse(null) instanceof EditBox)) {
            listDragging = true;
            listMoved = false;
            listStartX = x; listStartY = y; listStartScroll = motion.position();
            motion.freeze();
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (dragChoicePopup(x, y, button, dx, dy)) return true;
        if (editingReward >= 0) return super.mouseDragged(x, y, button, dx, dy);
        if (button == 0 && dragReward >= 0) {
            dragY = y;
            updateDrop();
            return true;
        }
        if (button == 0 && listDragging) {
            listMoved |= Math.abs(y - listStartY) >= 4;
            if (listMoved) { motion.jump(listStartScroll + listStartY - y); moveRows(); }
            return true;
        }
        if (button == 0 && scrollbarDragging) {
            scrollTo(y);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (releaseChoicePopup(x, y, button)) return true;
        if (editingReward >= 0) return super.mouseReleased(x, y, button);
        if (button == 0 && dragReward >= 0) {
            int from = dragReward;
            dragReward = -1;
            if (rowsViewport().contains(x, y)) {
                int to = dropSlot > from ? dropSlot - 1 : dropSlot;
                if (to != from) {
                    rewards.add(to, rewards.remove(from));
                    init();
                }
            }
            return true;
        }
        if (button == 0 && listDragging) {
            listDragging = false;
            if (!listMoved && rowsViewport().contains(x, y) && Math.abs(x - listStartX) < 4) {
                super.mouseClicked(listStartX, listStartY, button);
                super.mouseReleased(x, y, button);
            }
            return true;
        }
        if (button == 0 && scrollbarDragging) {
            scrollbarDragging = false;
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    private void updateDrop() {
        dropSlot = 0;
        while (dropSlot < rewards.size() && dragY >= (rowY(dropSlot) + rowY(dropSlot + 1)) / 2.0) dropSlot++;
    }

    private void advanceReorder() {
        if (dragReward < 0) return;
        long now = System.nanoTime();
        double seconds = Math.min(.05, (now - dragFrame) / 1e9);
        dragFrame = now;
        int top = ROWS_TOP + 18, bottom = ROWS_TOP + viewportHeight() - 18;
        double speed = dragY < top ? -Math.min(24, top - dragY)
                : dragY > bottom ? Math.min(24, dragY - bottom) : 0;
        if (speed != 0) {
            motion.jump(motion.position() + speed * 14 * seconds);
            moveRows();
            updateDrop();
        }
    }

    @Override
    protected void renderContents(GuiGraphics g, int x, int y, float tick) {
        if (renderingDialog) {
            renderRewardDialog(g, x, y, tick);
            return;
        }
        if (editingReward >= 0 && !renderingBase) {
            // The screen entrance can render before the popup compositor is active.
            renderPopupBase(g, x, y, tick);
            renderRewardDialog(g, x, y, tick);
            return;
        }
        if (hasChoicePopup()) motion.freeze();
        motion.advance();
        moveRows();
        if (!renderingBase) advanceReorder();
        super.renderContents(g, x, y, tick);
        int left = left(), w = panelWidth();
        if (mailSaved == null && !tableMode) {
            int colorX = colorX(left, w), colorWidth = Math.max(60, left + w - 40 - colorX);
            g.enableScissor(rowsViewport().left(), rowsViewport().top(), rowsViewport().right(), rowsViewport().bottom());
            for (int row = 0; row < rewards.size(); row++) {
                var draft = rewards.get(row);
                if (!visibleRow(row) || !expanded.contains(draft)
                        || !draft.type.equals("item") || draft.background.isBlank()) continue;
                int top = rowY(row) + SUMMARY_HEIGHT + 64;
                int swatch = Math.max(8, Math.min(12, colorWidth - 4));
                int color;
                try { color = 0xFF000000 | Integer.parseInt(draft.background.strip().substring(1), 16); }
                catch (RuntimeException invalid) { color = 0xFF555963; }
                g.fill(colorX + colorWidth - swatch, top + 5, colorX + colorWidth - 2, top + 5 + swatch, color);
                g.renderOutline(colorX + colorWidth - swatch, top + 5, swatch, swatch, 0xFFD8DDE5);
            }
            g.disableScissor();
        }
        int accent = QuestConfigScreen.accent();
        g.fill(left, 10, left + 2, 24, accent);
        g.drawString(font, mailSaved == null ? title : text("graph.mail.attachments"), left + 10, 13, accent, false);
        g.enableScissor(rowsViewport().left(), rowsViewport().top(), rowsViewport().right(), rowsViewport().bottom());
        if (tableMode) {
            int columns = tableColumns();
            int cellWidth = Math.max(1, w / columns);
            int firstRow = scroll / rowHeight;
            for (int row = firstRow; row < contentRows()
                    && row * rowHeight - scroll < viewportHeight(); row++) {
                int rowY = ROWS_TOP + row * rowHeight - scroll;
                for (int column = 0; column < columns; column++) {
                    int index = row * columns + column;
                    if (index >= rewards.size()) break;
                    Draft draft = rewards.get(index);
                    int cellX = left + column * cellWidth;
                    int iconSize = Math.min(36, Math.min(cellWidth, rowHeight) - 8);
                    QuestIcons.render(g, icon(draft.type, draft.item),
                            cellX + (cellWidth - iconSize) / 2,
                            rowY + (rowHeight - iconSize) / 2, iconSize);
                    if (!draft.count.equals("1"))
                        g.drawString(font, draft.count, cellX + cellWidth - font.width(draft.count) - 3,
                                rowY + rowHeight - font.lineHeight - 2, RewardEditorTheme.TEXT);
                }
            }
        } else {
            for (int row = 0; row < rewards.size(); row++) {
                if (!visibleRow(row)) continue;
                int gripY = rowY(row) + 11;
                for (int dot = 0; dot < 3; dot++) {
                    int dy = gripY + 4 * dot;
                    g.fill(left + 10, dy, left + 12, dy + 2, accent);
                    g.fill(left + 15, dy, left + 17, dy + 2, accent);
                }
            }
            if (dragReward >= 0) g.fill(left + 2, rowY(dropSlot) - 1, left + w - 2, rowY(dropSlot) + 1, accent);
        }
        if (rewards.isEmpty()) g.drawString(font, text("rewards.empty"), left + 14, ROWS_TOP + 16,
                RewardEditorTheme.MUTED);
        g.disableScissor();
        if (maxScroll() > 0) {
            int track = viewportHeight();
            g.fill(left + w + 3, ROWS_TOP, left + w + 6, ROWS_TOP + track, 0xFF39343E);
            g.fill(left + w + 3, thumbTop(), left + w + 6, thumbTop() + thumbHeight(), accent);
        }
        if (error != null) g.drawString(font, font.plainSubstrByWidth(text(error).getString(), w),
                left, height - 46, 0xFFFF7777);
    }
    private void moveRows() {
        int next = motion.pixels(), delta = scroll - next;
        rowWidgets.forEach(widget -> widget.setY(widget.getY() + delta));
        scroll = next;
    }

    @Override
    public void renderBackground(GuiGraphics g, int x, int y, float tick) {
        backdrop(g, 0xF0211F25);
        int left = left(), width = panelWidth();
        var viewport = rowsViewport();
        int band = QuestConfigScreen.themeColor("header", 0xEC2D2A31);
        g.fill(0, 0, this.width, 33, band);
        g.fill(0, 32, this.width, 33, 0xFF554B53);
        g.fill(0, height - 39, this.width, height, band);
        g.fill(0, height - 39, this.width, height - 38, 0xFF554B53);
        g.fill(left, ROWS_TOP, left + width, viewport.bottom(),
                QuestConfigScreen.themeColor("panel", 0xFF25232A));
        if (!tableMode) {
            g.enableScissor(viewport.left(), viewport.top(), viewport.right(), viewport.bottom());
            for (int row = 0; row < rewards.size(); row++) {
                if (!visibleRow(row)) continue;
                int top = rowY(row), bottom = rowY(row + 1);
                g.fill(left + 1, top, left + width - 1, bottom - 2, row == dragReward ? 0xFF443A40 : 0xFF2B282F);
                g.fill(left + 1, bottom - 2, left + width - 1, bottom - 1, 0xFF554B53);
            }
            g.disableScissor();
        }
    }

    private Viewport dialogBounds() {
        return viewport(dialogLeft() - 4, dialogTop() - 4,
                dialogLeft() + dialogWidth() + 4, dialogTop() + dialogHeight() + 4);
    }
    @Override protected Object popupKey() { return editingReward < 0 ? null : editDraft; }
    @Override protected boolean isolatePopupSurface(Object key) { return key instanceof Draft; }
    @Override protected Viewport popupBounds() { return editingReward < 0 ? super.popupBounds() : dialogBounds(); }
    @Override protected int popupScrimColor() { return 0x8013161D; }

    @Override public void renderPopupBase(GuiGraphics g, int mouseX, int mouseY, float delta) {
        renderingBase = true;
        try { renderContents(g, -10000, -10000, delta); }
        finally { renderingBase = false; }
    }
    @Override protected void renderPopupSurface(GuiGraphics g, int mouseX, int mouseY, float delta) {
        renderingDialog = true;
        try { super.renderPopupSurface(g, mouseX, mouseY, delta); }
        finally { renderingDialog = false; }
    }

    private void renderRewardDialog(GuiGraphics g, int mouseX, int mouseY, float delta) {
        g.fill(dialogLeft(), dialogTop(), dialogLeft() + dialogWidth(), dialogTop() + dialogHeight(), 0xFF2C292F);
        g.fill(dialogLeft(), dialogTop(), dialogLeft() + dialogWidth(), dialogTop() + 2, QuestConfigScreen.accent());
        g.renderOutline(dialogLeft(), dialogTop(), dialogWidth(), dialogHeight(), 0xFF62555A);
        g.drawString(font, text(editingReward == rewards.size() ? "add_rewards" : "rewards.edit_item"),
                dialogLeft() + 18, dialogTop() + 14,
                QuestConfigScreen.accent());
        dialogWidgets.forEach(widget -> widget.render(g, mouseX, mouseY, delta));
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (dragReward >= 0 && key == GLFW.GLFW_KEY_ESCAPE) {
            dragReward = -1;
            return true;
        }
        if (editingReward >= 0 && key == GLFW.GLFW_KEY_ESCAPE) {
            closeRewardDialog();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
    @Override public void onClose() {
        if (editingReward >= 0) closeRewardDialog();
        else if (pending == null) closeTo(parent);
    }
    @Override public boolean isPauseScreen() { return false; }

    private static final class Draft {
        String type;
        String item;
        String count;
        String level = "1";
        String quality = "";
        String background = "";
        boolean particles = true;
        boolean hidden;
        boolean hidePopup;
        boolean displayed = true;
        String claimMode = "default";
        String lootMode = "default";
        Draft(Draft other) {
            type = other.type;
            item = other.item;
            count = other.count;
            level = other.level;
            quality = other.quality;
            background = other.background;
            particles = other.particles;
            hidden = other.hidden;
            hidePopup = other.hidePopup;
            displayed = other.displayed;
            claimMode = other.claimMode;
            lootMode = other.lootMode;
        }
        Draft(QuestDefinition.Reward reward) {
            type = reward.type();
            item = reward.item();
            if (type.equals("item") && item.startsWith("inline:")) type = "loot";
            if (type.equals("loot")) {
                if (item.startsWith("random:")) {
                    lootMode = "random";
                    item = item.substring("random:".length());
                } else if (item.startsWith("choice:")) {
                    lootMode = "choice";
                    item = item.substring("choice:".length());
                }
            }
            count = Integer.toString(reward.count());
            quality = reward.quality().isBlank() ? "auto" : reward.quality();
            background = reward.background();
            displayed = reward.displayed();
            claimMode = reward.claimMode();
            if (type.equals("effect")) {
                var effect = RewardEffect.parse(item);
                if (effect != null) {
                    item = effect.id();
                    level = Integer.toString(effect.level());
                    particles = effect.particles();
                }
            }
        }
        QuestDefinition.Reward value() {
            String target = item.strip();
            if (type.equals("effect")) {
                target = new RewardEffect(target, Integer.parseInt(level.strip()), particles).encoded();
            } else if (type.equals("loot")) target = QuestRewards.lootTarget(target, lootMode);
            return new QuestDefinition.Reward(type, target, Integer.parseInt(count.strip()),
                    type.equals("item") ? quality : "", type.equals("item") ? background : "",
                    displayed, claimMode);
        }
    }

    private static String defaultTarget(String type) {
        return switch (type) {
            case "item" -> "minecraft:diamond";
            case "loot" -> "";
            case "effect" -> "minecraft:speed";
            case "remove_effect" -> "minecraft:speed";
            case "script" -> "reward.js";
            default -> "";
        };
    }

    public static String icon(String type, String target) {
        return switch (type) {
            case "item" -> target.startsWith("inline:") || target.startsWith("random:inline:")
                    || target.startsWith("choice:inline:") ? lootDisplayIcon(target)
                    : target.isBlank() ? "minecraft:paper" : target;
            case "loot" -> lootDisplayIcon(target);
            case "loot_choice" -> QuestRewards.choiceDisplayIcon(target);
            case "mail" -> "minecraft:written_book";
            case "experience", "levels" -> "minecraft:experience_bottle";
            case "command", "function", "script" -> "minecraft:command_block";
            case "effect" -> "minecraft:potion";
            case "remove_effect" -> "minecraft:milk_bucket";
            case "unlock" -> "minecraft:tripwire_hook";
            case "lock" -> "minecraft:iron_door";
            case "complete" -> "minecraft:emerald";
            default -> "minecraft:paper";
        };
    }

    private static String lootDisplayIcon(String target) {
        try {
            var table = LootRewardTooltip.table(target);
            if (table != null && !table.displayIcon().isBlank()) return table.displayIcon();
        } catch (RuntimeException ignored) {
        }
        return ClientQuestDefinitions.lootDisplayIcon(target);
    }
}
