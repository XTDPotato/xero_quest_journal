package xtdpotato.xero_quest_journal.smoke;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import xtdpotato.xero_quest_journal.client.AnimatedQuestScreen;
import xtdpotato.xero_quest_journal.client.QuestConfigScreen;
import xtdpotato.xero_quest_journal.client.StyledButton;
import xtdpotato.xero_quest_journal.client.StyledChoiceButton;
import xtdpotato.xero_quest_journal.core.io.QuestRepository;
import xtdpotato.xero_quest_journal.core.model.QuestPresentation;
import xtdpotato.xero_quest_journal.core.model.QuestScriptReference;
import xtdpotato.xero_quest_journal.core.model.TriggerGraph;
import xtdpotato.xero_quest_journal.core.runtime.QuestEventGraphs;
import xtdpotato.xero_quest_journal.core.runtime.QuestRuntime;
import xtdpotato.xero_quest_journal.core.runtime.QuestScripts;

final class ScriptGuideRegression {
    private static int stage;
    private static long captureAfter;
    private static CompletableFuture<?> pending;
    private static Screen editor;
    private static final String DRAFT = "const draft = 15;\ndraft >= 10;";
    private static final Path OUTPUT = Path.of("..", "build", "verification");

    static boolean tick(Minecraft game) throws Exception {
        if (game.screen instanceof AnimatedQuestScreen animated && animated.inputBlocked()) return false;
        switch (stage) {
            case 0 -> {
                game.getWindow().setWindowed(1920, 1080);
                game.getWindow().setWidth(1920);
                game.getWindow().setHeight(1080);
                game.options.guiScale().set(2);
                game.resizeDisplay();
                game.getLanguageManager().setSelected("zh_cn");
                game.options.languageCode = "zh_cn";
                var server = game.getSingleplayerServer();
                var playerId = game.player.getUUID();
                pending = CompletableFuture.allOf(game.reloadResourcePacks(),
                        server.submit(() -> checkRuntime(server.getPlayerList().getPlayer(playerId))));
            }
            case 1 -> {
                if (!pending.isDone()) return false;
                pending.join();
                game.setScreen(new QuestConfigScreen(null));
            }
            case 2 -> button(game, "config-tab-tools").onPress();
            case 3 -> {
                button(game, "script-guide").onPress();
                require(game.screen.getTitle().getString().equals("脚本与节点手册"), "Settings did not open the localized guide");
                var search = search(game);
                search.setValue("LOCATIONFOUND");
                require(button(game, "script-guide-topic-location_fields").visible, "Identifier search failed");
                search.setValue("event.mouseWidth");
                require(button(game, "script-guide-topic-mouse_fields").visible, "KubeJS field alias search failed");
                search.setValue("回执");
                require(button(game, "script-guide-topic-debug").visible, "Localized body search failed");
                selectCategory(game, "VARIABLES");
                require(game.screen.children().stream().noneMatch(child -> child instanceof StyledButton row
                        && row.styleId().startsWith("script-guide-topic-") && row.visible), "Category did not restrict search");
                search.setValue("mouseWidth");
                require(button(game, "script-guide-topic-mouse_fields").visible, "Category and search did not combine");
                selectCategory(game, "METHODS");
                search.setValue("math.floor");
                require(button(game, "script-guide-topic-math").visible, "Method search failed");
                captureAfter = ClientSmokeTest.renderedFrames + 3;
            }
            case 4 -> {
                if (ClientSmokeTest.renderedFrames < captureAfter) return false;
                capture(game, "script-guide-reference-zh-1080");
                game.options.guiScale().set(4);
                game.resizeDisplay();
                require(search(game).getValue().equals("math.floor"), "GUI scaling lost search");
                require(button(game, "script-guide-topic-math").visible, "GUI scaling lost category");
                game.options.guiScale().set(2);
                game.resizeDisplay();
                editor = openEditor(game);
            }
            case 5 -> {
                button(game, "script-guide").onPress();
                require(button(game, "script-guide-topic-click_level").visible, "Editor did not open the relevant walkthrough");
                captureAfter = ClientSmokeTest.renderedFrames + 3;
            }
            case 6 -> {
                if (ClientSmokeTest.renderedFrames < captureAfter) return false;
                capture(game, "script-guide-walkthrough-zh-1080");
                button(game, "script-guide-copy").onPress();
                require(game.keyboardHandler.getClipboard().equals(example(QuestScriptReference.Kind.GRAPH_PREDICATE,
                        "function_graph")), "Copy did not use the real example");
                game.options.guiScale().set(4);
                game.resizeDisplay();
                captureAfter = ClientSmokeTest.renderedFrames + 3;
            }
            case 7 -> {
                if (ClientSmokeTest.renderedFrames < captureAfter) return false;
                capture(game, "script-guide-walkthrough-zh-scale4-1080");
                button(game, "script-guide-back").onPress();
            }
            case 8 -> {
                if (game.screen != editor) return false;
                var draft = (MultiLineEditBox) editor.children().stream()
                        .filter(MultiLineEditBox.class::isInstance).findFirst().orElseThrow();
                require(draft.getValue().equals(DRAFT), "Tutorial navigation reset the script draft");
                Files.writeString(OUTPUT.resolve("script-guide-result.txt"),
                        "PASS 1920x1080 at GUI scales 2 and 4: settings and editor entry points, contextual walkthrough, "
                                + "identifier and full-text search, category filtering, copy and draft preservation, "
                                + "actual graph unlock at level 10 and rejection at level 9, built-in JS examples and methods.\n");
                return true;
            }
            default -> throw new AssertionError("Unexpected guide stage " + stage);
        }
        stage++;
        return false;
    }

    private static Screen openEditor(Minecraft game) throws Exception {
        var type = Class.forName("xtdpotato.xero_quest_journal.client.QuestScriptEditorScreen");
        var constructor = type.getDeclaredConstructor(Screen.class, Component.class, String.class, Consumer.class,
                QuestScriptReference.Kind.class);
        constructor.setAccessible(true);
        var screen = (Screen) constructor.newInstance(null, Component.literal("JavaScript"), DRAFT,
                (Consumer<String>) unused -> {}, QuestScriptReference.Kind.GRAPH_PREDICATE);
        game.setScreen(screen);
        return screen;
    }

    private static void checkRuntime(ServerPlayer player) {
        try {
            String gate = "guide_smoke_gate", locked = "guide_smoke_locked";
            var graph = new TriggerGraph(List.of(
                    new TriggerGraph.Node("start", "event", 0, 0, Map.of("event", "click", "cooldown", "1")),
                    new TriggerGraph.Node("check", "js", 0, 0,
                            Map.of("mode", "script", "script", example(QuestScriptReference.Kind.GRAPH_PREDICATE, "function_graph"))),
                    new TriggerGraph.Node("unlock", "unlock", 0, 0, Map.of("target", locked))),
                    List.of(new TriggerGraph.Edge("start", "check", "next"), new TriggerGraph.Edge("check", "unlock", "true")));
            var presentation = new QuestPresentation(true, 400, 240, List.of(
                    new QuestPresentation.Control("button", "button", "Check", 20, 30, 100, 24, "", Map.of(), graph)));
            Files.createDirectories(QuestRepository.root());
            Files.writeString(QuestRepository.root().resolve(gate + ".html"),
                    xtdpotato.xero_quest_journal.core.io.QuestPresentationDocuments.write(
                            "<quest id=\"" + gate + "\" type=\"guide\" name=\"Guide smoke gate\"/>", presentation));
            Files.writeString(QuestRepository.root().resolve(locked + ".html"), "<quest id=\"" + locked
                    + "\" type=\"normal\" name=\"Guide smoke locked\"><parents><parent id=\"" + gate + "\"/></parents></quest>");
            QuestRepository.reload();
            player.giveExperienceLevels(9 - player.experienceLevel);
            QuestEventGraphs.click(player, gate, "button");
            require(!QuestRuntime.snapshot(player).get(locked).unlocked(), "Example unlocked below level 10");
            player.giveExperienceLevels(1);
            QuestEventGraphs.reset(player, QuestRepository.find(gate));
            QuestEventGraphs.click(player, gate, "button");
            require(QuestRuntime.snapshot(player).get(locked).unlocked(), "Example failed to unlock at level 10");
            for (var kind : QuestScriptReference.Kind.values()) {
                if (kind == QuestScriptReference.Kind.KUBEJS) continue;
                for (var example : QuestScriptReference.examples(kind)) {
                    require(QuestScripts.syntaxError(example.source()).isEmpty(), "Invalid example " + example.id());
                    var value = QuestScripts.run(player, example.source(), kind != QuestScriptReference.Kind.REWARD_FILE,
                            Map.of("eventType", "click", "sneaking", "true", "health", "10", "maxHealth", "20",
                                    "mouseInside", "true", "locationFound", "true", "locatedDimension", "minecraft:overworld"));
                    if (kind != QuestScriptReference.Kind.REWARD_FILE)
                        require(value instanceof Boolean, "Non-Boolean example " + example.id());
                }
            }
            require(Boolean.TRUE.equals(QuestScripts.run(player, """
                    Number.isFinite(10) && Number.isNaN(NaN) && "test".includes("es")
                        && [1, 2].includes(2) && [1, 2].reduce((sum, n) => sum + n, 0) === 3
                        && Math.trunc(-1.2) === -1 && JSON.parse('{"level":10}').level === 10;
                    """, true)), "Documented methods failed in the bundled JS engine");
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static String example(QuestScriptReference.Kind kind, String id) {
        return QuestScriptReference.examples(kind).stream().filter(example -> example.id().equals(id))
                .findFirst().orElseThrow().source();
    }
    private static StyledButton button(Minecraft game, String id) {
        return game.screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                .filter(button -> button.styleId().equals(id)).findFirst().orElseThrow();
    }
    private static EditBox search(Minecraft game) {
        return game.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                .findFirst().orElseThrow();
    }
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void selectCategory(Minecraft game, String value) throws ClassNotFoundException {
        Class type = Class.forName("xtdpotato.xero_quest_journal.client.ScriptGuide$Category");
        ((StyledChoiceButton) button(game, "script-guide-category")).select(Enum.valueOf(type, value));
    }
    private static void capture(Minecraft game, String name) throws Exception {
        Files.createDirectories(OUTPUT);
        try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
            require(image.getWidth() == 1920 && image.getHeight() == 1080, "Screenshot is not 1920x1080");
            image.writeToFile(OUTPUT.resolve(name + ".png"));
        }
    }
    private static void require(boolean test, String message) { if (!test) throw new AssertionError(message); }
}
