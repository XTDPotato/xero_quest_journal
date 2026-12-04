package xtdpotato.xero_quest_journal.smoke;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.commands.arguments.selector.EntitySelectorParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import xtdpotato.xero_quest_journal.client.AnimatedQuestScreen;
import xtdpotato.xero_quest_journal.client.ClientPreferences;
import xtdpotato.xero_quest_journal.client.ClientQuestDefinitions;
import xtdpotato.xero_quest_journal.client.QuestScreen;
import xtdpotato.xero_quest_journal.client.StyledButton;
import xtdpotato.xero_quest_journal.core.io.QuestBooks;
import xtdpotato.xero_quest_journal.core.io.QuestRepository;
import xtdpotato.xero_quest_journal.core.runtime.QuestProgressData;
import xtdpotato.xero_quest_journal.core.runtime.QuestRankData;
import xtdpotato.xero_quest_journal.core.runtime.QuestRuntime;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

final class QuestRankRegression {
    private static final UUID TEAMMATE = new UUID(0L, 50L);
    private static int step;
    private static long frame;
    private static CompletableFuture<Void> fixture;
    private static Screen players;
    private static AnimatedQuestScreen rank;

    static boolean tick(Minecraft game, Path output) throws Exception {
        switch (step) {
            case 0 -> {
                if (ClientQuestDefinitions.find("example_intro") == null) return false;
                game.options.guiScale().set(3);
                game.resizeDisplay();
                var server = game.getSingleplayerServer();
                UUID local = game.player.getUUID();
                fixture = server.submit(() -> prepare(server.getPlayerList().getPlayer(local)));
            }
            case 1 -> {
                if (!fixture.isDone()) return false;
                fixture.join();
                var journal = QuestScreen.task(null, "example_intro");
                game.setScreen(journal);
                ClientPreferences.get().questPlayerNotes = java.util.Map.of(TEAMMATE.toString(), "Builder");
            }
            case 2 -> {
                var journal = (AnimatedQuestScreen) game.screen;
                if (journal.inputBlocked() || find(journal, "quest-players") == null) return false;
                click(journal, "quest-players");
                players = game.screen;
                require(players != journal, "Friend progress entry did not open");
            }
            case 3 -> {
                if (((AnimatedQuestScreen) players).inputBlocked()) return false;
                click(players, "quest-rank");
                rank = (AnimatedQuestScreen) game.screen;
                require(rank != players, "Ranking entry did not open");
            }
            case 4 -> {
                var disclosure = find(rank, "rank-disclosure");
                if (!disclosure.active || rank.inputBlocked() || find(rank, "rank-row-7") == null) return false;
                require(find(rank, "rank-row-1").getMessage().getString().contains("BuilderB"), "Wrong top rank");
                require(!contains(rank, game.player.getGameProfile().getName()), "Local record is public by default");
                ClientPreferences.get().reducedMotion = false;
                frame = ClientSmokeTest.renderedFrames;
            }
            case 5 -> {
                if (ClientSmokeTest.renderedFrames < frame + 3 || rank.inputBlocked()) return false;
                capture(game, output, "quest-rank-1080");
                require(rank.mouseScrolled(rank.width / 2.0, rank.height / 2.0, 0, -1), "Ranking did not scroll");
                require(find(rank, "rank-row-8") != null, "Last rank did not enter viewport");
                require(rank.mouseScrolled(rank.width / 2.0, rank.height / 2.0, 0, 1), "Ranking did not scroll back");
                click(rank, "rank-disclosure");
            }
            case 6 -> {
                if (!contains(rank, game.player.getGameProfile().getName())) return false;
                var server = game.getSingleplayerServer();
                UUID local = game.player.getUUID();
                fixture = server.submit(() -> {
                    var player = server.getPlayerList().getPlayer(local);
                    verifySelectors(player, true);
                    boolean ftb = ModList.get().isLoaded("ftbteams");
                    if (ftb) server.getCommands().performPrefixedCommand(player.createCommandSourceStack(),
                            "ftbteams party create RankFixture");
                    complete(player, "rank_fixture_live");
                    require(QuestRankData.get(server).count(local) == 2, "Live completion not counted");
                    boolean teammateReceived = QuestProgressData.get(server)
                            .entry(TEAMMATE, QuestRepository.find("rank_fixture_live")) != null;
                    require(teammateReceived != ftb, "Mismatched FTB party and scoreboard membership");
                });
            }
            case 7 -> {
                if (!fixture.isDone()) return false;
                fixture.join();
                String name = game.player.getGameProfile().getName();
                String rowPrefix = "rank-row-";
                if (rank.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                        .filter(button -> button.styleId().startsWith(rowPrefix))
                        .noneMatch(button -> button.getMessage().getString().equals(net.minecraft.network.chat.Component
                                .translatable("screen.xero_quest_journal.rank.row",
                                        button.styleId().substring(rowPrefix.length()), name, 2).getString()))) return false;
                frame = ClientSmokeTest.renderedFrames;
            }
            case 8 -> {
                if (ClientSmokeTest.renderedFrames < frame + 2) return false;
                capture(game, output, "quest-rank-public-1080");
                game.getLanguageManager().setSelected("zh_cn");
                game.options.languageCode = "zh_cn";
                fixture = game.reloadResourcePacks();
            }
            case 9 -> {
                if (!fixture.isDone()) return false;
                fixture.join();
                frame = ClientSmokeTest.renderedFrames;
            }
            case 10 -> {
                if (ClientSmokeTest.renderedFrames < frame + 3) return false;
                require(rank.getTitle().getString().equals("\u597d\u53cb\u4efb\u52a1\u5b8c\u6210\u6570\u91cf"),
                        "Chinese title was not loaded");
                capture(game, output, "quest-rank-zh-1080");
                click(rank, "rank-disclosure");
            }
            case 11 -> {
                if (contains(rank, game.player.getGameProfile().getName())) return false;
                var server = game.getSingleplayerServer();
                UUID local = game.player.getUUID();
                fixture = server.submit(() -> verifySelectors(server.getPlayerList().getPlayer(local), false));
                click(rank, "rank-close");
            }
            case 12 -> {
                if (game.screen != players || !fixture.isDone()) return false;
                fixture.join();
                return true;
            }
            default -> throw new AssertionError();
        }
        step++;
        return false;
    }

    private static void prepare(ServerPlayer local) {
        var server = local.server;
        var data = QuestRankData.get(server);
        var progress = QuestProgressData.get(server);
        var board = server.getScoreboard();
        var teammate = FakePlayerFactory.get(server.overworld(), new GameProfile(TEAMMATE, "BuilderB"));
        try {
            for (String id : new String[]{"rank_fixture_b2", "rank_fixture_b3", "rank_fixture_live"}) {
                Files.createDirectories(QuestRepository.root());
                Files.writeString(QuestRepository.root().resolve(id + ".json"),
                        "{\"id\":\"" + id + "\",\"title\":\"" + id + "\",\"type\":\"guide\"}");
            }
            QuestRepository.reload();
        } catch (java.io.IOException failure) {
            throw new AssertionError(failure);
        }
        var team = board.addPlayerTeam("rank-fixture");
        board.addPlayerToTeam(local.getScoreboardName(), team);
        board.addPlayerToTeam(teammate.getScoreboardName(), team);
        QuestProgressData.global(server).rememberPlayer(TEAMMATE, "BuilderB");
        complete(local, "example_intro");
        require(progress.entry(TEAMMATE, QuestRepository.find("example_intro")) != null, "Team status not copied");
        require(data.count(TEAMMATE) == 0, "Shared status gave teammate rank credit");
        complete(teammate, "rank_fixture_b2");
        complete(teammate, "rank_fixture_b3");
        require(progress.entry(local.getUUID(), QuestRepository.find("rank_fixture_b2")) != null
                && progress.entry(local.getUUID(), QuestRepository.find("rank_fixture_b3")) != null, "Reverse sync missing");
        require(data.count(local.getUUID()) == 1 && data.count(TEAMMATE) == 2, "Expected personal counts 1 and 2");
        require(!data.record(local.getUUID(), local.getGameProfile().getName(), QuestBooks.activeId(),
                QuestRepository.find("example_intro").progressKey()), "Duplicate credit");
        data.setShared(TEAMMATE, "BuilderB", true);
        for (int i = 1; i <= 7; i++) {
            var id = new UUID(1, i);
            data.setShared(id, "Traveler" + i, true);
        }
        var loaded = QuestRankData.load(data.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        require(loaded.count(local.getUUID()) == 1 && loaded.count(TEAMMATE) == 2 && loaded.rank(TEAMMATE) == 1
                && !loaded.isShared(local.getUUID()), "World data did not round-trip");
        require(new QuestRankData().standings().isEmpty(), "New world inherited rankings");
    }

    private static void verifySelectors(ServerPlayer player, boolean visible) {
        try {
            var rank = QuestRankData.get(player.server).rank(player.getUUID());
            require((rank > 0) == visible, "Privacy switch did not persist on server");
            require(select(player, "1").isEmpty(), "Offline first place matched an online player");
            require(select(player, "1..6").contains(player) == visible, "Range ignored public rank");
            require(select(player, "n").isEmpty(), "Offline last place matched an online player");
            if (visible) {
                require(select(player, Integer.toString(rank)).contains(player), "Exact selector missed current rank");
                var data = QuestRankData.get(player.server);
                var publicRows = data.standings();
                for (var row : publicRows) {
                    if (!row.id().equals(player.getUUID())) data.setShared(row.id(), row.name(), false);
                }
                require(select(player, "n").contains(player) && select(player, "1").contains(player),
                        "Single public player must be both first and last");
                for (var row : publicRows) data.setShared(row.id(), row.name(), true);
            }
            try {
                select(player, "0");
                throw new AssertionError("Accepted rank zero");
            } catch (CommandSyntaxException expected) {
                // Expected for an invalid selector.
            }
        } catch (CommandSyntaxException failure) {
            throw new AssertionError(failure);
        }
    }

    private static java.util.List<ServerPlayer> select(ServerPlayer player, String range) throws CommandSyntaxException {
        return new EntitySelectorParser(new StringReader("@a[quest_rank=" + range + "]"), true).parse()
                .findPlayers(player.createCommandSourceStack().withPermission(4));
    }

    private static void complete(ServerPlayer player, String id) {
        String outcome = QuestRuntime.trigger(player, id, "complete", false);
        require(outcome.equals("completed"), "Quest completion failed for " + id + ": " + outcome);
    }

    private static boolean contains(Screen screen, String player) {
        return screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                .anyMatch(button -> button.styleId().startsWith("rank-row-") && button.getMessage().getString().contains(player));
    }

    private static StyledButton find(Screen screen, String id) {
        return screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                .filter(button -> button.styleId().equals(id)).findFirst().orElse(null);
    }

    private static void click(Screen screen, String id) {
        var button = find(screen, id);
        require(button != null, "Missing " + id);
        double x = button.getX() + button.getWidth() / 2.0, y = button.getY() + button.getHeight() / 2.0;
        require(screen.mouseClicked(x, y, 0), "Press not handled: " + id);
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
