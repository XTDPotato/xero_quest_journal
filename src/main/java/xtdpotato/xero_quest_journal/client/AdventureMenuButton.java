package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;

class AdventureMenuButton extends StyledButton {
    enum Face { INVENTORY, RAIL, TILE }

    enum Icon {
        MENU("......####....../....##....##..../...#........#.../..#.###..###.#../.#..########..#./.#..##.##.##..#./#...##.##.##...#/#...########...#/#...##.##.##...#/#...##.##.##...#/.#..########..#./.#...######...#./..#..........#../...#........#.../....##....##..../......####......"),
        QUEST("########/.######./.##..##./.##..##./.######./.##..##./.######./.#....#."),
        MAIL("########/##....##/#.#..#.#/#..##..#/#......#/#......#/########/........"),
        BACK("...#..../..##..../.###..../########/.###..../..##..../...#..../........"),
        CAMERA("..####../########/###..###/##.##.##/##.##.##/###..###/########/........"),
        TIME("..####../.##..##./##.#..##/#..#...#/#..###.#/##....##/.##..##./..####.."),
        SETTINGS("..#..#../.######./###..###/.#....#./.#....#./###..###/.######./..#..#.."),
        MOD_TRANSFER("...##.../..####../.######./...##.../...##.../##....##/##....##/########"),
        BAG("..####../..#..#../.######./########/##....##/########/##.##.##/.######."),
        XAERO("...##.../..####../.##..##./.##..##./..####../...##.../...##.../..####.."),
        JOURNEYMAP("...#..../.#####../.#...#../##.#.###/.#...#../.#####../...#..../........"),
        JOURNEY("......##/.....##./.##.##../..###.../...###../..##.##./.##...../##......"),
        ANECDOTES("..####../.##..##./.##..##./.######./..####../...##.../..####../.######."),
        NOTES("########/#.#....#/#.####.#/#.#....#/#.####.#/#.#....#/########/..#..#.."),
        RANK(".######./##.##.##/#..##..#/##.##.##/.######./...##.../...##.../..####.."),
        CHAT(".######./########/##.##.##/########/########/.######./..##..../..#....."),
        ADVANCEMENTS("...##.../...##.../########/.######./..####../.######./.##..##./.#....#."),
        STATS("......##/......##/...##.##/...##.##/##.##.##/##.##.##/##.##.##/########");

        private final String pixels;
        Icon(String pixels) { this.pixels = pixels.replace("/", ""); }

        void draw(GuiGraphics g, int x, int y, int size, int color) {
            int side = pixels.length() == 256 ? 16 : 8;
            for (int row = 0; row < side; row++) {
                for (int col = 0; col < side; col++) {
                    if (pixels.charAt(row * side + col) == '#')
                        g.fill(x + col * size / side, y + row * size / side, x + (col + 1) * size / side,
                                y + (row + 1) * size / side, color);
                }
            }
        }
    }

    private final Face face;
    private final Icon icon;
    private final UiMotion motion = new UiMotion(false, System.nanoTime());

    AdventureMenuButton(int x, int y, int size, Component title, Runnable open, ButtonStyleSheet styles,
                        String id, Face face, Icon icon) {
        super(x, y, size, size, title, ignored -> open.run(), styles, id);
        this.face = face;
        this.icon = icon;
        if (face != Face.TILE) setTooltip(Tooltip.create(title));
    }

    static AdventureMenuButton inventory(AbstractContainerScreen<?> screen, int slot, InventoryEntryPosition position,
                                          Component title, Runnable action, ButtonStyleSheet styles, String id, Icon icon) {
        return new AdventureMenuButton(0, 0, 20, title, action, styles, id, Face.INVENTORY, icon) {
            { updatePosition(); }

            private void updatePosition() {
                if (position != null && !position.equals(new InventoryEntryPosition("top_left", slot == 1 ? 6 : 30, 6))) {
                    int[] custom = position.resolve(screen.width, screen.height);
                    setX(custom[0]);
                    setY(custom[1]);
                    return;
                }
                int top = screen.getGuiTop() - (screen instanceof CreativeModeInventoryScreen ? 53 : 24);
                int left = screen.getGuiLeft() + 2;
                if (top < 3) left = Math.max(3, left - 70);
                setX(Math.clamp(left + slot * 22, 0, Math.max(0, screen.width - getWidth())));
                setY(Math.max(3, top));
            }

            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
                updatePosition();
                super.renderWidget(g, mx, my, delta);
            }
        };
    }

    @Override protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
        isHovered = isMouseOver(mx, my);
        long now = System.nanoTime();
        int duration = ClientPreferences.get().reducedMotion ? 0
                : Math.min(200, AnimatedQuestScreen.animationMillis());
        motion.target(active && isHoveredOrFocused(), now, duration);
        float hover = motion.eased();
        int x = getX(), y = getY(), size = getWidth();
        int ink = face == Face.INVENTORY ? 0xFFF6F6F3 : JournalOverlayArt.titleColor();
        if (face != Face.TILE) {
            if (hover > 0) JournalOverlayArt.rounded(g, x, y, size, size, 4,
                    JournalOverlayArt.faded(face == Face.INVENTORY ? 0x4DFFFFFF : 0x66000000, hover));
            if (face == Face.INVENTORY) icon.draw(g, x + (size - 16) / 2 + 1, y + (size - 16) / 2 + 1,
                    16, 0xB0000000);
            icon.draw(g, x + (size - 16) / 2, y + (size - 16) / 2, 16, ink);
            return;
        }

        int expand = pressed() ? 0 : Math.round(2 * hover);
        g.pose().pushPose();
        g.pose().translate(0, 0, hover > 0 ? 2 : 0);
        int outer = size + expand * 2;
        int stone = JournalOverlayArt.mix(JournalOverlayArt.headerColor(), JournalOverlayArt.accent(), .07F);
        JournalOverlayArt.slab(g, x - expand, y - expand, outer, outer, 3, JournalOverlayArt.edgeColor());
        JournalOverlayArt.slab(g, x - expand + 1, y - expand + 1, outer - 2, outer - 2, 3, stone);
        if (hover > 0) {
            int border = JournalOverlayArt.faded(ink, hover);
            g.renderOutline(x - expand, y - expand, outer, outer, border);
            int bob = duration == 0 ? 0 : (int) Math.round(Math.sin(now / 190_000_000.0));
            int arrowY = y + 2 - expand + bob, cx = x + size / 2;
            for (int row = 0; row < 4; row++)
                g.fill(cx - 4 + row, arrowY + row, cx + 4 - row, arrowY + row + 1,
                        JournalOverlayArt.faded(0xFFFFFFFF, hover));
        }
        var font = Minecraft.getInstance().font;
        int iconSize = size >= 43 ? 24 : size >= 31 ? 16 : 12;
        int iconY = y + Math.max(6, (size - font.lineHeight - iconSize) / 2);
        icon.draw(g, x + (size - iconSize) / 2, iconY, iconSize, ink);
        var label = getMessage();
        int labelWidth = font.width(label);
        float labelScale = Math.min(1F, (size - 6F) / Math.max(1, labelWidth));
        g.pose().pushPose();
        g.pose().translate(x + (size - labelWidth * labelScale) / 2F,
                y + size - 4 - font.lineHeight * labelScale, 0);
        g.pose().scale(labelScale, labelScale, 1);
        g.drawString(font, label, 0, 0, ink, false);
        g.pose().popPose();
        g.pose().popPose();
    }
}
