package xtdpotato.xero_quest_journal.smoke;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.client.AnimatedQuestScreen;
import xtdpotato.xero_quest_journal.core.QuestConfig;
import xtdpotato.xero_quest_journal.core.io.QuestChatHistory;
import xtdpotato.xero_quest_journal.core.io.QuestModPackage;
import xtdpotato.xero_quest_journal.core.network.QuestModTransfer;

import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class QuestModTransferRegression {
    private static final String CLIENT = "ClientModTransfer";
    private static final String MANAGER = "FfmpegDownloadOverlay";
    private static final String NAME = "transfer-test";
    private static int stage, pauseTick, frames;
    private static long changed = System.nanoTime();
    private static UUID pausedLine;
    private static FileChannel lock;

    private QuestModTransferRegression() {}

    static boolean tick(Minecraft game, boolean host) throws Exception {
        if (game.getConnection().getOnlinePlayers().size() < 2 && stage < 10) return false;
        if (System.nanoTime() - changed > 30_000_000_000L)
            throw new AssertionError("Mod transfer stalled at stage " + stage + " for " + (host ? "host" : "peer"));
        boolean advance = host ? host(game) : peer(game);
        if (advance) {
            XeroQuestJournal.LOGGER.info("Mod transfer {} stage {} passed", host ? "host" : "peer", stage);
            stage++;
            frames = 0;
            changed = System.nanoTime();
        }
        return stage >= (host ? 20 : 19);
    }

    private static boolean host(Minecraft game) throws Exception {
        switch (stage) {
            case 0 -> {
                if (!(boolean) client("canPublish")) return false;
                game.setScreen(new InventoryScreen(game.player));
            }
            case 1 -> click(game.screen, "adventure-main-menu");
            case 2 -> {
                if (!(game.screen instanceof AnimatedQuestScreen animated) || animated.inputBlocked()) return false;
                click(game.screen, "adventure-mod-transfer");
            }
            case 3 -> {
                if (!(game.screen instanceof AnimatedQuestScreen animated) || animated.inputBlocked()) return false;
                require(game.screen.getClass().getSimpleName().equals("ModDistributionScreen"), "Host UI did not open");
                var invalid = directory(game).resolve("invalid.jar");
                Files.writeString(invalid, "Not a JAR");
                game.screen.onFilesDrop(List.of(invalid));
            }
            case 4 -> {
                if (!literal(field(game.screen, "status")).contains("校验失败")) return false;
                game.screen.onFilesDrop(List.of(fixture(game, "1.0")));
            }
            case 5 -> {
                if (field(game.screen, "inspection") == null || ++frames < 4) return false;
                capture(game, "mod-transfer-publish-1080.png");
                click(game.screen, "mod-transfer-publish");
            }
            case 6 -> {
                if (offer() == null) return false;
                require(offer().file().metadata().version().equals("1.0"), "Unexpected Mod offer");
                game.setScreen(null);
                var input = com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
                net.minecraft.client.KeyMapping.click(input);
            }
            case 7 -> {
                if (game.screen == null || !game.screen.getClass().getSimpleName().equals("QuestChatScreen")) return false;
                invoke(game.screen, "select", new Class<?>[]{String.class}, "all");
            }
            case 8 -> {
                var paused = chatPhase(game, 7);
                if (paused == null) return false;
                pausedLine = paused.id();
                signal(game, "pause-visible");
            }
            case 9 -> {
                var completed = chatPhase(game, 10);
                if (!signalExists(game, "installed") || completed == null || matching(game, "1.0", "installed") == null) return false;
                require(pausedLine.equals(completed.id()), "Completion did not update existing progress row");
            }
            case 10 -> {
                if (++frames < 5) return false;
                capture(game, "mod-transfer-chat-1080.png");
                var type = Class.forName("xtdpotato.xero_quest_journal.client.ModDistributionScreen");
                var constructor = type.getDeclaredConstructor(Screen.class);
                constructor.setAccessible(true);
                game.setScreen((Screen) constructor.newInstance(game.screen));
                game.screen.onFilesDrop(List.of(fixture(game, "2.0")));
            }
            case 11 -> {
                if (field(game.screen, "inspection") == null) return false;
                var checkbox = (Checkbox) game.screen.children().stream().filter(Checkbox.class::isInstance).findFirst().orElseThrow();
                checkbox.onPress();
                click(game.screen, "mod-transfer-publish");
            }
            case 12 -> {
                if (!signalExists(game, "updated") || matching(game, "2.0", "installed") == null) return false;
                game.screen.onFilesDrop(List.of(fixture(game, "3.0")));
            }
            case 13 -> {
                if (field(game.screen, "inspection") == null) return false;
                if (!signalExists(game, "third-sent")) {
                    var checkbox = (Checkbox) game.screen.children().stream().filter(Checkbox.class::isInstance).findFirst().orElseThrow();
                    checkbox.onPress();
                    click(game.screen, "mod-transfer-publish");
                    signal(game, "third-sent");
                    return false;
                }
                if (!signalExists(game, "failure-checked") || matching(game, "3.0", "failed") == null) return false;
                game.screen.onFilesDrop(List.of(fixture(game, "4.0")));
            }
            case 14 -> {
                if (field(game.screen, "inspection") == null) return false;
                click(game.screen, "mod-transfer-publish");
            }
            case 15 -> {
                if (!signalExists(game, "cancel-checked") || matching(game, "4.0", "cancelled") == null) return false;
                game.screen.onFilesDrop(List.of(fixture(game, "5.0")));
            }
            case 16 -> {
                if (field(game.screen, "inspection") == null) return false;
                var checkbox = (Checkbox) game.screen.children().stream().filter(Checkbox.class::isInstance).findFirst().orElseThrow();
                checkbox.onPress();
                click(game.screen, "mod-transfer-publish");
            }
            case 17 -> {
                if (!signalExists(game, "locked-checked") || matching(game, "5.0", "failed") == null) return false;
                click(game.screen, "mod-transfer-withdraw");
            }
            case 18 -> {
                if (offer() != null || !signalExists(game, "withdraw-checked")) return false;
                game.screen.onClose();
            }
            case 19 -> {
                if (!game.screen.getClass().getSimpleName().equals("QuestChatScreen") || ++frames < 12) return false;
                capture(game, "mod-transfer-chat-results-1080.png");
                signal(game, "done");
            }
            default -> throw new AssertionError(stage);
        }
        return true;
    }

    private static boolean peer(Minecraft game) throws Exception {
        switch (stage) {
            case 0 -> {
                require(!(boolean) client("canPublish"), "Guest had publishing capability");
                Path fixture = fixture(game, "guest");
                var file = QuestModPackage.inspect(fixture);
                PacketDistributor.sendToServer(new QuestModTransfer.Request(QuestModTransfer.BEGIN, UUID.randomUUID(),
                        file.size(), false, fixture.getFileName().toString(), HexFormat.of().parseHex(file.sha256())));
                game.setScreen(new InventoryScreen(game.player));
            }
            case 1 -> {
                if (offer() == null || ++frames < 5) return false;
                require(offer().file().metadata().version().equals("1.0"), "An unauthorized package was published");
                overlayClick(game.screen, game.screen.width - 18, 19);
            }
            case 2 -> {
                if (++frames < 5) return false;
                capture(game, "mod-transfer-download-1080.png");
                overlayClick(game.screen, game.screen.width - 216, 137);
            }
            case 3 -> {
                if ((int) client("received") == 0) return false;
                overlayClick(game.screen, game.screen.width - 216, 137);
                require(phase().equals("PAUSED"), "Download did not pause");
            }
            case 4 -> {
                if (++frames < 8) return false;
                pauseTick = (int) client("received");
            }
            case 5 -> {
                if (++frames < 25 || !signalExists(game, "pause-visible")) return false;
                require((int) client("received") == pauseTick && phase().equals("PAUSED"), "Paused download received more bytes");
                capture(game, "mod-transfer-paused-1080.png");
                overlayClick(game.screen, game.screen.width - 216, 137);
                overlayClick(game.screen, game.screen.width - 47, 137);
                game.setScreen(null);
            }
            case 6 -> {
                if (!installed(game, "1.0") || (boolean) client("active")) return false;
                signal(game, "installed");
            }
            case 7 -> {
                if (offer() == null || !offer().file().metadata().version().equals("2.0")) return false;
                require(offer().update(), "Expected an update");
                call(CLIENT, "start", new Class<?>[0]);
            }
            case 8 -> {
                if (!installed(game, "2.0") || (boolean) client("active")) return false;
                require(!Files.exists(game.gameDirectory.toPath().resolve("mods/" + NAME + "-2.0.jar")), "Duplicate update installed");
                try (var backups = Files.list(game.gameDirectory.toPath().resolve("xero_quest_mod_backups"))) {
                    require(backups.anyMatch(file -> file.getFileName().toString().startsWith(NAME)), "Backup missing");
                }
                signal(game, "updated");
            }
            case 9 -> {
                if (offer() == null || !offer().file().metadata().version().equals("3.0")) return false;
                call(CLIENT, "start", new Class<?>[0]);
            }
            case 10 -> {
                if ((boolean) client("active")) return false;
                require(installed(game, "2.0"), "Conflict damaged existing Mod");
                signal(game, "failure-checked");
            }
            case 11 -> {
                if (offer() == null || !offer().file().metadata().version().equals("4.0")) return false;
                game.setScreen(new InventoryScreen(game.player));
                call(MANAGER, "openMod", new Class<?>[]{Screen.class}, game.screen);
                overlayClick(game.screen, game.screen.width - 216, 137);
            }
            case 12 -> {
                if ((int) client("received") == 0) return false;
                overlayClick(game.screen, game.screen.width - 127, 137);
                require(!(boolean) client("active") && installed(game, "2.0"), "Cancellation did not preserve the current Mod");
                signal(game, "cancel-checked");
            }
            case 13 -> {
                if (offer() == null || !offer().file().metadata().version().equals("5.0")) return false;
                lock = FileChannel.open(directory(game).resolve("mods/" + NAME + "-1.0.jar"),
                        StandardOpenOption.READ, com.sun.nio.file.ExtendedOpenOption.NOSHARE_DELETE);
                call(CLIENT, "start", new Class<?>[0]);
            }
            case 14 -> {
                if ((boolean) client("active")) return false;
                lock.close();
                require(installed(game, "2.0"), "Locked update modified the original Mod");
                Path retained = directory(game).resolve("xero_quest_mod_downloads")
                        .resolve(offer().id() + "-" + NAME + "-5.0.jar");
                require(QuestModPackage.inspect(retained).equals(offer().file()), "Verified update was not retained");
                signal(game, "locked-checked");
            }
            case 15 -> {
                if (offer() != null) return false;
                signal(game, "withdraw-checked");
            }
            case 16 -> { if (!signalExists(game, "done")) return false; }
            case 17 -> {
                require(installed(game, "2.0"), "Mod unexpectedly changed");
                try (var files = Files.list(directory(game).resolve("xero_quest_mod_downloads"))) {
                    require(files.noneMatch(path -> path.getFileName().toString().endsWith(".part")), "Transfer cache was not cleaned");
                }
            }
            case 18 -> { if (++frames < 4) return false; }
            default -> throw new AssertionError(stage);
        }
        return true;
    }

    private static QuestChatHistory.Message matching(Minecraft game, String version, String state) throws Exception {
        var matches = readAll(game).stream().filter(line -> line.kind().equals("mod_transfer")
                && line.text().contains(NAME + "-" + version + ".jar")).toList();
        if (matches.isEmpty()) return null;
        require(matches.size() == 1, "Progress duplicated in chat history");
        var result = matches.getFirst();
        String phase = switch (state) {
            case "installed" -> "\"phase\":10";
            case "cancelled" -> "\"phase\":9";
            default -> "\"phase\":11";
        };
        return result.text().contains(phase) && result.name().equals("ChatPeer") ? result : null;
    }

    private static QuestChatHistory.Message chatPhase(Minecraft game, int phase) throws Exception {
        var view = (xtdpotato.xero_quest_journal.core.network.QuestChatNetwork.View) field(game.screen, "view");
        if (view == null) return null;
        return view.lines().stream().map(xtdpotato.xero_quest_journal.core.network.QuestChatNetwork.Line::message)
                .filter(line -> line.kind().equals("mod_transfer") && line.text().contains("\"phase\":" + phase))
                .findFirst().orElse(null);
    }

    private static List<QuestChatHistory.Message> readAll(Minecraft game) throws Exception {
        return new QuestChatHistory().read(QuestConfig.root().resolve("chat_history/_all.json"), "all", "all").messages();
    }

    private static Path directory(Minecraft game) { return game.gameDirectory.toPath(); }
    private static Path signalPath(Minecraft game, String name) { return directory(game).resolve("..").resolve("mod-" + name); }
    private static void signal(Minecraft game, String name) throws Exception { Files.createFile(signalPath(game, name)); }
    private static boolean signalExists(Minecraft game, String name) { return Files.exists(signalPath(game, name)); }

    private static Path fixture(Minecraft game, String version) throws Exception {
        Path path = directory(game).resolve(NAME + "-" + version + ".jar");
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            zip.putNextEntry(new ZipEntry("META-INF/neoforge.mods.toml"));
            zip.write(("modLoader=\"lowcodefml\"\nloaderVersion=\"[1,)\"\nlicense=\"MIT\"\n"
                    + "[[mods]]\nmodId=\"transfer_test\"\nversion=\"" + version + "\"\n").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("fixture.bin"));
            byte[] data = new byte[920_000];
            new Random(version.hashCode()).nextBytes(data);
            zip.write(data);
            zip.closeEntry();
        }
        return path;
    }

    private static boolean installed(Minecraft game, String version) throws Exception {
        Path file = directory(game).resolve("mods/" + NAME + "-1.0.jar");
        return Files.exists(file) && QuestModPackage.inspect(file).metadata().version().equals(version);
    }

    private static void click(Screen screen, String id) throws Exception {
        for (var child : screen.children()) {
            if (!(child instanceof AbstractWidget button) || !button.active || !button.visible) continue;
            if (!id.equals(fieldOrNull(button, "styleId"))) continue;
            double x = button.getX() + button.getWidth() / 2.0, y = button.getY() + button.getHeight() / 2.0;
            require(screen.mouseClicked(x, y, 0), "Could not click " + id);
            screen.mouseReleased(x, y, 0);
            return;
        }
        throw new AssertionError("Button unavailable: " + id);
    }

    private static void overlayClick(Screen screen, double x, double y) throws Exception {
        var types = new Class<?>[]{Screen.class, double.class, double.class, int.class};
        require((boolean) call(MANAGER, "press", types, screen, x, y, 0), "Download manager did not consume click");
        call(MANAGER, "release", types, screen, x, y, 0);
    }

    private static QuestModTransfer.Offer offer() throws Exception { return (QuestModTransfer.Offer) client("offer"); }
    private static String phase() throws Exception { return String.valueOf(client("phase")); }
    private static Object client(String method) throws Exception { return call(CLIENT, method, new Class<?>[0]); }

    private static Object call(String owner, String name, Class<?>[] parameters, Object... args) throws Exception {
        var type = Class.forName("xtdpotato.xero_quest_journal.client." + owner);
        var method = type.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method.invoke(null, args);
    }

    private static Object invoke(Object owner, String name, Class<?>[] parameters, Object... args) throws Exception {
        var method = owner.getClass().getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method.invoke(owner, args);
    }

    private static Object field(Object owner, String name) throws Exception {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static Object fieldOrNull(Object owner, String name) throws Exception {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            try {
                var field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(owner);
            } catch (NoSuchFieldException ignored) { }
        }
        return null;
    }

    private static String literal(Object component) { return component instanceof Component text ? text.getString() : ""; }

    private static void capture(Minecraft game, String name) throws Exception {
        Path output = Path.of(System.getProperty("xero.testOutput", "build/verification"));
        Files.createDirectories(output);
        try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
            require(image.getWidth() == 1920 && image.getHeight() == 1080 && game.getWindow().getGuiScale() == 3,
                    "Expected 1920x1080 GUI scale 3 screenshot");
            image.writeToFile(output.resolve(name));
        }
    }

    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
