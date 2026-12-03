package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import xtdpotato.xero_quest_journal.core.io.QuestGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Choose reusable loot tables for the six generator difficulty levels. */
public final class QuestGenerationRewardTiersScreen extends AnimatedQuestScreen {
    private final Screen parent;
    private final Consumer<List<QuestGenerator.TierItemReward>> applied;
    private final List<QuestGenerator.TierItemReward> rewards = new ArrayList<>();
    private final SmoothScroll scroll = new SmoothScroll();
    private final java.util.Set<net.minecraft.client.gui.components.AbstractWidget> contentWidgets =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    public QuestGenerationRewardTiersScreen(Screen parent, List<QuestGenerator.TierItemReward> initial,
                                            Consumer<List<QuestGenerator.TierItemReward>> applied) {
        super(text("title"));
        this.parent = parent;
        this.applied = applied;
        for (int tier = 1; tier <= 6; tier++) {
            int level = tier;
            rewards.add(initial.stream().filter(value -> value.tier() == level && value.item().startsWith("loot:"))
                    .findFirst().orElse(new QuestGenerator.TierItemReward(tier,
                            "loot:generated_tier_" + tier, tier == 5 ? 2 : 1, 1)));
        }
    }
    public static List<QuestGenerator.TierItemReward> defaults() {
        return QuestGenerator.GenerationOptions.defaultTierLootRewards();
    }
    private static Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.generate.reward_tiers." + key, args);
    }
    private int panelWidth() { return Math.min(620, width - 40); }
    private int panelLeft() { return (width - panelWidth()) / 2; }
    private static final int TOP = 46, ROW_HEIGHT = 38;
    private int bottom() { return height - 48; }
    @Override protected void init() {
        clearWidgets();
        contentWidgets.clear();
        var styles = ButtonStyleSheet.load();
        int x = panelLeft(), w = panelWidth();
        scroll.limit(Math.max(0, 6 * ROW_HEIGHT - (bottom() - TOP)));
        for (int tier = 1; tier <= 6; tier++) {
            int index = tier - 1;
            var reward = rewards.get(index);
            String id = reward.item().substring(5);
            var table = ClientQuestDefinitions.lootTable(id);
            int labelWidth = Math.min(100, w / 4);
            int y = TOP + 6 + index * ROW_HEIGHT - scroll.pixels();
            var choose = new StyledButton(x + labelWidth, y, w - labelWidth - 48, 24,
                    table == null ? Component.literal(id) :
                            xtdpotato.xero_quest_journal.core.model.LootDefinition.title(table.id(), table.name()),
                    ignored -> chooseTable(index, id), styles, "generation-tier-table-" + tier);
            choose.leadingIcon(table == null ? "minecraft:chest" : table.displayIcon());
            contentWidgets.add(addRenderableWidget(choose.extraCss(QuestConfigScreen.CONTROL_CSS)));
            if (minecraft.getSingleplayerServer() != null) {
                contentWidgets.add(addRenderableWidget(new EditorIconButton(x + w - 36, y, text("edit_table"),
                        () -> minecraft.setScreen(new QuestLootScreen(this, id, null)), styles,
                        "generation-tier-edit-" + tier, "edit").dark()));
            }
        }
        int buttonWidth = Math.min(132, (w - 8) / 2);
        addRenderableWidget(new StyledButton(x + w - 2 * buttonWidth - 8, height - 32, buttonWidth, 22,
                Component.translatable("gui.cancel"), ignored -> onClose(), styles, "generation-rewards-cancel")
                .extraCss(QuestConfigScreen.CONTROL_CSS));
        addRenderableWidget(new StyledButton(x + w - buttonWidth, height - 32, buttonWidth, 22,
                text("apply"), ignored -> { applied.accept(List.copyOf(rewards)); closeTo(parent); },
                styles, "generation-rewards-apply").extraCss(QuestConfigScreen.CONTROL_CSS));
    }

    private void chooseTable(int index, String id) {
        var previous = rewards.get(index);
        Consumer<String> chosen = value -> rewards.set(index,
                new QuestGenerator.TierItemReward(previous.tier(), "loot:" + value, previous.count(), 1));
        if (minecraft.getSingleplayerServer() != null) {
            minecraft.setScreen(new QuestLootScreen(this, id, chosen));
            return;
        }
        minecraft.setScreen(new QuestValuePickerScreen(this, getTitle().getString(), "loot_tables",
                () -> ClientQuestProgress.catalog().lootTables().values().stream()
                        .filter(table -> !table.entries().isEmpty())
                        .sorted(java.util.Comparator.comparing(table -> table.id()))
                        .map(table -> new QuestValuePickerScreen.Option(table.id(), table.name())).toList(), id, chosen));
    }
    @Override protected Viewport widgetViewport(net.minecraft.client.gui.components.AbstractWidget widget) {
        return contentWidgets.contains(widget) ? viewport(panelLeft(), TOP, panelLeft() + panelWidth(), bottom()) : null;
    }
    @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
        super.renderContents(g, mx, my, delta);
        int x = panelLeft();
        int accent = QuestConfigScreen.accent();
        g.fill(x, 10, x + 2, 24, accent);
        g.drawString(font, title, x + 10, 13, accent, false);
        g.enableScissor(x, TOP, x + panelWidth(), bottom());
        for (int tier = 1; tier <= 6; tier++)
            g.drawString(font, text("tier", tier), x + 10, TOP + 13 + (tier - 1) * ROW_HEIGHT - scroll.pixels(),
                    0xFFF1EDE5, false);
        g.disableScissor();
    }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        backdrop(g, 0xF0181D23);
        int band = QuestConfigScreen.themeColor("header", 0xEC2D2A31);
        g.fill(0, 0, width, 36, band);
        g.fill(0, 35, width, 36, 0xFF554B53);
        g.fill(0, height - 42, width, height, band);
        g.fill(0, height - 42, width, height - 41, 0xFF554B53);
        for (int row = 0; row < 6; row++) {
            int y = TOP + (row + 1) * ROW_HEIGHT - scroll.pixels() - 2;
            if (y >= TOP && y < bottom()) g.fill(panelLeft(), y, panelLeft() + panelWidth(), y + 1, 0xFF403B44);
        }
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (x >= panelLeft() && x < panelLeft() + panelWidth() && y >= TOP && y < bottom()) {
            scroll.jump(scroll.position() - vertical * ROW_HEIGHT);
            init();
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }
    @Override public void onClose() { closeTo(parent); }
}
