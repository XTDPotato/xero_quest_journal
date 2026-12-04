package xtdpotato.xero_quest_journal.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import xtdpotato.xero_quest_journal.core.io.QuestModPackage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

import static xtdpotato.xero_quest_journal.client.ClientModTransfer.text;

final class ModDistributionScreen extends AnimatedQuestScreen {
    private final Screen parent;
    private final ButtonStyleSheet styles = ButtonStyleSheet.load();
    private Path selected;
    private QuestModPackage.Inspection inspection;
    private CompletableFuture<QuestModPackage.Inspection> inspecting;
    private Component status;
    private boolean update, wasPublishing, hasOffer;

    ModDistributionScreen(Screen parent) {
        super(text("title"));
        this.parent = parent;
    }

    @Override protected boolean isModalScreen() { return true; }
    @Override protected boolean modalFadeOnly() { return true; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { closeTo(parent); }

    @Override protected Viewport popupBounds() {
        int w = Math.min(350, width - 16), h = Math.min(222, height - 12);
        return viewport((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2);
    }

    @Override protected void renderModalBackground(GuiGraphics graphics, float delta) {
        parent.render(graphics, -10000, -10000, delta);
    }

    @Override protected void init() {
        clearWidgets();
        var panel = popupBounds();
        int x = panel.left() + 14, y = panel.top();
        int w = panel.right() - panel.left() - 28, base = panel.bottom();
        wasPublishing = ClientModTransfer.publishing();
        hasOffer = ClientModTransfer.offer() != null;
        var choose = button(x, y + 34, w, "choose", this::choose);
        choose.active = !wasPublishing && inspecting == null && ClientModTransfer.canPublish();
        var check = Checkbox.builder(text("update"), font).pos(x, base - 83).selected(update)
                .onValueChange((widget, selected) -> update = selected).build();
        check.active = !wasPublishing;
        addRenderableWidget(check);
        int part = (w - 8) / 2;
        var send = button(x, base - 53, part, wasPublishing ? "abort" : "publish", this::publish);
        send.active = wasPublishing || inspection != null && inspecting == null && ClientModTransfer.canPublish();
        var withdraw = button(x + part + 8, base - 53, w - part - 8, "withdraw", ClientModTransfer::withdraw);
        withdraw.active = hasOffer && !wasPublishing;
        button(x, base - 27, w, "close", this::onClose);
    }

    private StyledButton button(int x, int y, int w, String key, Runnable action) {
        return addRenderableWidget(new StyledButton(x, y, w, 20, text(key), ignored -> action.run(),
                styles, "mod-transfer-" + key, "toolbar-button"));
    }

    @Override public void tick() {
        super.tick();
        if (isClosing()) return;
        if (inspecting != null && inspecting.isDone()) {
            inspection = inspecting.join();
            inspecting = null;
            status = inspection == null ? text("invalid") : null;
            init();
        } else if (wasPublishing != ClientModTransfer.publishing() || hasOffer != (ClientModTransfer.offer() != null)) {
            init();
        }
    }

    @Override protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        var panel = popupBounds();
        int left = panel.left(), top = panel.top(), w = panel.right() - left, h = panel.bottom() - top;
        int x = left + 14, y = top + 64, inner = w - 28;
        JournalOverlayArt.panel(graphics, left, top, w, h);
        graphics.drawString(font, title.copy().withStyle(ChatFormatting.BOLD), x, top + 13, JournalOverlayArt.titleColor());
        int infoHeight = Math.max(12, h - 151);
        JournalOverlayArt.slab(graphics, x, y, inner, infoHeight, 4, JournalOverlayArt.listSurface(false, false));
        graphics.enableScissor(x + 6, y + 3, x + inner - 6, y + infoHeight - 2);
        try {
            if (inspection == null) {
                draw(graphics, status != null ? status : text(inspecting == null ? "empty" : "inspecting"),
                        x + 7, y + 8, inner - 14);
            } else {
                String version = inspection.metadata().version();
                var details = List.of(Component.literal(selected.getFileName().toString()).withStyle(ChatFormatting.BOLD),
                        text("ids", String.join(", ", inspection.metadata().ids())),
                        text("version_size", version.isBlank() ? "-" : version,
                                String.format(Locale.ROOT, "%.2f", inspection.size() / 1048576.0)));
                for (int i = 0; i < details.size(); i++) draw(graphics, details.get(i), x + 7, y + 6 + i * 11, inner - 14);
            }
            if (wasPublishing) {
                int progress = ClientModTransfer.publishProgress();
                draw(graphics, text("uploading", progress), x + 7, y + 40, inner - 14);
                graphics.fill(x + 7, y + 53, x + inner - 7, y + 57, JournalOverlayArt.panelColor());
                graphics.fill(x + 7, y + 53, x + 7 + (inner - 14) * progress / 100, y + 57, JournalOverlayArt.accent());
            } else if (ClientModTransfer.publishStatus() != null && status == null && inspecting == null) {
                draw(graphics, ClientModTransfer.publishStatus(), x + 7, y + 40, inner - 14);
            }
            var current = ClientModTransfer.offer();
            if (current != null && infoHeight >= 67) {
                draw(graphics, text("current", current.name()), x + 7, y + 58, inner - 14);
            }
        } finally {
            graphics.disableScissor();
        }
        super.renderContents(graphics, mouseX, mouseY, delta);
    }

    private void draw(GuiGraphics graphics, Component text, int x, int y, int max) {
        graphics.drawString(font, font.plainSubstrByWidth(text.getString(), max), x, y, JournalOverlayArt.titleColor(), false);
    }

    private void choose() {
        String selection;
        try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
            selection = TinyFileDialogs.tinyfd_openFileDialog(text("choose").getString(),
                    minecraft.gameDirectory.toPath().resolve("mods").toString(),
                    stack.pointers(stack.UTF8("*.jar")), "NeoForge Mod (*.jar)", false);
        }
        if (selection != null) select(Path.of(selection));
    }

    private void select(Path path) {
        selected = path;
        inspection = null;
        status = null;
        inspecting = CompletableFuture.supplyAsync(() -> {
            try {
                return QuestModPackage.validName(path.getFileName().toString()) ? QuestModPackage.inspect(path) : null;
            } catch (IOException failure) {
                return null;
            }
        });
        init();
    }

    @Override public void onFilesDrop(List<Path> files) {
        if (files.size() == 1 && !wasPublishing && inspecting == null && ClientModTransfer.canPublish()) select(files.getFirst());
    }

    private void publish() {
        if (ClientModTransfer.publishing()) ClientModTransfer.abortUpload();
        else if (inspection != null) ClientModTransfer.publish(selected, inspection, update);
        init();
    }
}
