package xtdpotato.xero_quest_journal.client;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import xtdpotato.xero_quest_journal.core.model.QuestScriptReference;
import xtdpotato.xero_quest_journal.core.model.QuestScriptReference.Kind;

final class ScriptGuide {
    enum Category { ALL, BASICS, NODES, FILES, KUBEJS, VARIABLES, METHODS, TROUBLESHOOTING }
    record Page(String id, Category category, List<Component> paragraphs, String code) {
        Component title() { return text("page." + id); }

        boolean matches(Category filter, String query) {
            if (filter != Category.ALL && category != filter) return false;
            if (query.isBlank()) return true;
            String searchable = Stream.concat(Stream.of(id, title().getString(), label(category).getString(), code),
                    paragraphs.stream().map(Component::getString))
                    .collect(Collectors.joining("\n")).toLowerCase(Locale.ROOT);
            return Stream.of(query.strip().toLowerCase(Locale.ROOT).split("(?U)\\s+"))
                    .allMatch(term -> searchable.contains(term) || category == Category.VARIABLES
                            && !id.equals("file_fields") && term.startsWith("event.")
                            && searchable.contains(term.substring("event.".length())));
        }
    }

    static final List<Page> PAGES = List.of(
            article("choose", Category.BASICS),
            article("boolean", Category.BASICS, "(function () {\n    const level = Number(experienceLevel);\n"
                    + "    return level >= 10 && sneaking === \"true\";\n})();"),
            example("click_level", Category.NODES, Kind.GRAPH_PREDICATE, "function_graph"),
            example("hold", Category.NODES, Kind.GRAPH_PREDICATE, "pointer"),
            example("locate", Category.NODES, Kind.GRAPH_PREDICATE, "located"),
            article("custom_vars", Category.NODES),
            example("file_level", Category.FILES, Kind.CONDITION_FILE, "level"),
            example("file_region", Category.FILES, Kind.CONDITION_FILE, "region"),
            example("file_reward", Category.FILES, Kind.REWARD_FILE, "message"),
            article("file_command", Category.FILES, "command(\"say Quest reward claimed\");"),
            article("function", Category.FILES, "tellraw @s {\"text\":\"Quest reward received\"}"),
            article("kube_call", Category.KUBEJS, "global.onXeroQuestAction = function (event) {\n"
                    + "    console.info(event.playerName + \" opened \" + event.questId);\n};"),
            example("kube_inline", Category.KUBEJS, Kind.KUBEJS, "kubejs"),
            fields("file_fields", "file", QuestScriptReference.fields(Kind.CONDITION_FILE).stream()
                    .map(QuestScriptReference.Field::name).toList()),
            graphFields("event_fields", "eventType", "eventTarget"),
            graphFields("player_fields", "playerName", "playerId", "experienceLevel", "x", "y", "z",
                    "health", "maxHealth", "foodLevel", "sneaking", "sprinting"),
            graphFields("world_fields", "dimension", "dayTime", "gameTime", "raining", "thundering", "difficulty"),
            graphFields("control_fields", "questId", "controlId", "controlKind", "controlValue",
                    "controlX", "controlY", "controlWidth", "controlHeight"),
            graphFields("mouse_fields", "mouseX", "mouseY", "mouseWidth", "mouseHeight", "mouseHeld", "mouseInside"),
            graphFields("location_fields", "locatedX", "locatedY", "locatedZ", "locatedDimension", "locationFound"),
            methods("conversions", "Number", "Number.isFinite", "String", "Boolean", "parseInt", "parseFloat"),
            methods("strings", "length", "includes", "startsWith", "endsWith", "slice", "trim",
                    "toLowerCase", "toUpperCase", "split", "replace", "indexOf", "substring", "charAt", "concat"),
            methods("arrays", "length", "includes", "indexOf", "some", "every", "filter", "map",
                    "find", "reduce", "push", "pop", "join", "slice", "forEach", "sort", "Array.isArray"),
            methods("math", "Math.abs", "Math.min", "Math.max", "Math.floor", "Math.ceil", "Math.round",
                    "Math.sqrt", "Math.pow", "Math.sin", "Math.cos", "Math.random", "Math.PI", "Math.tan",
                    "Math.log", "Math.exp", "Math.trunc"),
            methods("json", "JSON.parse", "JSON.stringify", "Object.keys", "Error", "Infinity", "NaN"),
            methods("actions", "message", "command"),
            methods("kube_methods", "console.info", "console.warn", "console.error", "global.name"),
            article("debug", Category.TROUBLESHOOTING),
            article("save", Category.TROUBLESHOOTING),
            article("limits", Category.TROUBLESHOOTING));

    private ScriptGuide() {}

    static Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.script_guide." + key, args);
    }
    static Component label(Category category) {
        return text("category." + category.name().toLowerCase(Locale.ROOT));
    }

    static String initialPage(Kind kind) {
        if (kind == null) return "choose";
        return switch (kind) {
            case GRAPH_PREDICATE -> "click_level";
            case CONDITION_FILE -> "file_level";
            case REWARD_FILE -> "file_reward";
            case KUBEJS -> "kube_call";
        };
    }

    private static Page article(String id, Category category) { return article(id, category, ""); }
    private static Page article(String id, Category category, String code) {
        return new Page(id, category, List.of(text("body." + id)), code);
    }
    private static Page example(String id, Category category, Kind kind, String exampleId) {
        String source = QuestScriptReference.examples(kind).stream().filter(example -> example.id().equals(exampleId))
                .findFirst().orElseThrow().source();
        return article(id, category, source);
    }
    private static Page graphFields(String id, String... names) {
        return fields(id, "graph", List.of(names));
    }
    private static Page fields(String id, String environment, List<String> names) {
        return reference(id, Category.VARIABLES, names, name -> text("field." + environment + "." + name));
    }
    private static Page methods(String id, String... names) {
        return reference(id, Category.METHODS, List.of(names), name -> text("method." + id + "." + name));
    }
    private static Page reference(String id, Category category, List<String> names,
                                  java.util.function.Function<String, Component> note) {
        var paragraphs = Stream.concat(Stream.of(text("body." + id)), names.stream()
                .map(name -> Component.literal(name).withStyle(net.minecraft.ChatFormatting.BOLD)
                        .append(Component.literal("  ").append(note.apply(name))
                                .withStyle(style -> style.withBold(false))))).toList();
        return new Page(id, category, paragraphs, "");
    }
}
