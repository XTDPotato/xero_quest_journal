package xtdpotato.xero_quest_journal.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.client.media.FfmpegDownload;

import java.net.URI;
import java.util.List;
import java.util.Locale;

final class FfmpegDownloadOverlay {
    private static final int MARGIN = 8, ICON_SIZE = 23, PANEL_HEIGHT = 102;
    private static final int PANEL_TOP = MARGIN + ICON_SIZE + 4;
    private static FfmpegDownload download;
    private static Screen owner, pressedOn;
    private static int pressed = -1, keyboardFocus = -1;
    private static Runnable onSuccess;
    private static Component notice;
    private static long noticeAt;
    private static boolean showMod;

    private FfmpegDownloadOverlay() {}

    static Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.ffmpeg." + key, args);
    }

    static boolean active() { return download != null && download.progress().phase().active(); }
    private static boolean hasTasks() { return active() || ClientModTransfer.active(); }
    private static boolean modSelected() { return ClientModTransfer.active() && (showMod || !active()); }
    private static boolean both() { return active() && ClientModTransfer.active(); }

    static void showNotice(Component message) {
        notice = message;
        noticeAt = System.nanoTime();
    }

    static void openMod(Screen screen) {
        open(screen);
        showMod = true;
    }

    static void start(URI source, boolean custom, Screen screen, Runnable ready) {
        if (!active()) {
            if (download != null) tick(Minecraft.getInstance());
            notice = null;
            download = FfmpegDownload.start(source, custom);
            onSuccess = ready;
        }
        open(screen);
    }

    static void open(Screen screen) {
        owner = screen;
        if (screen != null) showMod = false;
        keyboardFocus = -1;
    }

    static void tick(Minecraft game) {
        if (owner != game.screen) open(null);
        if (pressedOn != game.screen) {
            pressedOn = null;
            pressed = -1;
        }
        if (download == null || active()) return;
        var result = download;
        var ready = onSuccess;
        download = null;
        onSuccess = null;
        showNotice(text(switch (result.progress().phase()) {
            case SUCCEEDED -> "installed";
            case CANCELLED -> "cancelled";
            default -> "download_failed";
        }));
        if (result.progress().phase() == FfmpegDownload.Phase.FAILED)
            XeroQuestJournal.LOGGER.warn("FFmpeg download failed", result.failure());
        if (result.progress().phase() == FfmpegDownload.Phase.SUCCEEDED) {
            ClientMediaManager.retryMissingFfmpeg();
            if (ready != null) ready.run();
        }
    }

    static void render(GuiGraphics graphics, Screen screen, int mouseX, int mouseY) {
        Minecraft game = Minecraft.getInstance();
        if (game.player == null && screen == null) return;
        int width = graphics.guiWidth();
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 1100);
        try {
            long age = System.nanoTime() - noticeAt;
            if (notice != null && age < 4_000_000_000L) {
                var layout = StatusToastRenderer.layout(game.font, notice, Math.min(320, Math.max(50, width - 56)), 60);
                float alpha = StatusToastRenderer.phase(4_000_000_000L - age, 200_000_000L);
                StatusToastRenderer.draw(graphics, game.font, layout, width / 2, 8, alpha);
            }
            if (!hasTasks()) return;
            boolean mod = modSelected();
            var progress = mod ? modProgress() : download.progress();
            Box icon = icon(width);
            boolean hover = screen != null && icon.contains(mouseX, mouseY);
            JournalOverlayArt.slab(graphics, icon.x, icon.y, ICON_SIZE, ICON_SIZE, 6,
                    hover ? JournalOverlayArt.accent() : JournalOverlayArt.edgeColor());
            JournalOverlayArt.slab(graphics, icon.x + 1, icon.y + 1, ICON_SIZE - 2, ICON_SIZE - 2, 4,
                    JournalOverlayArt.listSurface(owner != null && owner == screen, hover));
            drawDownloadGlyph(graphics, icon.x + 4, icon.y + 3);
            bar(graphics, icon.x + 3, icon.y + 18, ICON_SIZE - 6, 2, progress);
            if (owner != null && owner == screen) {
                if (mod) drawModPanel(graphics, width, mouseX, mouseY, progress);
                else drawPanel(graphics, width, mouseX, mouseY, progress);
                if (both()) {
                    Box swap = swap(width);
                    boolean over = swap.contains(mouseX, mouseY) || keyboardFocus == 4;
                    JournalOverlayArt.slab(graphics, swap.x, swap.y, swap.w, swap.h, 3,
                            JournalOverlayArt.actionSurface(false, over, over && pressed == 4));
                    graphics.drawCenteredString(game.font, mod ? Component.literal("FFmpeg") : Component.literal("Mod"),
                            swap.x + swap.w / 2, swap.y + 3, JournalOverlayArt.titleColor());
                }
            } else if (hover) {
                graphics.renderTooltip(game.font, ClientModTransfer.text("manager"), mouseX, mouseY);
            }
        } finally {
            graphics.flush();
            graphics.pose().popPose();
        }
    }

    private static void drawDownloadGlyph(GuiGraphics graphics, int x, int y) {
        int color = JournalOverlayArt.titleColor();
        graphics.fill(x + 6, y, x + 9, y + 7, color);
        graphics.fill(x + 3, y + 5, x + 12, y + 7, color);
        graphics.fill(x + 5, y + 7, x + 10, y + 9, color);
        graphics.fill(x + 7, y + 9, x + 8, y + 10, color);
        graphics.fill(x + 1, y + 9, x + 3, y + 13, color);
        graphics.fill(x + 12, y + 9, x + 14, y + 13, color);
        graphics.fill(x + 1, y + 12, x + 14, y + 14, color);
    }

    private static void drawPanel(GuiGraphics graphics, int width, int mouseX, int mouseY,
                                  FfmpegDownload.Progress progress) {
        var font = Minecraft.getInstance().font;
        Box panel = panel(width);
        int x = panel.x + 10, y = panel.y;
        JournalOverlayArt.panel(graphics, panel.x, y, panel.w, panel.h);
        graphics.drawString(font, text("download_title").copy().withStyle(ChatFormatting.BOLD),
                x, y + 9, JournalOverlayArt.titleColor());
        graphics.drawString(font, font.plainSubstrByWidth(download.host(), panel.w - 20),
                x, y + 21, JournalOverlayArt.mutedText());
        bar(graphics, x, y + 35, panel.w - 20, 7, progress);
        var label = text(switch (progress.phase()) {
            case PAUSED -> "paused";
            case INSTALLING -> "installing";
            case CANCELLING -> "cancelling";
            default -> "downloading";
        });
        Component amount = progress.total() > 0
                ? text("progress_known", size(progress.received()), size(progress.total()))
                : text("progress_unknown", size(progress.received()));
        graphics.drawString(font, label, x, y + 49, JournalOverlayArt.titleColor());
        graphics.drawString(font, amount, panel.x + panel.w - 10 - font.width(amount),
                y + 49, JournalOverlayArt.mutedText());
        drawControls(graphics, width, mouseX, mouseY,
                List.of(text(progress.phase() == FfmpegDownload.Phase.PAUSED ? "resume" : "pause"),
                        text("cancel_download"), text("background")));
    }

    private static FfmpegDownload.Progress modProgress() {
        var phase = switch (ClientModTransfer.phase()) {
            case PAUSED -> FfmpegDownload.Phase.PAUSED;
            case INSTALLING -> FfmpegDownload.Phase.INSTALLING;
            default -> FfmpegDownload.Phase.DOWNLOADING;
        };
        return new FfmpegDownload.Progress(phase, ClientModTransfer.received(), ClientModTransfer.offer().file().size());
    }

    private static void drawModPanel(GuiGraphics graphics, int width, int mouseX, int mouseY,
                                     FfmpegDownload.Progress progress) {
        var font = Minecraft.getInstance().font;
        var offer = ClientModTransfer.offer();
        var phase = ClientModTransfer.phase();
        Box panel = panel(width);
        int x = panel.x + 10, y = panel.y;
        JournalOverlayArt.panel(graphics, panel.x, y, panel.w, panel.h);
        graphics.drawString(font, ClientModTransfer.text("download").copy().withStyle(ChatFormatting.BOLD),
                x, y + 9, JournalOverlayArt.titleColor());
        graphics.drawString(font, font.plainSubstrByWidth(offer.name(), panel.w - 20),
                x, y + 24, JournalOverlayArt.titleColor());
        var source = ClientModTransfer.text("source", offer.publisher());
        graphics.drawString(font, font.plainSubstrByWidth(source.getString(), panel.w - 20), x, y + 36, JournalOverlayArt.mutedText(), false);
        var summary = ClientModTransfer.text(offer.update() ? "update_details" : "install_details",
                String.join(", ", offer.file().metadata().ids()));
        graphics.drawString(font, font.plainSubstrByWidth(summary.getString(), panel.w - 20), x, y + 48, JournalOverlayArt.mutedText(), false);
        bar(graphics, x, y + 64, panel.w - 20, 7, progress);
        var label = switch (phase) {
            case OFFERED -> ClientModTransfer.text("confirm");
            case PAUSED -> text("paused");
            case INSTALLING -> text("installing");
            case DOWNLOADING -> text("downloading");
        };
        Component amount = text("progress_known", size(progress.received()), size(progress.total()));
        graphics.drawString(font, font.plainSubstrByWidth(label.getString(), Math.max(0, panel.w - 26 - font.width(amount))),
                x, y + 77, JournalOverlayArt.titleColor(), false);
        graphics.drawString(font, amount, panel.x + panel.w - 10 - font.width(amount),
                y + 77, JournalOverlayArt.mutedText());
        drawControls(graphics, width, mouseX, mouseY, List.of(phase == ClientModTransfer.Phase.OFFERED
                ? ClientModTransfer.text("accept") : text(phase == ClientModTransfer.Phase.PAUSED ? "resume" : "pause"),
                text("cancel_download"), phase == ClientModTransfer.Phase.OFFERED
                        ? ClientModTransfer.text("later") : text("background")));
    }

    private static void drawControls(GuiGraphics graphics, int width, int mouseX, int mouseY, List<Component> labels) {
        var font = Minecraft.getInstance().font;
        for (int index = 0; index < labels.size(); index++) {
            Box button = control(width, index);
            boolean enabled = enabled(index);
            boolean hover = enabled && (button.contains(mouseX, mouseY) || keyboardFocus == index);
            boolean primary = index == 0 && modSelected() && ClientModTransfer.phase() == ClientModTransfer.Phase.OFFERED;
            int fill = JournalOverlayArt.actionSurface(primary, hover, hover && pressed == index);
            if (!enabled) fill = JournalOverlayArt.mix(fill, JournalOverlayArt.panelColor(), .55F);
            JournalOverlayArt.slab(graphics, button.x, button.y, button.w, button.h, 4, fill);
            if (hover) graphics.renderOutline(button.x, button.y, button.w, button.h, JournalOverlayArt.accent());
            int color = enabled ? JournalOverlayArt.actionText(primary, fill) : JournalOverlayArt.mutedText();
            String label = font.plainSubstrByWidth(labels.get(index).getString(), button.w - 6);
            graphics.drawCenteredString(font, label, button.x + button.w / 2, button.y + 7, color);
        }
    }

    private static String size(long bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / 1048576.0);
    }

    private static void bar(GuiGraphics graphics, int x, int y, int w, int h, FfmpegDownload.Progress progress) {
        graphics.fill(x, y, x + w, y + h, JournalOverlayArt.scrim(0xFF181B23));
        if (progress.total() > 0) {
            int filled = (int) Math.clamp(progress.received() * w / progress.total(), 0L, w);
            if (filled > 0) graphics.fill(x, y, x + filled, y + h, JournalOverlayArt.accent());
        } else if (progress.phase() == FfmpegDownload.Phase.DOWNLOADING) {
            int segment = Math.max(2, w / 5);
            int offset = ClientPreferences.get().reducedMotion ? segment
                    : (int) Math.floorMod(System.nanoTime() / 12_000_000L, w + segment);
            graphics.fill(x + Math.max(0, offset - segment), y, x + Math.min(w, offset), y + h,
                    JournalOverlayArt.accent());
        }
    }

    private static Box icon(int width) { return new Box(width - MARGIN - ICON_SIZE, MARGIN, ICON_SIZE, ICON_SIZE); }

    private static Box panel(int width) {
        boolean mod = modSelected();
        int panelWidth = Math.min(mod ? 246 : 216, width - 2 * MARGIN);
        return new Box(width - MARGIN - panelWidth, PANEL_TOP, panelWidth, mod ? 128 : PANEL_HEIGHT);
    }

    private static Box swap(int width) {
        Box panel = panel(width);
        return new Box(panel.x + panel.w - 56, panel.y + 7, 46, 13);
    }

    private static Box control(int width, int index) {
        Box panel = panel(width);
        int span = panel.w - 20 - 2 * 5;
        int start = span * index / 3;
        int end = span * (index + 1) / 3;
        return new Box(panel.x + 10 + start + 5 * index, panel.y + (modSelected() ? 94 : 66), end - start, 22);
    }

    private static boolean enabled(int control) {
        if (control == 4) return both();
        if (control >= 2) return true;
        if (modSelected()) return ClientModTransfer.phase() != ClientModTransfer.Phase.INSTALLING;
        var phase = download.progress().phase();
        return switch (control) {
            case 0 -> phase == FfmpegDownload.Phase.DOWNLOADING || phase == FfmpegDownload.Phase.PAUSED;
            case 1 -> phase != FfmpegDownload.Phase.CANCELLING;
            default -> true;
        };
    }

    private static int hit(Screen screen, double x, double y) {
        if (icon(screen.width).contains(x, y)) return 3;
        if (owner == screen) {
            if (both() && swap(screen.width).contains(x, y)) return 4;
            for (int index = 0; index < 3; index++)
                if (control(screen.width, index).contains(x, y)) return index;
        }
        return -1;
    }

    static boolean press(Screen screen, double x, double y, int button) {
        if (!hasTasks()) return false;
        int target = hit(screen, x, y);
        if (target == -1 && !(owner == screen && panel(screen.width).contains(x, y))) {
            if (owner == screen) open(null);
            return false;
        }
        if (button == 0) {
            pressed = target;
            pressedOn = screen;
        }
        return true;
    }

    static boolean release(Screen screen, double x, double y, int button) {
        if (button != 0 || pressedOn != screen)
            return hasTasks() && owner == screen && panel(screen.width).contains(x, y);
        int target = pressed;
        pressed = -1;
        pressedOn = null;
        if (hasTasks() && target >= 0 && target == hit(screen, x, y)) {
            Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance
                    .forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
            activate(screen, target);
        }
        return true;
    }

    static boolean blocksPointer(Screen screen, double x, double y) {
        return hasTasks() && (pressedOn == screen || owner == screen && panel(screen.width).contains(x, y));
    }

    static boolean key(Screen screen, int key, int modifiers) {
        if (!hasTasks() || owner != screen) return false;
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            open(null);
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB) {
            int step = (modifiers & GLFW.GLFW_MOD_SHIFT) == 0 ? 1 : -1;
            if (keyboardFocus < 0) keyboardFocus = step > 0 ? 4 : 0;
            do {
                keyboardFocus = Math.floorMod(keyboardFocus + step, 5);
            } while (keyboardFocus == 3 || !enabled(keyboardFocus));
            return true;
        }
        if (keyboardFocus >= 0 && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER
                || key == GLFW.GLFW_KEY_SPACE)) {
            activate(screen, keyboardFocus);
            return true;
        }
        return false;
    }

    private static void activate(Screen screen, int control) {
        if (!enabled(control)) return;
        if (control == 4) {
            showMod = !modSelected();
            return;
        }
        if (control == 3) {
            if (owner == screen) open(null);
            else openMod(screen);
            return;
        }
        if (control == 2) {
            open(null);
            return;
        }
        if (modSelected()) {
            if (control == 1) ClientModTransfer.cancel();
            else if (ClientModTransfer.phase() == ClientModTransfer.Phase.OFFERED) ClientModTransfer.start();
            else ClientModTransfer.togglePause();
            return;
        }
        var phase = download.progress().phase();
        switch (control) {
            case 0 -> {
                if (phase == FfmpegDownload.Phase.PAUSED) download.resume();
                else download.pause();
            }
            case 1 -> download.cancel();
            default -> { }
        }
    }

    private record Box(int x, int y, int w, int h) {
        boolean contains(double px, double py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }
}
