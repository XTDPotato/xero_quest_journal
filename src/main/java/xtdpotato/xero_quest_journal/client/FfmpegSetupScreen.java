package xtdpotato.xero_quest_journal.client;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.client.media.FfmpegInstallation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

final class FfmpegSetupScreen extends AnimatedQuestScreen {
    private static boolean offered;
    private enum Source { RECOMMENDED, MIRROR, CUSTOM }
    private static Source selected = Source.RECOMMENDED;
    private final Screen parent;
    private final Runnable ready;
    private final ButtonStyleSheet styles = ButtonStyleSheet.load();
    private Component status = text(selected == Source.CUSTOM ? "custom_hint" : "description");
    private String customLink = "";
    private boolean wasDownloading;

    private FfmpegSetupScreen(Screen parent, Runnable ready) {
        super(text("title"));
        this.parent = parent;
        this.ready = ready;
    }

    static void open(Screen parent, Runnable ready) {
        if (parent instanceof FfmpegSetupScreen) return;
        if (FfmpegDownloadOverlay.active()) {
            FfmpegDownloadOverlay.open(parent);
            return;
        }
        offered = true;
        Minecraft.getInstance().setScreen(new FfmpegSetupScreen(parent, ready));
    }

    static void offer(Screen parent) {
        if (!offered && parent != null && !(parent instanceof AnimatedQuestScreen screen && screen.inputBlocked()))
            open(parent, ClientMediaManager::retryMissingFfmpeg);
    }

    private static Component text(String key) {
        return Component.translatable("screen.xero_quest_journal.ffmpeg." + key);
    }

    @Override protected boolean isModalScreen() { return true; }
    @Override protected boolean modalFadeOnly() { return true; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { closeTo(parent); }

    @Override protected Viewport popupBounds() {
        int w = Math.min(width - 16, 330);
        int h = FfmpegInstallation.canDownload() ? 178 : 136;
        int x = (width - w) / 2, y = (height - h) / 2;
        return viewport(x, y, x + w, y + h);
    }

    @Override protected void renderModalBackground(GuiGraphics graphics, float delta) {
        if (parent != null) parent.render(graphics, -10000, -10000, delta);
    }

    @Override protected void init() {
        clearWidgets();
        setFocused(null);
        var panel = popupBounds();
        int x = panel.left() + 12, y = panel.top() + 55, w = panel.right() - panel.left() - 24;
        int half = (w - 6) / 2;
        wasDownloading = FfmpegDownloadOverlay.active();
        if (wasDownloading) {
            button(x, y, w, "view_download", () -> FfmpegDownloadOverlay.open(this));
            y += 72;
        } else if (FfmpegInstallation.canDownload()) {
            addRenderableWidget(new StyledChoiceButton<>(x, y, w, 20, text("source"),
                    List.of(Source.values()), selected, source -> text(source.name().toLowerCase(java.util.Locale.ROOT)),
                    source -> {
                        selected = source;
                        status = text(source == Source.CUSTOM ? "custom_hint" : "description");
                        init();
                    }, styles, "ffmpeg-source"));
            if (selected == Source.CUSTOM) {
                var url = new EditBox(font, x, y + 24, w, 20, text("url"));
                url.setMaxLength(4096);
                url.setHint(text("url"));
                url.setValue(customLink);
                url.setResponder(value -> customLink = value);
                addRenderableWidget(url);
            }
            int actions = y + 48;
            button(x, actions, half, "start_download", this::download);
            button(x + half + 6, actions, w - half - 6, "official", FfmpegSetupScreen::openWebsite);
            y += 72;
        } else {
            button(x, y, w, "official", FfmpegSetupScreen::openWebsite);
            y += 24;
        }
        button(x, y, half, "choose_directory", this::chooseFolder).active = !wasDownloading;
        button(x + half + 6, y, w - half - 6, "check", () -> {
            if (FfmpegInstallation.find() != null) finish();
            else status = text("invalid_folder");
        }).active = !wasDownloading;
        addRenderableWidget(new StyledButton(x, y + 24, w, 20, Component.translatable("gui.back"),
                ignored -> onClose(), styles, "ffmpeg-back", "toolbar-button"));
    }

    private StyledButton button(int x, int y, int w, String key, Runnable action) {
        return addRenderableWidget(new StyledButton(x, y, w, 20, text(key), ignored -> action.run(),
                styles, "ffmpeg-" + key, "toolbar-button"));
    }

    private static void openWebsite() {
        Util.getPlatform().openUri(FfmpegInstallation.OFFICIAL_PAGE);
    }

    @Override public void tick() {
        super.tick();
        if (wasDownloading != FfmpegDownloadOverlay.active()) init();
    }

    @Override protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        var panel = popupBounds();
        int panelWidth = panel.right() - panel.left();
        JournalOverlayArt.panel(graphics, panel.left(), panel.top(), panelWidth, panel.bottom() - panel.top());
        graphics.drawCenteredString(font, title.copy().withStyle(net.minecraft.ChatFormatting.BOLD),
                width / 2, panel.top() + 12, JournalOverlayArt.titleColor());
        int y = panel.top() + 28;
        for (var line : font.split(status, panelWidth - 24)) {
            if (y > panel.top() + 47) break;
            graphics.drawCenteredString(font, line, width / 2, y, JournalOverlayArt.titleColor());
            y += 10;
        }
        super.renderContents(graphics, mouseX, mouseY, delta);
    }

    private void chooseFolder() {
        String folder = TinyFileDialogs.tinyfd_selectFolderDialog(text("choose_directory").getString(),
                FfmpegInstallation.defaultFolder().getParent().toString());
        if (folder == null) return;
        try {
            FfmpegInstallation.select(Path.of(folder));
            finish();
        } catch (IOException | IllegalArgumentException failure) {
            XeroQuestJournal.LOGGER.warn("Could not select the FFmpeg directory", failure);
            status = text("invalid_folder");
        }
    }

    private void download() {
        java.net.URI source;
        try {
            source = switch (selected) {
                case RECOMMENDED -> FfmpegInstallation.Source.RECOMMENDED.uri();
                case MIRROR -> FfmpegInstallation.Source.MIRROR.uri();
                case CUSTOM -> FfmpegInstallation.customSource(customLink);
            };
        } catch (IllegalArgumentException invalid) {
            status = text("invalid_url");
            return;
        }
        Screen destination = parent == null ? this : parent;
        if (destination != this) minecraft.setScreen(destination);
        FfmpegDownloadOverlay.start(source, selected == Source.CUSTOM, destination, () -> {
            if (minecraft.screen != destination) return;
            if (destination == this) finish();
            else ready.run();
        });
    }

    private void finish() {
        minecraft.setScreen(parent);
        ready.run();
    }
}
