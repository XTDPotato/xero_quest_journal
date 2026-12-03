package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import xtdpotato.xero_quest_journal.core.network.GuideNoteNetwork;
import xtdpotato.xero_quest_journal.core.network.QuestClientInbox;

import java.util.ArrayDeque;

final class GuideNoteToast {
    private static final long TEXT_MILLIS = 3_000;
    private static final long TOTAL_MILLIS = 10_000;
    private static final int ICON_SIZE = 28;
    private static final ArrayDeque<GuideNoteNetwork.Notice> queue = new ArrayDeque<>();
    private static GuideNoteNetwork.Notice current, pressed;
    private static long started;
    private static int right, top, linkLeft;
    private static boolean clickable;

    private GuideNoteToast() {}

    static void clear() {
        queue.clear();
        current = pressed = null;
        clickable = false;
    }

    static void tick() {
        if (Minecraft.getInstance().player == null) return;
        GuideNoteNetwork.Notice notice;
        while ((notice = QuestClientInbox.takeGuideNotice()) != null) {
            if (queue.size() >= 16) queue.removeFirst();
            queue.addLast(notice);
        }
        if (current != null && elapsed() >= TOTAL_MILLIS) {
            current = null;
            clickable = false;
        }
        if (current == null && !queue.isEmpty()) {
            current = queue.removeFirst();
            started = System.nanoTime();
            NotificationSounds.play(true);
        }
    }

    static boolean press(double x, double y) {
        pressed = hit(x, y) ? current : null;
        return pressed != null;
    }

    static boolean release(double x, double y) {
        if (pressed == null) return false;
        var held = pressed;
        pressed = null;
        if (held == current && hit(x, y)) {
            Minecraft game = Minecraft.getInstance();
            if (game.screen != null) {
                var parent = game.screen instanceof GuideNotesScreen notes ? notes.parentScreen() : game.screen;
                clearCurrent();
                game.setScreen(new GuideNotesScreen(parent, held.id()));
            }
        }
        return true;
    }

    private static void clearCurrent() {
        current = null;
        clickable = false;
    }

    private static boolean hit(double x, double y) {
        return current != null && clickable && elapsed() < TOTAL_MILLIS
                && (x >= right - ICON_SIZE && x < right && y >= top && y < top + ICON_SIZE
                || x >= linkLeft && x < right && y >= top + ICON_SIZE && y < top + ICON_SIZE + 18);
    }

    static void render(GuiGraphics g) {
        Minecraft game = Minecraft.getInstance();
        clickable = false;
        if (current == null || game.player == null || game.options.hideGui && game.screen == null) return;
        long elapsed = elapsed();
        int motion = Math.min(400, AnimatedQuestScreen.popupAnimationMillis());
        float alpha = opacity(elapsed, TOTAL_MILLIS, motion);
        if (alpha <= .04F) return;
        right = game.getWindow().getGuiScaledWidth() - 12;
        top = 12;
        int accent = JournalOverlayArt.accent();
        float lineAlpha = opacity(elapsed, TEXT_MILLIS + motion, motion);
        if (lineAlpha > .05F) {
            Component title = GuideNotesScreen.display(current.label()).copy().withStyle(Style.EMPTY.withColor(accent & 0xFFFFFF));
            Component heading = GuideNotesScreen.text("recorded", title);
            int width = Math.min(right - ICON_SIZE - 18, game.font.width(heading) + 18);
            if (width > 20) {
                int x = right - ICON_SIZE - width;
                JournalOverlayArt.slab(g, x, top + 4, width + 4, 20, 4,
                        JournalOverlayArt.faded(JournalOverlayArt.headerColor(), .92F * lineAlpha));
                g.drawString(game.font, Language.getInstance().getVisualOrder(game.font.substrByWidth(heading, width - 12)),
                        x + 7, top + 10, JournalOverlayArt.faded(JournalOverlayArt.TEXT, lineAlpha), false);
            }
        }
        var label = GuideNotesScreen.text("view");
        int labelWidth = Math.min(right - 4, game.font.width(label) + 18);
        linkLeft = right - labelWidth;
        double mx = game.mouseHandler.xpos() * game.getWindow().getGuiScaledWidth() / game.getWindow().getScreenWidth();
        double my = game.mouseHandler.ypos() * game.getWindow().getGuiScaledHeight() / game.getWindow().getScreenHeight();
        clickable = game.screen != null;
        boolean hover = hit(mx, my);
        int border = JournalOverlayArt.faded(accent, alpha);
        int fill = JournalOverlayArt.faded(hover ? JournalOverlayArt.headerColor() : JournalOverlayArt.panelColor(), alpha);
        JournalOverlayArt.slab(g, right - ICON_SIZE, top, ICON_SIZE, ICON_SIZE, 6, border);
        JournalOverlayArt.slab(g, right - ICON_SIZE + 2, top + 2, ICON_SIZE - 4, ICON_SIZE - 4, 5, fill);
        GuideNoteIcons.draw(g, "notes", right - 23, top + 5, 18, border);
        JournalOverlayArt.slab(g, linkLeft, top + ICON_SIZE, labelWidth, 18, 4, fill);
        g.fill(linkLeft + 4, top + ICON_SIZE + 16, right - 4, top + ICON_SIZE + 17, border);
        g.drawString(game.font, Language.getInstance().getVisualOrder(game.font.substrByWidth(label, labelWidth - 10)),
                linkLeft + 8, top + ICON_SIZE + 5, JournalOverlayArt.faded(JournalOverlayArt.TEXT, alpha), false);
    }

    static float opacity(long elapsed, long duration, int motion) {
        if (elapsed >= duration) return 0;
        if (motion == 0) return 1;
        return Math.clamp(Math.min(elapsed, duration - elapsed) / (float) motion, 0, 1);
    }

    private static long elapsed() { return (System.nanoTime() - started) / 1_000_000L; }
}
