package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.network.PacketDistributor;
import xtdpotato.xero_quest_journal.core.io.QuestLanguages;
import xtdpotato.xero_quest_journal.core.network.QuestClientInbox;
import xtdpotato.xero_quest_journal.core.network.QuestLanguageNetwork;

import java.util.Map;

public final class ClientQuestLanguage {
    private static ClientPacketListener connection;
    private static Map<String, Map<String, String>> languages = Map.of();
    private static long serial;
    private static long revision;
    private static boolean loaded;

    private ClientQuestLanguage() {}

    static void tick(Minecraft game) {
        if (connection != game.getConnection()) {
            connection = game.getConnection();
            languages = Map.of();
            loaded = false;
            revision++;
            while (QuestClientInbox.takeQuestLanguages() != null) { }
            if (supported(game)) request(QuestLanguageNetwork.FETCH, "", "", "");
        }
        QuestLanguageNetwork.State state;
        while ((state = QuestClientInbox.takeQuestLanguages()) != null) {
            if (!state.json().isEmpty()) {
                try {
                    languages = QuestLanguages.decode(state.json());
                    loaded = true;
                    revision++;
                    if (game.screen instanceof QuestScreen quest) quest.languageChanged();
                } catch (RuntimeException malformed) {
                    continue;
                }
            }
            if (game.screen instanceof QuestLanguageScreen editor) editor.receive(state);
        }
    }

    static long request(int action, String locale, String key, String value) {
        long id = ++serial;
        PacketDistributor.sendToServer(new QuestLanguageNetwork.Request(id, action, locale, key, value));
        return id;
    }

    static boolean supported(Minecraft game) {
        var active = game.getConnection();
        return active != null && active.hasChannel(QuestLanguageNetwork.Request.TYPE.id());
    }

    static boolean loaded() { return loaded; }
    static long revision() { return revision; }
    static Map<String, Map<String, String>> entries() { return languages; }
    static String locale() { return Minecraft.getInstance().getLanguageManager().getSelected(); }

    public static String resolve(String raw) {
        if (raw == null || raw.indexOf("{lang.") < 0) return raw == null ? "" : raw;
        var current = languages.getOrDefault(locale(), Map.of());
        var fallback = languages.getOrDefault(QuestLanguages.FALLBACK, Map.of());
        return QuestLanguages.substitute(raw, key -> current.getOrDefault(key, fallback.get(key)));
    }

    public static MutableComponent text(String raw) { return Component.literal(resolve(raw)); }
}
