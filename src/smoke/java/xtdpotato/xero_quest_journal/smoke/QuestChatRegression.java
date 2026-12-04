package xtdpotato.xero_quest_journal.smoke;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.client.AnimatedQuestScreen;
import xtdpotato.xero_quest_journal.client.ClientPreferences;
import xtdpotato.xero_quest_journal.client.QuestKeyMappings;
import xtdpotato.xero_quest_journal.client.SmoothTextBox;
import xtdpotato.xero_quest_journal.client.StyledButton;
import xtdpotato.xero_quest_journal.core.QuestConfig;
import xtdpotato.xero_quest_journal.core.io.QuestChatHistory;
import xtdpotato.xero_quest_journal.core.network.QuestChatNetwork;
import xtdpotato.xero_quest_journal.core.network.QuestChatNetwork.Line;
import xtdpotato.xero_quest_journal.core.network.QuestChatNetwork.View;
import xtdpotato.xero_quest_journal.core.runtime.AdventureProfiles;
import xtdpotato.xero_quest_journal.core.runtime.AdventureProgress;
import xtdpotato.xero_quest_journal.core.runtime.QuestRuntime;
import xtdpotato.xero_quest_journal.core.io.QuestRepository;

import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

@EventBusSubscriber(modid = XeroQuestJournal.MOD_ID, value = Dist.CLIENT)
public final class QuestChatRegression {
    private static final String HELLO = "\u4f60\u597d \u2605 \u266a | World";
    private static final String PARTY = "\u961f\u4f0d2";
    private static final String PRIVATE = "\u5192\u9669\u8ba1\u5212 \u2192 \u5c71\u9876";
    private static final String FINISH = "After unblocking";
    private static final String HUD_MESSAGE = "See you at the summit!";
    private static final String EMOTE_DRAFT = "Emote check";
    private static final long START = System.nanoTime();
    private static int stage, ticks;
    private static boolean listening, finished, configured, connecting;
    private static boolean openingChat;
    private static Screen chat;
    private static String partner;
    private static Screen personal;
    private static QuestChatHistory.Message rejoin;
    private static int motionStep;
    private static long motionSince;
    private static boolean capturedChatExit;
    private static boolean restoredRecallDraft;
    private static int emoteStep, peerEmoteStep;
    private static long emoteAction, peerEmoteAction;
    private static String emoteId;
    private static java.util.concurrent.CompletableFuture<Void> adventureCheck;
    private static final String PROFILE_SIGNATURE = "<b>\u5c71\u9876\u65e5\u5fd7</b>\n\u2605 \u266a";

    private QuestChatRegression() {}

    static void openHost(Minecraft game) throws Exception {
        if (listening) return;
        var server = game.getSingleplayerServer();
        server.setUsesAuthentication(false);
        server.getConnection().startTcpServerListener(InetAddress.getByName("127.0.0.1"),
                Integer.getInteger("xero.questChatPort", 25748));
        listening = true;
        XeroQuestJournal.LOGGER.info("XERO_CHAT_LISTENING");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(ClientTickEvent.Post event) {
        boolean host = Boolean.getBoolean("xero.questChatHost"), peer = Boolean.getBoolean("xero.questChatPeer");
        if ((!host && !peer) || finished) return;
        var game = Minecraft.getInstance();
        try {
            require(System.nanoTime() - START < 150_000_000_000L, "Timed out");
            if (peer && !connecting && game.getOverlay() == null
                    && (stage == 0 || Files.exists(runSignal(game, "peer-reconnect")))) {
                connecting = true;
                game.options.guiScale().set(3);
                game.options.pauseOnLostFocus = false;
                game.resizeDisplay();
                String address = "127.0.0.1:" + Integer.getInteger("xero.questChatPort", 25748);
                ConnectScreen.startConnecting(new TitleScreen(), game, ServerAddress.parseString(address),
                        new ServerData("Local chat test", address, ServerData.Type.LAN), false, null);
            }
            if (game.player == null || game.level == null || game.getOverlay() != null || host && !listening) return;
            if (chat == null && openingChat && game.screen != null
                    && game.screen.getClass().getSimpleName().equals("QuestChatScreen"))
                chat = game.screen;
            if (!configured) {
                game.options.pauseOnLostFocus = false;
                game.options.guiScale().set(3);
                game.options.renderDistance().set(4);
                game.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                game.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                game.getToasts().clear();
                game.resizeDisplay();
                require(game.getWindow().getWidth() == 1920 && game.getWindow().getHeight() == 1080
                        && game.getWindow().getGuiScale() == 3, "Expected 1920x1080 GUI scale 3");
                ClientPreferences.get().reducedMotion = true;
                configured = true;
            }
            if (Boolean.getBoolean("xero.adventureTimeVoteTest")) {
                if (AdventureTimeVoteRegression.tick(game, host)) {
                    finished = true;
                    XeroQuestJournal.LOGGER.info(host ? "XERO_TIME_HOST_PASS" : "XERO_TIME_PEER_PASS");
                    game.stop();
                }
                return;
            }
            if (Boolean.getBoolean("xero.modTransferTest")) {
                if (QuestModTransferRegression.tick(game, host))
                    finish(game, host ? "XERO_MOD_HOST_PASS" : "XERO_MOD_PEER_PASS");
                return;
            }
            if (chat == null) {
                if (game.getConnection().getOnlinePlayers().size() < 2 || openingChat) return;
                var other = game.getConnection().getOnlinePlayers().stream()
                        .filter(info -> !info.getProfile().getId().equals(game.player.getUUID())).findFirst().orElseThrow();
                partner = other.getProfile().getId().toString();
                var notes = new java.util.LinkedHashMap<>(ClientPreferences.get().questPlayerNotes);
                notes.put(partner, "\u5c71\u9876\u961f\u53cb");
                ClientPreferences.get().questPlayerNotes = notes;
                if (host) {
                    var server = game.getSingleplayerServer();
                    server.execute(() -> {
                        var board = server.getScoreboard();
                        var team = board.addPlayerTeam(PARTY);
                        team.setDisplayName(Component.literal("\u7ea2\u77f3\u961f"));
                        server.getPlayerList().getPlayers().forEach(player ->
                                board.addPlayerToTeam(player.getGameProfile().getName(), team));
                    });
                }
                game.setScreen(null);
                openingChat = true;
                require(QuestKeyMappings.OPEN_CHAT.matches(GLFW.GLFW_KEY_ENTER, 0), "Enter is not bound to chat");
                net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM
                        .getOrCreate(GLFW.GLFW_KEY_ENTER));
                return;
            }
            if (host && stage == 59 && !capturedChatExit && game.screen == chat
                    && chat instanceof AnimatedQuestScreen animated && animated.isClosing()
                    && animated.animationPosition() > .1 && animated.animationPosition() < .9) {
                capture(game, "chat-sliding-out-1080.png");
                capturedChatExit = true;
            }
            ticks++;
            if (ticks < 9) return;
            View view = (View) field(chat, "view");
            if (view == null) return;
            if (host ? host(game, view) : peer(game, view)) {
                XeroQuestJournal.LOGGER.info("Journal chat {} test passed stage {}", host ? "host" : "peer", stage);
                stage++;
                ticks = 0;
            }
        } catch (Throwable failure) {
            finished = true;
            XeroQuestJournal.LOGGER.error("XERO_CHAT_FAIL at stage {}", stage, failure);
            game.stop();
        }
    }

    private static boolean host(Minecraft game, View view) throws Exception {
        switch (stage) {
            case 0 -> {
                if (!view.partyId().equals(PARTY) || !verifyComposerTools(game, view)) return false;
                send(HELLO);
            }
            case 1 -> {
                if (line(view, HELLO) == null) return false;
                Path world = game.getSingleplayerServer().getWorldPath(LevelResource.ROOT)
                        .resolve("xero_quest_journal/chat_history/_world.json");
                require(Files.readString(world).contains(HELLO), "World history path");
                select("all");
            }
            case 2 -> { if (!current(view, "all")) return false; send("All server players"); }
            case 3 -> {
                if (line(view, "All server players") == null) return false;
                require(Files.readString(folder().resolve("_all.json")).contains("All server players"), "All history path");
                select("party");
            }
            case 4 -> { if (!current(view, "party")) return false; send("Party members"); }
            case 5 -> {
                if (line(view, "Party members") == null) return false;
                String party = Files.readString(folder().resolve(QuestChatHistory.partyFile(PARTY)));
                require(party.contains(PARTY) && party.contains("\u7ea2\u77f3\u961f") && party.contains("Party members"),
                        "Unicode party metadata");
                select(partner);
            }
            case 6 -> {
                var ready = line(view, "Ready");
                if (!current(view, partner) || ready == null || !verifyChatMotion(game, ready)) return false;
                send(PRIVATE);
            }
            case 7 -> {
                var message = line(view, PRIVATE);
                if (message == null || line(view, "Received") == null) return false;
                click("recall:" + message.message().id(), 0);
            }
            case 8 -> {
                var message = line(view, PRIVATE);
                if (message == null || field(chat, "menu") == null) return false;
                click("menu:recall", 0);
            }
            case 9 -> {
                var message = line(view, PRIVATE);
                if (message == null || !message.message().recalled()) return false;
                String edit = "reedit:" + message.message().id();
                if (!restoredRecallDraft) {
                    capture(game, "chat-recalled-1080.png");
                    click(edit, 0);
                    require(composer().getValue().equals(PRIVATE), "Re-edit failed to restore text");
                    restoredRecallDraft = true;
                    return false;
                }
                require(!visible(edit), "Re-edit button stayed visible after the draft was restored");
                capture(game, "chat-recalled-edited-1080.png");
                composer().setValue("");
                var ready = line(view, "Received");
                click("avatar:" + ready.message().id(), 1);
            }
            case 10 -> {
                capture(game, "chat-player-menu-1080.png");
                click("menu:details", 0);
            }
            case 11 -> {
                if (field(game.screen, "profile") == null) return false;
                capture(game, "adventure-player-details-1080.png");
                clickButton(game.screen, "adventure-copy");
                require(game.screen.mouseClicked(3, 3, 0) && game.screen.mouseReleased(3, 3, 0),
                        "Outside click did not close profile");
            }
            case 12 -> {
                require(game.keyboardHandler.getClipboard().equals("ChatPeer"), "Player details copy failed");
                var message = line(view, PRIVATE);
                require(message != null && message.message().recalled()
                        && !visible("reedit:" + message.message().id()), "Reopened chat offered re-edit again");
                openMenu();
            }
            case 13 -> { if (!visible("menu:teleport")) return false; click("menu:teleport", 0); }
            case 14 -> {
                if (!kind(view, "accepted")) return false;
                require(game.player.position().distanceToSqr(game.level.players().stream().filter(p ->
                        p.getStringUUID().equals(partner)).findFirst().orElseThrow().position()) < 9, "Teleport destination");
                openMenu();
            }
            case 15 -> { if (!visible("menu:teleport")) return false; click("menu:teleport", 0); }
            case 16 -> {
                if (!field(chat, "status").equals("teleport_cooldown") || ticks < 100) return false;
                openMenu();
            }
            case 17 -> { if (!visible("menu:teleport")) return false; click("menu:teleport", 0); }
            case 18 -> {
                if (!kind(view, "denied") || ticks < 105) return false;
                openMenu();
            }
            case 19 -> { if (!visible("menu:teleport")) return false; click("menu:teleport", 0); }
            case 20 -> {
                if (line(view, "Expired") == null || ticks < 105) return false;
                openMenu();
            }
            case 21 -> { if (!visible("menu:teleport")) return false; click("menu:teleport", 0); }
            case 22 -> {
                if (!kind(view, "muted") || ticks < 105) return false;
                openMenu();
            }
            case 23 -> { if (!visible("menu:teleport")) return false; click("menu:teleport", 0); }
            case 24 -> {
                if (!field(chat, "status").equals("teleport_muted")) return false;
                openMenu();
            }
            case 25 -> click("menu:block", 0);
            case 26 -> {
                if (!view.blocked()) return false;
                require(!composer().active, "Sender could still send after blocking");
                if (ticks < 30) return false;
                openMenu();
            }
            case 27 -> click("menu:block", 0);
            case 28 -> {
                if (view.blocked() || !kind(view, "unblocked")) return false;
                send(FINISH);
            }
            case 29 -> {
                if (line(view, "Confirmed") == null) return false;
                select("all");
            }
            case 30 -> {
                if (!current(view, "all")) return false;
                require(line(view, PRIVATE) == null, "Private text leaked to all channel");
                Files.writeString(folder().resolve("_all.json"), "{bad json");
            }
            case 31 -> {
                if (!field(chat, "status").equals("reset")) return false;
                require(view.lines().isEmpty() && Files.readString(folder().resolve("_all.json")).contains("\"messages\": []"),
                        "Corrupt history was not reset");
                require(Files.isRegularFile(folder().resolve(game.player.getUUID() + ".json")), "Personal file missing");
                var server = game.getSingleplayerServer();
                var id = game.player.getUUID();
                adventureCheck = server.submit(() -> verifyAdventure(server.getPlayerList().getPlayer(id)));
                game.setScreen(new InventoryScreen(game.player));
            }
            case 32 -> {
                if (!adventureCheck.isDone()) return false;
                adventureCheck.join();
                ClientPreferences.get().reducedMotion = false;
                require(AnimatedQuestScreen.popupAnimationMillis() == 200, "Default popup duration changed");
                clickButton(game.screen, "adventure-main-menu");
                personal = game.screen;
                require(field(personal, "drawer").equals(true)
                        && ((AnimatedQuestScreen) personal).inputBlocked(), "Main Menu drawer had no animated entrance");
            }
            case 33 -> {
                var profile = (AdventureProfiles.View) field(personal, "profile");
                if (profile == null || ((AnimatedQuestScreen) personal).inputBlocked()) return false;
                require(profile.rank() == 60 && profile.worldLevel() == 8 && profile.units() == 100,
                        "Rank or overflow missing from main menu");
                capture(game, "adventure-main-menu-1080.png");
                clickButton(game.screen, "adventure-edit");
                require(((AnimatedQuestScreen) game.screen).inputBlocked(), "Profile editor skipped its entrance");
            }
            case 34 -> {
                if (((AnimatedQuestScreen) game.screen).inputBlocked()) return false;
                capture(game, "adventure-edit-menu-1080.png");
                ClientPreferences.get().reducedMotion = true;
                clickButton(game.screen, "adventure-AVATAR");
            }
            case 35 -> {
                if (field(game.screen, "state") == null) return false;
                capture(game, "adventure-avatar-1080.png");
                var look = game.screen;
                look.setFocused(null);
                for (int i = 0; i < 2; i++) look.keyPressed(GLFW.GLFW_KEY_RIGHT, 0, 0);
                require(!button(look, "look-use").active, "Locked avatar was equippable");
                look.keyPressed(GLFW.GLFW_KEY_RIGHT, 0, 0);
                require(button(look, "look-use").active, "Unlocked avatar was not equippable");
                clickButton(look, "look-use");
            }
            case 36 -> {
                if (game.screen != personal) {
                    if (game.screen.getClass().getSimpleName().equals("AdventureLookScreen")) {
                        var appearance = (xtdpotato.xero_quest_journal.core.network.AdventureProfileNetwork.LookState)
                                field(game.screen, "state");
                        if (!appearance.selected().avatar().equals("regression_emerald")) return false;
                        game.screen.onClose();
                    }
                    game.screen.onClose();
                }
                if (!profile().appearance().avatar().equals("minecraft:emerald")) return false;
                clickButton(game.screen, "adventure-edit");
                clickButton(game.screen, "adventure-CARD");
            }
            case 37 -> {
                capture(game, "adventure-namecard-1080.png");
                clickButton(game.screen, "adventure-option-3");
                clickButton(game.screen, "adventure-confirm");
            }
            case 38 -> {
                if (profile().card() != 3) return false;
                clickButton(game.screen, "adventure-edit");
                clickButton(game.screen, "adventure-EDIT");
            }
            case 39 -> {
                ((net.minecraft.client.gui.components.EditBox) field(game.screen, "nicknameField")).setValue("Redstone Pilot");
                clickButton(game.screen, "adventure-confirm");
            }
            case 40 -> {
                if (!profile().nickname().equals("Redstone Pilot")) return false;
                clickButton(game.screen, "adventure-edit");
                clickButton(game.screen, "adventure-SIGNATURE");
            }
            case 41 -> {
                ((SmoothTextBox) field(game.screen, "signatureField")).setValue(PROFILE_SIGNATURE);
                clickButton(game.screen, "adventure-fullscreen");
                require(((SmoothTextBox) field(game.screen, "signatureField")).getValue().equals(PROFILE_SIGNATURE),
                        "Fullscreen lost signature");
            }
            case 42 -> {
                capture(game, "adventure-signature-full-1080.png");
                clickButton(game.screen, "adventure-confirm");
            }
            case 43 -> {
                if (!profile().signature().equals(PROFILE_SIGNATURE)) return false;
                clickButton(game.screen, "adventure-world");
            }
            case 44 -> {
                capture(game, "adventure-world-level-1080.png");
                clickButton(game.screen, "adventure-breakthrough");
            }
            case 45 -> {
                if (profile().worldLevel() != 9) return false;
                clickButton(game.screen, "adventure-world");
                clickButton(game.screen, "adventure-adjust");
            }
            case 46 -> {
                capture(game, "adventure-world-adjust-1080.png");
                clickButton(game.screen, "adventure-confirm");
            }
            case 47 -> {
                if (profile().worldLevel() != 8) return false;
                require(profile().adjustAfter() > System.currentTimeMillis(), "Cooldown was not set");
                clickButton(game.screen, "adventure-redeem");
            }
            case 48 -> {
                if (profile().units() >= 100) return false;
                require(profile().xp() == AdventureProgress.MAX_XP, "Redemption changed capped XP");
                if (!verifyCamera(game)) return false;
                game.setScreen(null);
                net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM
                        .getOrCreate(GLFW.GLFW_KEY_ENTER));
            }
            case 49 -> {
                if (game.screen == null || game.screen == chat) return false;
                chat = game.screen;
                require(field(chat, "channel").equals("all"), "Enter opened the wrong conversation");
            }
            case 50 -> {
                if (!current(view, "all")) return false;
                var person = view.people().stream().filter(p -> p.id().toString().equals(partner)).findFirst().orElse(null);
                if (person == null || person.online()) return false;
                select(partner);
            }
            case 51 -> {
                if (!current(view, partner) || line(view, "Confirmed") == null) return false;
                capture(game, "chat-offline-history-1080.png");
                game.setScreen(null);
                ClientPreferences.get().reducedMotion = false;
                game.player.setYRot(game.player.getYRot() + 150);
                game.player.setXRot(-8);
                Files.createFile(runSignal(game, "peer-reconnect"));
            }
            case 52 -> {
                if (game.getConnection().getOnlinePlayers().size() < 2) return false;
                Path world = game.getSingleplayerServer().getWorldPath(LevelResource.ROOT)
                        .resolve("xero_quest_journal/chat_history/_world.json");
                var history = new com.google.gson.Gson().fromJson(Files.readString(world), QuestChatHistory.History.class);
                var logins = history.messages().stream().filter(message -> message.kind().equals("joined")
                        && message.sender().toString().equals(partner)).toList();
                if (logins.size() < 2) return false;
                rejoin = logins.getLast();
                Object notice = hudEntry(rejoin.id(), null);
                if (notice == null || !hudVisible() || !hudAtFullOpacity(notice)) return false;
                require(field(notice, "timestamp").equals(rejoin.time()), "HUD login timestamp differs from world history");
                capture(game, "chat-player-rejoined-1080.png");
            }
            case 53 -> {
                Object message = hudEntry(null, HUD_MESSAGE);
                if (message == null || !hudVisible() || !hudAtFullOpacity(message)) return false;
                capture(game, "chat-hud-1080.png");
            }
            case 54 -> {
                if (hudVisible()) return false;
                openChat();
            }
            case 55 -> {
                if (game.screen == null || game.screen == chat) return false;
                chat = game.screen;
                require(field(chat, "channel").equals(partner), "Enter did not restore the private conversation");
            }
            case 56 -> {
                if (!current(view, partner) || line(view, hudMessage()) == null) return false;
                require(view.people().stream().anyMatch(person -> person.id().toString().equals(partner)
                        && person.online()), "Rejoined contact still shown as offline");
                select("world");
            }
            case 57 -> {
                if (!current(view, "world")) return false;
                require(view.lines().stream().anyMatch(row -> row.message().equals(rejoin)),
                        "HUD login notice missing from world timeline");
                require(line(view, emoteMessage()) != null, "Custom emote missing after reopening chat history");
            }
            case 58 -> {
                if (((AnimatedQuestScreen) chat).inputBlocked()) return false;
                double outside = chat.width * 2 / 3 + 1, y = chat.height / 2.;
                require(chat.mouseClicked(outside, y, 0), "Outside click not captured");
                require(!((AnimatedQuestScreen) chat).isClosing(), "Chat closed before mouse release");
                require(chat.mouseReleased(outside, y, 0), "Outside release not captured");
                requireClosing(game);
            }
            case 59 -> {
                if (game.screen != null) return false;
                openChat();
            }
            case 60 -> {
                if (!useReopenedChat(game)) return false;
                require(chat.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0), "Escape did not close chat");
                requireClosing(game);
            }
            case 61 -> {
                if (game.screen != null) return false;
                openChat();
            }
            case 62 -> {
                if (!useReopenedChat(game)) return false;
                clickButton(chat, "chat-back");
                requireClosing(game);
            }
            case 63 -> {
                if (game.screen != null) return false;
                Files.createFile(runSignal(game, "host-verified"));
            }
            case 64 -> {
                if (game.getConnection().getOnlinePlayers().size() > 1) return false;
                finish(game, "XERO_CHAT_HOST_PASS");
            }
            default -> throw new AssertionError("Invalid host stage");
        }
        return true;
    }

    private static AdventureProfiles.View profile() throws Exception {
        return (AdventureProfiles.View) field(personal, "profile");
    }

    private static void verifyAdventure(net.minecraft.server.level.ServerPlayer player) {
        var server = player.server;
        var data = AdventureProfiles.get(server);
        var id = player.getUUID();
        int vanilla = player.totalExperience;
        try {
            Files.createDirectories(QuestRepository.root());
            for (int stage = 1; stage <= 9; stage++) {
                String key = "adventure_breakthrough_" + stage;
                Files.writeString(QuestRepository.root().resolve(key + ".json"),
                        "{\"id\":\"" + key + "\",\"title\":\"Breakthrough " + stage + "\",\"type\":\"guide\"}");
            }
            Files.writeString(QuestRepository.root().resolve("adventure_xp_fixture.json"),
                    "{\"id\":\"adventure_xp_fixture\",\"title\":\"Adventure XP\",\"type\":\"guide\","
                            + "\"rewards\":[{\"type\":\"adventure_xp\",\"count\":9025}]}");
            QuestRepository.reload();
        } catch (java.io.IOException failure) {
            throw new AssertionError(failure);
        }
        require(QuestRuntime.trigger(player, "adventure_xp_fixture", "complete", false).equals("completed"), "XP quest");
        require(QuestRuntime.claim(player, "adventure_xp_fixture").equals("claimed"), "XP reward was not claimed");
        var view = data.view(player, id);
        require(view.xp() == 9025 && view.rank() == 10 && view.worldLevel() == 0 && player.totalExperience == vanilla,
                "Adventure XP lock or vanilla XP isolation");
        for (int stage = 1; stage <= 9; stage++) {
            require(QuestRuntime.trigger(player, "adventure_breakthrough_" + stage, "complete", false).equals("completed"),
                    "Breakthrough quest " + stage);
            if (stage == 1) {
                require(data.view(player, id).rank() == 11 && data.view(player, id).worldLevel() == 1, "XP was not applied");
                data.addXp(player, AdventureProgress.MAX_XP + 10 - 9025);
                var locked = data.view(player, id);
                require(locked.rank() == 25 && locked.units() == 0 && locked.xp() == AdventureProgress.MAX_XP + 10,
                        "Extra XP was converted before rank 60");
            }
        }
        var loaded = AdventureProfiles.load(data.save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()),
                server.registryAccess()).view(player, id);
        require(loaded.rank() == 60 && loaded.worldLevel() == 8 && loaded.ready() && loaded.units() == 100,
                "Save round-trip or optional level nine");
        try {
            var dispatcher = server.getCommands().getDispatcher();
            var source = server.createCommandSourceStack();
            require(dispatcher.execute("xero_quest adventure avatar add regression_locked minecraft:amethyst_shard Locked",
                    source) == 1, "Avatar add command");
            require(dispatcher.execute("xero_quest adventure avatar add regression_emerald minecraft:emerald Emerald true",
                    source) == 1, "Avatar add with explicit unlock");
            require(dispatcher.execute("xero_quest adventure frame add regression_frame minecraft:copper_ingot Copper",
                    source) == 1, "Avatar frame add command");
            require(!data.looks().equip(id, false, "regression_locked"), "Server equipped a locked avatar");
            String name = player.getGameProfile().getName();
            require(dispatcher.execute("xero_quest adventure frame unlock " + name + " regression_frame", source) == 1,
                    "Unlock command");
            require(data.looks().equip(id, true, "regression_frame"), "Server refused unlocked frame");
            var reloaded = AdventureProfiles.load(data.save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()),
                    server.registryAccess());
            require(reloaded.looks().portrait(id).frame().equals("minecraft:copper_ingot"), "Frame save round-trip");
            require(dispatcher.execute("xero_quest adventure frame lock " + name + " regression_frame", source) == 1
                    && data.looks().portrait(id).frame().isEmpty(), "Relock did not remove equipped frame");
            require(!data.looks().photo(id, "invalid"), "Invalid portrait data accepted");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException exception) {
            throw new AssertionError("Avatar command registration", exception);
        }
        XeroQuestJournal.LOGGER.info("XERO_ADVENTURE_SERVER_PASS");
    }

    private static int cameraStep;
    private static long cameraTabChanged;
    private static boolean hudBeforeCamera;
    private static net.minecraft.world.phys.Vec3 cameraPlayerPosition;
    private static float cameraPlayerYaw;

    private static boolean verifyCamera(Minecraft game) throws Exception {
        var screen = game.screen;
        switch (cameraStep) {
            case 0 -> {
                require((int) invoke(screen, "right") == screen.width * 3 / 8, "Main menu width is not three eighths");
                require((int) invoke(screen, "bottom") == screen.height / 3, "Main menu header height is not one third");
                verifyCompactLayout(game, screen, 3, 8, true);
                capture(game, "adventure-main-menu-custom-1080.png");
                hudBeforeCamera = game.options.hideGui;
                cameraPlayerPosition = game.player.position();
                cameraPlayerYaw = game.player.getYRot();
                clickButton(screen, "adventure-camera");
            }
            case 1 -> {
                var camera = game.gameRenderer.getMainCamera();
                require(camera.getPosition().distanceTo(game.player.getEyePosition()) > .2 && camera.isDetached(),
                        "Render camera was not detached");
                double x = 440, y = 200;
                require(screen.mouseClicked(x, y, 0) && screen.mouseDragged(x + 30, y, 0, 30, 0),
                        "Orbit drag rejected");
                screen.mouseReleased(x + 30, y, 0);
                require(game.player.getYRot() == cameraPlayerYaw
                        && game.player.position().distanceTo(cameraPlayerPosition) < .15, "Camera drag moved the player");
                screen.keyPressed(GLFW.GLFW_KEY_F1, 0, 0);
                cameraTabChanged = System.nanoTime();
            }
            case 2 -> {
                if (System.nanoTime() - cameraTabChanged < 220_000_000L) return false;
                verifyCompactLayout(game, screen, 0, false);
                capture(game, "adventure-camera-lens-1080.png");
                require(screen.children().stream().noneMatch(widget -> widget instanceof StyledButton button
                        && button.styleId().contains("blur")), "Blur control is still present");
                screen.keyPressed(GLFW.GLFW_KEY_F2, 0, 0);
                cameraTabChanged = System.nanoTime();
            }
            case 3 -> {
                if (System.nanoTime() - cameraTabChanged < 220_000_000L) return false;
                capture(game, "adventure-camera-pose-1080.png");
                clickButton(screen, "camera-think");
                require((int) field(screen, "pose") == 1, "Pose selection did not change");
                screen.keyPressed(GLFW.GLFW_KEY_F3, 0, 0);
                cameraTabChanged = System.nanoTime();
            }
            case 4 -> {
                if (System.nanoTime() - cameraTabChanged < 220_000_000L) return false;
                capture(game, "adventure-camera-expression-1080.png");
                clickButton(screen, "camera-wink");
                require((int) field(screen, "face") == 1, "Expression selection did not change");
                var move = button(screen, "camera-move");
                int x = move.getX() + 12, y = move.getY() + 12;
                require(screen.mouseClicked(x, y, 0) && screen.mouseDragged(x + 42, y + 54, 0, 42, 54),
                        "Tab reposition drag rejected");
                screen.mouseReleased(x + 42, y + 54, 0);
                require(ClientPreferences.get().photoTabsXPercent > 0 && ClientPreferences.get().photoTabsYPercent > 0,
                        "Tab placement did not change");
                screen.setFocused(button(screen, "camera-wink"));
                require(screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0), "Enter did not trigger capture");
            }
            case 5 -> {
                if (((String) field(screen, "photo")).isEmpty()) return false;
                verifyCompactLayout(game, screen, 0, false);
                clickButton(screen, "camera-use");
            }
            case 6 -> {
                if ((long) field(screen, "uploadToken") != 0L) return false;
                require(field(screen, "status").equals("saved"), "Portrait upload rejected");
                screen.onClose();
                require(game.screen == personal && game.options.hideGui == hudBeforeCamera, "Camera did not restore HUD");
            }
            case 7 -> {
                capture(game, "adventure-photo-avatar-1080.png");
                require(!game.gameRenderer.getMainCamera().isDetached(), "Normal camera was not restored");
                if (!profile().appearance().avatar().equals(xtdpotato.xero_quest_journal.core.runtime.AdventureLooks.PHOTO)) return false;
                XeroQuestJournal.LOGGER.info("XERO_ADVENTURE_CAMERA_PASS");
                return true;
            }
            default -> throw new AssertionError("Unexpected camera step");
        }
        cameraStep++;
        return false;
    }

    private static StyledButton button(Screen screen, String id) {
        return screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                .filter(value -> value.styleId().equals(id)).findFirst().orElseThrow(
                        () -> new AssertionError("Missing widget " + id));
    }

    private static void clickButton(Screen screen, String id) {
        var button = button(screen, id);
        double x = button.getX() + button.getWidth() / 2.0, y = button.getY() + button.getHeight() / 2.0;
        require(button.active && screen.mouseClicked(x, y, 0), "Press failed " + id);
        screen.mouseReleased(x, y, 0);
    }

    private static boolean peer(Minecraft game, View view) throws Exception {
        switch (stage) {
            case 0 -> {
                if (!verifyReceivedEmote(game, view) || line(view, HELLO) == null) return false;
                select("all");
            }
            case 1 -> { if (line(view, "All server players") == null) return false; select("party"); }
            case 2 -> { if (line(view, "Party members") == null) return false; select(partner); }
            case 3 -> { if (!current(view, partner)) return false; send("Ready"); }
            case 4 -> {
                if (line(view, PRIVATE) == null) return false;
                send("Received");
            }
            case 5 -> {
                var recalled = view.lines().stream().filter(line -> line.message().recalled()).findFirst().orElse(null);
                if (recalled == null) return false;
                require(recalled.message().text().isEmpty(), "Recipient received recalled text");
            }
            case 6 -> {
                var request = view.lines().stream().filter(Line::actionable).findFirst().orElse(null);
                if (request == null || !visible("accept:" + request.message().id())) return false;
                capture(game, "chat-teleport-request-1080.png");
                click("accept:" + request.message().id(), 0);
            }
            case 7 -> {
                if (!kind(view, "accepted")) return false;
                require(view.lines().stream().noneMatch(Line::actionable), "Decided request remained active");
                capture(game, "chat-conversation-1080.png");
            }
            case 8 -> {
                var request = view.lines().stream().filter(Line::actionable).findFirst().orElse(null);
                if (request == null || !visible("deny:" + request.message().id())) return false;
                click("deny:" + request.message().id(), 0);
            }
            case 9 -> {
                if (view.lines().stream().noneMatch(Line::actionable)) return false;
            }
            case 10 -> {
                if (view.lines().stream().anyMatch(Line::actionable)) return false;
                send("Expired");
            }
            case 11 -> {
                var request = view.lines().stream().filter(Line::actionable).findFirst().orElse(null);
                if (request == null || !visible("mute:" + request.message().id())) return false;
                click("mute:" + request.message().id(), 0);
            }
            case 12 -> {
                if (!view.blockedByPeer()) return false;
                require(!composer().active, "Recipient could still send after blocking");
            }
            case 13 -> {
                if (line(view, FINISH) == null) return false;
                send("Confirmed");
            }
            case 14 -> {
                if (line(view, "Confirmed") == null) return false;
                game.disconnect(new TitleScreen());
                connecting = false;
            }
            case 15 -> {
                if (game.screen instanceof ConnectScreen) return false;
                if (game.screen != chat && game.screen != null
                        && game.screen.getClass().getSimpleName().equals("QuestChatScreen")) {
                    chat = game.screen;
                    require(field(chat, "channel").equals(partner), "Reconnect did not restore the private conversation");
                    return true;
                }
                if (game.screen == null || game.screen instanceof TitleScreen) {
                    game.setScreen(null);
                    openChat();
                }
                return false;
            }
            case 16 -> {
                if (!current(view, partner) || line(view, "Confirmed") == null) return false;
                send(hudMessage());
            }
            case 17 -> {
                if (line(view, hudMessage()) == null || !Files.exists(runSignal(game, "host-verified"))) return false;
                finish(game, "XERO_CHAT_PEER_PASS");
            }
            default -> throw new AssertionError("Invalid peer stage");
        }
        return true;
    }

    private static boolean current(View view, String channel) { return view.channel().equals(channel); }
    private static boolean useReopenedChat(Minecraft game) {
        if (!(game.screen instanceof AnimatedQuestScreen next) || next == chat || next.inputBlocked()) return false;
        require(next.getClass().getSimpleName().equals("QuestChatScreen"), "Enter did not reopen chat");
        chat = next;
        return true;
    }

    private static void requireClosing(Minecraft game) {
        require(game.screen == chat && ((AnimatedQuestScreen) chat).isClosing(),
                "Chat did not remain visible for its closing animation");
    }
    private static boolean verifyChatMotion(Minecraft game, Line ready) throws Exception {
        require((int) invoke(chat, "right") == chat.width * 2 / 3, "Chat width is not two thirds");
        String id = "message:" + ready.message().id();
        var row = findHit(id);
        if (row == null) return false;
        double x = (int) field(row, "right") - 8, y = ((int) field(row, "top") + (int) field(row, "bottom")) / 2.;
        var screen = (AnimatedQuestScreen) chat;
        var hovers = (java.util.Map<?, ?>) field(chat, "messageHovers");
        long now = System.nanoTime();
        switch (motionStep) {
            case 0 -> {
                ClientPreferences.get().reducedMotion = false;
                movePointer(game, x, y);
            }
            case 1 -> {
                var motion = (xtdpotato.xero_quest_journal.client.UiMotion) hovers.get(ready.message().id());
                if (motion == null || motion.position() < .95) {
                    movePointer(game, x, y);
                    return false;
                }
                capture(game, "chat-message-hover-1080.png");
                click(id, 0);
            }
            case 2 -> {
                if (screen.inputBlocked() || screen.menuAnimationPosition("chat-context") < 1) return false;
                require(!hovers.containsKey(ready.message().id()), "Row highlight remained active under the menu");
                capture(game, "chat-message-context-1080.png");
                chat.onClose();
                movePointer(game, 4, 4);
            }
            case 3 -> {
                if (screen.inputBlocked() || screen.menuAnimationPosition("chat-context") != 0) return false;
                require(chat.mouseClicked(x, y, 0) && chat.mouseDragged(x, y + 32, 0, 0, 32),
                        "Transcript did not capture the drag");
                require((double) field(field(chat, "transcript"), "position") < 0, "Transcript did not move");
                chat.mouseReleased(x, y + 32, 0);
                require(field(chat, "menu") == null, "Dragging the transcript opened a menu");
                int sidebarX = (int) invoke(chat, "sidebar") / 2;
                require(chat.mouseClicked(sidebarX, 50, 0) && chat.mouseDragged(sidebarX, 96, 0, 0, 46),
                        "Sidebar did not capture the drag");
                require((double) field(field(chat, "conversations"), "position") < 0, "Sidebar did not overscroll");
                chat.mouseReleased(sidebarX, 96, 0);
            }
            case 4 -> {
                if (Math.abs((double) field(field(chat, "conversations"), "position")) > 1
                        || Math.abs((double) field(field(chat, "transcript"), "position")) > 1) {
                    require(now - motionSince < 2_000_000_000L, "Elastic scroll did not recover");
                    return false;
                }
                require(field(chat, "menu") == null && field(chat, "channel").equals(partner),
                        "Dragging activated a row or a channel");
                ClientPreferences.get().reducedMotion = true;
                verifyCompactLayout(game, chat, 2, 3, false);
                return true;
            }
            default -> throw new AssertionError("Invalid interaction check");
        }
        motionSince = now;
        motionStep++;
        return false;
    }

    private static void movePointer(Minecraft game, double x, double y) throws Exception {
        var handler = game.mouseHandler;
        for (var axis : List.of("xpos", "ypos")) {
            var field = handler.getClass().getDeclaredField(axis);
            field.setAccessible(true);
            field.setDouble(handler, game.getWindow().getGuiScale() * (axis.equals("xpos") ? x : y));
        }
    }

    private static boolean verifyComposerTools(Minecraft game, View view) throws Exception {
        var screen = (AnimatedQuestScreen) chat;
        var tools = field(chat, "composerTools");
        if (screen.inputBlocked() || System.nanoTime() - emoteAction < 280_000_000L) return false;
        switch (emoteStep) {
            case 0 -> {
                Class<?> builtIns = Class.forName("xtdpotato.xero_quest_journal.client.QuestChatEmotes");
                var catalog = builtIns.getDeclaredField("ALL");
                catalog.setAccessible(true);
                require(((List<?>) catalog.get(null)).size() == 328, "Wrong built-in emote count");
                ClientPreferences.get().reducedMotion = false;
                clickComposer("phrases", 0);
            }
            case 1 -> {
                require(screen.menuAnimationPosition("chat-composer") == 1, "Quick phrases did not finish fading in");
                capture(game, "chat-quick-phrases-1080.png");
                clickComposer("phrase:2", 0);
                require(composer().getValue().equals(Component.translatable("screen.xero_quest_journal.chat.phrase.3")
                        .getString()), "Quick phrase did not appear in the draft");
            }
            case 2 -> clickComposer("phrases", 0);
            case 3 -> {
                double x = chat.width - 2, y = chat.height / 2.;
                require(chat.mouseClicked(x, y, 0) && chat.mouseReleased(x, y, 0), "Outside click escaped the panel");
                require(!(boolean) invoke(tools, "open") && !screen.isClosing(), "Click should dismiss only the panel");
            }
            case 4 -> {
                require(screen.menuAnimationPosition("chat-composer") == 0, "Quick phrases did not fade out");
                clickComposer("emotes", 0);
            }
            case 5 -> {
                Object area = field(tools, "tabArea");
                double x = rect(area, "x") + 20, y = rect(area, "y") + 13;
                require(chat.mouseClicked(x, y, 0) && chat.mouseDragged(x + 28, y, 0, 28, 0)
                        && chat.mouseReleased(x + 28, y, 0), "Emote tab drag failed");
                require((double) invoke(field(tools, "tabs"), "position") < 0, "Tab drag did not overshoot");
                require(field(tools, "group").equals("slime"), "Dragging incorrectly selected a tab");
            }
            case 6 -> {
                if (Math.abs((double) invoke(field(tools, "tabs"), "position")) > .2) return false;
                double[] emoji = targetPosition("emote:slime.happy");
                movePointer(game, emoji[0], emoji[1]);
            }
            case 7 -> {
                capture(game, "chat-emote-picker-1080.png");
                clickComposer("tab:favorites", 0);
            }
            case 8 -> clickComposer("edit-favorites", 0);
            case 9 -> clickComposer("emote:slime.happy", 0);
            case 10 -> clickComposer("cancel", 0);
            case 11 -> {
                require(((List<?>) field(ClientPreferences.get(), "chatFavoriteEmotes")).isEmpty(),
                        "Cancel changed saved favorites");
                clickComposer("edit-favorites", 0);
            }
            case 12 -> {
                assertFullscreenComposer(tools);
                clickComposer("filter:slime", 0);
                clickComposer("emote:slime.happy", 0);
            }
            case 13 -> {
                capture(game, "chat-emote-favorites-1080.png");
                clickComposer("save", 0);
                require(field(ClientPreferences.get(), "chatFavoriteEmotes").equals(List.of("slime.happy")),
                        "Favorites did not save");
            }
            case 14 -> clickComposer("manage", 0);
            case 15 -> {
                assertFullscreenComposer(tools);
                capture(game, "chat-emote-groups-1080.png");
                var from = targetPosition("order:slime");
                var to = targetPosition("order:fox");
                require(chat.mouseClicked(from[0], from[1], 0)
                        && chat.mouseDragged(to[0], to[1], 0, to[0] - from[0], 0)
                        && chat.mouseReleased(to[0], to[1], 0), "Group order drag failed");
            }
            case 16 -> clickComposer("order:creeper", 1);
            case 17 -> {
                clickComposer("save", 0);
                require(field(ClientPreferences.get(), "chatEmoteGroups")
                        .equals(List.of("fox", "slime", "axolotl", "bee")), "Group order or removal did not save");
            }
            case 18 -> {
                composer().setValue(EMOTE_DRAFT);
                clickComposer("emote:slime.happy", 0);
                require(composer().getValue().equals(EMOTE_DRAFT), "Built-in emote changed the draft");
                clickComposer("tab:custom", 0);
            }
            case 19 -> {
                Path file = game.gameDirectory.toPath().resolve("emote-fixture.png");
                try (var image = new com.mojang.blaze3d.platform.NativeImage(112, 84, true)) {
                    image.fillRect(8, 8, 96, 68, 0xFFEB2DE9);
                    image.fillRect(43, 23, 26, 38, 0xFF56FFFF);
                    image.writeToFile(file);
                }
                var importer = Class.forName("xtdpotato.xero_quest_journal.client.ClientChatEmotes")
                        .getDeclaredMethod("importPng", Path.class);
                importer.setAccessible(true);
                importer.invoke(null, file);
            }
            case 20 -> {
                var custom = (List<?>) field(ClientPreferences.get(), "chatCustomEmotes");
                if (custom.isEmpty()) return false;
                emoteId = custom.getFirst().toString();
                if (!visibleComposer("emote:" + emoteId)) return false;
                capture(game, "chat-emote-custom-1080.png");
                clickComposer("emote:" + emoteId, 0);
                require(composer().getValue().equals(EMOTE_DRAFT), "Custom emote changed the draft");
                require(chat.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0), "Escape did not dismiss emotes");
            }
            case 21 -> {
                var builtIn = line(view, "slime.happy");
                var custom = line(view, emoteMessage());
                if (builtIn == null || custom == null) return false;
                require(builtIn.message().kind().equals("emote") && custom.message().kind().equals("emote"),
                        "Emotes were not sent as standalone messages");
                require(composer().getValue().equals(EMOTE_DRAFT), "Emote response cleared the message draft");
                composer().setValue("");
            }
            case 22 -> {
                if (line(view, emoteMessage()) == null) return false;
                require(Files.isRegularFile(folder().resolve("emotes/" + emoteId + ".png")), "Server did not store PNG");
                ClientPreferences.get().reducedMotion = true;
                return true;
            }
            default -> throw new AssertionError("Invalid emote stage");
        }
        emoteStep++;
        emoteAction = System.nanoTime();
        return false;
    }

    private static boolean verifyReceivedEmote(Minecraft game, View view) throws Exception {
        if (peerEmoteStep >= 4) return true;
        if (System.nanoTime() - peerEmoteAction < 240_000_000L) return false;
        var line = view.lines().stream().filter(row -> row.message().kind().equals("emote")
                && xtdpotato.xero_quest_journal.core.io.QuestChatEmoteFiles.validId(row.message().text()))
                .findFirst().orElse(null);
        if (line == null) return false;
        emoteId = line.message().text();
        var png = QuestConfig.root().resolve("chat_emotes").resolve(emoteId + ".png");
        if (!Files.isRegularFile(png)) return false;
        switch (peerEmoteStep) {
            case 0 -> {
                var cache = Class.forName("xtdpotato.xero_quest_journal.client.ClientChatEmotes")
                        .getDeclaredField("textures");
                cache.setAccessible(true);
                if (!((java.util.Map<?, ?>) cache.get(null)).containsKey(emoteId)) return false;
                capture(game, "chat-emote-received-1080.png");
                var bubble = ((List<?>) field(chat, "bubbles")).stream().filter(item -> {
                    try {
                        return line.equals(field(item, "line"));
                    } catch (Exception failure) {
                        throw new RuntimeException(failure);
                    }
                }).findFirst().orElseThrow();
                require(field(bubble, "width").equals(32) && field(bubble, "height").equals(32),
                        "Standalone emote does not use two item slots");
                try (var image = com.mojang.blaze3d.platform.NativeImage.read(Files.readAllBytes(png))) {
                    require(image.getPixelRGBA(0, 0) >>> 24 == 0, "Normalized custom PNG lost its transparency");
                }
                click("message:" + line.message().id(), 0);
            }
            case 1 -> click("menu:save_emote", 0);
            case 2 -> {
                require(field(ClientPreferences.get(), "chatCustomEmotes").equals(List.of(emoteId))
                        && field(ClientPreferences.get(), "chatFavoriteEmotes").equals(List.of(emoteId)),
                        "Received PNG was not added to the library and favorites");
                click("message:" + line.message().id(), 1);
            }
            case 3 -> {
                click("menu:copy", 0);
                require(game.keyboardHandler.getClipboard().equals("[xqc:" + emoteId + "]"),
                        "Could not copy received emote message");
            }
            default -> throw new AssertionError();
        }
        peerEmoteStep++;
        peerEmoteAction = System.nanoTime();
        return false;
    }

    private static void assertFullscreenComposer(Object tools) throws Exception {
        var bounds = field(tools, "bounds");
        var grid = field(tools, "gridArea");
        require(rect(bounds, "x") == 0 && rect(bounds, "y") == 0 && rect(bounds, "w") == chat.width
                && rect(bounds, "h") == chat.height && rect(grid, "w") >= chat.width / 2,
                "Emote editor must use the whole screen");
    }

    private static String emoteMessage() { return emoteId; }
    private static String hudMessage() { return HUD_MESSAGE + " [xqc:" + emoteId + "]"; }

    private static int rect(Object rect, String key) throws Exception { return (int) field(rect, key); }

    private static Object composerTarget(String id) throws Exception {
        for (var item : (List<?>) field(field(chat, "composerTools"), "targets"))
            if (id.equals(field(item, "id"))) return field(item, "rect");
        return null;
    }

    private static boolean visibleComposer(String id) throws Exception { return composerTarget(id) != null; }

    private static double[] targetPosition(String id) throws Exception {
        var target = composerTarget(id);
        require(target != null, "Missing composer control " + id);
        return new double[]{rect(target, "x") + rect(target, "w") / 2., rect(target, "y") + rect(target, "h") / 2.};
    }

    private static void clickComposer(String id, int button) throws Exception {
        double[] position = targetPosition(id);
        require(chat.mouseClicked(position[0], position[1], button)
                && chat.mouseReleased(position[0], position[1], button), "Composer click failed " + id);
    }
    private static Path runSignal(Minecraft game, String name) {
        return game.gameDirectory.toPath().toAbsolutePath().normalize().getParent().resolve(name);
    }
    private static void openChat() {
        net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM
                .getOrCreate(GLFW.GLFW_KEY_ENTER));
    }
    private static boolean hudVisible() throws Exception {
        var method = Class.forName("xtdpotato.xero_quest_journal.client.QuestChatHud").getDeclaredMethod("visible");
        method.setAccessible(true);
        return (boolean) method.invoke(null);
    }
    private static Object hudEntry(java.util.UUID id, String text) throws Exception {
        var entries = Class.forName("xtdpotato.xero_quest_journal.client.QuestChatHud").getDeclaredField("recent");
        entries.setAccessible(true);
        for (var entry : (List<?>) entries.get(null)) {
            if (id != null && id.equals(field(entry, "id"))) return entry;
            if (text != null && ((Component) field(entry, "text")).getString().contains(text)) return entry;
        }
        return null;
    }
    private static boolean hudAtFullOpacity(Object entry) throws Exception {
        return System.nanoTime() - (long) field(entry, "added")
                > 50_000_000L + AnimatedQuestScreen.animationMillis() * 1_000_000L;
    }
    private static Path folder() { return QuestConfig.root().resolve("chat_history"); }
    private static boolean kind(View view, String type) {
        return view.lines().stream().anyMatch(row -> row.message().kind().equals(type));
    }
    private static Line line(View view, String text) {
        return view.lines().stream().filter(row -> row.message().text().equals(text)).findFirst().orElse(null);
    }
    private static void select(String id) throws Exception { click("select:" + id, 0); }
    private static SmoothTextBox composer() throws Exception { return (SmoothTextBox) field(chat, "composer"); }
    private static void send(String text) throws Exception {
        composer().setValue(text);
        chat.setFocused(composer());
        require(chat.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0), "Enter did not send");
    }
    private static void openMenu() throws Exception {
        ((xtdpotato.xero_quest_journal.client.StyledButton) field(chat, "menuButton")).onPress();
    }
    private static void click(String id, int button) throws Exception {
        for (Object hit : (List<?>) field(chat, "hits")) {
            if (!id.equals(field(hit, "id"))) continue;
            double x = ((int) field(hit, "left") + (int) field(hit, "right")) / 2.;
            double y = ((int) field(hit, "top") + (int) field(hit, "bottom")) / 2.;
            require(chat.mouseClicked(x, y, button) && chat.mouseReleased(x, y, button), "Click failed " + id);
            return;
        }
        throw new AssertionError("Missing visible control " + id);
    }
    private static boolean visible(String id) throws Exception {
        return findHit(id) != null;
    }
    private static Object findHit(String id) throws Exception {
        for (Object hit : (List<?>) field(chat, "hits")) if (id.equals(field(hit, "id"))) return hit;
        return null;
    }
    private static Object field(Object object, String name) throws Exception {
        var field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }

    private static Object invoke(Object object, String name) throws Exception {
        var method = object.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(object);
    }

    private static void verifyCompactLayout(Minecraft game, Screen screen, int widthDivisor,
                                            boolean upperThird) throws Exception {
        verifyCompactLayout(game, screen, 1, widthDivisor, upperThird);
    }

    private static void verifyCompactLayout(Minecraft game, Screen screen, int widthNumerator, int widthDivisor,
                                            boolean upperThird) throws Exception {
        int originalWidth = screen.width, originalHeight = screen.height;
        try {
            for (int[] size : new int[][]{{480, 270}, {320, 240}, {originalWidth, originalHeight}}) {
                if (screen.width != size[0] || screen.height != size[1]) screen.resize(game, size[0], size[1]);
                int right = widthDivisor == 0 ? screen.width : (int) invoke(screen, "right");
                require(right == screen.width * widthNumerator / Math.max(1, widthDivisor),
                        "Panel did not resize proportionally");
                if (upperThird) require((int) invoke(screen, "bottom") == screen.height / 3,
                        "Profile header did not resize proportionally");
                var widgets = screen.children().stream().filter(net.minecraft.client.gui.components.AbstractWidget.class::isInstance)
                        .map(net.minecraft.client.gui.components.AbstractWidget.class::cast).filter(widget -> widget.visible).toList();
                for (int i = 0; i < widgets.size(); ++i) {
                    var widget = widgets.get(i);
                    require(widget.getX() >= 0 && widget.getRight() <= right && widget.getY() >= 0
                            && widget.getBottom() <= screen.height, "Widget outside panel: " + widget.getMessage().getString());
                    for (int j = 0; j < i; ++j) {
                        var other = widgets.get(j);
                        require(widget.getX() >= other.getRight() || widget.getRight() <= other.getX()
                                || widget.getY() >= other.getBottom() || widget.getBottom() <= other.getY(),
                                "Widgets overlap: " + widget.getMessage().getString() + " / " + other.getMessage().getString());
                    }
                }
            }
        } finally {
            if (screen.width != originalWidth || screen.height != originalHeight)
                screen.resize(game, originalWidth, originalHeight);
        }
    }
    private static void capture(Minecraft game, String name) throws Exception {
        Path output = Path.of(System.getProperty("xero.testOutput", "build/verification"));
        Files.createDirectories(output);
        try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
            require(image.getWidth() == 1920 && image.getHeight() == 1080, "Screenshot dimensions");
            image.writeToFile(output.resolve(name));
        }
    }
    private static void finish(Minecraft game, String marker) {
        finished = true;
        XeroQuestJournal.LOGGER.info(marker);
        game.stop();
    }
    private static void require(boolean test, String message) {
        if (!test) throw new AssertionError(message);
    }
}
