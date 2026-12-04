package xtdpotato.xero_quest_journal.smoke;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.client.AnimatedQuestScreen;
import xtdpotato.xero_quest_journal.client.ClientPreferences;
import xtdpotato.xero_quest_journal.client.ClientQuestDefinitions;
import xtdpotato.xero_quest_journal.client.QuestScreen;
import xtdpotato.xero_quest_journal.client.StyledButton;
import xtdpotato.xero_quest_journal.client.XeroTips;
import xtdpotato.xero_quest_journal.core.io.QuestRepository;
import xtdpotato.xero_quest_journal.core.network.QuestPlayerNetwork.Player;
import xtdpotato.xero_quest_journal.core.runtime.QuestProgressData;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

final class QuestPlayersRegression {
    private static final String TASK = "example_intro";
    private static final UUID DONE = UUID.fromString("ba138656-7267-3df4-a280-24a820feaf51");
    private static final UUID LOCKED = UUID.fromString("ba138656-7267-3df4-a280-24a820feaf52");
    private static int stage;
    private static long hoverFrame;
    private static CompletableFuture<Void> fixture;
    private static QuestScreen journal;

    static boolean tick(Minecraft game, Path output) throws Exception {
        switch (stage) {
            case 0 -> {
                if (ClientQuestDefinitions.find(TASK) == null) return false;
                game.options.guiScale().set(3);
                game.resizeDisplay();
                Files.createDirectories(output);
                var server = game.getSingleplayerServer();
                var local = game.player.getUUID();
                fixture = server.submit(() -> {
                    var quest = QuestRepository.find(TASK);
                    var roster = QuestProgressData.global(server);
                    roster.rememberPlayer(DONE, "OfflineDone");
                    roster.rememberPlayer(LOCKED, "OfflineLocked");
                    var data = QuestProgressData.get(server);
                    data.reset(local, quest);
                    data.unlock(local, quest);
                    data.trackOnly(local, quest.id());
                    data.complete(DONE, quest);
                    data.lock(LOCKED, quest.progressKey());
                });
            }
            case 1 -> {
                if (!fixture.isDone()) return false;
                fixture.join();
                journal = QuestScreen.task(null, TASK);
                game.setScreen(journal);
            }
            case 2 -> {
                var button = find(journal, "quest-players");
                if (button == null || journal.inputBlocked()) return false;
                click(journal, button);
                require(game.screen != journal, "Friend icon did not open player progress");
            }
            case 3 -> {
                var popup = (AnimatedQuestScreen) game.screen;
                var locked = find(popup, "players-copy-OfflineLocked");
                if (locked == null || popup.inputBlocked()) return false;
                require(!player(locked).unlocked() && !player(locked).online(), "Locked offline player status missing");
                var done = find(popup, "players-copy-OfflineDone");
                require(done != null && player(done).completed() && player(done).unlocked() && !player(done).online(),
                        "Completed player status missing");
                var online = find(popup, "players-copy-" + game.player.getGameProfile().getName());
                require(online != null && player(online).online() && player(online).unlocked() && !player(online).completed(),
                        "Live player shown as offline");
                capture(game, output, "quest-player-progress-1080");
                click(popup, find(popup, "players-note-OfflineDone"));
                noteField(popup).setValue("Builder");
                click(popup, find(popup, "players-note-save"));
                require("Builder".equals(ClientPreferences.get().questPlayerNotes.get(DONE.toString())), "Note not saved");
            }
            case 4 -> {
                var popup = game.screen;
                capture(game, output, "quest-player-remarks-1080");
                var done = find(popup, "players-copy-OfflineDone");
                double x = done.getX() + 10, y = done.getY() + 10;
                game.keyboardHandler.setClipboard("before-click");
                popup.mouseClicked(x, y, 0);
                require(game.keyboardHandler.getClipboard().equals("before-click"), "Copied before mouse release");
                popup.mouseReleased(x, y, 0);
                require(game.keyboardHandler.getClipboard().equals("OfflineDone"), "Copied note instead of original ID");
                require(XeroTips.history().stream().anyMatch(text -> text.getString().contains("OfflineDone")),
                        "Missing copied player notification");
                popup.mouseClicked(4, 4, 0);
                popup.mouseReleased(4, 4, 0);
            }
            case 5 -> {
                if (game.screen != journal || journal.inputBlocked()) return false;
                var taskRow = find(journal, "quest-" + TASK);
                if (taskRow == null) return false;
                var tooltip = taskRow.getClass().getDeclaredMethod("trackingTooltip", int.class, int.class);
                tooltip.setAccessible(true);
                int x = taskRow.getRight() - 12, y = taskRow.getY() + taskRow.getHeight() / 2;
                var name = (net.minecraft.network.chat.Component) tooltip.invoke(taskRow, x, y);
                require(name != null && name.getString().contains(game.player.getGameProfile().getName()),
                        "Missing tracking avatar hover tooltip");
                GLFW.glfwSetCursorPos(game.getWindow().getWindow(), x * 3, y * 3);
                for (String coordinate : new String[]{"xpos", "ypos"}) {
                    var field = game.mouseHandler.getClass().getDeclaredField(coordinate);
                    field.setAccessible(true);
                    field.setDouble(game.mouseHandler, coordinate.equals("xpos") ? x * 3 : y * 3);
                }
                hoverFrame = ClientSmokeTest.renderedFrames;
            }
            case 6 -> {
                if (ClientSmokeTest.renderedFrames < hoverFrame + 2) return false;
                capture(game, output, "quest-player-tracking-1080");
                click(journal, find(journal, "quest-players"));
            }
            case 7 -> {
                var popup = (AnimatedQuestScreen) game.screen;
                var edit = find(popup, "players-note-OfflineDone");
                if (edit == null || popup.inputBlocked()) return false;
                click(popup, edit);
                require(noteField(popup).getValue().equals("Builder"), "Note missing after reopening");
                noteField(popup).setValue("");
                popup.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                require(!ClientPreferences.get().questPlayerNotes.containsKey(DONE.toString()), "Empty note did not clear");
                popup.onClose();
                var server = game.getSingleplayerServer();
                var uuid = game.player.getUUID();
                server.execute(() -> QuestProgressData.get(server).removeTracked(uuid, TASK));
            }
            case 8 -> {
                if (game.screen != journal || journal.inputBlocked()) return false;
                var taskRow = find(journal, "quest-" + TASK);
                if (taskRow == null) return false;
                var tooltip = taskRow.getClass().getDeclaredMethod("trackingTooltip", int.class, int.class);
                tooltip.setAccessible(true);
                if (tooltip.invoke(taskRow, taskRow.getRight() - 12, taskRow.getY() + taskRow.getHeight() / 2) != null)
                    return false;
                return true;
            }
            default -> throw new IllegalStateException();
        }
        stage++;
        return false;
    }

    private static StyledButton find(Screen screen, String id) {
        return screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                .filter(button -> button.styleId().equals(id) && button.visible).findFirst().orElse(null);
    }

    private static EditBox noteField(Screen screen) {
        return screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                .findFirst().orElseThrow();
    }

    private static Player player(StyledButton row) throws Exception {
        var field = row.getClass().getDeclaredField("player");
        field.setAccessible(true);
        return (Player) field.get(row);
    }

    private static void click(Screen screen, StyledButton button) {
        require(button != null, "Missing button");
        double x = button.getX() + button.getWidth() / 2.0, y = button.getY() + button.getHeight() / 2.0;
        require(screen.mouseClicked(x, y, 0), "No press on " + button.styleId());
        screen.mouseReleased(x, y, 0);
    }

    private static void capture(Minecraft game, Path output, String name) throws Exception {
        try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
            require(image.getWidth() == 1920 && image.getHeight() == 1080 && game.getWindow().getGuiScale() == 3,
                    "Expected 1920x1080 at GUI scale 3");
            image.writeToFile(output.resolve(name + ".png"));
        }
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
