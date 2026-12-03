package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** A labeled binary switch with a stable hit area and keyboard button semantics. */
final class QuestFocusButton extends StyledButton {
    static final long COOLDOWN_NANOS = 1_000_000_000L;
    private static final long FADE_NANOS = 140_000_000L;
    private final boolean enabled;
    private boolean journalControl;
    private boolean available;

    QuestFocusButton(int x, int y, int width, Component label, boolean enabled,
                     OnPress action, ButtonStyleSheet styles) {
        super(x, y, width, 24, label, action, styles, "focus", "quest-focus");
        this.enabled = enabled;
        defaultCss("""
                .quest-focus { background-color:transparent; border-width:0px; color:#ffffff; opacity:1; }
                .quest-focus:disabled { color:#ffffff; opacity:1; }
                """);
    }

    QuestFocusButton journalControl(boolean available) {
        journalControl = true;
        this.available = available;
        refreshAvailability();
        return this;
    }

    void refreshAvailability() {
        if (!journalControl) return;
        long elapsed = ClientQuestProgress.focusCooldownElapsed();
        active = available && elapsed >= COOLDOWN_NANOS;
        setAlpha(available ? cooldownOpacity(elapsed, ClientPreferences.get().reducedMotion) : .5F);
    }

    static float cooldownOpacity(long elapsed, boolean reducedMotion) {
        if (reducedMotion) return elapsed < COOLDOWN_NANOS ? .5F : 1F;
        double position = elapsed < COOLDOWN_NANOS ? elapsed / (double) FADE_NANOS
                : 1D - (elapsed - COOLDOWN_NANOS) / (double) FADE_NANOS;
        position = Math.clamp(position, 0, 1);
        return 1F - .5F * (float) (position * position * (3D - 2D * position));
    }

    @Override protected void renderWidget(GuiGraphics g, int x, int y, float tick) {
        refreshAvailability();
        super.renderWidget(g, x, y, tick);
    }

    @Override protected void renderSurface(GuiGraphics g, ButtonStyle style, int background, int border) {
        if (isFocused() && active) g.renderOutline(getX(), getY(), getWidth(), getHeight(),
                tint(JournalOverlayArt.accent()));
    }

    @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int text) {
        var font = Minecraft.getInstance().font;
        int x = getRight() - 34, y = getY() + 4;
        int accent = JournalOverlayArt.accent();
        int panel = JournalOverlayArt.panelColor();
        int knobColor = JournalOverlayArt.TEXT;
        pill(g, x, y, 34, 16, tint(isHovered() && active ? accent : JournalOverlayArt.edgeColor()));
        pill(g, x + 1, y + 1, 32, 14, tint(enabled ? accent : JournalOverlayArt.headerColor()));
        int knob = x + (enabled ? 19 : 3);
        MailDecor.circle(g, knob, y + 2, 12, tint(knobColor));
        if (enabled) eye(g, knob + 2, y + 5, tint(panel), tint(knobColor));
        else JournalNavButton.drawIcon(g, "close", knob + 2, y + 4, 8, tint(panel));
        String label = font.plainSubstrByWidth(getMessage().getString(), Math.max(1, getWidth() - 40));
        g.drawString(font, label, x - 6 - font.width(label),
                getY() + (getHeight() - font.lineHeight) / 2, text, true);
    }

    private int tint(int color) { return Math.round(alpha * 255) << 24 | color & 0xFFFFFF; }

    static void eye(GuiGraphics g, int x, int y, int ink, int pupil) {
        g.fill(x + 2, y, x + 6, y + 6, ink);
        g.fill(x + 1, y + 1, x + 7, y + 5, ink);
        g.fill(x, y + 2, x + 8, y + 4, ink);
        g.fill(x + 3, y + 2, x + 5, y + 4, pupil);
    }

    static void badge(GuiGraphics g, int x, int y) {
        int accent = JournalOverlayArt.accent();
        int ink = JournalOverlayArt.panelColor();
        int edge = JournalOverlayArt.edgeColor();
        g.fill(x, y, x + 12, y + 11, edge);
        g.fill(x + 1, y + 1, x + 11, y + 10, accent);
        g.fill(x + 1, y + 10, x + 4, y + 13, edge);
        g.fill(x + 8, y + 10, x + 11, y + 13, edge);
        eye(g, x + 2, y + 2, ink, JournalOverlayArt.TEXT);
    }

    private static void pill(GuiGraphics g, int x, int y, int w, int h, int color) {
        MailDecor.circle(g, x, y, h, color);
        MailDecor.circle(g, x + w - h, y, h, color);
        g.fill(x + h / 2, y, x + w - h / 2, y + h, color);
    }
}
