package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import xtdpotato.xero_quest_journal.core.network.QuestGenerationNetwork;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Generation is an explicit server-authorized choice; opening this screen writes no tasks. */
public final class QuestGenerateScreen extends AnimatedQuestScreen {
    private final Screen parent;
    private final QuestGenerationNetwork.Offer offer;
    private final ButtonStyleSheet styles = ButtonStyleSheet.load();
    private final SmoothScroll contentScroll = new SmoothScroll();
    private final Set<AbstractWidget> contentWidgets = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<AbstractWidget, Integer> contentBaseY = new IdentityHashMap<>();
    private String mode = "both", status = "";
    private final LinkedHashSet<String> selectedNamespaces;
    private boolean recipes = true;
    private boolean advanced;
    private boolean bonusExperience = true, itemRewards = true;
    private String experienceUnit = "auto";
    private boolean advancementTasks = true, itemTasks = true, combatTasks = true, structureTasks = true;
    private String taskMultiplier = "1", rewardMultiplier = "1", experienceMultiplier = "1";
    private EditBox taskMultiplierField, rewardMultiplierField, experienceMultiplierField;
    private List<xtdpotato.xero_quest_journal.core.io.QuestGenerator.TierItemReward> tierItemRewards =
            QuestGenerationRewardTiersScreen.defaults();
    private CompletableFuture<String> pending;
    private int contentTop, contentBottom, contentHeight;
    private boolean listDragging, listMoved;
    private double listStartX, listStartY, listStartScroll;
    public QuestGenerateScreen(Screen parent, QuestGenerationNetwork.Offer offer) {
        super(text("title"));
        this.parent = parent;
        this.offer = offer;
        selectedNamespaces = new LinkedHashSet<>(offer.namespaces());
    }
    private static Component text(String key) { return Component.translatable("screen.xero_quest_journal.generate." + key); }
    private int panelWidth() { return Math.min(660, width - 36); }
    private int panelLeft() { return (width - panelWidth()) / 2; }
    @Override protected int animationHeaderBottom() { return 36; }
    @Override protected int animationFooterTop() { return height - 43; }

    @Override
    protected void init() {
        clearWidgets();
        contentWidgets.clear();
        contentBaseY.clear();
        int w = panelWidth(), x = panelLeft(), columnWidth = (w - 24) / 2;
        contentTop = 46;
        contentBottom = Math.max(contentTop + 56, height - 64);
        int top = contentTop;
        var modes = new StyledChoiceButton<>(x, top + 26, columnWidth, 24, text("mode"),
                List.of("both", "progress", "structure", "catalog"), mode, QuestGenerateScreen::text,
                value -> {
                    saveMultiplierFields();
                    mode = value;
                    init();
                }, styles, "generate-mode");
        modes.active = pending == null; addContentWidget(modes);
        String scopeLabel = Component.translatable("screen.xero_quest_journal.generate.scope.selected",
                selectedNamespaces.size(), offer.namespaces().size()).getString();
        var scope = new StyledButton(x + columnWidth + 12, top + 26, columnWidth, 24, Component.literal(scopeLabel), ignored ->
                minecraft.setScreen(new QuestGenerateScopeScreen(this, offer.namespaces(), selectedNamespaces,
                        values -> {
                            selectedNamespaces.clear();
                            selectedNamespaces.addAll(values);
                            init();
                        })), styles, "generate-scope", "toolbar-button");
        scope.active = pending == null;
        scope.setTooltip(net.minecraft.client.gui.components.Tooltip.create(text("scope.open_hint")));
        addContentWidget(scope);
        var check = Checkbox.builder(text(mode.equals("both") ? "smart_recipes" : "recipes"), font)
                .pos(x, top + 61).maxWidth(w - 12).selected(recipes)
                .onValueChange((box, value) -> recipes = value).build();
        check.active = pending == null && (mode.equals("both") || mode.equals("progress")); addContentWidget(check);
        checkbox("item_rewards", x, top + 116, itemRewards,
                value -> { itemRewards = value; init(); }, columnWidth);
        var tables = new StyledButton(x + columnWidth + 12, top + 110, columnWidth, 24,
                text("edit_tier_item_rewards"), ignored ->
                minecraft.setScreen(new QuestGenerationRewardTiersScreen(this, tierItemRewards,
                        values -> tierItemRewards = List.copyOf(values))),
                styles, "generate-tier-item-rewards");
        tables.active = itemRewards && pending == null;
        addContentWidget(tables);
        addContentWidget(new StyledButton(x, top + 146, w - 12, 22, text(advanced ? "advanced_hide" : "advanced_show"),
                ignored -> {
                    saveMultiplierFields();
                    advanced = !advanced;
                    if (!advanced) contentScroll.jump(0);
                    init();
                }, styles, "generate-advanced"));
        if (advanced) initAdvanced(x, top, w);
        contentHeight = advanced ? 368 : 172;
        contentScroll.limit(Math.max(0, contentHeight - (contentBottom - contentTop)));
        if (contentScroll.maximum() > 0)
            addRenderableWidget(new ScrollRail(x + w - 8, contentTop, contentBottom - contentTop, contentScroll));
        moveContent();
        int actionY = height - 34, actionWidth = Math.min(140, (w - 8) / 2);
        var generate = new StyledButton(x + w - actionWidth, actionY, actionWidth, 24, text("start"), ignored -> {
            saveMultiplierFields();
            pending = ClientQuestProgress.chooseGenerationMode(mode, selectedNamespaces, recipes, options()); init();
        }, styles, "generate-start");
        generate.active = offer.allowed() && pending == null && !selectedNamespaces.isEmpty()
                && !status.equals("generation_started");
        addRenderableWidget(generate.extraCss(QuestConfigScreen.CONTROL_CSS));
        addRenderableWidget(new StyledButton(x + w - 2 * actionWidth - 8, actionY, actionWidth, 24,
                Component.translatable("gui.cancel"), ignored -> onClose(), styles, "generate-cancel")
                .extraCss(QuestConfigScreen.CONTROL_CSS));
    }

    private void initAdvanced(int x, int top, int width) {
        int fieldX = x + width - 62;
        taskMultiplierField = multiplierField(fieldX, top + 252, taskMultiplier, "task_multiplier");
        taskMultiplierField.setResponder(value -> taskMultiplier = value);
        addContentWidget(taskMultiplierField);
        rewardMultiplierField = multiplierField(fieldX, top + 278, rewardMultiplier, "reward_multiplier");
        rewardMultiplierField.active &= itemRewards;
        rewardMultiplierField.setResponder(value -> rewardMultiplier = value);
        addContentWidget(rewardMultiplierField);
        experienceMultiplierField = multiplierField(fieldX, top + 331, experienceMultiplier,
                "experience_multiplier");
        experienceMultiplierField.setResponder(value -> experienceMultiplier = value);
        addContentWidget(experienceMultiplierField);
        experienceMultiplierField.active &= bonusExperience;
        var unit = new StyledChoiceButton<>(x + width - 205, top + 331, 134, 20,
                text("experience_unit"), List.of("auto", "points", "levels"), experienceUnit,
                value -> text("experience_unit." + value), value -> experienceUnit = value,
                styles, "generate-experience-unit");
        unit.active = pending == null && bonusExperience;
        unit.setTooltip(net.minecraft.client.gui.components.Tooltip.create(text("experience_unit_hint")));
        addContentWidget(unit);
        int half = (width - 12) / 2;
        checkbox("type_advancements", x, top + 199, advancementTasks, value -> advancementTasks = value, half);
        checkbox("type_items", x + half, top + 199, itemTasks, value -> itemTasks = value, half);
        checkbox("type_combat", x, top + 225, combatTasks, value -> combatTasks = value, half);
        checkbox("type_structures", x + half, top + 225, structureTasks, value -> structureTasks = value, half);
        checkbox("experience_rewards", x, top + 307, bonusExperience,
                value -> { bonusExperience = value; init(); }, half);
    }

    private EditBox multiplierField(int x, int y, String value, String key) {
        var field = new EditBox(font, x, y, 56, 20, text(key));
        field.setValue(value);
        field.setMaxLength(2);
        field.setFilter(candidate -> candidate.matches("\\d{0,2}"));
        field.active = pending == null;
        return field;
    }

    private void checkbox(String label, int x, int y, boolean selected,
                          java.util.function.Consumer<Boolean> changed, int maxWidth) {
        var box = Checkbox.builder(text(label), font).pos(x, y).maxWidth(maxWidth).selected(selected)
                .onValueChange((widget, value) -> changed.accept(value)).build();
        box.active = pending == null;
        box.setTooltip(net.minecraft.client.gui.components.Tooltip.create(text(label + "_hint")));
        addContentWidget(box);
    }

    private <T extends AbstractWidget> T addContentWidget(T widget) {
        if (widget instanceof StyledButton button) button.extraCss(QuestConfigScreen.CONTROL_CSS);
        addRenderableWidget(widget);
        contentWidgets.add(widget);
        contentBaseY.put(widget, widget.getY());
        return widget;
    }

    @Override protected Viewport widgetViewport(AbstractWidget widget) {
        return contentWidgets.contains(widget)
                ? viewport(panelLeft(), contentTop, panelLeft() + panelWidth() - 10, contentBottom) : null;
    }

    private void moveContent() {
        for (AbstractWidget widget : contentWidgets)
            widget.setY(contentBaseY.getOrDefault(widget, widget.getY()) - contentScroll.pixels());
    }

    private void saveMultiplierFields() {
        if (taskMultiplierField != null) taskMultiplier = taskMultiplierField.getValue();
        if (rewardMultiplierField != null) rewardMultiplier = rewardMultiplierField.getValue();
        if (experienceMultiplierField != null) experienceMultiplier = experienceMultiplierField.getValue();
    }

    private xtdpotato.xero_quest_journal.core.io.QuestGenerator.GenerationOptions options() {
        return new xtdpotato.xero_quest_journal.core.io.QuestGenerator.GenerationOptions(
                parseMultiplier(taskMultiplier), parseMultiplier(rewardMultiplier),
                parseMultiplier(experienceMultiplier), experienceUnit, bonusExperience,
                itemRewards, advancementTasks, itemTasks, combatTasks, structureTasks, tierItemRewards);
    }

    private static int parseMultiplier(String value) {
        try { return Math.clamp(Integer.parseInt(value), 1, 64); }
        catch (NumberFormatException invalid) { return 1; }
    }
    public void tick() {
        contentScroll.advance();
        moveContent();
        if (pending != null && pending.isDone()) {
            try { status = pending.join(); } catch (Exception failure) { status = "remote_unavailable"; }
            pending = null; init();
        }
    }
    protected void renderContents(GuiGraphics g, int x, int y, float delta) {
        super.renderContents(g, x, y, delta);
        int w = panelWidth(), left = panelLeft();
        int top = contentTop - contentScroll.pixels();
        int accent = QuestConfigScreen.accent();
        g.fill(left, 10, left + 2, 24, accent);
        g.drawString(font, title, left + 10, 13, accent, false);
        g.enableScissor(left, contentTop, left + w, contentBottom);
        g.drawString(font, text("mode"), left, top + 9, accent, false);
        g.drawString(font, text("scope.label"), left + (w - 24) / 2 + 12, top + 9, accent, false);
        section(g, "rewards_section", left, top + 90, w);
        if (advanced) {
            section(g, "task_types_section", left, top + 180, w);
            g.drawString(font, text("task_multiplier"), left, top + 258, 0xFFE2D6BD);
            g.drawString(font, text("item_reward_multiplier"), left, top + 284, 0xFFE2D6BD);
            g.drawString(font, text("experience_multiplier"), left, top + 337, 0xFFE2D6BD);
        }
        g.disableScissor();
        Component feedback = !offer.allowed() ? text("permission") : status.isEmpty() ? Component.empty()
                : Component.translatable("screen.xero_quest_journal.action." + status);
        int statusWidth = w - 2 * Math.min(140, (w - 8) / 2) - 16;
        g.drawWordWrap(font, feedback, left, height - 32, Math.max(1, statusWidth), accent);
    }

    private void section(GuiGraphics g, String key, int left, int y, int w) {
        g.drawString(font, text(key), left, y, QuestConfigScreen.accent(), false);
        g.fill(left, y + 12, left + w - 12, y + 13, 0xFF554B53);
    }

    @Override public void renderBackground(GuiGraphics g, int x, int y, float delta) {
        backdrop(g, 0xF0211F25);
        int band = QuestConfigScreen.themeColor("header", 0xEC2D2A31);
        g.fill(0, 0, width, 36, band);
        g.fill(0, 35, width, 36, 0xFF554B53);
        g.fill(0, height - 43, width, height, band);
        g.fill(0, height - 43, width, height - 42, 0xFF554B53);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (scrollChoicePopup(mouseX, mouseY, horizontal, vertical)) return true;
        if (mouseX >= panelLeft() && mouseX < panelLeft() + panelWidth()
                && mouseY >= contentTop && mouseY < contentBottom) {
            contentScroll.wheel(vertical * 34);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (inputBlocked()) return true;
        int railX = panelLeft() + panelWidth() - 8;
        if (hasChoicePopup()) return super.mouseClicked(mouseX, mouseY, button);
        if (button == 0 && mouseY >= contentTop && mouseY < contentBottom && mouseX >= railX)
            return super.mouseClicked(mouseX, mouseY, button);
        if (button == 0 && mouseX >= panelLeft() && mouseX < railX
                && mouseY >= contentTop && mouseY < contentBottom
                && !(getChildAt(mouseX, mouseY).orElse(null) instanceof EditBox)) {
            listDragging = true;
            listMoved = false;
            listStartX = mouseX;
            listStartY = mouseY;
            listStartScroll = contentScroll.target();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (hasChoicePopup()) return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        if (button == 0 && listDragging) {
            if (!listMoved && Math.hypot(mouseX - listStartX, mouseY - listStartY) > 4) listMoved = true;
            if (listMoved) contentScroll.to(listStartScroll + listStartY - mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (hasChoicePopup()) return super.mouseReleased(mouseX, mouseY, button);
        if (button == 0 && listDragging) {
            listDragging = false;
            boolean clicked = !listMoved && mouseY >= contentTop && mouseY < contentBottom;
            if (clicked) {
                super.mouseClicked(listStartX, listStartY, button);
                super.mouseReleased(mouseX, mouseY, button);
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }
    public void onClose() {
        ClientQuestProgress.chooseGenerationMode("dismiss", List.of(), false, options());
        closeTo(parent);
    }
    public boolean isPauseScreen() { return false; }
}
