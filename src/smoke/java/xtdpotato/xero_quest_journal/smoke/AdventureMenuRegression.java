package xtdpotato.xero_quest_journal.smoke;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.client.AnimatedQuestScreen;
import xtdpotato.xero_quest_journal.client.ClientPreferences;
import xtdpotato.xero_quest_journal.client.ClientQuestProgress;
import xtdpotato.xero_quest_journal.client.QuestScreen;
import xtdpotato.xero_quest_journal.client.StyledButton;
import xtdpotato.xero_quest_journal.core.io.QuestRepository;
import xtdpotato.xero_quest_journal.core.runtime.AdventureProfiles;
import xtdpotato.xero_quest_journal.core.runtime.QuestLocation;
import xtdpotato.xero_quest_journal.core.network.AdventureTimeNetwork.State;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;

final class AdventureMenuRegression {
    private static final String PACKAGE = "xtdpotato.xero_quest_journal.client.";
    private static final String NAME = "\u5c71\u9876\u961f\u53cb";
    private static final String QUEST = "main_menu_map_probe";
    private static final String SIGNATURE = "<b>\u5c71\u9876\u65e5\u5fd7</b>\n\u2605 \u266a";
    private static final QuestLocation DESTINATION = new QuestLocation(
            "coords", "minecraft:overworld", "", 110, 64, -75, 4, true);
    private static int step;
    private static long hoverStart;
    private static long mapOpenedAt;
    private static boolean trackingClicked;
    private static boolean journeyTrackingClicked;
    private static boolean soloClockStarted;
    private static long soloTarget;
    private static boolean cameraRoseGradually, cameraReturnedGradually;
    private static double playerY;
    private static boolean timeFinished;

    private AdventureMenuRegression() {}

    static boolean tick(Minecraft game, Path output) throws Exception {
        var screen = game.screen;
        switch (step) {
            case 0 -> {
                require(game.getWindow().getWidth() == 1920 && game.getWindow().getHeight() == 1080
                        && game.getWindow().getGuiScale() == 3, "Expected 1920x1080 GUI scale 3");
                var server = game.getSingleplayerServer();
                var id = game.player.getUUID();
                server.submit(() -> {
                    AdventureProfiles.get(server).edit(id, NAME, SIGNATURE, 2);
                    try {
                        Files.createDirectories(QuestRepository.root());
                        Files.writeString(QuestRepository.root().resolve(QUEST + ".json"), """
                                {"id":"%s","title":"Map marker","type":"side","defaultUnlocked":true,"trackable":true,
                                "triggers":[{"type":"location","item":"%s","count":1}]}
                                """.formatted(QUEST, DESTINATION.encode()));
                        QuestRepository.reload();
                        require(QuestRepository.find(QUEST) != null, "Could not load coordinate fixture");
                    } catch (java.io.IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                });
                game.setScreen(new InventoryScreen(game.player));
            }
            case 1 -> {
                var menu = button(screen, "adventure-main-menu");
                var quest = button(screen, "inventory-entry");
                var mail = button(screen, "mailbox-inventory-entry");
                require(menu.getWidth() == 20
                        && menu.getRight() <= quest.getX() && quest.getRight() <= mail.getX()
                        && menu.getY() == mail.getY(), "Embedded inventory icons are not aligned");
                capture(game, output, "inventory");
                click(screen, "adventure-main-menu");
            }
            case 2 -> {
                if (field(screen, "profile") == null) return false;
                var profile = (AdventureProfiles.View) field(screen, "profile");
                if (!profile.nickname().equals(NAME)) return false;
                require(number(screen, "right") == screen.width * 3 / 8
                        && number(screen, "bottom") == screen.height / 3, "Wrong drawer proportions");
                var preview = screen.getClass().getDeclaredMethod("signaturePreview", Component.class);
                preview.setAccessible(true);
                Component text = (Component) preview.invoke(null, Component.literal("First\nSecond\tThird"));
                require(text.getString().equals("First Second Third"), "Control glyph leaked into signature");
                require(button(screen, "adventure-close").getY() < button(screen, "adventure-camera").getY()
                        && button(screen, "adventure-camera").getY() < button(screen, "adventure-mail").getY()
                        && button(screen, "adventure-mail").getY() < button(screen, "adventure-time").getY()
                        && button(screen, "adventure-time").getY() < button(screen, "adventure-settings").getY(),
                        "Rail actions are out of order");
                capture(game, output, "home");
                ClientPreferences.get().reducedMotion = false;
                hoverStart = System.nanoTime();
                hover(game, button(screen, "adventure-tile-quests"));
            }
            case 3 -> {
                hover(game, button(screen, "adventure-tile-quests"));
                if (System.nanoTime() - hoverStart < 300_000_000L) return false;
                capture(game, output, "hover");
                ClientPreferences.get().reducedMotion = true;
                click(screen, "adventure-mail");
                require(game.screen.getClass().getSimpleName().equals("MailboxScreen"), "Mail button missed");
                game.setScreen(screen);
                ClientPreferences.get().reducedMotion = false;
                click(screen, "adventure-time");
            }
            case 4 -> {
                require(screen.getClass().getSimpleName().equals("AdventureTimeScreen"), "Time window missed");
                if (((AnimatedQuestScreen) screen).inputBlocked()) return false;
                dragClock(screen);
                hoverStart = System.nanoTime();
            }
            case 5 -> {
                if (System.nanoTime() - hoverStart < 200_000_000L) return false;
                capture(game, output, "time");
                playerY = game.player.getY();
                soloTarget = (long) field(screen, "target");
                click(screen, "adventure-time-confirm");
            }
            case 6 -> {
                var clock = clockState(screen);
                if (clock == null) return false;
                var camera = game.gameRenderer.getMainCamera();
                if (clock.phase() == 2) {
                    cameraRoseGradually |= camera.getPosition().y > playerY + 12 && camera.getPosition().y < 312;
                    require(Math.abs(game.player.getY() - playerY) < 2, "Clock moved the player vertically");
                    if (Math.abs(camera.getPosition().y - 320) > 1 || game.level.getDayTime() >= soloTarget) return false;
                    require(game.getSingleplayerServer().tickRateManager().tickrate() > 20, "Solo tick rate did not accelerate");
                    if (!soloClockStarted) capture(game, output, "time-running");
                    soloClockStarted = true;
                    return false;
                }
                if (clock.phase() != 3) return false;
                cameraReturnedGradually |= camera.getPosition().y > playerY + 12 && camera.getPosition().y < 312;
                require(soloClockStarted && cameraRoseGradually && clock.current() == soloTarget,
                        "Single-player target or rising animation was missed");
                require(game.getSingleplayerServer().tickRateManager().tickrate() == 20, "Single-player tick rate leaked");
                if (!screen.getClass().getSimpleName().equals("AdventureProfileScreen")) return false;
                require(cameraReturnedGradually, "Camera snapped back to the player");
                click(screen, "adventure-time");
            }
            case 7 -> {
                if (!timeFinished) {
                    require(screen.getClass().getSimpleName().equals("AdventureTimeScreen"), "Clock did not reopen");
                    if (((AnimatedQuestScreen) screen).inputBlocked()) return false;
                    double outside = screen.width / 4.0;
                    screen.mouseClicked(outside, 80, 0);
                    screen.mouseReleased(outside, 80, 0);
                    require(((AnimatedQuestScreen) screen).isClosing(), "Outside click did not start closing");
                    timeFinished = true;
                    return false;
                }
                if (screen.getClass().getSimpleName().equals("AdventureTimeScreen")) return false;
                ClientPreferences.get().reducedMotion = true;
                click(screen, "adventure-settings");
                require(game.screen instanceof PauseScreen, "Settings did not open vanilla pause menu");
                game.setScreen(null);
                ClientPreferences.get().reducedMotion = false;
                game.pauseGame(false);
                require(game.screen instanceof AnimatedQuestScreen
                        && game.screen.getClass().getSimpleName().equals("AdventureProfileScreen"),
                        "HUD pause did not open the drawer");
            }
            case 8 -> {
                if (((AnimatedQuestScreen) screen).inputBlocked()) return false;
                if (!ModList.get().isLoaded("xaeroworldmap") && !ModList.get().isLoaded("journeymap")) return true;
                ClientPreferences.get().reducedMotion = true;
                if (ModList.get().isLoaded("xaeroworldmap")) click(screen, "adventure-tile-xaero");
                else game.setScreen(null);
            }
            case 9 -> {
                if (ModList.get().isLoaded("xaeroworldmap")) {
                    require(screen != null && screen.getClass().getName().equals("xaero.map.gui.GuiMap"),
                            "Xaero map tile did not open the map");
                    game.setScreen(null);
                    game.pauseGame(false);
                    game.setScreen(QuestScreen.task(game.screen, QUEST));
                    mapOpenedAt = System.nanoTime();
                }
            }
            case 10 -> {
                if (ModList.get().isLoaded("xaeroworldmap")) {
                    if (!trackingClicked) {
                        if (System.nanoTime() - mapOpenedAt > 9_000_000_000L)
                            throw new AssertionError("Coordinate quest was not ready to track");
                        if (!button(screen, "track").active) return false;
                        click(screen, "track");
                        trackingClicked = true;
                        return false;
                    }
                    if (!screenIs(screen, "xaero.map.gui.GuiMap")
                            && System.nanoTime() - mapOpenedAt < 12_000_000_000L) return false;
                    require(screen != null && screen.getClass().getName().equals("xaero.map.gui.GuiMap"),
                            "Xaero coordinate request did not open the map");
                    require(ClientQuestProgress.isTracked(QUEST), "Quest tracking did not reach the client");
                    if (Math.abs((double) field(screen, "cameraX") - DESTINATION.x()) > 1
                            || Math.abs((double) field(screen, "cameraZ") - DESTINATION.z()) > 1) return false;
                    capture(game, output, "xaero-target");
                    game.setScreen(null);
                }
                if (!ModList.get().isLoaded("journeymap")) return true;
                game.pauseGame(false);
                click(game.screen, "adventure-tile-journeymap");
                mapOpenedAt = System.nanoTime();
            }
            case 11 -> {
                if (dismissJourneyIntro(screen)) return false;
                if (!screenIs(screen, "journeymap.client.ui.fullscreen.Fullscreen")
                        && System.nanoTime() - mapOpenedAt < 3_000_000_000L) return false;
                require(screen != null && screen.getClass().getName().equals("journeymap.client.ui.fullscreen.Fullscreen"),
                        "JourneyMap tile did not open the map. Screen: " + (screen == null ? "HUD" : screen.getClass()));
                if (ModList.get().isLoaded("xaeroworldmap")) openTracked(screen, "journeymap");
                else game.setScreen(QuestScreen.task(null, QUEST));
                mapOpenedAt = System.nanoTime();
            }
            case 12 -> {
                if (!ModList.get().isLoaded("xaeroworldmap") && !journeyTrackingClicked) {
                    if (System.nanoTime() - mapOpenedAt > 9_000_000_000L)
                        throw new AssertionError("JourneyMap coordinate quest was not ready to track");
                    if (!button(screen, "track").active) return false;
                    click(screen, "track");
                    journeyTrackingClicked = true;
                    mapOpenedAt = System.nanoTime();
                    return false;
                }
                if (dismissJourneyIntro(screen)) return false;
                if (!screenIs(screen, "journeymap.client.ui.fullscreen.Fullscreen")
                        && System.nanoTime() - mapOpenedAt < 3_000_000_000L) return false;
                require(screenIs(screen, "journeymap.client.ui.fullscreen.Fullscreen"),
                        "JourneyMap coordinate request did not open the map");
                double x = (double) screen.getClass().getMethod("getCenterBlockX", boolean.class).invoke(screen, false);
                double z = (double) screen.getClass().getMethod("getCenterBlockZ", boolean.class).invoke(screen, false);
                require(Math.abs(x - DESTINATION.x()) <= 1 && Math.abs(z - DESTINATION.z()) <= 1,
                        "JourneyMap did not center on the quest");
                capture(game, output, "journeymap-target");
                return true;
            }
            default -> throw new AssertionError("Unexpected adventure menu stage");
        }
        return advance();
    }

    private static boolean advance() {
        XeroQuestJournal.LOGGER.info("Adventure menu verified stage {}", step++);
        return false;
    }

    static void dragClock(Screen screen) throws Exception {
        int x = number(screen, "centerX"), y = number(screen, "centerY"), r = number(screen, "radius") - 5;
        require(!button(screen, "adventure-time-confirm").visible, "Confirm should be hidden until adjusted");
        require(screen.mouseClicked(x, y - r, 0), "Clock missed press");
        require(screen.mouseDragged(x + r, y, 0, r, r), "Clock missed clockwise drag");
        require(screen.mouseReleased(x + r, y, 0), "Clock missed release");
        require(button(screen, "adventure-time-confirm").visible, "Clock selection did not change");
    }

    static State clockState(Screen screen) throws Exception {
        var field = Class.forName(PACKAGE + "AdventureTimeScreen").getDeclaredField("state");
        field.setAccessible(true);
        return (State) field.get(screen);
    }

    private static boolean dismissJourneyIntro(Screen screen) {
        if (!screenIs(screen, "journeymap.client.ui.dialog.about.AboutScreen")) return false;
        require(screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0), "Could not close JourneyMap onboarding");
        return true;
    }

    private static boolean screenIs(Screen screen, String name) {
        return screen != null && screen.getClass().getName().equals(name);
    }

    private static void openTracked(Screen screen, String map) throws Exception {
        var open = Class.forName(PACKAGE + "OptionalMapBridge")
                .getDeclaredMethod("openAfterClose", Screen.class, String.class, QuestLocation.class);
        open.setAccessible(true);
        open.invoke(null, screen, map, DESTINATION);
        Minecraft.getInstance().setScreen(null);
    }

    private static StyledButton button(Screen screen, String id) {
        return screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                .filter(button -> button.styleId().equals(id)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing button " + id));
    }

    static void click(Screen screen, String id) {
        var button = button(screen, id);
        double x = button.getX() + button.getWidth() / 2.0, y = button.getY() + button.getHeight() / 2.0;
        require(button.active && screen.mouseClicked(x, y, 0), "Could not press " + id);
        screen.mouseReleased(x, y, 0);
    }

    private static void hover(Minecraft game, StyledButton button) throws Exception {
        var x = game.mouseHandler.getClass().getDeclaredField("xpos");
        var y = game.mouseHandler.getClass().getDeclaredField("ypos");
        x.setAccessible(true);
        y.setAccessible(true);
        x.setDouble(game.mouseHandler, (button.getX() + button.getWidth() / 2.0) * game.getWindow().getScreenWidth()
                / game.getWindow().getGuiScaledWidth());
        y.setDouble(game.mouseHandler, (button.getY() + button.getHeight() / 2.0) * game.getWindow().getScreenHeight()
                / game.getWindow().getGuiScaledHeight());
    }

    private static void capture(Minecraft game, Path output, String scene) throws Exception {
        Files.createDirectories(output);
        String mode = System.getProperty("xero.adventureMenuTestMode", "base");
        try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
            image.writeToFile(output.resolve("adventure-menu-" + mode + "-" + scene + "-1080.png"));
        }
    }

    private static Object field(Object target, String name) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static int number(Object target, String name) throws Exception {
        var method = target.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return (int) method.invoke(target);
    }

    private static void require(boolean check, String message) {
        if (!check) throw new AssertionError(message);
    }
}
