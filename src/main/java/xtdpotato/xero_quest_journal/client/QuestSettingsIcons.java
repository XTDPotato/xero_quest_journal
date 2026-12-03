package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Settings-only pixel glyphs, tinted with the journal accent. */
final class QuestSettingsIcons {
    enum Glyph {
        SETTINGS("0000000", "0111110", "0100010", "0101010", "0100010", "0111110", "0000000"),
        GENERAL("0000000", "1111111", "0010000", "0000000", "0000100", "1111111", "0000000"),
        MOTION("0001000", "0010100", "0100010", "1001001", "0100010", "0010100", "0001000"),
        NOTIFICATIONS("0011100", "0100010", "0100010", "0100010", "1000001", "1111111", "0001000"),
        APPEARANCE("0011100", "0100010", "1000101", "1001001", "1010001", "0100010", "0011100"),
        TASKS("0000011", "0000011", "0000100", "0011000", "0000000", "1110000", "1110000"),
        TOOLS("0111110", "0100010", "1111111", "1001001", "1111111", "1000001", "1111111"),
        SAVE("0000001", "0000010", "0000100", "1001000", "0110000", "0000000", "0000000"),
        CANCEL("1000001", "0100010", "0010100", "0001000", "0010100", "0100010", "1000001"),
        CONFIRM("0011100", "0111110", "1101011", "1010111", "1101111", "0111110", "0011100"),
        RESET_TAB("0011110", "0100001", "1000001", "1000000", "1000100", "1001000", "1110000"),
        RESET_ALL("1011110", "1100001", "1110001", "0001000", "1000111", "1000011", "0111101"),
        PLAY("0100000", "0110000", "0111000", "0111100", "0111000", "0110000", "0100000"),
        PAUSE("0110110", "0110110", "0110110", "0110110", "0110110", "0110110", "0110110"),
        LOOP("0011110", "0100011", "1000111", "1000001", "1110001", "1100010", "0111100"),
        ADD_FRAME("0001000", "0010100", "0101000", "1011100", "0101000", "0010100", "0001000"),
        REMOVE_FRAME("0001000", "0010100", "0100010", "1011101", "0100010", "0010100", "0001000"),
        PREVIOUS_FRAME("0000100", "0001000", "0010000", "0100000", "0010000", "0001000", "0000100"),
        NEXT_FRAME("0010000", "0001000", "0000100", "0000010", "0000100", "0001000", "0010000"),
        UNDO("0010000", "0110000", "1111100", "0110010", "0010001", "0000001", "0001110"),
        REDO("0000100", "0000110", "0011111", "0100110", "1000100", "1000000", "0111000");

        private final String[] pixels;
        Glyph(String... pixels) { this.pixels = pixels; }

        void draw(GuiGraphics graphics, int x, int y, int unit, int color) {
            for (int row = 0; row < pixels.length; row++) {
                for (int column = 0; column < pixels[row].length(); column++) {
                    if (pixels[row].charAt(column) == '1')
                        graphics.fill(x + column * unit, y + row * unit,
                                x + (column + 1) * unit, y + (row + 1) * unit, color);
                }
            }
        }
    }

    private QuestSettingsIcons() {}

    static StyledButton command(int x, int y, int width, Component label, Runnable action,
                                ButtonStyleSheet styles, String id, Glyph glyph) {
        return command(x, y, width, label, action, styles, id, () -> glyph);
    }

    static StyledButton command(int x, int y, int width, Component label, Runnable action,
                                ButtonStyleSheet styles, String id, java.util.function.Supplier<Glyph> glyph) {
        var button = new StyledButton(x, y, width, 22, label, ignored -> action.run(), styles, id) {
            @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
                var font = net.minecraft.client.Minecraft.getInstance().font;
                int textWidth = font.width(getMessage());
                boolean showText = textWidth + 26 <= getWidth();
                int iconX = getX() + (getWidth() - (showText ? 19 + textWidth : 14)) / 2;
                glyph.get().draw(g, iconX, getY() + 4, 2, active ? QuestConfigScreen.accent() : 0xFF8A858E);
                if (showText) g.drawString(font, getMessage(), iconX + 19, getY() + 7, color, false);
            }
        };
        button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(label));
        return button.defaultCss(QuestConfigScreen.CONTROL_CSS);
    }
}
