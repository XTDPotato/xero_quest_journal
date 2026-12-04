package xtdpotato.xero_quest_journal.smoke;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.locale.Language;
import xtdpotato.xero_quest_journal.client.AnimatedQuestScreen;
import xtdpotato.xero_quest_journal.client.QuestBookScreen;
import xtdpotato.xero_quest_journal.client.QuestScreen;
import xtdpotato.xero_quest_journal.client.StyledButton;
import xtdpotato.xero_quest_journal.core.QuestConfig;
import xtdpotato.xero_quest_journal.core.io.AnecdoteStore;
import xtdpotato.xero_quest_journal.core.io.AtomicFiles;
import xtdpotato.xero_quest_journal.core.io.QuestBooks;
import xtdpotato.xero_quest_journal.core.io.QuestRepository;
import xtdpotato.xero_quest_journal.core.mailbox.MailboxRuntime;
import xtdpotato.xero_quest_journal.core.model.AnecdoteDefinition;
import xtdpotato.xero_quest_journal.core.network.QuestBookNetwork;
import xtdpotato.xero_quest_journal.core.runtime.QuestProgressData;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

final class QuestBookRegression {
    private static final String NAME = "\u63a2\u7d22\u624b\u518c " + UUID.randomUUID().toString().substring(0, 8);
    private static final String TALE = "quest_book_smoke_tale";
    private static CompletableFuture<?> serverCheck;
    private static CompletableFuture<Void> languageReload;
    private static QuestBookScreen picker;
    private static String created;
    private static int stage;
    private static long captureAfter;

    private QuestBookRegression() {}

    static boolean tick(Minecraft game, Path output) throws Exception {
        var server = game.getSingleplayerServer();
        if (server == null || game.screen instanceof AnimatedQuestScreen animated && animated.inputBlocked()) return false;
        switch (stage) {
            case 0 -> {
                game.options.guiScale().set(3);
                game.getWindow().setWindowed(1920, 1080);
                game.getWindow().setWidth(1920);
                game.getWindow().setHeight(1080);
                game.resizeDisplay();
                if (!"zh_cn".equals(game.getLanguageManager().getSelected())) {
                    game.getLanguageManager().setSelected("zh_cn");
                    game.options.languageCode = "zh_cn";
                    languageReload = game.reloadResourcePacks();
                }
                var uuid = game.player.getUUID();
                serverCheck = server.submit(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    require(!player.hasPermissions(2) && !QuestBookNetwork.canManage(player),
                            "Host test requires cheats and edit mode to start disabled");
                    try {
                        var dispatcher = server.getCommands().getDispatcher();
                        require(dispatcher.execute("xero_quest edit_mode self true", player.createCommandSourceStack()) == 1
                                && player.getPersistentData().getBoolean(MailboxRuntime.EDIT_MODE_KEY),
                                "Owner could not enter edit mode without cheats");
                    } catch (com.mojang.brigadier.exceptions.CommandSyntaxException failure) {
                        throw new IllegalStateException(failure);
                    }
                    require(QuestBookNetwork.canManage(player), "Host was not authorized in edit mode");
                    require(QuestBooks.activeId().equals("default"), "Fresh worlds must start with default");
                    Path book = QuestConfig.root().toAbsolutePath().normalize().resolve("_quests/default");
                    require(QuestRepository.root().equals(book.resolve("quest_groups")), "Default group directory");
                    require(AnecdoteStore.root().equals(book.resolve("anecdotes")), "Default anecdote directory");
                    QuestProgressData.get(server).focused(uuid, "default_focus");
                });
            }
            case 1 -> {
                if (!serverCheck.isDone() || languageReload != null && !languageReload.isDone()) return false;
                serverCheck.join();
                if (languageReload != null) languageReload.join();
                game.setScreen(QuestScreen.overview(null));
            }
            case 2 -> {
                press(game, "overview-quest-book");
                require(game.screen instanceof QuestBookScreen, "Overview entry did not open the chooser");
                picker = (QuestBookScreen) game.screen;
            }
            case 3 -> {
                if (!button(game, "quest-book-confirm").active) return false;
                press(game, "quest-book-add");
                edit(game).setValue(NAME);
                done(game);
            }
            case 4 -> {
                if (!button(game, "quest-book-add").active) return false;
                edit(game).setValue(NAME);
                var list = list(game);
                require(list.children().size() == 1, "Search failed to isolate the new book");
                select(list);
                created = QuestBooks.list().stream().filter(book -> book.name().equals(NAME)).findFirst().orElseThrow().id();
                Path groups = QuestConfig.root().resolve("_quests").resolve(created).resolve("quest_groups");
                AtomicFiles.write(groups.resolve("preview.html"), """
                        <quest id="book_preview" name="\u63a2\u7d22\u8d77\u70b9" type="normal">
                            <content><p>\u6536\u96c6\u6728\u6750\uff0c\u51c6\u5907\u4f60\u7684\u7b2c\u4e00\u6b21\u63a2\u9669\u3002</p></content>
                        </quest>
                        """, false);
                edit(game).setValue("");
                captureAfter = ClientSmokeTest.renderedFrames + 3;
            }
            case 5 -> {
                if (ClientSmokeTest.renderedFrames < captureAfter) return false;
                capture(game, output, "quest-books-chooser-zh-1920");
                press(game, "quest-book-preview");
            }
            case 6 -> {
                if (game.screen.children().stream().noneMatch(child ->
                        child instanceof StyledButton button && button.styleId().equals("quest-book-back"))) return false;
                require(QuestBooks.activeId().equals("default"), "Preview changed active book");
                require(list(game).children().size() == 1, "Preview did not show the candidate task");
                require(game.screen.children().stream().filter(StyledButton.class::isInstance).count() == 1,
                        "Preview exposed editing controls");
                select(list(game));
                captureAfter = ClientSmokeTest.renderedFrames + 3;
            }
            case 7 -> {
                if (ClientSmokeTest.renderedFrames < captureAfter) return false;
                capture(game, output, "quest-books-preview-zh-1920");
                game.screen.onClose();
                press(game, "quest-book-confirm");
                require(game.screen.children().stream().filter(Checkbox.class::isInstance).map(Checkbox.class::cast)
                        .findFirst().orElseThrow().selected(), "Synchronization should be checked by default");
                captureAfter = ClientSmokeTest.renderedFrames + 3;
            }
            case 8 -> {
                if (ClientSmokeTest.renderedFrames < captureAfter) return false;
                capture(game, output, "quest-books-scope-zh-1920");
                var world = findLabel(game, "screen.xero_quest_journal.quest_book.world");
                var service = findLabel(game, "screen.xero_quest_journal.quest_book.server");
                var cancel = findLabel(game, "gui.cancel");
                require(cancel.getX() == world.getX() && cancel.getRight() == service.getRight()
                        && cancel.getY() > world.getBottom(), "Scope cancel must fill the bottom action row");
                cancel.onPress();
                require(game.screen == picker && QuestBooks.activeId().equals("default")
                        && button(game, "quest-book-confirm").active,
                        "Scope cancel did not return to the selected book without applying it");
                press(game, "quest-book-confirm");
                findLabel(game, "screen.xero_quest_journal.quest_book.world").onPress();
            }
            case 9 -> {
                if (game.screen == picker) return false;
                var uuid = game.player.getUUID();
                serverCheck = server.submit(() -> {
                    try {
                        require(QuestBooks.activeId().equals(created), "World scope did not select the new book");
                        require(QuestRepository.find("book_preview") != null, "Candidate definition was not activated");
                        require(QuestProgressData.get(server).focused(uuid).isEmpty(), "Default progress leaked into new book");
                        AnecdoteStore.save(new AnecdoteDefinition(TALE, "Book tale", "Tale", "", "",
                                List.of(), true, false, 0));
                        QuestBooks.worldStarted(server);
                        require(QuestBooks.activeId().equals(created), "World choice did not reload");
                        require(AnecdoteStore.find(TALE) != null, "Book's anecdote was not loaded");
                        require(QuestBooks.select(server, "default", false, false), "Could not switch back");
                        require(!QuestBooks.push(), "Unchecked push was not retained");
                        require(AnecdoteStore.find(TALE) == null, "Candidate anecdote leaked into default");
                        require(QuestProgressData.get(server).focused(uuid).equals("default_focus"), "Default progress lost");
                        require(QuestBooks.select(server, created, true, true), "Could not use server-wide choice");
                        QuestBooks.worldStarted(server);
                        require(QuestBooks.activeId().equals(created) && QuestBooks.push(), "Server choice did not reload");
                        require(!QuestBooks.canDelete(created) && !QuestBooks.canDelete("default"), "Used book not protected");
                        require(QuestBooks.select(server, "default", true, true), "Could not restore server choice");
                    } catch (Exception failure) {
                        throw new RuntimeException(failure);
                    }
                });
            }
            case 10 -> {
                if (!serverCheck.isDone()) return false;
                serverCheck.join();
                press(game, "overview-quest-book");
            }
            case 11 -> {
                if (!button(game, "quest-book-add").active) return false;
                edit(game).setValue(NAME);
                rightClick(game);
                findLabel(game, "screen.xero_quest_journal.quest_book.rename").onPress();
                edit(game).setValue(NAME + " renamed");
                done(game);
            }
            case 12 -> {
                if (!button(game, "quest-book-add").active) return false;
                require(QuestBooks.list().stream().anyMatch(book -> book.id().equals(created)
                        && book.name().endsWith("renamed")), "Rename changed stable storage identity");
                rightClick(game);
                findLabel(game, "screen.xero_quest_journal.quest_book.delete").onPress();
                done(game);
            }
            case 13 -> {
                if (!button(game, "quest-book-add").active) return false;
                require(QuestBooks.list().stream().noneMatch(book -> book.id().equals(created)), "Book still listed");
                findLabel(game, "gui.cancel").onPress();
                require(game.screen instanceof QuestScreen && QuestBooks.activeId().equals("default"),
                        "Cancel changed the selected book");
                Files.writeString(output.resolve("quest-books-result.txt"),
                        "PASS: no-cheats owner, fresh default, migrated paths, chooser/search, read-only preview, "
                                + "default sync, world/server scopes, isolated progress/anecdotes, right-click rename, "
                                + "recycle, scope cancel and chooser cancel.");
                return true;
            }
            default -> throw new AssertionError("Unexpected quest book test stage");
        }
        stage++;
        return false;
    }

    private static void select(ObjectSelectionList<?> list) {
        int x = list.getRowLeft() + 15, y = list.getY() + 16;
        require(list.mouseClicked(x, y, 0), "Could not select the book using the mouse");
        list.mouseReleased(x, y, 0);
    }

    private static void rightClick(Minecraft game) {
        var list = list(game);
        require(list.children().size() == 1, "Search did not isolate the context menu row");
        int x = list.getRowLeft() + 15, y = list.getY() + 16;
        require(game.screen.mouseClicked(x, y, 1), "Right click did not open quest book actions");
    }

    private static ObjectSelectionList<?> list(Minecraft game) {
        return game.screen.children().stream().filter(ObjectSelectionList.class::isInstance)
                .map(child -> (ObjectSelectionList<?>) child).findFirst().orElseThrow();
    }

    private static EditBox edit(Minecraft game) {
        return game.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                .findFirst().orElseThrow();
    }

    private static StyledButton button(Minecraft game, String id) {
        return game.screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                .filter(button -> button.styleId().equals(id)).findFirst().orElseThrow();
    }
    private static void press(Minecraft game, String id) { button(game, id).onPress(); }
    private static void done(Minecraft game) { findLabel(game, "gui.done").onPress(); }
    private static StyledButton findLabel(Minecraft game, String key) {
        var label = net.minecraft.network.chat.Component.translatable(key);
        return game.screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                .filter(button -> button.getMessage().equals(label)).findFirst().orElseThrow();
    }
    private static void capture(Minecraft game, Path output, String name) throws Exception {
        require(game.getWindow().getGuiScale() == 3, "GUI scale must be 3");
        require("zh_cn".equals(game.getLanguageManager().getSelected())
                && Language.getInstance().getOrDefault("gui.cancel").equals("\u53d6\u6d88"), "Client must render Simplified Chinese");
        Files.createDirectories(output);
        try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
            require(image.getWidth() == 1920 && image.getHeight() == 1080, "Framebuffer must be 1920x1080");
            image.writeToFile(output.resolve(name + ".png"));
        }
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
