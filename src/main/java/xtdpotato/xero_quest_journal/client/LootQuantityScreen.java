package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import xtdpotato.xero_quest_journal.core.model.LootDefinition;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Conditional quantity distribution, independent of the parent entry's drop weight. */
final class LootQuantityScreen extends AnimatedQuestScreen {
    private static final class Row {
        String count, weight;
        Row(int count, int weight) { this.count = "" + count; this.weight = "" + weight; }
    }
    private final Screen parent;
    private final int minimum, maximum;
    private final Consumer<List<LootDefinition.CountWeight>> applied;
    private final List<Row> rows = new ArrayList<>();
    private final SmoothScroll scroll = new SmoothScroll();
    private final java.util.Set<AbstractWidget> contentWidgets =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private boolean weighted;
    private String error = "";
    LootQuantityScreen(Screen parent, int minimum, int maximum, List<LootDefinition.CountWeight> initial,
                       Consumer<List<LootDefinition.CountWeight>> applied) {
        super(text("title"));
        this.parent = parent; this.minimum = minimum; this.maximum = maximum; this.applied = applied;
        weighted = !initial.isEmpty();
        initial.forEach(value -> rows.add(new Row(value.count(), value.weight())));
        if (rows.isEmpty()) {
            if (maximum - minimum < 256)
                for (int count = minimum; count <= maximum; count++) rows.add(new Row(count, 1));
            else rows.add(new Row(minimum, 1));
        }
    }
    private static Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.loot.quantity." + key, args);
    }
    private int left() { return Math.max(12, (width - 520) / 2); }
    private int panelWidth() { return width - 2 * left(); }
    @Override protected void init() {
        clearWidgets();
        contentWidgets.clear();
        var styles = ButtonStyleSheet.load();
        int x = left(), w = panelWidth();
        addRenderableWidget(new StyledChoiceButton<>(x, 38, Math.min(180, w), 22, text("mode"),
                List.of(false, true), weighted, value -> text(value ? "weighted" : "uniform"),
                value -> { weighted = value; init(); }, styles, "loot-quantity-mode"));
        scroll.limit(Math.max(0, rows.size() * 30 - (height - 150)));
        if (weighted) for (int i = 0; i < rows.size(); i++) {
            int index = i, y = 90 + i * 30 - scroll.pixels();
            var row = rows.get(i);
            var count = new EditBox(font, x, y, Math.max(42, w / 4), 20, text("count"));
            count.setMaxLength(7); count.setValue(row.count);
            count.setFilter(value -> value.matches("\\d{0,7}")); count.setResponder(value -> row.count = value);
            contentWidgets.add(addRenderableWidget(count));
            var weight = new EditBox(font, x + w / 4 + 8, y, Math.max(42, w / 4), 20, text("weight"));
            weight.setMaxLength(7); weight.setValue(row.weight);
            weight.setFilter(value -> value.matches("\\d{0,7}")); weight.setResponder(value -> row.weight = value);
            contentWidgets.add(addRenderableWidget(weight));
            contentWidgets.add(addRenderableWidget(new EditorIconButton(x + w - 24, y, text("remove"),
                    () -> { rows.remove(index); init(); }, styles, "loot-quantity-remove-" + i, "delete")));
        }
        addRenderableWidget(new EditorIconButton(x + w - 24, 38, text("add"), () -> {
            if (rows.size() < 256) {
                int count = minimum;
                var used = rows.stream().map(row -> row.count).toList();
                while (count < maximum && used.contains("" + count)) count++;
                rows.add(new Row(count, 1)); init();
            }
        }, styles, "loot-quantity-add", "add"));
        addRenderableWidget(new StyledButton(x, height - 30, (w - 8) / 2, 22,
                Component.translatable("gui.cancel"), ignored -> onClose(), styles, "loot-quantity-cancel"));
        addRenderableWidget(new StyledButton(x + (w + 8) / 2, height - 30, (w - 8) / 2, 22,
                text("apply"), ignored -> apply(), styles, "loot-quantity-apply"));
    }
    private void apply() {
        try {
            List<LootDefinition.CountWeight> values = weighted ? rows.stream().map(row ->
                    new LootDefinition.CountWeight(Integer.parseInt(row.count), Integer.parseInt(row.weight))).toList()
                    : List.of();
            if (weighted && values.isEmpty()) throw new IllegalArgumentException();
            new LootDefinition.Entry("check", "item", "minecraft:stone", minimum, 1, "always", true,
                    "", "", "", minimum, maximum, values);
            applied.accept(values); closeTo(parent);
        } catch (IllegalArgumentException invalid) { error = text("invalid").getString(); }
    }
    @Override protected Viewport widgetViewport(AbstractWidget widget) {
        return contentWidgets.contains(widget) ? viewport(left() - 2, 88, width - left() + 2, height - 48) : null;
    }
    @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
        backdrop(g, 0xF0181D23);
        int x = left(), w = panelWidth();
        g.drawString(font, text("title"), x, 15, 0xFFF2CF83, false);
        Component range = text("range", minimum, maximum);
        g.drawString(font, range, x + w - font.width(range), 15, 0xFFE2E5EB, false);
        if (weighted) {
            g.drawString(font, text("count"), x, 74, 0xFFBAC5D0, false);
            g.drawString(font, text("weight"), x + w / 4 + 8, 74, 0xFFBAC5D0, false);
            long total = rows.stream().mapToLong(row -> {
                try { return Math.max(0, Integer.parseInt(row.weight)); } catch (NumberFormatException e) { return 0; }
            }).sum();
            g.enableScissor(x, 88, x + w, height - 48);
            for (int i = 0; i < rows.size(); i++) {
                double weight;
                try { weight = Integer.parseInt(rows.get(i).weight); } catch (NumberFormatException e) { weight = 0; }
                g.drawString(font, String.format(Locale.ROOT, "%.2f%%", total == 0 ? 0 : 100 * weight / total),
                        x + w / 2 + 22, 95 + i * 30 - scroll.pixels(), 0xFFE3CE9C, false);
            }
            g.disableScissor();
        }
        if (!error.isBlank()) g.drawString(font, font.plainSubstrByWidth(error, w), x, height - 45, 0xFFFF8585, false);
        super.renderContents(g, mx, my, delta);
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (y >= 88 && y < height - 48) { scroll.jump(scroll.position() - vertical * 30); init(); return true; }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }
    @Override public void onClose() { closeTo(parent); }
}
