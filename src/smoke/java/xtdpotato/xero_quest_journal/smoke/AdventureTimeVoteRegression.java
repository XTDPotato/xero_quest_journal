package xtdpotato.xero_quest_journal.smoke;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.phys.Vec3;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.client.AnimatedQuestScreen;
import xtdpotato.xero_quest_journal.client.ClientPreferences;

import java.nio.file.Files;
import java.nio.file.Path;

import static xtdpotato.xero_quest_journal.core.network.AdventureTimeNetwork.*;

final class AdventureTimeVoteRegression {
    private static int step, previousId;
    private static long nextRequest, lastClock;
    private static boolean raised, moved;
    private static Vec3 startPosition;
    private static int loggedId, loggedPhase = -1;

    private AdventureTimeVoteRegression() {}

    static boolean tick(Minecraft game, boolean host) throws Exception {
        State state = AdventureMenuRegression.clockState(game.screen);
        int phase = state == null ? IDLE : state.phase();
        int id = state == null ? 0 : state.id();
        if (id != loggedId || phase != loggedPhase) {
            loggedId = id;
            loggedPhase = phase;
            XeroQuestJournal.LOGGER.info("World clock {} state {} phase {} stage {}",
                    host ? "host" : "peer", id, phase, step);
        }
        if (game.getConnection().getOnlinePlayers().size() != 2 && step == 0) return false;
        if (host) {
            switch (step) {
                case 0 -> { if (!request(game)) return false; }
                case 1 -> {
                    if (phase != TIED) return false;
                    require(state.yes() == 1 && state.no() == 1 && state.voters() == 2, "One of two approvals did not tie");
                    checkNormalTicks(game);
                    capture(game, "tie");
                    nextRequest = System.nanoTime() + 3_250_000_000L;
                }
                case 2 -> { if (!request(game)) return false; }
                case 3 -> {
                    if (phase == RUNNING) {
                        checkNormalTicks(game);
                        require(state.yes() == 2 && state.voters() == 2, "Clock ran without a strict majority");
                        if (game.gameRenderer.getMainCamera().getPosition().y >= 319 && !raised) {
                            raised = true;
                            capture(game, "running");
                        }
                        return false;
                    }
                    if (phase != FINISHED) return false;
                    require(raised && state.current() == state.target(), "Camera or target was missed");
                    nextRequest = System.nanoTime() + 3_250_000_000L;
                }
                case 4 -> { if (!request(game)) return false; }
                case 5 -> {
                    if (phase != RUNNING) return false;
                    var server = game.getSingleplayerServer();
                    var playerId = game.player.getUUID();
                    server.execute(() -> {
                        var player = server.getPlayerList().getPlayer(playerId);
                        player.hurt(player.damageSources().fellOutOfWorld(), 1F);
                    });
                }
                case 6 -> {
                    if (phase != INTERRUPTED || isClock(game.screen)) return false;
                    checkNormalTicks(game);
                    return true;
                }
                default -> throw new AssertionError("Unexpected clock host step");
            }
        } else {
            switch (step) {
                case 0, 2 -> {
                    if (phase != VOTE || !state.canVote() || state.id() == previousId) return false;
                    if (step == 0) {
                        if (!openClock(game)) return false;
                        capture(game, "vote-reject");
                        AdventureMenuRegression.click(game.screen, "adventure-time-no");
                        game.setScreen(null);
                    } else {
                        game.setScreen(null);
                        game.getConnection().sendCommand("xero_quest time vote " + state.id() + " yes");
                    }
                    previousId = state.id();
                }
                case 1 -> { if (phase != TIED) return false; }
                case 3 -> {
                    if (phase == RUNNING) {
                        require(game.screen == null, "Voting took control of the peer's screen: " + game.screen);
                        require(game.gameRenderer.getMainCamera().getPosition().y < 319, "Peer's camera moved to the sky");
                        require(game.level.tickRateManager().tickrate() == 20, "Peer gameplay tick rate changed");
                        require(state.current() >= lastClock, "Synchronized clock ran backwards");
                        lastClock = state.current();
                        if (startPosition == null) startPosition = game.player.position();
                        game.options.keyUp.setDown(true);
                        moved |= game.player.position().distanceTo(startPosition) > .25;
                        return false;
                    }
                    if (phase != FINISHED) return false;
                    game.options.keyUp.setDown(false);
                    require(moved && game.level.getDayTime() >= state.target(), "Peer movement or time sync failed");
                }
                case 4 -> {
                    if (phase != VOTE || !state.canVote() || state.id() == previousId) return false;
                    game.getConnection().sendCommand("xero_quest time vote " + state.id() + " yes");
                }
                case 5 -> {
                    if (phase != INTERRUPTED) return false;
                    require(state.current() < state.target(), "Damage failed to stop the advance");
                    return true;
                }
                default -> throw new AssertionError("Unexpected clock peer step");
            }
        }
        XeroQuestJournal.LOGGER.info("World clock {} verified stage {}", host ? "host" : "peer", step++);
        return false;
    }

    private static boolean request(Minecraft game) throws Exception {
        if (System.nanoTime() < nextRequest || !openClock(game)) return false;
        AdventureMenuRegression.dragClock(game.screen);
        AdventureMenuRegression.click(game.screen, "adventure-time-confirm");
        return true;
    }

    private static boolean openClock(Minecraft game) {
        if (isClock(game.screen)) return !((AnimatedQuestScreen) game.screen).inputBlocked();
        ClientPreferences.get().reducedMotion = false;
        if (game.screen == null) game.pauseGame(false);
        if (game.screen instanceof AnimatedQuestScreen menu && !menu.inputBlocked()
                && menu.getClass().getSimpleName().equals("AdventureProfileScreen"))
            AdventureMenuRegression.click(menu, "adventure-time");
        return false;
    }

    private static boolean isClock(Screen screen) {
        return screen != null && screen.getClass().getSimpleName().equals("AdventureTimeScreen");
    }

    private static void checkNormalTicks(Minecraft game) {
        require(game.getSingleplayerServer().tickRateManager().tickrate() == 20, "Multiplayer tick rate changed");
    }

    private static void capture(Minecraft game, String scene) throws Exception {
        Path output = Path.of(System.getProperty("xero.testOutput", "build/verification"));
        Files.createDirectories(output);
        try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
            image.writeToFile(output.resolve("adventure-time-" + scene + "-1080.png"));
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
