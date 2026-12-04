package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import xtdpotato.xero_quest_journal.core.io.QuestChatEmoteFiles;
import xtdpotato.xero_quest_journal.core.network.QuestChatEmoteCatalog;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

final class QuestChatEmotes {
    static final int FAVORITE_LIMIT = 32;
    private static final int FIRST_GLYPH = 0xF780;
    private static final ResourceLocation FONT = ResourceLocation.fromNamespaceAndPath("xero_quest_journal", "chat_emotes");
    private static final Pattern TOKEN = Pattern.compile("\\[xq:([a-z_]+\\.[a-z_]+)]|\\[xqc:([a-f0-9]{64})]");
    static final List<String> GROUPS = QuestChatEmoteCatalog.GROUPS;
    static final List<String> DEFAULT_GROUPS = GROUPS.subList(0, 5);
    static final List<Emote> ALL = buildCatalog();
    private static final Map<String, Emote> BY_ID = ALL.stream()
            .collect(Collectors.toUnmodifiableMap(Emote::id, Function.identity()));
    private static final Map<String, List<Emote>> BY_GROUP = ALL.stream()
            .collect(Collectors.groupingBy(Emote::group, Collectors.toUnmodifiableList()));

    record Emote(String group, String species, String expression, char glyph) {
        String id() { return QuestChatEmoteCatalog.id(group, species, expression); }
        Component name() {
            return QuestChatScreen.label("emote." + expression);
        }
        Component description() {
            Component creature = species.equals(group) ? QuestChatScreen.label("emote_group." + group)
                    : Component.translatable("entity.minecraft." + species);
            return creature.copy().append(" / ").append(name());
        }
        Component icon() {
            return Component.literal(String.valueOf(glyph))
                    .withStyle(Style.EMPTY.withFont(FONT).withColor(0xFFFFFF).withInsertion(id()));
        }
    }

    private QuestChatEmotes() {}

    private static List<Emote> buildCatalog() {
        var result = new ArrayList<Emote>();
        for (String group : GROUPS) addSet(result, group, group);
        for (int i = 0; i < GROUPS.size(); i++)
            for (String species : QuestChatEmoteCatalog.VARIANTS.get(i)) addSet(result, GROUPS.get(i), species);
        return List.copyOf(result);
    }

    private static void addSet(List<Emote> result, String group, String species) {
        for (String expression : QuestChatEmoteCatalog.EXPRESSIONS)
            result.add(new Emote(group, species, expression, (char) (FIRST_GLYPH + result.size())));
    }

    static Emote byId(String id) { return BY_ID.get(id); }

    static String token(String id) { return (QuestChatEmoteFiles.validId(id) ? "[xqc:" : "[xq:") + id + "]"; }

    static void drawImage(GuiGraphics g, Font font, String id, int x, int y, int side, float opacity) {
        Emote emote = byId(id);
        if (emote != null && VanillaChatEmoteArt.draw(g, emote, x, y, side, opacity)) return;
        if (ClientChatEmotes.draw(g, id, x, y, side, opacity)) return;
        g.drawCenteredString(font, "\u25c7", x + side / 2, y + (side - 8) / 2,
                JournalOverlayArt.faded(JournalOverlayArt.mutedText(), opacity));
    }

    static List<Emote> group(String id) {
        return BY_GROUP.getOrDefault(id, List.of());
    }

    static List<String> validate(List<String> value, List<String> fallback, boolean groups) {
        if (value == null) return fallback;
        var result = new LinkedHashSet<String>();
        for (String id : value) {
            if (id != null && (groups ? GROUPS.contains(id) : byId(id) != null || QuestChatEmoteFiles.validId(id)))
                result.add(id);
            if (!groups && result.size() == FAVORITE_LIMIT) break;
        }
        return List.copyOf(result);
    }

    static String encode(String draft) {
        var result = new StringBuilder(draft.length());
        for (int i = 0; i < draft.length(); i++) {
            char glyph = draft.charAt(i);
            int index = glyph - FIRST_GLYPH;
            if (index >= 0 && index < ALL.size()) result.append("[xq:").append(ALL.get(index).id()).append(']');
            else {
                String id = ClientChatEmotes.id(glyph);
                if (id == null) result.append(glyph);
                else result.append("[xqc:").append(id).append(']');
            }
        }
        return result.toString();
    }

    static String draft(String wireText) {
        var output = new StringBuilder(wireText.length());
        var matcher = TOKEN.matcher(wireText);
        while (matcher.find()) {
            String builtIn = matcher.group(1);
            Emote emote = builtIn == null ? null : byId(builtIn);
            char glyph = emote != null ? emote.glyph() : builtIn == null ? ClientChatEmotes.glyph(matcher.group(2)) : 0;
            if (glyph != 0) matcher.appendReplacement(output, String.valueOf(glyph));
        }
        return matcher.appendTail(output).toString();
    }

    static MutableComponent text(String wireText) {
        var output = Component.empty();
        int start = 0;
        var matcher = TOKEN.matcher(wireText);
        while (matcher.find()) {
            String builtIn = matcher.group(1);
            Emote emote = builtIn == null ? null : byId(builtIn);
            if (emote == null && builtIn != null) continue;
            Component icon = emote != null ? emote.icon() : customIcon(matcher.group(2));
            output.append(wireText.substring(start, matcher.start())).append(icon);
            start = matcher.end();
        }
        return output.append(wireText.substring(start));
    }

    static void draw(GuiGraphics g, Font font, Emote emote, int x, int y, float scale) {
        draw(g, font, emote.icon(), x, y, scale);
    }

    static Component customIcon(String id) {
        char glyph = ClientChatEmotes.glyph(id);
        return Component.literal(glyph == 0 ? "\u25c7" : String.valueOf(glyph))
                .withStyle(Style.EMPTY.withColor(0xFFFFFF).withInsertion(id));
    }

    static void draw(GuiGraphics g, Font font, Component icon, int x, int y, float scale) {
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(scale, scale, 1);
        g.drawString(font, icon, -font.width(icon) / 2, -4, 0xFFFFFFFF, false);
        pose.popPose();
    }

    static boolean addPreference(String key, List<String> old, String id, int limit) {
        if (old.contains(id)) return true;
        if (old.size() >= limit) return false;
        var current = ClientPreferences.snapshot(ClientPreferences.get());
        var draft = current.deepCopy();
        var values = new com.google.gson.JsonArray();
        old.forEach(values::add);
        values.add(id);
        draft.add(key, values);
        return ClientPreferences.saveSettings(current, draft, List.of(key));
    }

    static boolean addFavorite(String id) {
        return addPreference("chatFavoriteEmotes", ClientPreferences.get().chatFavoriteEmotes, id, FAVORITE_LIMIT);
    }
}
