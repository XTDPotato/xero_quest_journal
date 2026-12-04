package xtdpotato.xero_quest_journal.smoke;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import xtdpotato.xero_quest_journal.client.ClientMediaManager;
import xtdpotato.xero_quest_journal.client.LayoutEditorState;
import xtdpotato.xero_quest_journal.client.QuestIcons;
import xtdpotato.xero_quest_journal.client.QuestMediaPicker;
import xtdpotato.xero_quest_journal.client.QuestMediaPickerScreen;
import xtdpotato.xero_quest_journal.client.QuestScreen;
import xtdpotato.xero_quest_journal.client.QuestValuePickerScreen;
import xtdpotato.xero_quest_journal.client.StyledButton;
import xtdpotato.xero_quest_journal.client.StyledChoiceButton;
import xtdpotato.xero_quest_journal.client.media.FfmpegDownload;
import xtdpotato.xero_quest_journal.client.media.FfmpegInstallation;
import xtdpotato.xero_quest_journal.client.media.MediaDecoders;
import xtdpotato.xero_quest_journal.core.io.QuestRepository;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.List;

final class MediaRegression {
    private static final String OWNER = "media-regression";
    private static int stage;
    private static int ticks;
    private static String source;
    private static String imported;
    private static Object playback;
    private static QuestScreen screen;
    private static QuestValuePickerScreen suggestions;
    private static long pausedBytes;
    private static Screen inventory;
    private static final java.util.concurrent.atomic.AtomicInteger optionLoads = new java.util.concurrent.atomic.AtomicInteger();

    static boolean tick(Minecraft game) throws Exception {
        switch (stage) {
            case 0 -> {
                game.options.guiScale().set(3);
                game.resizeDisplay();
                require(game.getWindow().getWidth() == 1920 && game.getWindow().getHeight() == 1080
                        && game.getWindow().getGuiScale() == 3, "Expected a 1920x1080 framebuffer at GUI scale 3");
                require(xtdpotato.xero_quest_journal.core.runtime.QuestScripts.syntaxError("let x = 1; x + 2;").isEmpty(),
                        "Packaged scripting library is unavailable");
                verifyDecoderCapabilities();
                Path wav = Files.createTempFile("xero-media-regression-", ".wav");
                try {
                    byte[] samples = new byte[22050];
                    try (var stream = new AudioInputStream(new ByteArrayInputStream(samples),
                            new AudioFormat(22050, 8, 1, true, false), samples.length)) {
                        AudioSystem.write(stream, AudioFileFormat.Type.WAVE, wav.toFile());
                    }
                    source = QuestMediaPicker.importFile(wav, false);
                } finally {
                    Files.deleteIfExists(wav);
                }
                require(ClientMediaManager.validAudioSource(source), "Imported audio not accepted");
                require(Files.isRegularFile(QuestIcons.localRoot().resolve(source)), "Imported file missing");
                require(ClientMediaManager.validAudioSource("https://example.com/audio?id=7"),
                        "Extensionless HTTP media address rejected");
                require(!ClientMediaManager.validAudioSource("http://localhost/private.wav"),
                        "Loopback media address accepted");
                var method = ClientMediaManager.class.getDeclaredMethod("playback",
                        String.class, String.class, String.class, boolean.class,
                        boolean.class, boolean.class, boolean.class, float.class);
                method.setAccessible(true);
                playback = method.invoke(null, OWNER, "wav", source, false, true, false, true, 1.0F);
                ticks = 0;
            }
            case 1 -> {
                require(!flag(playback, "failed"), "Audio decoder failed");
                if (flag(playback, "playing") && ++ticks < 200) return false;
                require(!flag(playback, "playing"), "Audio decoder did not reach EOF");
                ClientMediaManager.release(OWNER);
                String quest = QuestRepository.all().getFirst().id();
                screen = new QuestScreen();
                set(screen, "selectedId", quest);
                set(screen, "editMode", true);
                game.setScreen(screen);
                var layout = (LayoutEditorState) field(screen, "layout");
                layout.elements().put("media-regression-control", new LayoutEditorState.Element(
                        "media-regression-control", quest, "audio", source, 180, 28,
                        Map.of("displayText", "Original label", "muted", "true")));
                layout.setPosition("media-regression-control", 12, 12);
                call(screen, "editElement", "media-regression-control");
                require("Original label".equals(field(field(screen, "form"), "mediaDisplayText")),
                        "Existing display text did not load");
                set(field(screen, "form"), "propertyPage", "content");
                game.setScreen(screen);
                require(screen.children().stream().filter(StyledButton.class::isInstance)
                                .map(StyledButton.class::cast).anyMatch(b -> b.styleId().equals("media-choose")),
                        "Media file picker button missing");
                ticks = 0;
            }
            case 2 -> {
                if (++ticks < 5) return false;
                capture(game);
                @SuppressWarnings("unchecked")
                var fields = (Map<String, EditBox>) field(screen, "formFields");
                var pick = screen.children().stream().filter(StyledButton.class::isInstance)
                        .map(StyledButton.class::cast)
                        .filter(b -> b.styleId().equals("media-choose")).findFirst().orElseThrow();
                require(fields.get("layout.media_display_text").getY() < fields.get("layout.media_source").getY(),
                        "Display text is not above media source");
                require(fields.get("layout.media_source").getRight() <= pick.getX(),
                        "Media source overlaps file picker");
                pick.onPress();
                require(game.screen instanceof QuestMediaPickerScreen,
                        "Media button did not open the in-game browser");
                @SuppressWarnings("unchecked")
                var roots = (java.util.List<Path>) field(game.screen, "roots");
                require(roots.contains(QuestIcons.localRoot())
                                && roots.stream().anyMatch(root -> root.endsWith("config")),
                        "Media browser does not include game/config asset folders");
                ticks = 0;
            }
            case 3 -> {
                var browser = (QuestMediaPickerScreen) game.screen;
                if (browser.inputBlocked() || ++ticks < 5) return false;
                capture(game, "media-browser.png");
                int rowX = (browser.width - Math.min(560, browser.width - 24)) / 2 + 10;
                require(browser.mouseClicked(rowX, 112, 0), "Could not enter media folder");
                browser.mouseReleased(rowX, 112, 0);
                require(((Path) field(browser, "directory")).getFileName().toString().equals("media"),
                        "Media folder did not open");
                require(browser.mouseClicked(rowX, 112, 0), "Could not select imported audio");
                browser.mouseReleased(rowX, 112, 0);
                require(field(browser, "selected") instanceof Path, "Media file was not selected");
                browser.children().stream().filter(StyledButton.class::isInstance)
                        .map(StyledButton.class::cast).filter(b -> b.styleId().equals("media-import"))
                        .findFirst().orElseThrow().onPress();
                ticks = 0;
            }
            case 4 -> {
                if (game.screen != screen) {
                    require(++ticks < 120, "Media picker did not finish importing");
                    return false;
                }
                imported = (String) field(field(screen, "form"), "description");
                require(!imported.equals(source) && ClientMediaManager.validAudioSource(imported),
                        "Media picker did not return a playable asset");
                @SuppressWarnings("unchecked")
                var fields = (Map<String, EditBox>) field(screen, "formFields");
                fields.get("layout.media_display_text").setValue("Selected track");
                call(screen, "saveForm");
                var layout = (LayoutEditorState) field(screen, "layout");
                require("Selected track".equals(layout.elements().get("media-regression-control")
                        .attribute("displayText", ""))
                                && imported.equals(layout.elements().get("media-regression-control").value()),
                        "Imported media and display text not saved");
                call(screen, "editElement", "media-regression-control");
                require("Selected track".equals(field(field(screen, "form"), "mediaDisplayText")),
                        "Display text not restored");
                set(field(screen, "form"), "propertyPage", "appearance");
                game.setScreen(screen);
                var transparent = screen.children().stream().filter(StyledButton.class::isInstance)
                        .map(StyledButton.class::cast)
                        .filter(b -> b.styleId().equals("color-transparent")).findFirst().orElseThrow();
                var chooseImage = screen.children().stream().filter(StyledButton.class::isInstance)
                        .map(StyledButton.class::cast)
                        .filter(b -> b.styleId().equals("choose-background")).findFirst().orElseThrow();
                require(chooseImage.getX() >= transparent.getRight()
                                && chooseImage.getY() == transparent.getY(),
                        "Background image picker is not next to the transparent button");
                ClientMediaManager.release((String) field(screen, "mediaOwner"));
                Files.deleteIfExists(QuestIcons.localRoot().resolve(source));
                Files.deleteIfExists(QuestIcons.localRoot().resolve(imported));
                suggestions = new QuestValuePickerScreen(screen, "Candidate test", "media.regression",
                        List::of,
                        "", ignored -> {});
                game.setScreen(suggestions);
                ticks = 0;
            }
            case 5 -> {
                if (suggestions.inputBlocked() || ++ticks < 5) return false;
                ((EditBox) field(suggestions, "newCandidate")).setValue("regression-custom");
                suggestions.children().stream().filter(StyledButton.class::isInstance)
                        .map(StyledButton.class::cast).filter(b -> b.styleId().equals("candidate-add"))
                        .findFirst().orElseThrow().onPress();
                @SuppressWarnings("unchecked")
                var options = (List<QuestValuePickerScreen.Option>) field(suggestions, "filtered");
                require(options.stream().anyMatch(option -> option.value().equals("regression-custom")),
                        "Added suggestion did not appear");
            }
            case 6 -> {
                suggestions = new QuestValuePickerScreen(screen, "Long candidate test", "",
                        () -> {
                            optionLoads.incrementAndGet();
                            return java.util.stream.IntStream.range(0, 100)
                                    .mapToObj(i -> new QuestValuePickerScreen.Option("option-" + i, "Option " + i))
                                    .toList();
                        }, "", ignored -> {});
                game.setScreen(suggestions);
                ticks = 0;
            }
            case 7 -> {
                if (suggestions.inputBlocked() || ++ticks < 5) return false;
                int panel = Math.min(560, suggestions.width - 24);
                int left = (suggestions.width - panel) / 2;
                int track = left + panel + 4;
                int bottom = Math.max(100, suggestions.height - 72);
                require(suggestions.mouseClicked(track, 80, 0), "Candidate scrollbar not clickable");
                suggestions.mouseDragged(track, bottom - 2, 0, 0, bottom - 82);
                suggestions.mouseReleased(track, bottom - 2, 0);
                require((double) field(suggestions, "smoothScroll") > 0, "Candidate scrollbar did not move");
                require(suggestions.mouseClicked(left + 20, 110, 0), "Candidate row cannot be dragged");
                suggestions.mouseDragged(left + 20, 88, 0, 0, -22);
                suggestions.mouseReleased(left + 20, 88, 0);
                require(game.screen == suggestions, "Dragging a candidate accidentally selected it");
                ((EditBox) field(suggestions, "search")).setValue("option-8");
                require(optionLoads.get() == 1, "Searching reloaded the entire candidate list");
                if (MediaDecoders.ffmpegAvailable()) {
                    openChronicle(game);
                    return false;
                }
                QuestMediaPicker.choose(suggestions, true, ignored -> {});
                var browser = (QuestMediaPickerScreen) game.screen;
                Path sample = QuestIcons.localRoot().resolve("fixture-video.mp4");
                try (var input = MediaRegression.class.getResourceAsStream("/media/motion.mp4")) {
                    Files.copy(input, sample, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                call(browser, "refresh");
                set(browser, "selected", sample);
                call(browser, "importSelected");
                require(game.screen.getClass().getSimpleName().equals("FfmpegSetupScreen"),
                        "Video import did not open FFmpeg setup");
                ticks = 0;
            }
            case 8 -> {
                var dialog = (xtdpotato.xero_quest_journal.client.AnimatedQuestScreen) game.screen;
                if (dialog.inputBlocked() || ++ticks < 5) return false;
                capture(game, "ffmpeg-setup-1920.png");
                if (Boolean.getBoolean("xero.ffmpegDownloadTest")) {
                    String fixture = System.getProperty("xero.ffmpegDownloadFixture");
                    if (fixture != null) selectCustom(dialog, fixture + "/stream");
                    startDownload(dialog);
                    ticks = 0;
                    stage = fixture == null ? 10 : 20;
                    return false;
                }
                require(dialog.mouseClicked(2, 2, 0), "Dialog did not consume outside press");
                dialog.mouseReleased(2, 2, 0);
                ticks = 0;
            }
            case 9 -> {
                if (!(game.screen instanceof QuestMediaPickerScreen)) {
                    require(++ticks < 120, "Outside click did not close FFmpeg setup");
                    return false;
                }
                Files.deleteIfExists(QuestIcons.localRoot().resolve("fixture-video.mp4"));
                openChronicle(game);
                return false;
            }
            case 10 -> {
                if (downloadTask() != null) {
                    require(++ticks < 24000, "The FFmpeg download timed out");
                    return false;
                }
                require(Files.isRegularFile(FfmpegInstallation.defaultFolder().resolve("ffmpeg.exe")),
                        "FFmpeg was not installed to the game directory");
                openChronicle(game);
                return false;
            }
            case 11 -> {
                if (++ticks < 8) return false;
                capture(game, "pixel-anecdote-1080.png");
                game.setScreen(new xtdpotato.xero_quest_journal.client.AnecdoteRewardsScreen(game.screen));
                stage = 12;
                ticks = 0;
                return false;
            }
            case 12 -> {
                if (++ticks < 8) return false;
                capture(game, "pixel-anecdote-rewards-1080.png");
                return true;
            }
            case 20 -> {
                if (!received()) return false;
                require(downloadTask().progress().total() < 0, "Chunked response should use indeterminate progress");
                game.setScreen(new InventoryScreen(game.player));
                inventory = game.screen;
                ticks = 0;
            }
            case 21 -> {
                if (++ticks < 5) return false;
                capture(game, "ffmpeg-download-badge-1080.png");
                pointer(game.screen, 620, 19);
                ticks = 0;
            }
            case 22 -> {
                if (++ticks < 5) return false;
                capture(game, "ffmpeg-download-overlay-1080.png");
                pointer(game.screen, 525, 110);
                ticks = 0;
            }
            case 23 -> {
                if (downloadTask() != null) {
                    require(++ticks < 100, "Cancellation did not finish");
                    return false;
                }
                try (var files = Files.list(FfmpegInstallation.defaultFolder())) {
                    require(files.findAny().isEmpty(), "Cancellation left an archive or executable");
                }
                var setup = overlayClass("FfmpegSetupScreen")
                        .getDeclaredMethod("open", Screen.class, Runnable.class);
                setup.setAccessible(true);
                setup.invoke(null, game.screen, (Runnable) () -> {});
                selectCustom(game.screen, System.getProperty("xero.ffmpegDownloadFixture") + "/range");
                startDownload(game.screen);
                ticks = 0;
            }
            case 24 -> {
                if (!received()) return false;
                require(downloadTask().progress().total() > 0, "Missing determinate download total");
                pointer(game.screen, 455, 110);
                var progress = downloadTask().progress();
                require(progress.phase() == FfmpegDownload.Phase.PAUSED, "Pause did not activate");
                pausedBytes = progress.received();
                ticks = 0;
            }
            case 25 -> {
                if (++ticks < 15) return false;
                var progress = downloadTask().progress();
                require(progress.phase() == FfmpegDownload.Phase.PAUSED && progress.received() == pausedBytes,
                        "Download advanced while paused");
                capture(game, "ffmpeg-download-paused-1080.png");
                pointer(game.screen, 455, 110);
                require(downloadTask().progress().phase() == FfmpegDownload.Phase.DOWNLOADING, "Resume did not activate");
                pointer(game.screen, 588, 110);
                require(game.screen == inventory, "The overlay replaced the inventory screen");
                ticks = 0;
            }
            case 26 -> {
                if (downloadTask() != null) {
                    require(++ticks < 800, "The background download timed out");
                    return false;
                }
                require(Files.isRegularFile(FfmpegInstallation.defaultFolder().resolve("ffmpeg.exe")),
                        "The background download did not install FFmpeg");
                require(!NeoForge.EVENT_BUS.post(new ScreenEvent.MouseButtonPressed.Pre(game.screen, 620, 19, 0))
                        .isCanceled(), "The download badge was still clickable after installation");
                capture(game, "ffmpeg-download-finished-1080.png");
                openChronicle(game);
                return false;
            }
        }
        stage++;
        return false;
    }

    private static void openChronicle(Minecraft game) {
        game.setScreen(new xtdpotato.xero_quest_journal.client.AnecdoteScreen(game.screen));
        stage = 11;
        ticks = 0;
    }

    private static Class<?> overlayClass(String name) throws ClassNotFoundException {
        return Class.forName("xtdpotato.xero_quest_journal.client." + name);
    }

    private static FfmpegDownload downloadTask() throws Exception {
        var field = overlayClass("FfmpegDownloadOverlay").getDeclaredField("download");
        field.setAccessible(true);
        return (FfmpegDownload) field.get(null);
    }

    private static boolean received() throws Exception {
        var download = downloadTask();
        require(download != null, "The download stopped unexpectedly");
        require(++ticks < 200, "No download progress");
        return download.progress().received() >= 256 * 1024;
    }

    private static void pointer(Screen screen, int x, int y) {
        require(NeoForge.EVENT_BUS.post(new ScreenEvent.MouseButtonPressed.Pre(screen, x, y, 0)).isCanceled(),
                "Overlay did not capture press");
        require(NeoForge.EVENT_BUS.post(new ScreenEvent.MouseButtonReleased.Pre(screen, x, y, 0)).isCanceled(),
                "Overlay did not capture release");
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void selectCustom(Screen screen, String link) {
        var choice = (StyledChoiceButton) screen.children().stream()
                .filter(StyledChoiceButton.class::isInstance).findFirst().orElseThrow();
        try {
            var source = overlayClass("FfmpegSetupScreen$Source").getEnumConstants()[2];
            choice.select(source);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
        var url = (EditBox) screen.children().stream().filter(EditBox.class::isInstance).findFirst().orElseThrow();
        url.setValue(link);
    }

    private static void startDownload(Screen screen) {
        screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                .filter(button -> button.styleId().equals("ffmpeg-start_download")).findFirst().orElseThrow().onPress();
    }

    private static void verifyDecoderCapabilities() throws Exception {
        boolean addon = Boolean.getBoolean("xero.ffmpegExpected");
        require(MediaDecoders.ffmpegAvailable() == addon, "FFmpeg discovery mismatch");
        if (addon) {
            Path found = FfmpegInstallation.find();
            require(found.startsWith(FfmpegInstallation.defaultFolder()), "Default FFmpeg folder was not used");
            FfmpegInstallation.select(found.getParent());
            require(found.equals(FfmpegInstallation.find()), "Selected directory was not persisted");
        }
        for (String name : List.of("tone.ogg", "motion.mp4")) {
            boolean video = name.endsWith(".mp4");
            Path file = Files.createTempFile("xero-decoder-", video ? ".mp4" : ".ogg");
            Throwable primary = null;
            try {
                try (var input = MediaRegression.class.getResourceAsStream("/media/" + name)) {
                    require(input != null, "Missing test media " + name);
                    Files.copy(input, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                try (var decoder = MediaDecoders.open(file.toString(), false, video)) {
                    require(!video || addon, "Video unexpectedly decoded without optional backend");
                    int images = 0, samples = 0, frames = 0;
                    int firstPixel = 0;
                    boolean motion = false, color = false;
                    for (var frame = decoder.nextFrame(); frame != null; frame = decoder.nextFrame()) {
                        if (frame.image() != null) {
                            images++;
                            require(frame.image().getWidth() == 96, "Unexpected decoded video dimensions");
                            int pixel = frame.image().getRGB(48, 32);
                            if (images == 1) firstPixel = pixel;
                            else motion |= firstPixel != pixel;
                            for (int y = 0; y < frame.image().getHeight(); y += 8)
                                for (int x = 0; x < frame.image().getWidth(); x += 8)
                                    color |= (frame.image().getRGB(x, y) & 0xFFFFFF) != 0;
                        }
                        if (frame.samples() != null && frame.samples().length > 0
                                && frame.samples()[0].hasRemaining()) samples++;
                        require(++frames < 1000, "Media decoder failed to reach EOF");
                    }
                    require(video ? images > 1 : samples > 1, "No decoded content: " + name);
                    require(!video || color && motion, "Video frames were blank or static: " + name);
                } catch (MediaDecoders.MissingFfmpegException expected) {
                    require(video && !addon, "Built-in audio failed or installed decoder unavailable");
                }
            } catch (Exception | Error failure) {
                primary = failure;
                throw failure;
            } finally {
                try { Files.deleteIfExists(file); }
                catch (Exception cleanup) {
                    if (primary != null) primary.addSuppressed(cleanup);
                    else throw cleanup;
                }
            }
        }
        require(MediaDecoders.extensions(true).contains("mp4"), "Video should be listed before FFmpeg is installed");
    }

    private static void capture(Minecraft game) throws Exception {
        capture(game, "media-properties.png");
    }

    private static void capture(Minecraft game, String name) throws Exception {
        Path output = Path.of("..", "build", "verification");
        Files.createDirectories(output);
        try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
            image.writeToFile(output.resolve(name));
        }
    }

    private static boolean flag(Object target, String name) throws Exception {
        return (boolean) field(target, name);
    }

    private static Object field(Object target, String name) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void set(Object target, String name, Object value) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Object call(Object target, String name, Object... args) throws Exception {
        var types = args.length == 0 ? new Class<?>[0] : new Class<?>[]{String.class};
        var method = target.getClass().getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method.invoke(target, args);
    }

    private static void require(boolean success, String message) {
        if (!success) throw new AssertionError("Media regression stage " + stage + ": " + message);
    }
}
