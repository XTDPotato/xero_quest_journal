package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.neoforge.network.PacketDistributor;
import xtdpotato.xero_quest_journal.core.network.QuestChatNetwork;
import xtdpotato.xero_quest_journal.core.network.QuestClientInbox;

import java.util.LinkedHashSet;
import java.util.LinkedHashMap;

final class ClientQuestChat {
    private static final LinkedHashSet<String> unread = new LinkedHashSet<>();
    private static ClientPacketListener connection;
    private static long serial;
    private static String lastChannel = QuestChatNetwork.WORLD;
    private static String memoryKey = "";

    private ClientQuestChat() {}

    static void tick(Minecraft game) {
        ClientChatEmotes.tick(game);
        if (connection != game.getConnection()) {
            connection = game.getConnection();
            unread.clear();
            QuestChatHud.clear();
            memoryKey = connection == null ? "" : memoryKey(game);
            lastChannel = ClientPreferences.get().lastQuestChat.getOrDefault(memoryKey, QuestChatNetwork.WORLD);
            if (connection == null) {
                while (QuestClientInbox.takeChat() != null) {}
                while (QuestClientInbox.takeChatPreview() != null) {}
            }
        }
        QuestChatNetwork.PreviewPayload payload;
        while ((payload = QuestClientInbox.takeChatPreview()) != null) {
            var preview = payload.event();
            var message = preview.message();
            if (message.recalled()) QuestChatHud.remove(message.id());
            boolean self = game.player != null && message.sender().equals(game.player.getUUID());
            if (game.screen instanceof QuestChatScreen screen && screen.channel().equals(preview.channel())) {
                screen.refresh();
            } else {
                if (!self && !message.recalled() && unread.size() >= 250) unread.removeFirst();
                if (!self && !message.recalled()) unread.add(preview.channel());
                if (!message.recalled()) QuestChatHud.add(preview, self);
            }
        }
        QuestChatNetwork.State state;
        while ((state = QuestClientInbox.takeChat()) != null) {
            if (state.token() == 0) {
                if (game.screen instanceof QuestChatScreen screen && screen.channel().equals(state.json())) {
                    screen.refresh();
                } else {
                    if (unread.size() >= 250) unread.removeFirst();
                    unread.add(state.json());
                }
            } else if (game.screen instanceof QuestChatScreen screen) {
                screen.receive(state);
            }
        }
    }

    static boolean supported(Minecraft game) {
        var active = game.getConnection();
        return active != null && active.hasChannel(QuestChatNetwork.Request.TYPE.id())
                && active.hasChannel(QuestChatNetwork.State.TYPE.id());
    }

    static long send(int action, String channel, String message, String text) {
        PacketDistributor.sendToServer(new QuestChatNetwork.Request(++serial, action, channel, message, text));
        return serial;
    }

    static boolean unread(String channel) { return unread.contains(channel); }
    static void read(String channel) { unread.remove(channel); }
    static String initialChannel() { return lastChannel; }

    static void remember(String channel) {
        lastChannel = channel;
        if (memoryKey.isEmpty()) return;
        var prefs = ClientPreferences.get();
        if (channel.equals(prefs.lastQuestChat.get(memoryKey))) return;
        var remembered = new LinkedHashMap<>(prefs.lastQuestChat);
        remembered.remove(memoryKey);
        remembered.put(memoryKey, channel);
        while (remembered.size() > 64) remembered.pollFirstEntry();
        prefs.lastQuestChat = remembered;
        prefs.save();
    }

    private static String memoryKey(Minecraft game) {
        String address;
        if (game.getSingleplayerServer() != null) {
            address = "world:" + game.getSingleplayerServer()
                    .getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).normalize();
        } else if (game.getCurrentServer() != null) {
            address = "server:" + game.getCurrentServer().ip.strip().toLowerCase(java.util.Locale.ROOT);
        } else return "";
        return java.util.UUID.nameUUIDFromBytes(address.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }
}
