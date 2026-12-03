package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class QuestConfirmScreen extends AnimatedQuestScreen {
    private final Screen parent;
    private final Component message;
    private final Component confirmLabel;
    private final Runnable confirm;
    private boolean decided;

    QuestConfirmScreen(Screen parent, Component message, Runnable confirm) {
        this(parent, message, Component.translatable("screen.xero_quest_journal.dialog.confirm"), confirm);
    }
    QuestConfirmScreen(Screen parent, Component message, Component confirmLabel, Runnable confirm) {
        super(confirmLabel);
        this.parent = parent;
        this.message = message;
        this.confirmLabel = confirmLabel;
        this.confirm = confirm;
    }
    @Override protected void init() {
        int w = dialogWidth(), x = (width - w) / 2 + 12;
        int y = (height + dialogHeight()) / 2 - 34;
        var styles = ButtonStyleSheet.load();
        int buttonWidth = (w - 32) / 2;
        addRenderableWidget(JournalOverlayArt.action(x, y, buttonWidth,
                Component.translatable("gui.cancel"), this::onClose, styles, "overflow-cancel", false));
        addRenderableWidget(JournalOverlayArt.action(x + buttonWidth + 8, y, buttonWidth,
                confirmLabel, this::confirm, styles, "overflow-confirm", true));
    }
    private void confirm() {
        if (decided) return;
        decided = true;
        minecraft.setScreen(parent);
        confirm.run();
    }
    private boolean settingsDialog() {
        return parent instanceof QuestConfigScreen || parent instanceof AnimationTimelineScreen;
    }
    private int dialogWidth() { return settingsDialog() ? Math.min(340, width - 24) : HalfScreenDialog.width(width); }
    private int dialogHeight() { return settingsDialog() ? 116 : HalfScreenDialog.height(height); }
    @Override protected void renderContents(GuiGraphics g, int x, int y, float tick) {
        int w = dialogWidth(), h = dialogHeight();
        int left = (width - w) / 2, top = (height - h) / 2;
        JournalOverlayArt.panel(g, left, top, w, h);
        JournalOverlayArt.rail(g, left + 12, top + h - 42, left + w - 12);
        HalfScreenDialog.drawBody(g, font, java.util.List.of(message), width / 2,
                top + 12, w - 24, h - 58, JournalOverlayArt.TEXT);
        super.renderContents(g, x, y, tick);
    }
    @Override protected boolean isModalScreen() { return true; }
    @Override protected void renderModalBackground(GuiGraphics g, float tick) {
        if (parent != null) parent.render(g, -10000, -10000, tick);
    }
    @Override protected Viewport popupBounds() {
        int w = dialogWidth(), h = dialogHeight();
        int left = (width - w) / 2, top = (height - h) / 2;
        return new Viewport(Math.max(0, left - 14), Math.max(0, top - 14),
                Math.min(width, left + w + 14), Math.min(height, top + h + 14));
    }
    @Override public void onClose() { if (!decided) { decided = true; closeTo(parent); } }
    @Override public boolean isPauseScreen() { return false; }
}
