package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

final class OverviewArt {
    private static final String[] BLOCK_WATERMARK = {
            ".......11.......",
            ".....111111.....",
            "...1111111111...",
            ".11121111211111.",
            "1111112111111111",
            "3311111111111144",
            "3333111111114444",
            "3333331111444444",
            "3533333344444644",
            "3333353346444444",
            "3335333344444444",
            "3533333344644444",
            "..333333444444..",
            "....33334444....",
            "......3344......",
            ".......34......."
    };

    private OverviewArt() {}

    static int labelWidth(Font font, Component label, float scale) {
        return (int) Math.ceil((font.width(label.copy().withStyle(style -> style.withBold(true))) + 1) * scale);
    }

    static void label(GuiGraphics g, Font font, Component label, int x, int centerY,
                      int maxWidth, float scale, int ink) {
        if (maxWidth < 2) return;
        var bold = label.copy().withStyle(style -> style.withBold(true));
        float fitted = Math.min(scale, maxWidth / (float) Math.max(1, font.width(bold) + 1));
        var glyphs = Language.getInstance().getVisualOrder(bold);
        g.pose().pushPose();
        g.pose().translate(x, centerY - font.lineHeight * fitted / 2F, 0);
        g.pose().scale(fitted, fitted, 1);
        g.drawString(font, glyphs, 0, 0, ink, false);
        g.pose().translate(.35F, 0, 0);
        g.drawString(font, glyphs, 0, 0, ink, false);
        g.pose().popPose();
    }

    static void emptyPage(GuiGraphics g, Font font, Component caption, int x, int y, int width, int height) {
        int accent = JournalOverlayArt.accent();
        int muted = JournalOverlayArt.edgeColor();
        int stock = JournalOverlayArt.mix(0xFFF2EFE4, accent, .16F);
        int page = JournalOverlayArt.mix(0xFFC9C0AA, accent, .22F);
        int shade = JournalOverlayArt.mix(page, muted, .17F);
        int right = x + width, bottom = y + height;
        JournalOverlayArt.slab(g, x - 5, y + 5, width + 10, height, 8, 0x66000000);
        JournalOverlayArt.slab(g, x - 5, y + 4, width + 7, height - 1, 8, muted);
        JournalOverlayArt.slab(g, x + width / 2, y - 5, width / 2 + 5, height, 8,
                JournalOverlayArt.mix(muted, accent, .5F));
        JournalOverlayArt.slab(g, x, y, width, height, 6, stock);
        int inset = 5;
        int captionHeight = Math.clamp(height / 6, 21, 33);
        int imageBottom = bottom - captionHeight;
        g.fill(x + inset, y + inset, right - inset, imageBottom, page);
        g.enableScissor(x + inset, y + inset, right - inset, imageBottom);
        for (int line = 0, row = y + inset + 8; row < imageBottom + 6; line++, row += 16) {
            for (int column = x + (line % 2) * 8; column < right; column += 16)
                MailDecor.diamond(g, column, row, 2, shade);
        }
        int blockScale = Math.max(1, Math.min(7, Math.min(width - 18, imageBottom - y - inset) / 25));
        int blockSize = 16 * blockScale;
        int[] tones = {0, JournalOverlayArt.mix(page, stock, .66F), JournalOverlayArt.mix(page, stock, .4F),
                JournalOverlayArt.mix(page, stock, .47F), JournalOverlayArt.mix(page, stock, .25F),
                JournalOverlayArt.mix(page, stock, .25F), JournalOverlayArt.mix(page, stock, .45F)};
        int markX = x + (width - blockSize) / 2, markY = (y + inset + imageBottom - blockSize) / 2;
        for (int row = 0; row < BLOCK_WATERMARK.length; row++) {
            String pixels = BLOCK_WATERMARK[row];
            for (int column = 0; column < pixels.length(); column++) {
                char pixel = pixels.charAt(column);
                if (pixel == '.') continue;
                int px = markX + column * blockScale, py = markY + row * blockScale;
                g.fill(px, py, px + blockScale, py + blockScale, tones[pixel - '0']);
            }
        }
        g.disableScissor();
        g.fill(x + inset, imageBottom, right - inset, imageBottom + 1, shade);
        g.fill(x + inset + 4, y - 1, x + inset + 10, y + 13, muted);
        g.fill(x + inset + 5, y, x + inset + 9, y + 11, accent);
        OverviewArt.label(g, font, caption, x + 12, imageBottom + captionHeight / 2,
                width - 24, height >= 150 ? 1.65F : 1.4F, 0xFF353B43);
    }
}
