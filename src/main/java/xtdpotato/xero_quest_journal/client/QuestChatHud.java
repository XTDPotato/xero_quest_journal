package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import xtdpotato.xero_quest_journal.core.network.QuestChatNetwork;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

final class QuestChatHud {
    private static final long HOLD_NANOS = 5_000_000_000L;
    private static final List<Entry> recent = new ArrayList<>();
    private static float visibility;
    private record Entry(UUID id, long timestamp, long added, String channel, Component text,
                         QuestChatNetwork.Preview preview, boolean self) {}

    private QuestChatHud() {}

    static void clear() {
        recent.clear();
        visibility = 0;
    }

    static void remove(UUID id) { recent.removeIf(entry -> entry.id().equals(id)); }

    static void add(QuestChatNetwork.Preview preview, boolean self) {
        var message = preview.message();
        remove(message.id());
        recent.add(new Entry(message.id(), message.time(), System.nanoTime(), preview.channel(),
                previewText(preview, self), preview, self));
        recent.sort(Comparator.comparingLong(Entry::timestamp).thenComparing(Entry::id));
        if (recent.size() > 4) recent.removeFirst();
    }

    static void refreshEmotes() {
        recent.replaceAll(entry -> new Entry(entry.id, entry.timestamp, entry.added, entry.channel,
                previewText(entry.preview, entry.self), entry.preview, entry.self));
    }

    private static Component previewText(QuestChatNetwork.Preview preview, boolean self) {
        var message = preview.message();
        if (message.kind().equals("mod_transfer")) return QuestChatNetwork.modTransferText(message);
        String name = message.name();
        if (message.peer() != null) {
            String id = (self ? message.peer() : message.sender()).toString();
            name = ClientPreferences.get().questPlayerNotes.getOrDefault(id, preview.peerName());
        }
        String key = message.kind().equals("joined") ? "joined"
                : message.peer() != null ? self ? "hud_whisper_sent" : "hud_whisper_received" : "hud_text";
        var displayName = Component.literal(name).withColor(message.peer() == null ? 0xF2E5BF : 0xE7A4DF);
        return Component.translatable("screen.xero_quest_journal.chat." + key, displayName,
                message.kind().equals("emote") ? Component.empty() : QuestChatEmotes.text(message.text().replace('\n', ' ')));
    }

    private static float alpha(Entry entry, long now, long animation) {
        long elapsed = now - entry.added();
        if (elapsed <= 0) return 0;
        if (animation == 0) return elapsed < HOLD_NANOS ? 1 : 0;
        float position = Math.clamp(Math.min(elapsed, HOLD_NANOS + animation - elapsed) / (float) animation, 0, 1);
        return position * position * (3 - 2 * position);
    }

    static boolean visible() { return visibility > .01F; }

    static void render(GuiGraphics graphics) {
        var game = Minecraft.getInstance();
        if (game.options.hideGui || game.screen != null || game.player == null) return;
        long now = System.nanoTime();
        long animation = AnimatedQuestScreen.animationMillis() * 1_000_000L;
        recent.removeIf(entry -> now - entry.added() >= HOLD_NANOS + animation);
        visibility = 0;
        for (var entry : recent) visibility = Math.max(visibility, alpha(entry, now, animation));
        if (visibility <= .01F) return;
        int width = Math.min(278, Math.max(120, graphics.guiWidth() * 43 / 100));
        int left = 9, bottom = graphics.guiHeight() - 43;
        int rowsHeight = recent.stream().mapToInt(QuestChatHud::rowHeight).sum();
        int y = bottom - rowsHeight - 7 + Math.round(5 * (1 - visibility));
        int surface = JournalOverlayArt.panelColor() & 0xFFFFFF | 0x66000000;
        JournalOverlayArt.slab(graphics, left, y, width, rowsHeight + 7, 4,
                JournalOverlayArt.faded(surface, visibility));
        int nextRow = y + 4;
        for (var entry : recent) {
            int row = nextRow;
            nextRow += rowHeight(entry);
            float opacity = alpha(entry, now, animation);
            if (opacity <= .015F) continue;
            int color = switch (entry.channel()) {
                case QuestChatNetwork.WORLD -> JournalOverlayArt.accent();
                case QuestChatNetwork.ALL -> 0xFF7ABDD1;
                case QuestChatNetwork.PARTY -> 0xFF98D583;
                default -> 0xFFE7A4DF;
            };
            JournalOverlayArt.slab(graphics, left + 6, row, 15, 11, 2, JournalOverlayArt.faded(color, opacity));
            QuestChatScreen.channelIcon(graphics, entry.channel(), left + 8, row,
                    JournalOverlayArt.faded(JournalOverlayArt.panelColor(), opacity));
            boolean image = entry.preview.message().kind().equals("emote");
            int textWidth = width - (image ? 69 : 31);
            var fitted = game.font.substrByWidth(entry.text(), textWidth);
            graphics.drawString(game.font, net.minecraft.locale.Language.getInstance().getVisualOrder(fitted),
                    left + 26, row + 2, JournalOverlayArt.faded(0xFFFFFFFF, opacity), true);
            if (image) QuestChatEmotes.drawImage(graphics, game.font, entry.preview.message().text(),
                    left + 27 + game.font.width(fitted), row, 32, opacity);
        }
        var key = QuestKeyMappings.OPEN_CHAT.getTranslatedKeyMessage();
        int keyWidth = game.font.width(key) + 12;
        int keyY = bottom + 4 + Math.round(5 * (1 - visibility));
        JournalOverlayArt.slab(graphics, left, keyY, keyWidth, 14, 2,
                JournalOverlayArt.faded(0xFFEAEFF0, visibility));
        graphics.drawString(game.font, key, left + 6, keyY + 3, JournalOverlayArt.faded(0xFF202730, visibility), false);
    }

    private static int rowHeight(Entry entry) {
        return entry.preview.message().kind().equals("emote") ? 35 : 15;
    }
}
