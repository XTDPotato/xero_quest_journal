package xtdpotato.xero_quest_journal.core.network;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class QuestChatEmoteCatalog {
    public static final List<String> EXPRESSIONS = List.of("happy", "wink", "laugh", "surprised",
            "sad", "angry", "sleepy", "love");
    public static final List<String> GROUPS = List.of("slime", "creeper", "fox", "axolotl", "bee", "cat", "enderman", "snow");
    public static final List<List<String>> VARIANTS = List.of(
            List.of("magma_cube", "frog", "tadpole", "turtle", "allay"),
            List.of("zombie", "skeleton", "spider", "witch", "warden"),
            List.of("wolf", "rabbit", "horse", "donkey"),
            List.of("squid", "glow_squid", "dolphin", "salmon"),
            List.of("pig", "chicken", "cow", "sheep"),
            List.of("ocelot", "panda", "parrot", "sniffer"),
            List.of("piglin", "ghast", "blaze", "wither"),
            List.of("polar_bear", "goat", "stray"));
    static final Set<String> BUILT_IN_IDS = builtInIds();

    private QuestChatEmoteCatalog() {}

    public static String id(String group, String species, String expression) {
        return group + "." + (species.equals(group) ? "" : species + "_") + expression;
    }

    private static Set<String> builtInIds() {
        var ids = new HashSet<String>();
        for (int i = 0; i < GROUPS.size(); i++) {
            String group = GROUPS.get(i);
            for (String expression : EXPRESSIONS) {
                ids.add(id(group, group, expression));
                for (String species : VARIANTS.get(i)) ids.add(id(group, species, expression));
            }
        }
        return Set.copyOf(ids);
    }
}
