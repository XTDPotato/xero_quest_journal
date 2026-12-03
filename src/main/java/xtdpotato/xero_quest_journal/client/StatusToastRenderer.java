package xtdpotato.xero_quest_journal.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import java.util.List;

/** Short status plates and wide announcements share the same animation paths. */
public final class StatusToastRenderer {
    public record Layout(int width, int height, List<FormattedCharSequence> lines, float scale, boolean wide) {}
    private static final UiCompositor COMPOSITOR = new UiCompositor();

    private StatusToastRenderer() {}

    public static Layout layout(Font font, Component message, int maxWidth, int maxHeight) {
        int widthLimit = Math.max(24, maxWidth);
        int width = Math.min(widthLimit, Math.max(36, font.width(message) + 36));
        var all = font.split(message, Math.max(1, width - 36));
        int lineLimit = Math.max(1, (maxHeight - 12) / (font.lineHeight + 2));
        var lines = List.copyOf(all.subList(0, Math.min(lineLimit, all.size())));
        int height = Math.max(22, lines.size() * (font.lineHeight + 2) + 10);
        return new Layout(width, height, lines, 1, false);
    }

    public static Layout bannerLayout(Font font, Component message, int viewportWidth, int viewportHeight) {
        int width = Math.max(24, (int) (viewportWidth * .54F));
        float unit = Math.clamp(viewportHeight / 540F, .45F, 1.5F);
        float scale = 2F * unit;
        int padding = Math.max(52, Math.round(92 * unit));
        var lines = font.split(message.copy().withStyle(ChatFormatting.BOLD),
                Math.max(1, (int) ((width - padding) / scale)));
        int height = Math.max(Math.round(48 * unit),
                Math.round(lines.size() * (font.lineHeight + 3) * scale + 18 * unit));
        return new Layout(width, height, List.copyOf(lines), scale, true);
    }

    public static void draw(GuiGraphics graphics, Font font, Layout layout, int centerX, int y) {
        draw(graphics, font, layout, centerX, y, 1);
    }

    public static void draw(GuiGraphics graphics, Font font, Layout layout, int centerX, int y, float opacity) {
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 2500);
        try { drawContents(graphics, font, layout, centerX, y, opacity); graphics.flush(); }
        finally { graphics.pose().popPose(); }
    }

    private static void drawContents(GuiGraphics graphics, Font font, Layout layout, int centerX, int y, float opacity) {
        int width = layout.width(), height = layout.height(), x = centerX - width / 2;
        if (opacity <= .02F) return;
        JournalOverlayArt.ribbon(graphics, x, y, width, height, opacity, layout.wide());
        float scale = layout.scale();
        float lineHeight = (font.lineHeight + (layout.wide() ? 3 : 2)) * scale;
        float textHeight = Math.max(0, (layout.lines().size() - 1) * lineHeight + font.lineHeight * scale);
        float lineY = y + (height - 2 - textHeight) / 2;
        for (var line : layout.lines()) {
            graphics.pose().pushPose();
            graphics.pose().translate(centerX - font.width(line) * scale / 2, lineY, 0);
            graphics.pose().scale(scale, scale, 1);
            graphics.drawString(font, line, 0, 0, JournalOverlayArt.faded(JournalOverlayArt.TEXT, opacity), false);
            graphics.pose().popPose();
            lineY += lineHeight;
        }
    }

    public static void drawAnimated(GuiGraphics graphics, Font font, Layout layout,
                                    int centerX, int y, double progress) {
        var profile = ClientPreferences.get().popupAnimation;
        var transform = profile.sample(progress);
        if (transform.opacity() <= 0) return;
        if (progress >= 1 && transform.scale() == 1 && transform.x() == 0 && transform.y() == 0
                && transform.rotation() == 0 && transform.opacity() == 1) {
            draw(graphics, font, layout, centerX, y);
            return;
        }
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 2500);
        try {
            Runnable draw = () -> drawContents(graphics, font, layout, centerX, y, 1);
            COMPOSITOR.capture(graphics, draw);
            var game = net.minecraft.client.Minecraft.getInstance();
            int screenWidth = game.getWindow().getGuiScaledWidth();
            int screenHeight = game.getWindow().getGuiScaledHeight();
            int left = centerX - layout.width() / 2;
            COMPOSITOR.transformed(graphics, screenWidth, screenHeight, left, y,
                    left + layout.width(), y + layout.height(), transform.scale(), transform.x(),
                    transform.y(), transform.rotation(), transform.opacity());
            graphics.flush();
        } finally { graphics.pose().popPose(); }
    }

    public static double lifetimeProgress(long startedAt, long lifetimeMillis) {
        int duration = AnimatedQuestScreen.popupAnimationMillis();
        if (duration <= 0 || startedAt <= 0) return 1;
        long elapsed = Math.max(0, System.nanoTime() - startedAt) / 1_000_000L;
        double entering = Math.clamp(elapsed / (double) duration, 0, 1);
        double exiting = Math.clamp((lifetimeMillis - elapsed) / (double) duration, 0, 1);
        return Math.min(entering, exiting);
    }

    static float phase(long elapsedNanos, long durationNanos) {
        return durationNanos <= 0 ? 1 : Math.clamp(elapsedNanos / (float) durationNanos, 0, 1);
    }
}
