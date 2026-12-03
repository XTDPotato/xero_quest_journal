package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import xtdpotato.xero_quest_journal.core.model.LootDefinition;
import xtdpotato.xero_quest_journal.core.model.QuestDefinition;
import xtdpotato.xero_quest_journal.core.runtime.QuestRewards;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Bounded icon tooltip, driven by the same display catalog as the contents popup. */
final class LootRewardTooltip {
    private record Row(String icon, String label, String detail, String quality, String background) {}
    private QuestDefinition.Reward candidate, previous;
    private List<Row> rows = List.of();
    private String title = "";
    private int offset, maximum;
    void begin() { candidate = null; }
    void offer(QuestDefinition.Reward reward) {
        if (reward.type().equals("loot") || reward.type().equals("loot_choice")) candidate = reward;
    }
    static LootDefinition.Display table(String target) {
        String source = target;
        LootDefinition.Mode override = null;
        if (source.startsWith("random:")) { source = source.substring(7); override = LootDefinition.Mode.RANDOM; }
        else if (source.startsWith("choice:")) { source = source.substring(7); override = LootDefinition.Mode.CHOICE; }
        try {
            var table = source.startsWith("inline:")
                    ? new com.google.gson.Gson().fromJson(source.substring(7), LootDefinition.class).display()
                    : ClientQuestDefinitions.lootTable(source);
            if (table == null) return null;
            return override == null ? table : new LootDefinition.Display(table.id(), table.name(), override,
                    table.rolls(), table.choiceTitle(), table.displayIcon(), table.entries());
        } catch (RuntimeException invalid) { return null; }
    }
    private void rebuild() {
        var result = new ArrayList<Row>();
        if (candidate.type().equals("loot_choice")) {
            title = Component.translatable("screen.xero_quest_journal.reward_type.loot_choice").getString();
            for (var reward : QuestRewards.choices(candidate))
                result.add(new Row(QuestRewardsScreen.icon(reward.type(), reward.item()),
                        label(reward.type(), reward.item()) + " x" + reward.count(), "",
                        reward.quality(), reward.background()));
        } else {
            var table = table(candidate.item());
            title = Component.translatable("screen.xero_quest_journal.reward_type.loot").getString();
            if (table != null) {
                boolean choice = table.mode() == LootDefinition.Mode.CHOICE;
                title = (choice ? Component.translatable("screen.xero_quest_journal.reward_type.loot_choice").getString()
                        : LootDefinition.title(table.id(), table.name()).getString()) + (choice ? "" : " · " + Component.translatable(
                        "screen.xero_quest_journal.loot.tooltip."
                                + (table.mode() == LootDefinition.Mode.RANDOM ? "first_draw" : "per_draw")).getString());
                long total = table.entries().stream().filter(e -> e.enabled() && e.weight() > 0)
                        .mapToLong(LootDefinition.DisplayEntry::weight).sum();
                for (var entry : table.entries()) {
                    if (!entry.enabled() || !choice && entry.weight() <= 0) continue;
                    String amount = entry.minCount() == entry.maxCount() ? "" + entry.minCount()
                            : entry.minCount() + "-" + entry.maxCount();
                    String chance = choice ? Component.translatable(
                            "screen.xero_quest_journal.loot.contents.choice").getString()
                            : String.format(Locale.ROOT, "%.2f%%", total == 0 ? 0 : 100.0 * entry.weight() / total);
                    result.add(new Row(QuestRewardsScreen.icon(entry.type(), entry.item()),
                            label(entry.type(), entry.item()) + " x" + amount, chance,
                            entry.quality(), entry.background()));
                    if (!choice && entry.minCount() != entry.maxCount()) {
                        long quantityTotal = entry.countWeights().stream().mapToLong(LootDefinition.CountWeight::weight).sum();
                        if (entry.countWeights().isEmpty())
                            result.add(new Row("", Component.translatable(
                                    "screen.xero_quest_journal.loot.quantity.uniform").getString(),
                                    String.format(Locale.ROOT, "%.2f%%",
                                            100.0 / (entry.maxCount() - entry.minCount() + 1)), "", ""));
                        else for (var quantity : entry.countWeights())
                            result.add(new Row("", Component.translatable(
                                            "screen.xero_quest_journal.loot.quantity.conditional", quantity.count()).getString(),
                                    String.format(Locale.ROOT, "%.2f%%", 100.0 * quantity.weight() / quantityTotal), "", ""));
                    }
                }
            }
        }
        rows = List.copyOf(result);
    }
    private static String label(String type, String item) {
        return type.equals("item") ? QuestIcons.localizedName(item)
                : Component.translatable("screen.xero_quest_journal.reward_type." + type).getString();
    }
    boolean scroll(double vertical) {
        if (candidate == null || maximum <= 0) return false;
        offset = Math.clamp(offset - (int) Math.round(vertical * 32), 0, maximum);
        return true;
    }
    void render(GuiGraphics g, int mouseX, int mouseY, int screenWidth, int screenHeight) {
        if (candidate == null) { previous = null; offset = 0; maximum = 0; return; }
        if (!candidate.equals(previous)) { offset = 0; rebuild(); previous = candidate; }
        var font = net.minecraft.client.Minecraft.getInstance().font;
        int preferredWidth = Math.max(180, font.width(title) + 16);
        for (var row : rows) preferredWidth = Math.max(preferredWidth, font.width(row.label()) + 46);
        int w = Math.min(Math.min(330, preferredWidth), Math.max(80, screenWidth - 16));
        int body = Math.min(rows.size() * 28, Math.min(280, Math.max(28, screenHeight - 68)));
        int h = body + 30;
        int x = mouseX + 12;
        if (x + w > screenWidth - 6) x = Math.max(6, mouseX - w - 10);
        int y = Math.clamp(mouseY - 12, 6, Math.max(6, screenHeight - h - 6));
        maximum = Math.max(0, rows.size() * 28 - body);
        offset = Math.min(offset, maximum);
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0, 0, 2000);
        g.fill(x, y, x + w, y + h, 0xFA15121E);
        g.renderOutline(x, y, w, h, 0xFFBCA573);
        g.drawString(font, font.plainSubstrByWidth(title, w - 16), x + 8, y + 8, 0xFFFFDC8D, false);
        g.enableScissor(x + 4, y + 24, x + w - 4, y + h - 4);
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            int rowY = y + 25 + i * 28 - offset;
            if (rowY + 28 < y + 24 || rowY >= y + h) continue;
            if (!row.icon().isBlank())
                RewardCardRenderer.render(g, font, row.icon(), 1, row.quality(), row.background(),
                        x + 8, rowY, .55F, 1, false, false);
            g.drawString(font, font.plainSubstrByWidth(row.label(), w - 42), x + 34, rowY + 1, 0xFFECE6DC, false);
            if (!row.detail().isBlank())
                g.drawString(font, row.detail(), x + 34, rowY + 13, 0xFFBFC8D5, false);
        }
        g.disableScissor();
        if (maximum > 0) {
            int thumb = Math.max(10, body * body / (body + maximum));
            int railY = y + 24 + (body - thumb) * offset / maximum;
            g.fill(x + w - 4, railY, x + w - 2, railY + thumb, 0xFFE7CE91);
        }
        g.flush();
        g.pose().popPose();
    }
}
