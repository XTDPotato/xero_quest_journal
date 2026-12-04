package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Category rows fade the border in place. */
final class OverviewCategoryCard extends JournalNavButton {
    private final String icon;
    private UiMotion outline = new UiMotion(false, System.nanoTime());
    private boolean pointerHeld;

    OverviewCategoryCard(int x, int y, int width, int height, Component title, OnPress action,
                         ButtonStyleSheet styles, String id, String icon) {
        super(x, y, width, height, title, action, styles, id, Kind.ACTION, icon);
        this.icon = icon;
    }

    @Override protected boolean pressed() { return pointerHeld || super.pressed(); }

    private void updateMotion(boolean highlighted, long now) {
        boolean animate = AnimatedQuestScreen.animationMillis() != 0;
        outline.target(highlighted, now, animate ? 200 : 0);
    }

    @Override protected void renderWidget(GuiGraphics g, int x, int y, float delta) {
        boolean keyboardFocus = isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard();
        updateMotion(active && (isMouseOver(x, y) || keyboardFocus), System.nanoTime());
        super.renderWidget(g, x, y, delta);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button != 0 || !active || !visible || !isMouseOver(x, y)) return false;
        updateMotion(true, System.nanoTime());
        pointerHeld = true;
        playDownSound(Minecraft.getInstance().getSoundManager());
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button != 0 || !pointerHeld) return super.mouseReleased(x, y, button);
        pointerHeld = false;
        if (active && visible && isMouseOver(x, y)) onPress();
        return true;
    }

    @Override public void setFocused(boolean value) {
        super.setFocused(value);
        if (!value) pointerHeld = false;
    }

    @Override public void copyMotionFrom(StyledButton previous) {
        super.copyMotionFrom(previous);
        if (previous instanceof OverviewCategoryCard card) outline = card.outline;
    }

    @Override protected void renderHoverOutline(GuiGraphics g, int color) {}

    int iconSlotWidth() { return getWidth() < 130 ? 22 : 36; }
    int iconSlotX() { return getX() + (getWidth() < 130 ? 5 : 10); }
    int dividerX() { return iconSlotX() + iconSlotWidth() + (getWidth() < 130 ? 4 : 9); }
    int labelX() { return dividerX() + (getWidth() < 130 ? 6 : 12); }
    int forwardSize() { return Math.max(8, Math.min(14, getHeight() - 10)); }
    int categoryIconSize() {
        return Math.max(8, Math.min(iconSlotWidth(), Math.min(32, (getHeight() - 8) / 8 * 8)));
    }

    @Override protected void renderSurface(GuiGraphics g, ButtonStyle style, int background, int border) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        int accent = JournalOverlayArt.accent();
        float hover = outline.eased();
        int surface = JournalOverlayArt.mix(JournalOverlayArt.headerColor(), accent,
                pressed() ? .06F : .04F);
        JournalOverlayArt.slab(g, x, y + 3, w, h, 6, 0x66000000);
        int edge = JournalOverlayArt.mix(JournalOverlayArt.edgeColor(), accent, hover);
        JournalOverlayArt.slab(g, x, y, w, h, 6, edge);
        JournalOverlayArt.slab(g, x + 1, y + 1, w - 2, h - 2, 4, surface);
        g.fill(x + 6, y + 4, x + 8, y + h - 4, JournalOverlayArt.mix(surface, accent, .54F));
        g.fill(x + 9, y + h - 4, x + w - 6, y + h - 3, JournalOverlayArt.mix(surface, accent, .2F));
    }

    @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
        var font = Minecraft.getInstance().font;
        int accent = JournalOverlayArt.accent();
        int iconSize = categoryIconSize();
        int iconX = iconSlotX() + (iconSlotWidth() - iconSize) / 2;
        int iconY = getY() + (getHeight() - iconSize) / 2;
        JournalNavButton.drawIcon(g, icon, iconX, iconY, iconSize, accent);
        int divider = dividerX();
        for (int y = getY() + 6; y < getBottom() - 5; y += 3)
            g.fill(divider, y, divider + 1, y + 1, JournalOverlayArt.faded(accent, .46F));
        int knob = forwardSize(), knobX = getRight() - knob - 8;
        float scale = getHeight() >= 48 ? 1.55F : getHeight() >= 27 ? 1.35F : 1.15F;
        OverviewArt.label(g, font, getMessage(), labelX(), getY() + getHeight() / 2,
                knobX - labelX() - 6, scale, JournalOverlayArt.TEXT);
        int knobY = getY() + (getHeight() - knob) / 2;
        MailDecor.circle(g, knobX, knobY, knob, JournalOverlayArt.panelColor());
        int chevronX = knobX + knob / 2 - 1, chevronY = knobY + knob / 2;
        int arm = Math.max(2, knob / 4);
        for (int row = -arm; row <= arm; row++)
            g.fill(chevronX + arm - Math.abs(row) - 1, chevronY + row,
                    chevronX + arm - Math.abs(row) + 1, chevronY + row + 1, accent);
        if (limitedRewardBadge()) JournalNavButton.drawLimitedRewardBadge(g, font, getX(), getY() - 4, getWidth());
    }
}
