package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Category rows keep their input bounds fixed while the painted surface springs. */
final class OverviewCategoryCard extends JournalNavButton {
    private final String icon;
    private UiMotion outline = new UiMotion(false, System.nanoTime());
    private DampedSpring.State lift = new DampedSpring.State(0, 0);
    private long motionNanos = System.nanoTime();
    private boolean pointerHeld;
    private boolean activationPending;

    OverviewCategoryCard(int x, int y, int width, int height, Component title, OnPress action,
                         ButtonStyleSheet styles, String id, String icon) {
        super(x, y, width, height, title, action, styles, id, Kind.ACTION, icon);
        this.icon = icon;
    }

    boolean activationPending() { return activationPending; }
    @Override protected boolean pressed() { return pointerHeld || activationPending || super.pressed(); }

    private void updateMotion(boolean highlighted, long now) {
        boolean animate = AnimatedQuestScreen.animationMillis() != 0;
        outline.target(highlighted, now, animate ? 200 : 0);
        double target = animate && highlighted && !pressed() ? 1 : 0;
        if (!animate || now - motionNanos > 250_000_000L) lift = new DampedSpring.State(target, 0);
        else lift = DampedSpring.advance(lift.position(), lift.velocity(), target,
                (now - motionNanos) / 1_000_000_000.0, pressed() ? 56 : 33);
        motionNanos = now;
    }

    @Override protected void renderWidget(GuiGraphics g, int x, int y, float delta) {
        boolean keyboardFocus = isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard();
        updateMotion(active && (isMouseOver(x, y) || keyboardFocus), System.nanoTime());
        float raised = (float) Math.clamp(lift.position(), 0, 1.12);
        float centerX = getX() + getWidth() / 2F, centerY = getY() + getHeight() / 2F;
        g.pose().pushPose();
        g.pose().translate(centerX, centerY - raised, 0);
        g.pose().scale(1 + .038F * raised, 1 + .038F * raised, 1);
        g.pose().translate(-centerX, -centerY, 0);
        super.renderWidget(g, x, y, delta);
        g.pose().popPose();
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button != 0 || !active || !visible || activationPending || !isMouseOver(x, y)) return false;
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

    @Override public void onPress() {
        if (!active || !visible || activationPending) return;
        activationPending = true;
        advanceActivation();
    }

    void advanceActivation() {
        if (!activationPending) return;
        updateMotion(true, System.nanoTime());
        if (lift.position() > .025) return;
        activationPending = false;
        super.onPress();
    }

    @Override public void copyMotionFrom(StyledButton previous) {
        super.copyMotionFrom(previous);
        if (previous instanceof OverviewCategoryCard card) {
            long now = System.nanoTime();
            outline = card.outline;
            lift = card.lift;
            motionNanos = now;
            activationPending = card.activationPending;
        }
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
                pressed() ? .06F : .04F + .13F * hover);
        JournalOverlayArt.slab(g, x, y + 3, w, h, 6, 0x66000000);
        int edge = JournalOverlayArt.mix(JournalOverlayArt.edgeColor(), accent, hover);
        JournalOverlayArt.slab(g, x, y, w, h, 6, edge);
        int inset = 1 + Math.round(hover);
        JournalOverlayArt.slab(g, x + inset, y + inset, w - inset * 2, h - inset * 2, 4, surface);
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
