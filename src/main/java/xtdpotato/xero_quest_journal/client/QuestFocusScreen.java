package xtdpotato.xero_quest_journal.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

final class QuestFocusScreen extends AnimatedQuestScreen {
    private final QuestScreen parent;
    private final Component series;
    private final boolean stopping;
    private final Supplier<CompletableFuture<String>> confirm;
    private final UiMotion enteringMotion = new UiMotion(false, System.nanoTime());
    private final Component subject;
    private StyledButton cancelButton;
    private StyledButton confirmButton;
    private CompletableFuture<String> request;
    private long submittedAt;
    private boolean backgroundPressed;
    private List<FocusText> introText = List.of();

    QuestFocusScreen(QuestScreen parent, Component series, Component task, boolean stopping,
                     Supplier<CompletableFuture<String>> confirm) {
        super(text(stopping ? "stop_title" : "start_title"));
        this.parent = parent;
        this.series = series;
        this.stopping = stopping;
        this.confirm = confirm;
        subject = text(task == null ? "stop_series" : "stop_task", task == null ? series : task);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.focus." + key, args);
    }

    @Override protected void init() {
        backgroundPressed = false;
        var styles = ButtonStyleSheet.load();
        if (!stopping) {
            int wing = width / 3;
            int actionHeight = Math.max(12, Math.round(26 * introScale()));
            int y = Math.round(height * .87F) - actionHeight;
            cancelButton = addRenderableWidget(new EdgeAction(0, y, wing, actionHeight, text("later"), true,
                    ignored -> onClose(), styles));
            confirmButton = addRenderableWidget(new EdgeAction(width - wing, y, wing, actionHeight, text("enable"), false,
                    ignored -> submit(), styles));
            introText = List.of(
                    focusText(getTitle().copy().withStyle(ChatFormatting.BOLD), titleTop(),
                            seriesLabelTop() - titleTop() - 1, 2.4F * introScale(), JournalOverlayArt.TEXT),
                    focusText(text("current_series"), seriesLabelTop(),
                            seriesTop() - seriesLabelTop() - 1, 1.45F * introScale(), JournalOverlayArt.titleColor()),
                    focusText(series.copy().withStyle(ChatFormatting.BOLD), seriesTop() + 2,
                            seriesHeight() - 4, 1.65F * introScale(), JournalOverlayArt.titleColor()),
                    focusText(text("summary"), copyTop(), Math.max(1, Math.min(height / 11, y - copyTop() - 4)),
                            1.55F * introScale(), JournalOverlayArt.TEXT));
            if (request != null) cancelButton.active = confirmButton.active = false;
            return;
        }
        int buttonWidth = Math.min(170, (panelWidth() - 30) / 2);
        int buttonY = panelTop() + panelHeight() - 40;
        cancelButton = addRenderableWidget(JournalOverlayArt.action(width / 2 - buttonWidth - 6, buttonY,
                buttonWidth, Component.translatable("gui.cancel"), this::onClose, styles, "focus-cancel", false));
        confirmButton = addRenderableWidget(JournalOverlayArt.action(width / 2 + 6, buttonY, buttonWidth,
                Component.translatable("screen.xero_quest_journal.dialog.confirm"),
                this::submit, styles, "focus-confirm", true));
        if (request != null) cancelButton.active = confirmButton.active = false;
    }

    private int panelWidth() {
        return stopping ? Math.min(width - 16, Math.max(200, width / 2)) : Math.round(width * .70F);
    }
    private int panelHeight() { return Math.min(height - 16, Math.clamp(height / 2, 124, 216)); }
    private int panelTop() { return (height - panelHeight()) / 2; }
    private float introScale() { return Math.clamp(height / 540F, .42F, 1.5F); }
    private int introTop() { return Math.round(height * .235F); }
    private int titleTop() { return Math.round(height * .324F); }
    private int seriesLabelTop() { return Math.round(height * .385F); }
    private int seriesTop() { return Math.round(height * .428F); }
    private int seriesHeight() { return Math.round(height * .09F); }
    private int copyWidth() { return Math.max(1, panelWidth() - 28); }
    private int copyTop() { return seriesTop() + seriesHeight() + Math.round(height * .044F); }

    @Override public void resize(Minecraft game, int width, int height) {
        parent.resize(game, width, height);
        super.resize(game, width, height);
    }

    @Override protected boolean isModalScreen() { return true; }
    @Override protected boolean modalFadeOnly() { return stopping; }
    @Override protected boolean modalSlidesVertically() { return !stopping; }
    @Override public boolean isPauseScreen() { return false; }
    @Override protected int popupScrimColor() { return stopping ? 0x80161D1A : 0xA0161D1A; }
    @Override protected void renderModalBackground(GuiGraphics g, float tick) {
        parent.render(g, -10000, -10000, tick);
    }

    @Override protected void renderContents(GuiGraphics g, int x, int y, float tick) {
        long now = System.nanoTime();
        int left = (width - panelWidth()) / 2;
        if (stopping || request == null || !enteringMotion.settled()) {
            if (stopping) {
                JournalOverlayArt.panel(g, left, panelTop(), panelWidth(), panelHeight());
                HalfScreenDialog.drawBody(g, font, List.of(getTitle().copy().withStyle(ChatFormatting.BOLD)),
                        width / 2, panelTop() + 10, copyWidth(), 22, JournalOverlayArt.titleColor());
                JournalOverlayArt.rail(g, left + 16, panelTop() + 35, left + panelWidth() - 16);
                HalfScreenDialog.drawBody(g, font, List.of(subject), width / 2,
                        panelTop() + 39, copyWidth(), panelHeight() - 83, JournalOverlayArt.TEXT);
            } else {
                g.pose().pushPose();
                g.pose().translate(0, screenEntranceOffset(titleTop()), 0);
                int top = introTop();
                int badgeScale = Math.max(1, Math.round(2.5F * introScale()));
                int boardTop = top + Math.round(badgeScale * 7);
                int boardBottom = Math.round(height * .693F);
                JournalOverlayArt.panel(g, left, boardTop, panelWidth(), boardBottom - boardTop);
                int tabSize = Math.round(18 * badgeScale);
                JournalOverlayArt.slab(g, (width - tabSize) / 2, top - Math.round(badgeScale * 2),
                        tabSize, tabSize, Math.max(4, tabSize / 4), JournalOverlayArt.headerColor());
                g.pose().pushPose();
                g.pose().translate(width / 2 - 6 * badgeScale, top, 0);
                g.pose().scale(badgeScale, badgeScale, 1);
                QuestFocusButton.badge(g, 0, 0);
                g.pose().popPose();
                int inset = Math.max(10, panelWidth() / 12);
                JournalOverlayArt.ribbon(g, left + inset, seriesTop(), panelWidth() - inset * 2, seriesHeight(), 1, true);
                for (FocusText line : introText) line.draw(g);
                g.pose().popPose();
            }
            super.renderContents(g, x, y, tick);
        }
        if (request != null && !stopping) {
            enteringMotion.advance(now, popupAnimationMillis());
            int alpha = Math.round(enteringMotion.eased() * 255);
            g.fill(0, 0, width, height, JournalOverlayArt.scrim(alpha << 24));
            if (alpha >= 4) HalfScreenDialog.drawBody(g, font, List.of(text("entering")), width / 2,
                    height / 2 - 12, copyWidth(), 24, JournalOverlayArt.faded(JournalOverlayArt.TEXT, alpha / 255F));
        }
    }

    private void submit() {
        if (request != null || inputBlocked()) return;
        submittedAt = System.nanoTime();
        request = confirm.get();
        if (request == null) {
            onClose();
            return;
        }
        cancelButton.active = confirmButton.active = false;
        if (stopping) return;
        enteringMotion.target(true, submittedAt, popupAnimationMillis());
    }

    @Override public void tick() {
        if (request != null && request.isDone()
                && (stopping || popupAnimationMillis() == 0
                || System.nanoTime() - submittedAt >= popupAnimationMillis() * 1_000_000L))
            closeTo(parent);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (request != null || isClosing()) return true;
        if (!inputBlocked() && super.mouseClicked(x, y, button)) return true;
        backgroundPressed = button == 0 && outsideContent(x, y);
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (request == null && !isClosing() && button == 0 && backgroundPressed && outsideContent(x, y)) onClose();
        backgroundPressed = false;
        if (request == null && !isClosing()) super.mouseReleased(x, y, button);
        return true;
    }

    private boolean outsideContent(double x, double y) {
        if (cancelButton.isMouseOver(x, y) || confirmButton.isMouseOver(x, y)) return false;
        if (stopping) return !viewport((width - panelWidth()) / 2, panelTop(), (width + panelWidth()) / 2,
                panelTop() + panelHeight()).contains(x, y);
        return introText.stream().noneMatch(line -> line.contains(x, y));
    }

    private FocusText focusText(Component text, int top, int height, float scale, int color) {
        float minScale = .6F * introScale();
        List<FormattedCharSequence> lines;
        float spacing;
        while (true) {
            spacing = (font.lineHeight + 2) * scale;
            lines = font.split(text, Math.max(1, (int) (copyWidth() / scale)));
            if (lines.size() * spacing <= height || scale <= minScale) break;
            scale = Math.max(minScale, scale - .1F * introScale());
        }
        int maxLines = Math.max(1, (int) (height / spacing));
        if (lines.size() > maxLines) lines = lines.subList(0, maxLines);
        return new FocusText(lines, top + Math.max(0, (height - lines.size() * spacing) / 2), spacing, scale, color);
    }

    private final class FocusText {
        private final List<FormattedCharSequence> lines;
        private final float top, spacing, scale;
        private final int color;

        FocusText(List<FormattedCharSequence> lines, float top, float spacing, float scale, int color) {
            this.lines = lines;
            this.top = top;
            this.spacing = spacing;
            this.scale = scale;
            this.color = color;
        }

        private float left(FormattedCharSequence line) {
            return (width - font.width(line) * scale) / 2;
        }

        void draw(GuiGraphics g) {
            float y = top;
            for (var line : lines) {
                g.pose().pushPose();
                g.pose().translate(left(line), y, 0);
                g.pose().scale(scale, scale, 1);
                g.drawString(font, line, 0, 0, color, true);
                g.pose().popPose();
                y += spacing;
            }
        }

        boolean contains(double x, double y) {
            int row = (int) Math.floor((y - top) / spacing);
            if (row < 0 || row >= lines.size() || y >= top + row * spacing + font.lineHeight * scale) return false;
            var line = lines.get(row);
            return x >= left(line) && x < width - left(line);
        }
    }

    private final class EdgeAction extends StyledButton {
        private final boolean left;

        EdgeAction(int x, int y, int w, int h, Component label, boolean left, OnPress action, ButtonStyleSheet styles) {
            super(x, y, w, h, label, action, styles, left ? "focus-cancel" : "focus-confirm", "focus-edge-action");
            this.left = left;
        }

        private int surface() {
            return JournalOverlayArt.actionSurface(!left, active && (isHovered() || isFocused()), active && pressed());
        }

        @Override protected void renderSurface(GuiGraphics g, ButtonStyle style, int background, int border) {
            background = surface();
            int cut = Math.max(4, getHeight() / 3);
            JournalOverlayArt.slab(g, getX(), getY(), getWidth(), getHeight(), cut, background);
            g.fill(left ? getX() : getRight() - cut, getY(), left ? getX() + cut : getRight(), getBottom(), background);
            int radius = getHeight() / 2;
            g.fill(getX() + cut + 1, getBottom() - 3, getRight() - cut - 1, getBottom() - 2,
                    JournalOverlayArt.mix(background, JournalOverlayArt.panelColor(), .45F));
            if (isFocused()) {
                int x = left ? getRight() - radius - 18 : getX() + radius;
                g.fill(x, getBottom() - 2, x + 18, getBottom() - 1, JournalOverlayArt.actionText(!left, background));
            }
        }

        @Override protected void renderHoverOutline(GuiGraphics g, int color) {}

        @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
            color = JournalOverlayArt.actionText(!left, surface());
            int icon = Math.max(7, Math.round(16 * introScale()));
            int inset = Math.max(4, Math.round(8 * introScale()));
            int gap = Math.max(3, Math.round(6 * introScale()));
            int iconX = left ? getRight() - icon - inset : getX() + inset;
            int iconY = getY() + (getHeight() - icon) / 2;
            JournalNavButton.drawIcon(g, left ? "close" : "track", iconX, iconY, icon, color);
            float scale = 1.25F * introScale();
            var label = Component.literal(font.plainSubstrByWidth(getMessage().getString(),
                    Math.max(1, (int) ((getWidth() - icon - 2 * inset - gap) / scale))))
                    .withStyle(net.minecraft.ChatFormatting.BOLD);
            float textX = left ? iconX - gap - font.width(label) * scale : iconX + icon + gap;
            g.pose().pushPose();
            g.pose().translate(textX, getY() + (getHeight() - font.lineHeight * scale) / 2, 0);
            g.pose().scale(scale, scale, 1);
            g.drawString(font, label, 0, 0, color, false);
            g.pose().popPose();
        }
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        return request != null || super.keyPressed(key, scan, modifiers);
    }

    @Override public void onClose() {
        if (request == null) closeTo(parent);
    }
}
