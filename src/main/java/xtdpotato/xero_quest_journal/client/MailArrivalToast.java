package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import xtdpotato.xero_quest_journal.core.network.QuestNetwork;

import java.util.ArrayDeque;
import java.util.Deque;

/** Top-center notification, separate from the bottom-center status tips. */
public final class MailArrivalToast {
    private static final Deque<QuestNetwork.MailboxNoticePayload> queue = new ArrayDeque<>();
    private static QuestNetwork.MailboxNoticePayload current;
    private static long started;
    private static int left, top, right, bottom;
    private static QuestNetwork.MailboxNoticePayload pressed;
    private static boolean pressedClose;
    private static PopupAnimationProfile.Transform displayed = MailboxMotion.IDENTITY;

    private MailArrivalToast() {}

    public static void enqueue(QuestNetwork.MailboxNoticePayload notice) {
        if (queue.size() >= 4) queue.removeFirst();
        queue.addLast(notice);
        tick();
    }

    public static void clear() {
        queue.clear();
        current = null;
        pressed = null;
    }

    public static void tick() {
        long now = System.nanoTime();
        if (current != null && now - started > duration() * 1_000_000L) current = null;
        if (current == null && !queue.isEmpty()) {
            current = queue.removeFirst();
            started = now;
            NotificationSounds.play(false);
        }
    }

    public static boolean visible() { return current != null; }

    public static boolean click(double x, double y) {
        int hit = hit(x, y);
        if (current == null || hit == 0) return false;
        pressed = current;
        pressedClose = hit == 2;
        return true;
    }

    public static boolean release(double x, double y) {
        if (pressed == null) return false;
        var held = pressed; pressed = null;
        if (current == held && hit(x, y) == (pressedClose ? 2 : 1)) {
            if (pressedClose) current = null;
            else open();
        }
        return true;
    }
    private static int hit(double x, double y) {
        if (displayed.opacity() < .05 || displayed.scale() <= 0) return 0;
        double cx = (left + right) / 2.0, cy = (top + bottom) / 2.0;
        double dx = x - cx - displayed.x(), dy = y - cy - displayed.y();
        double angle = Math.toRadians(displayed.rotation());
        double localX = cx + (dx * Math.cos(angle) + dy * Math.sin(angle)) / displayed.scale();
        double localY = cy + (-dx * Math.sin(angle) + dy * Math.cos(angle)) / displayed.scale();
        if (localX < left || localX >= right || localY < top || localY >= bottom) return 0;
        return showClose() && localX >= right - (bottom - top) ? 2 : 1;
    }
    private static boolean showClose() {
        return Boolean.parseBoolean(MailboxAnimationStore.attribute("notice", "close", "false"));
    }

    public static void open() {
        Minecraft game = Minecraft.getInstance();
        if (game.player == null) return;
        String id = current == null ? "" : current.id();
        current = null;
        ClientMailbox.request();
        game.setScreen(new MailboxScreen(game.screen instanceof MailboxScreen ? null : game.screen, id));
    }

    public static void render(GuiGraphics graphics) {
        tick();
        Minecraft game = Minecraft.getInstance();
        if (current == null || game.player == null) return;
        int screenWidth = game.getWindow().getGuiScaledWidth();
        int availableWidth = Math.max(1, screenWidth - 24);
        int referenceWidth = Math.max(80, screenWidth / 3);
        int width = Math.min(Math.min(availableWidth, referenceWidth),
                Math.round(MailboxAnimationStore.scalar("notice", "width", 250, 80, 1600)));
        left = (screenWidth - width) / 2;
        right = left + width;
        long elapsed = System.nanoTime() - started;
        long lifetime = duration() * 1_000_000L;
        var clip = MailboxAnimationStore.timeline("notice");
        long motion = Math.min(lifetime / 2, clip.millis() * 1_000_000L);
        double phase = Math.clamp(Math.min(elapsed, lifetime - elapsed) / (double) motion, 0, 1);
        displayed = AnimatedQuestScreen.animationMillis() == 0 ? MailboxMotion.IDENTITY : clip.profile().sample(phase);
        int height = Math.round(MailboxAnimationStore.scalar("notice", "height", 30, 18, 100));
        top = 12;
        bottom = top + height;
        drawAnimatedBanner(graphics, left, top, width, height, displayed);
    }

    static void drawAnimatedBanner(GuiGraphics graphics, int x, int y, int width, int height,
                                   PopupAnimationProfile.Transform transform) {
        if (transform.opacity() <= 0 || transform.scale() == 0) return;
        MailboxMotion.push(graphics, x + width / 2.0, y + height / 2.0, transform);
        try {
            drawBanner(graphics, x, y, width, height, (float) transform.opacity());
        } finally {
            graphics.pose().popPose();
        }
    }

    private static int duration() { return Math.round(MailboxAnimationStore.scalar("notice", "duration", 6000, 1000, 30000)); }

    static void drawBanner(GuiGraphics graphics, int x, int y, int width, int height, float opacity) {
        var game = Minecraft.getInstance();
        boolean themed = JournalPalette.current() != JournalPalette.CLASSIC;
        JournalOverlayArt.slab(graphics, x, y, width, height, 6, faded(
                themed ? JournalOverlayArt.headerColor()
                        : MailboxAnimationStore.color("notice", "background", JournalOverlayArt.headerColor()), opacity));
        String background = MailboxAnimationStore.attribute("notice", "background", "");
        if (!background.isBlank())
            ClientMediaManager.renderImageCover(graphics, background, x + 6, y + 2, width - 12, height - 4, opacity);
        int border = faded(themed ? JournalOverlayArt.edgeColor()
                : MailboxAnimationStore.color("notice", "border", JournalOverlayArt.edgeColor()), opacity);
        graphics.fill(x + 6, y + height - 2, x + width - 6, y + height, border);
        int innerBorder = faded(themed ? JournalOverlayArt.accent()
                : MailboxAnimationStore.color("notice", "inner-border", JournalOverlayArt.accent()), opacity);
        graphics.fill(x + 8, y + 2, x + width - 8, y + 3, innerBorder);
        if (opacity < .05f) return;
        int color = faded(themed ? JournalOverlayArt.TEXT
                : MailboxAnimationStore.color("notice", "text", JournalOverlayArt.TEXT), opacity);
        int iconColor = noticeIconColor(opacity);
        int iconSize = height >= 38 ? 32 : height >= 22 ? 16 : 12;
        int inset = height <= 30 ? 6 : 12;
        JournalNavButton.drawIcon(graphics, MailboxAnimationStore.attribute("notice", "icon", "mail_envelope"),
                x + inset, y + (height - iconSize) / 2, iconSize, iconColor);
        if (showClose()) JournalNavButton.drawIcon(graphics, "mail_close",
                x + width - height + (height - iconSize) / 2, y + (height - iconSize) / 2, iconSize, iconColor);
        String label = MailboxAnimationStore.attribute("notice", "text", "");
        if (label.isEmpty()) label = Component.translatable("screen.xero_quest_journal.mailbox.notice").getString();
        int textLeft = x + inset + iconSize + 8;
        int textRight = x + width - (showClose() ? height : inset);
        int textWidth = Math.max(1, textRight - textLeft);
        float scale = Math.min(MailboxAnimationStore.scalar("notice", "text-scale", 1F, .5F, 3),
                Math.min((height - 6F) / game.font.lineHeight, textWidth / (float) Math.max(1, game.font.width(label))));
        scale = Math.max(.5F, scale);
        label = game.font.plainSubstrByWidth(label, Math.max(1, (int) (textWidth / scale)));
        MailDecor.centered(graphics, game.font, label, (textLeft + textRight) / 2,
                y + Math.round((height - game.font.lineHeight * scale) / 2), scale, color);
    }

    private static int faded(int color, float opacity) {
        return Math.round((color >>> 24) * opacity) << 24 | color & 0xFFFFFF;
    }

    static int noticeIconColor(float opacity) {
        return faded(JournalPalette.current() != JournalPalette.CLASSIC ? JournalOverlayArt.accent()
                : MailboxAnimationStore.color("notice", "icon", JournalOverlayArt.accent()), opacity);
    }
}
