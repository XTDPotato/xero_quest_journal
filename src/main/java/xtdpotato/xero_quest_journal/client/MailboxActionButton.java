package xtdpotato.xero_quest_journal.client;

import net.minecraft.network.chat.Component;

/** Mailbox command button with independently editable hover and click motion. */
public final class MailboxActionButton extends JournalNavButton {
    private final String mailGlyph;
    private final Kind mailKind;
    public MailboxActionButton(int x, int y, int width, int height, Component label, OnPress action,
                               ButtonStyleSheet styles, String id, Kind kind, String glyph, String actionKey) {
        super(x, y, width, height, label, action, styles, id, kind, glyph);
        mailGlyph = glyph;
        mailKind = kind;
        extraCss(MailboxAnimationStore.animation(actionKey + "_hover").css + "\n"
                + MailboxAnimationStore.animation(actionKey + "_click").css);
        actionMotion(actionKey);
    }

    public void copyAnimationFrom(MailboxActionButton previous) {
        if (previous == null) return;
        copyMotionFrom(previous);
    }

    @Override protected void renderSurface(net.minecraft.client.gui.GuiGraphics g, ButtonStyle style, int background, int border) {
        int edge = active && (isHoveredOrFocused() || selectionHighlighted())
                ? JournalOverlayArt.accent() : JournalOverlayArt.edgeColor();
        int surface = JournalOverlayArt.actionSurface(primary(), active && isHoveredOrFocused(), active && pressed());
        JournalOverlayArt.slab(g, getX(), getY(), getWidth(), getHeight(), 4, motionColor(edge));
        JournalOverlayArt.slab(g, getX() + 1, getY() + 1, getWidth() - 2, getHeight() - 2, 3,
                motionColor(active ? surface : JournalOverlayArt.panelColor()));
    }

    @Override protected void renderHoverOutline(net.minecraft.client.gui.GuiGraphics g, int color) {}

    @Override protected String motionShape() { return "rectangle"; }

    private boolean primary() { return mailGlyph.equals("confirm_choice") || mailGlyph.startsWith("mail_claim"); }

    @Override protected void renderContent(net.minecraft.client.gui.GuiGraphics g, ButtonStyle style, int text) {
        int surface = JournalOverlayArt.actionSurface(primary(), active && isHoveredOrFocused(), active && pressed());
        int ink = motionColor(!active ? JournalOverlayArt.mutedText()
                : mailKind == Kind.ICON ? JournalOverlayArt.titleColor() : JournalOverlayArt.actionText(primary(), surface));
        String glyph = switch (mailGlyph) {
            case "mail_close", "cancel_choice" -> "close";
            case "mail_claim_single" -> "mail_claim";
            case "confirm_choice" -> "mail_check";
            default -> mailGlyph;
        };
        int size = Math.max(1, Math.min(14, Math.min(getWidth(), getHeight()) - 6));
        int iconX = mailKind == Kind.ICON ? getX() + (getWidth() - size) / 2 : getX() + 6;
        drawIcon(g, glyph, iconX, getY() + (getHeight() - size) / 2, size, ink);
        if (mailKind == Kind.ICON) return;
        var font = net.minecraft.client.Minecraft.getInstance().font;
        int left = iconX + size + 4, right = getRight() - 5;
        var label = font.substrByWidth(getMessage(), Math.max(0, right - left));
        g.drawString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(label),
                (left + right - font.width(label)) / 2, getY() + (getHeight() - font.lineHeight) / 2, ink, false);
    }
}
