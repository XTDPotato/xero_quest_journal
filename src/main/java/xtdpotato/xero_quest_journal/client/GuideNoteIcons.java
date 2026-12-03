package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;

final class GuideNoteIcons {
    private GuideNoteIcons() {}

    static void draw(GuiGraphics g, String icon, int x, int y, int size, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(size / 16f, size / 16f, 1);
        switch (icon) {
            case "people" -> {
                g.renderOutline(1, 2, 14, 12, color);
                MailDecor.circle(g, 3, 4, 4, color);
                g.fill(3, 9, 7, 12, color);
                g.fill(9, 5, 13, 6, color);
                g.fill(9, 8, 13, 9, color);
                g.fill(9, 11, 12, 12, color);
            }
            case "knowledge" -> {
                g.renderOutline(2, 1, 12, 14, color);
                g.fill(4, 1, 5, 15, color);
                g.fill(7, 4, 12, 5, color);
                g.fill(7, 7, 12, 8, color);
                g.fill(7, 10, 11, 11, color);
            }
            case "filter" -> {
                for (int row = 0; row < 5; row++) g.fill(2 + row, 3 + row, 14 - row, 4 + row, color);
                g.fill(6, 8, 10, 11, color);
                g.fill(6, 11, 8, 14, color);
            }
            case "down", "up" -> {
                for (int row = 0; row < 5; row++) {
                    int yOffset = icon.equals("down") ? 6 + row : 9 - row;
                    g.fill(3 + row, yOffset, 13 - row, yOffset + 1, color);
                }
            }
            default -> {
                g.fill(2, 2, 12, 3, color);
                g.fill(2, 3, 3, 14, color);
                g.fill(11, 3, 12, 7, color);
                g.fill(3, 13, 8, 14, color);
                g.fill(4, 5, 9, 6, color);
                g.fill(4, 8, 7, 9, color);
                g.renderOutline(9, 8, 5, 5, color);
                g.fill(13, 12, 15, 14, color);
            }
        }
        g.pose().popPose();
    }
}
