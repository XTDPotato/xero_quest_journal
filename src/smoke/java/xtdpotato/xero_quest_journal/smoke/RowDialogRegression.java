package xtdpotato.xero_quest_journal.smoke;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.client.*;
import xtdpotato.xero_quest_journal.core.mailbox.MailboxRuntime;

import java.nio.file.Path;
import java.util.List;

final class RowDialogRegression {
    private static final String TASK = "example_intro";
    private static int phase, wait;
    private static QuestScreen journal;
    private static StyledButton row;

    static boolean tick(Minecraft game) throws Exception {
        if (--wait > 0) return false;
        switch (phase) {
            case 0 -> {
                if (ClientQuestDefinitions.find(TASK) == null) return false;
                game.options.guiScale().set(3);
                game.resizeDisplay();
                ClientPreferences.get().reducedMotion = false;
                journal = QuestScreen.task(null, TASK);
                game.setScreen(journal);
                var server = game.getSingleplayerServer();
                var id = game.player.getUUID();
                server.execute(() -> MailboxRuntime.sendIfAbsent(server.getPlayerList().getPlayer(id),
                        "hover_check", "Quest Team", "Hover regression", "An attachment and an icon.",
                        0, "minecraft:diamond", false,
                        List.of(new MailboxRuntime.Attachment("item", "minecraft:paper", 1, false))));
                wait = 12;
            }
            case 1 -> {
                MailArrivalToast.clear();
                hover(game, find(game.screen, "group-main"));
            }
            case 2 -> {
                verifyHover(game, "journal-group-hover");
                hover(game, find(game.screen, "quest-" + TASK));
            }
            case 3 -> {
                verifyHover(game, "journal-task-hover");
                ClientMailbox.request();
                game.setScreen(new MailboxScreen());
                wait = 12;
            }
            case 4 -> hover(game, find(game.screen, "mail-hover_check"));
            case 5 -> {
                verifyHover(game, "mail-row-hover");
                game.setScreen(journal);
                command(game, "");
            }
            case 6 -> {
                var modal = readyDialog(game);
                if (modal == null) return false;
                require(modal.mouseClicked(4, 4, 0), "Backdrop press leaked");
                modal.mouseReleased(modal.width / 2.0, modal.height / 2.0, 0);
                require(!modal.isClosing(), "Release inside dismissed the dialog");
                capture(game, "task-dialog-gui3");
                require(modal.mouseClicked(4, 4, 0) && !modal.isClosing(), "Backdrop press closed too early");
                modal.mouseReleased(4, 4, 0);
                require(modal.isClosing(), "Default backdrop click did not animate dismissal");
            }
            case 7 -> {
                if (game.screen != journal) return false;
                command(game, " true");
            }
            case 8 -> {
                var modal = readyDialog(game);
                if (modal == null) return false;
                modal.mouseClicked(4, 4, 0);
                modal.mouseReleased(4, 4, 0);
                require(!modal.isClosing(), "true did not protect the dialog");
                modal.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                require(modal.isClosing(), "true disabled Escape");
            }
            case 9 -> {
                if (game.screen != journal) return false;
                command(game, " false");
            }
            case 10 -> {
                var modal = readyDialog(game);
                if (modal == null) return false;
                modal.mouseClicked(4, 4, 0);
                modal.mouseReleased(4, 4, 0);
                require(modal.isClosing(), "false did not allow outside dismissal");
            }
            case 11 -> { return game.screen == journal; }
            default -> throw new IllegalStateException();
        }
        phase++;
        return false;
    }

    private static StyledButton find(Screen screen, String id) {
        return screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                .filter(button -> button.styleId().equals(id) && button.visible).findFirst().orElseThrow();
    }

    private static void hover(Minecraft game, StyledButton target) throws ReflectiveOperationException {
        row = target;
        double scale = game.getWindow().getGuiScale();
        double x = (row.getX() + row.getWidth() / 2.0) * scale;
        double y = (row.getY() + row.getHeight() / 2.0) * scale;
        GLFW.glfwSetCursorPos(game.getWindow().getWindow(), x, y);
        for (String coordinate : List.of("xpos", "ypos")) {
            var field = game.mouseHandler.getClass().getDeclaredField(coordinate);
            field.setAccessible(true);
            field.setDouble(game.mouseHandler, coordinate.equals("xpos") ? x : y);
        }
        wait = 14;
    }

    private static void verifyHover(Minecraft game, String name) throws Exception {
        require(row.isHovered(), "Pointer did not reach " + row.styleId());
        try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
            require(image.getWidth() == 1920 && image.getHeight() == 1080
                    && game.getWindow().getGuiScale() == 3, "Expected native 1080p at GUI 3");
            image.writeToFile(Path.of("..", "build", "verification", name + ".png"));
            int y = (row.getY() * 2 + row.getHeight()) * 3 / 2;
            int left = row.getX() * 3, right = row.getRight() * 3;
            int border = image.getPixelRGBA(left + 1, y);
            require(border == image.getPixelRGBA(right - 2, y)
                            && border != image.getPixelRGBA(left - 1, y)
                            && border != image.getPixelRGBA(right, y)
                            && border != image.getPixelRGBA(right - 8, y),
                    "Hover border did not stay within both row edges: " + row.styleId());
        }
    }

    private static AnimatedQuestScreen readyDialog(Minecraft game) {
        return game.screen instanceof AnimatedQuestScreen screen
                && screen.getClass().getSimpleName().equals("JourneyQuestPopupScreen")
                && !screen.inputBlocked() ? screen : null;
    }

    private static void command(Minecraft game, String argument) {
        var server = game.getSingleplayerServer();
        var id = game.player.getUUID();
        server.execute(() -> server.getCommands().performPrefixedCommand(
                server.getPlayerList().getPlayer(id).createCommandSourceStack(),
                "xero_quest open dialog " + TASK + argument));
    }

    private static void capture(Minecraft game, String name) throws Exception {
        try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
            image.writeToFile(Path.of("..", "build", "verification", name + ".png"));
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
