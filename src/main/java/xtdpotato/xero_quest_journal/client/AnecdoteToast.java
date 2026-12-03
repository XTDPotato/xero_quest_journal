package xtdpotato.xero_quest_journal.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import xtdpotato.xero_quest_journal.core.network.QuestClientInbox;
import xtdpotato.xero_quest_journal.core.network.QuestNetwork;

/** One complete, non-interactive banner per command, including repeated identical commands. */
public final class AnecdoteToast {
    private static final long DURATION_NANOS = 3_200_000_000L;
    private static final float STICKER_START = .40F;
    private static final float STICKER_DURATION = .36F;
    private static final ResourceLocation EMBLEM = emblemTexture("");
    private static final ResourceLocation EMBLEM_BASE = emblemTexture("_base");
    private static final ResourceLocation EMBLEM_BOOK = emblemTexture("_book");
    private static final ResourceLocation EMBLEM_STAMP = emblemTexture("_stamp");
    private static final ResourceLocation EMBLEM_STICKER = emblemTexture("_sticker");
    private static QuestNetwork.AnecdotePayload current;
    private static long started;

    private AnecdoteToast() {}

    public static void clear() {
        current = null;
        started = 0;
    }

    public static void tick() {
        if (Minecraft.getInstance().player == null) return;
        long now = System.nanoTime();
        if (current != null && now - started >= DURATION_NANOS) current = null;
        // Consume exactly one event after the previous banner has fully faded out.
        if (current == null) {
            current = QuestClientInbox.takeAnecdote();
            if (current != null) started = now;
        }
    }

    public static void render(GuiGraphics graphics) {
        Minecraft game = Minecraft.getInstance();
        if (current == null || game.player == null || game.options.hideGui) return;
        draw(graphics, game.getWindow().getGuiScaledWidth(), game.getWindow().getGuiScaledHeight(),
                System.nanoTime() - started, ClientPreferences.get().reducedMotion, current);
    }

    private static void draw(GuiGraphics graphics, int width, int height, long elapsed, boolean reduced,
                             QuestNetwork.AnecdotePayload payload) {
        if (elapsed < 0 || elapsed >= DURATION_NANOS) return;
        float time = elapsed / 1_000_000_000F;
        long motion = reduced ? 0
                : Math.min(400, AnimatedQuestScreen.popupAnimationMillis()) * 1_000_000L;
        float enter = smooth(StatusToastRenderer.phase(elapsed, motion));
        float exit = smooth(StatusToastRenderer.phase(DURATION_NANOS - elapsed, motion));
        float alpha = Math.min(enter, exit);
        if (alpha <= 0) return;
        float requestedScale = (float) payload.scale();
        float fit = Math.min(1, Math.min(width / (480F * requestedScale),
                height / (141F * requestedScale)));
        int bandWidth = Math.round(Math.min(820, width * .86F / requestedScale) / fit);
        int half = bandWidth / 2;
        float scale = (reduced ? 1 : .96F + .04F * enter) * (float) payload.scale();
        boolean left = has(payload, "left") || has(payload, "start");
        boolean right = has(payload, "right") || has(payload, "end");
        boolean top = has(payload, "top");
        boolean bottom = has(payload, "bottom");
        float centerX = left ? 4 + half * fit * scale
                : right ? width - 4 - half * fit * scale : width / 2F;
        float centerY = top ? 4 + 111 * fit * scale
                : bottom ? height - 4 - 22 * fit * scale : height / 2F + 44.5F * fit * scale;
        graphics.pose().pushPose();
        graphics.pose().translate(centerX + payload.offsetX(),
                centerY + payload.offsetY() + (reduced ? 0 : (1 - enter) * 8), 0);
        graphics.pose().scale(fit * scale, fit * scale, 1);
        try {
            JournalOverlayArt.ribbon(graphics, -half, -22, bandWidth, 44, alpha, true);
            drawEmblem(graphics, alpha, time, reduced);
            Component title = Component.translatable("screen.xero_quest_journal.anecdote.recorded");
            float textScale = Math.min(2, (bandWidth - 40F)
                    / Math.max(1, Minecraft.getInstance().font.width(title)));
            MailDecor.centered(graphics, Minecraft.getInstance().font, title.getString(), 0,
                    -Math.round(Minecraft.getInstance().font.lineHeight * textScale / 2F),
                    textScale, fade(0xFFFFFCED, alpha));
            if (!reduced) {
                sparkle(graphics, -45, -87, 7, alpha * pulse(time, .12F, .65F));
                sparkle(graphics, 37, -45, 5, alpha * pulse(time, .38F, .55F));
                sparkle(graphics, -8, -24, 4, alpha * pulse(time, .55F, .4F));
                float sweep = Math.clamp((time - .2F) / .7F, 0, 1);
                if (sweep > 0 && sweep < 1) {
                    int x = Math.round(-half + bandWidth * sweep);
                    sparkle(graphics, x, -21, 3, alpha * (float) Math.sin(Math.PI * sweep));
                }
            }
        } finally {
            graphics.pose().popPose();
        }
    }

    private static void drawEmblem(GuiGraphics g, float alpha, float time, boolean reduced) {
        g.pose().pushPose();
        g.pose().translate(0, -67, 0);
        try {
            // Use the composite original at rest and during fade-out, including its antialiased edges.
            if (reduced || time >= STICKER_START + STICKER_DURATION) {
                blitEmblem(g, EMBLEM, alpha);
                return;
            }

            float base = arrive(time, 0, .20F);
            drawLayer(g, EMBLEM_BASE, alpha * base, 0, 0,
                    0, 4 * (1 - base), 0, .86F + .14F * base, .86F + .14F * base);
            float book = arrive(time, .05F, .28F);
            drawLayer(g, EMBLEM_BOOK, alpha * book, 0, 0,
                    0, 3 * (1 - book), 0, .12F + .88F * book, 1);
            float stamp = arrive(time, .22F, .34F);
            drawLayer(g, EMBLEM_STAMP, alpha * stamp, -16, 9,
                    -8 * (1 - stamp), -6 * (1 - stamp), -18 * (1 - stamp),
                    .55F + .45F * stamp, .55F + .45F * stamp);
            float sticker = arrive(time, STICKER_START, STICKER_DURATION);
            drawLayer(g, EMBLEM_STICKER, alpha * sticker, 17, 8,
                    8 * (1 - sticker), -8 * (1 - sticker), 26 * (1 - sticker),
                    .65F + .35F * sticker, .65F + .35F * sticker);
        } finally {
            g.pose().popPose();
        }
    }

    private static void drawLayer(GuiGraphics g, ResourceLocation texture, float alpha, float pivotX, float pivotY,
                                  float dx, float dy, float angle, float scaleX, float scaleY) {
        if (alpha <= 0) return;
        g.pose().pushPose();
        try {
            g.pose().translate(pivotX + dx, pivotY + dy, 0);
            if (angle != 0) g.pose().mulPose(Axis.ZP.rotationDegrees(angle));
            g.pose().scale(scaleX, scaleY, 1);
            g.pose().translate(-pivotX, -pivotY, 0);
            blitEmblem(g, texture, alpha);
        } finally {
            g.pose().popPose();
        }
    }

    private static void blitEmblem(GuiGraphics g, ResourceLocation texture, float alpha) {
        g.setColor(1, 1, 1, alpha);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            g.blit(texture, -44, -44, 88, 88, 0, 0, 512, 512, 512, 512);
        } finally {
            g.setColor(1, 1, 1, 1);
        }
    }

    private static ResourceLocation emblemTexture(String suffix) {
        return ResourceLocation.fromNamespaceAndPath(
                "xero_quest_journal", "textures/gui/anecdote_emblem" + suffix + ".png");
    }

    private static float arrive(float time, float start, float duration) {
        float progress = Math.clamp((time - start) / duration, 0, 1);
        return 1 - (1 - progress) * (1 - progress) * (1 - progress);
    }

    private static boolean has(QuestNetwork.AnecdotePayload payload, String anchor) {
        for (String part : payload.position().split(",")) if (part.equals(anchor)) return true;
        return false;
    }

    private static void sparkle(GuiGraphics graphics, int x, int y, int size, float alpha) {
        if (alpha <= 0) return;
        for (int row = -size; row <= size; row++) {
            int half = Math.max(0, (size - Math.abs(row)) / 4);
            graphics.fill(x - half, y + row, x + half + 1, y + row + 1,
                    fade(0xFFFFE7A3, alpha));
        }
        graphics.fill(x - size, y, x + size + 1, y + 1, fade(0xFFFFE7A3, alpha));
        MailDecor.diamond(graphics, x, y, 1, fade(0xFFFFFFFF, alpha));
    }

    private static float pulse(float time, float start, float duration) {
        float phase = Math.clamp((time - start) / duration, 0, 1);
        return (float) Math.sin(phase * Math.PI);
    }

    private static float smooth(float value) {
        float bounded = Math.clamp(value, 0, 1);
        return bounded * bounded * (3 - 2 * bounded);
    }

    private static int fade(int color, float alpha) {
        return color & 0xFFFFFF | Math.clamp(Math.round((color >>> 24) * alpha), 0, 255) << 24;
    }
}
