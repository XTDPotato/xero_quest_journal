package xtdpotato.xero_quest_journal.smoke;

import com.google.gson.GsonBuilder;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.level.ServerPlayer;
import xtdpotato.xero_quest_journal.client.*;
import xtdpotato.xero_quest_journal.core.QuestConfig;
import xtdpotato.xero_quest_journal.core.io.*;
import xtdpotato.xero_quest_journal.core.model.*;
import xtdpotato.xero_quest_journal.core.runtime.*;

/** Real authoring workflows, evaluated examples and documentation photographs. */
final class AuthoringDocumentationRegression {
    private static final Path OUTPUT = Path.of("..", "build", "verification");
    private static final String ID = "docs_js_demo";
    private static final String[] TABS = {"general", "motion", "notifications", "appearance", "tasks", "tools"};
    private static int stage, wait, tabIndex;
    private static long tabStartedAt;
    private static CompletableFuture<?> pending;
    private static CompletableFuture<Void> language;
    private static QuestConfigScreen settings;
    private static QuestScreen journal;
    private static QuestTriggerGraphScreen graphEditor;
    private static QuestRewardsScreen rewardsEditor;
    private static String savedScript;
    private static boolean pickupPositionVerified;
    private static boolean layoutEditorOpened;
    private static boolean originalNoticeReducedMotion;
    private static boolean serverSettingsStarted;
    private static int expectedPageSize;
    private static boolean expectedPagination;
    private static boolean expectedReiTask, expectedReiMail;
    private static TriggerGraph graph = graph("eventType === \"click\" && Number(experienceLevel) >= 10;", false);

    static boolean tick(Minecraft game) throws Exception {
        MailArrivalToast.clear();
        QuestUnlockToast.clear();
        XeroToast.clear();
        if (game.screen instanceof AnimatedQuestScreen animated && animated.inputBlocked()) return false;
        if (game.player == null || game.level == null || --wait > 0) return false;
        if (pending != null) {
            if (!pending.isDone()) return false;
            pending.join();
            pending = null;
        }
        switch (stage) {
            case 0 -> {
                Files.createDirectories(OUTPUT);
                game.options.guiScale().set(2);
                game.getWindow().setWindowed(1920, 1080);
                game.getWindow().setWidth(1920);
                game.getWindow().setHeight(1080);
                game.resizeDisplay();
                game.getLanguageManager().setSelected("zh_cn");
                game.options.languageCode = "zh_cn";
                language = game.reloadResourcePacks();
                pending = CompletableFuture.runAsync(() -> {
                    try { setupAndCheck(game); } catch (Exception failure) { throw new RuntimeException(failure); }
                }, game.getSingleplayerServer());
                wait = 30;
            }
            case 1 -> {
                if (!language.isDone() || game.getOverlay() != null) return false;
                language.join();
                ClientPreferences.get().reducedMotion = false;
                ClientPreferences.get().popupAnimationMillis = 100;
                ClientEditMode.set(false);
                settings = new QuestConfigScreen(null);
                game.setScreen(settings);
                require(game.screen == settings, "Personal settings require author mode");
                wait = 8;
            }
            case 2 -> {
                var inventory = button(settings, "config-inventory");
                boolean original = ClientPreferences.get().inventoryButton;
                int x = inventory.getX() + inventory.getWidth() / 2;
                int y = inventory.getY() + inventory.getHeight() / 2;
                require(settings.mouseClicked(x, y, 0), "Inventory switch could not be clicked");
                settings.mouseReleased(x, y, 0);
                require(draft().inventoryButton != original && ClientPreferences.get().inventoryButton == original,
                        "Inventory switch did not stage its change on one click");
                settings.mouseClicked(x, y, 0);
                settings.mouseReleased(x, y, 0);
                require(draft().inventoryButton == original,
                        "Inventory switch could not restore its previous value");
                capture(game, "settings-general-zh-1920");
                ClientEditMode.set(true);
                tabStartedAt = System.nanoTime();
                button(settings, "config-tab-motion").onPress();
                require((double) call(field(settings, "tabMotion"), "position") == 0,
                        "Settings tab transition did not start");
                require((int) call(settings, "tabMillis") == 100, "Settings tab duration is not 100ms");
                wait = 5;
            }
            case 3 -> {
                if ((double) call(field(settings, "tabMotion"), "position") != 1
                        && System.nanoTime() - tabStartedAt < 500_000_000L) return false;
                require((double) call(field(settings, "tabMotion"), "position") == 1, "100ms tab did not settle");
                capture(game, "settings-motion-zh-1920");
                tabIndex = 2;
                button(settings, "config-tab-" + TABS[tabIndex]).onPress();
                wait = 5;
            }
            case 4 -> {
                if ((double) call(field(settings, "tabMotion"), "position") != 1) return false;
                if (tabIndex == 2 && !pickupPositionVerified) {
                    if (!verifyPickupPositionSetting(game)) return false;
                    pickupPositionVerified = true;
                    return false;
                }
                capture(game, "settings-" + TABS[tabIndex] + "-zh-1920");
                if (++tabIndex < TABS.length) {
                    button(settings, "config-tab-" + TABS[tabIndex]).onPress();
                    wait = 5;
                    return false;
                }
                game.options.guiScale().set(4);
                game.resizeDisplay();
                button(settings, "config-tab-general").onPress();
                wait = 6;
            }
            case 5 -> {
                capture(game, "settings-general-zh-1920-scale4");
                var rail = settings.children().stream().filter(net.minecraft.client.gui.components.AbstractWidget.class::isInstance)
                        .map(net.minecraft.client.gui.components.AbstractWidget.class::cast)
                        .filter(widget -> widget.getClass().getSimpleName().equals("ScrollRail")).findFirst().orElseThrow();
                rail.setFocused(true);
                rail.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_END, 0, 0);
                wait = 10;
            }
            case 6 -> {
                var done = button(settings, "config-save");
                require(settings.getChildAt(done.getX() + 3, done.getY() + 3).orElse(null) == done,
                        "Settings footer intercepted by scrolled body");
                var last = button(settings, "inventory-placement");
                require(last.getY() + last.getHeight() <= (int) call(settings, "bodyBottom"),
                        "Final personal setting is unreachable");
                verifySettingsDraft(game);
                settings = new QuestConfigScreen(null);
                ClientPreferences.get().reducedMotion = true;
                game.setScreen(settings);
                button(settings, "config-tab-tasks").onPress();
                expectedPagination = !ClientQuestProgress.taskPagination();
                expectedPageSize = ClientQuestProgress.tasksPerPage() + 10;
                button(settings, "task-pagination").onPress();
                button(settings, "task-page-size-more").onPress();
                button(settings, "config-tab-appearance").onPress();
                button(settings, "theme").onPress();
                game.screen.children().stream().filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                        .map(net.minecraft.client.gui.components.EditBox.class::cast).findFirst().orElseThrow().setValue("#a1b2c3");
                button(game.screen, "theme-save").onPress();
                if (QuestReiShortcuts.available()) {
                    expectedReiTask = !QuestReiShortcuts.contains("task");
                    expectedReiMail = !QuestReiShortcuts.contains("mail");
                    button(settings, "config-tab-tools").onPress();
                    button(settings, "rei-shortcuts").onPress();
                    var switches = game.screen.children().stream()
                            .filter(net.minecraft.client.gui.components.Checkbox.class::isInstance)
                            .map(net.minecraft.client.gui.components.Checkbox.class::cast).toList();
                    require(switches.size() == 2, "Both REI settings should be available");
                    switches.forEach(net.minecraft.client.gui.components.Checkbox::onPress);
                    button(game.screen, "rei-shortcuts-apply").onPress();
                    require(game.screen == settings && QuestReiShortcuts.contains("task") != expectedReiTask
                            && QuestReiShortcuts.contains("mail") != expectedReiMail, "REI edits escaped the draft");
                }
                button(settings, "config-save").onPress();
                require(field(settings, "configPending") != null, "Save did not await server acknowledgement");
                stage = 60;
                wait = 5;
            }
            case 61 -> {
                if (!serverSettingsStarted) {
                    if (field(settings, "configPending") != null) return false;
                    require(game.screen != settings && ClientQuestProgress.taskPagination() == expectedPagination
                            && ClientQuestProgress.tasksPerPage() == expectedPageSize
                            && ClientQuestProgress.uiTheme().colors().containsValue("#a1b2c3"),
                            "Server settings did not commit on Save");
                    if (QuestReiShortcuts.available())
                        require(QuestReiShortcuts.contains("task") == expectedReiTask
                                && QuestReiShortcuts.contains("mail") == expectedReiMail, "REI settings did not save");
                    settings = new QuestConfigScreen(null);
                    game.setScreen(settings);
                    button(settings, "config-reset-all").onPress();
                    button(game.screen, "overflow-confirm").onPress();
                    button(settings, "config-save").onPress();
                    serverSettingsStarted = true;
                    return false;
                }
                if (field(settings, "configPending") != null) return false;
                var defaults = new QuestConfig.Defaults();
                require(game.screen != settings && ClientQuestProgress.taskPagination() == defaults.taskPagination
                        && ClientQuestProgress.tasksPerPage() == defaults.tasksPerPage
                        && ClientQuestProgress.uiTheme().colors().isEmpty(), "Server settings did not reset");
                if (QuestReiShortcuts.available())
                    require(QuestReiShortcuts.contains("task") && QuestReiShortcuts.contains("mail"),
                            "REI defaults did not restore both shortcuts");
                ClientPreferences.get().reducedMotion = false;
                Files.writeString(OUTPUT.resolve("settings-menu-result.txt"),
                        "PASS at 1920x1080: six settings tabs, client/server drafts, page/global reset, cancel, save, scale-4 footer and notice layout.\n");
                desktop(game);
                journal = QuestScreen.task(null, ID);
                game.setScreen(journal);
                stage = 6;
                wait = 10;
            }
            case 7 -> {
                game.getToasts().clear();
                capture(game, "task-js-example-zh-1920");
                graphEditor = new QuestTriggerGraphScreen(journal, graph, ID, "button",
                        Map.of("button", control(graph)), ignored -> {});
                game.setScreen(graphEditor);
                selectPredicate();
                wait = 10;
            }
            case 8 -> {
                var mode = button(graphEditor, "graph-mode");
                var edit = graphEditor.children().stream().filter(StyledButton.class::isInstance)
                        .map(StyledButton.class::cast).filter(widget -> widget.styleId().endsWith("edit_script"))
                        .findFirst().orElseThrow();
                require(mode.getY() + mode.getHeight() <= edit.getY(), "JS mode control covers script editor entry");
                capture(game, "js-predicate-graph-zh-1920");
                var type = Class.forName("xtdpotato.xero_quest_journal.client.QuestScriptEditorScreen");
                var constructor = type.getDeclaredConstructor(Screen.class, String.class, Consumer.class);
                constructor.setAccessible(true);
                savedScript = null;
                game.setScreen((Screen) constructor.newInstance(graphEditor,
                        "eventType === \"click\" && Number(experienceLevel) >= 10;",
                        (Consumer<String>) value -> savedScript = value));
                wait = 8;
            }
            case 9 -> {
                capture(game, "js-editor-reference-zh-1920");
                button(game.screen, "script-reference-examples").onPress();
                ((StyledChoiceButton<QuestScriptReference.Example>) button(game.screen, "script-example-select"))
                        .select(QuestScriptReference.examples(QuestScriptReference.Kind.GRAPH_PREDICATE).stream()
                                .filter(example -> example.id().equals("function_graph")).findFirst().orElseThrow());
                wait = 6;
            }
            case 10 -> {
                capture(game, "js-editor-examples-zh-1920");
                var editor = textBox(game.screen);
                String previous = editor.getValue();
                button(game.screen, "script-example-insert").onPress();
                require(editor.getValue().startsWith(previous), "Example insertion replaced the existing draft");
                editor.setValue("//" + "x".repeat(16381));
                button(game.screen, "script-example-insert").onPress();
                require(editor.getValue().length() == 16383, "Example insertion truncated the existing draft");
                editor.setValue("return true;");
                button(game.screen, "script-save").onPress();
                require(game.screen.getClass().getSimpleName().equals("QuestScriptEditorScreen") && savedScript == null,
                        "Invalid top-level return was saved");
                wait = 6;
            }
            case 11 -> {
                capture(game, "js-editor-syntax-error-zh-1920");
                textBox(game.screen).setValue("Number(experienceLevel) >= 10;");
                String beforeResize = textBox(game.screen).getValue();
                game.options.guiScale().set(4);
                game.resizeDisplay();
                require(textBox(game.screen).getValue().equals(beforeResize), "Script draft lost on resize");
                button(game.screen, "script-help").onPress();
                require(textBox(game.screen).getValue().equals(beforeResize), "Reference toggle lost draft");
                desktop(game);
                button(game.screen, "script-save").onPress();
                require(game.screen == graphEditor && "Number(experienceLevel) >= 10;".equals(savedScript),
                        "Valid script draft did not return to its graph");
                var nodes = (List<TriggerGraph.Node>) field(graphEditor, "nodes");
                int index = 1;
                var visual = new TriggerGraph.Node("check", "js", 230, 50,
                        Map.of("mode", "visual", "field", "experienceLevel", "operator", "gte",
                                "expected", "10", "logic", "single"));
                nodes.set(index, visual);
                call(graphEditor, "init");
                wait = 8;
            }
            case 12 -> {
                capture(game, "visual-predicate-graph-zh-1920");
                var type = Class.forName("xtdpotato.xero_quest_journal.client.QuestScriptFileScreen");
                var constructor = type.getDeclaredConstructor(Screen.class, String.class);
                constructor.setAccessible(true);
                game.setScreen((Screen) constructor.newInstance(graphEditor, "conditions/docs_level.js"));
                wait = 8;
            }
            case 13 -> {
                capture(game, "js-condition-file-zh-1920");
                textBox(game.screen).setValue("experienceLevel >= 5;");
                button(game.screen, "script-file-save").onPress();
                wait = 8;
            }
            case 14 -> {
                if (game.screen != graphEditor) return false;
                require(QuestScripts.source("conditions/docs_level.js").equals("experienceLevel >= 5;"),
                        "File-backed editor did not persist its source");
                rewardsEditor = new QuestRewardsScreen(journal, List.of(
                        new QuestDefinition.Reward("script", "rewards/docs_welcome.js", 1)),
                        "manual", (values, mode) -> {});
                game.setScreen(rewardsEditor);
                var draft = ((List<?>) field(rewardsEditor, "rewards")).getFirst();
                var method = QuestRewardsScreen.class.getDeclaredMethod("editSource", draft.getClass());
                method.setAccessible(true);
                method.invoke(rewardsEditor, draft);
                require(field(game.screen, "kind") == QuestScriptReference.Kind.REWARD_FILE,
                        "Reward script entry did not open the contextual reference editor");
                wait = 10;
            }
            case 15 -> {
                capture(game, "js-reward-file-zh-1920");
                textBox(game.screen).setValue("message(\"Saved reward example\");");
                button(game.screen, "script-file-save").onPress();
                wait = 8;
            }
            case 16 -> {
                if (game.screen != rewardsEditor) return false;
                require(QuestScripts.source("rewards/docs_welcome.js").equals("message(\"Saved reward example\");"),
                        "Reward script source did not persist");
                game.setScreen(new MailboxScreen(journal));
                wait = 10;
            }
            case 17 -> {
                capture(game, "mailbox-authoring-zh-1920");
                game.setScreen(QuestScreen.overview(null));
                wait = 10;
            }
            case 18 -> {
                capture(game, "overview-authoring-zh-1920");
            }
            case 19 -> {
                if (!AuthoringInteractionRegression.tick(game)) return false;
            }
            case 20 -> {
                if (!DocumentationGalleryRegression.tick(game)) return false;
                game.setScreen(null);
                return true;
            }
            default -> throw new AssertionError("Unknown authoring documentation stage " + stage);
        }
        stage++;
        return false;
    }

    private static void setupAndCheck(Minecraft game) throws Exception {
        var player = game.getSingleplayerServer().getPlayerList().getPlayer(game.player.getUUID());
        Files.createDirectories(QuestRepository.root());
        Files.createDirectories(QuestConfig.root().resolve("scripts/conditions"));
        Files.createDirectories(QuestConfig.root().resolve("scripts/rewards"));
        Files.writeString(QuestConfig.root().resolve("scripts/conditions/docs_level.js"), "experienceLevel >= 10;");
        Files.writeString(QuestConfig.root().resolve("scripts/rewards/docs_welcome.js"),
                "message(\"Congratulations, \" + playerName + \"!\");\ncommand(\"say Quest reward claimed\");");
        Files.writeString(QuestRepository.root().resolve(ID + ".html"),
                QuestPresentationDocuments.write("<quest id=\"" + ID + "\" name=\"学习 JavaScript 判断\" type=\"guide\" icon=\"minecraft:book\">"
                        + "<content><h2>编写第一个判断</h2><p>点击事件进入判断，满足等级条件时执行真分支。</p>"
                        + "<p>事件图中的字段都是字符串；使用 Number(experienceLevel) 进行数值比较。</p></content></quest>",
                        new QuestPresentation(true, 400, 280, List.of(control(graph)))));
        QuestRepository.reload();
        require(QuestRepository.find(ID) != null, "Documentation quest failed to load");
        player.giveExperienceLevels(15 - player.experienceLevel);
        player.setHealth(player.getMaxHealth() / 2);
        player.setShiftKeyDown(true);
        var context = new LinkedHashMap<String, String>();
        for (String name : TriggerGraph.FIELDS) context.put(name, QuestVisualPredicate.field(player, name, "click", "", ID, "button"));
        context.put("mouseInside", "true");
        context.put("locationFound", "true");
        context.put("locatedDimension", player.level().dimension().location().toString());
        require(QuestScripts.syntaxError("return true;").length() > 0, "Top-level return accepted");
        require(QuestScripts.syntaxError("while (true) {}").isEmpty(), "Syntax check executed a loop");
        boolean invalidModeRejected = false;
        try { new TriggerGraph.Node("invalid", "js", 0, 0, Map.of("mode", "javascript")); }
        catch (IllegalArgumentException expected) { invalidModeRejected = true; }
        require(invalidModeRejected, "Unknown predicate mode accepted");
        require(Boolean.TRUE.equals(QuestScripts.run(player, "experienceLevel === 15;", true)), "File numeric binding changed");
        require(Boolean.TRUE.equals(QuestScripts.run(player, "experienceLevel === \"15\";", true, context)), "Graph string binding changed");
        for (var kind : QuestScriptReference.Kind.values()) for (var example : QuestScriptReference.examples(kind)) {
            if (kind == QuestScriptReference.Kind.KUBEJS) continue;
            require(QuestScripts.syntaxError(example.source()).isEmpty(), "Invalid reference example: " + example.id());
            Object result = QuestScripts.run(player, example.source(), kind != QuestScriptReference.Kind.REWARD_FILE,
                    kind == QuestScriptReference.Kind.GRAPH_PREDICATE ? context : Map.of());
            if (kind != QuestScriptReference.Kind.REWARD_FILE)
                require(result instanceof Boolean, "Reference predicate is not Boolean: " + example.id());
        }
        for (String value : List.of("1;", "\"true\";", "undefined;"))
            require(!Boolean.TRUE.equals(QuestScripts.run(player, value, true, context)), "Truthy value accepted: " + value);
        checkGraph(player, "true;", "TRUE", false);
        checkGraph(player, "1;", "FALSE", false);
        checkGraph(player, "\"true\";", "FALSE", false);
        checkGraph(player, "missingBinding;", null, false);
        checkGraph(player, "true;", "TRUE", true);
        QuestEventGraphs.reset(player, QuestRepository.find("docs_branch"));
        QuestEventGraphs.click(player, "docs_branch", "button");
        require("FALSE".equals(QuestControlData.get(player).properties(player, QuestRepository.find("docs_branch"), "button").get("value")),
                "Successful once-only predicate did not route false on retry");
        exportInterfaces(player, context);
        AuthoringInteractionRegression.runtime(player);
        QuestProgressData.get(player.server).focused(player.getUUID(), "");
    }
    private static void checkGraph(ServerPlayer player, String source, String expected, boolean once) throws Exception {
        Files.writeString(QuestRepository.root().resolve("docs_branch.html"),
                QuestPresentationDocuments.write("<quest id=\"docs_branch\" name=\"判断分支验证\" type=\"guide\"/>",
                        new QuestPresentation(true, 400, 240, List.of(control(graph(source, once))))));
        QuestRepository.reload();
        var quest = QuestRepository.find("docs_branch");
        QuestControlData.get(player).resetTask(player, quest);
        QuestEventGraphs.click(player, quest.id(), "button");
        require(Objects.equals(expected, QuestControlData.get(player).properties(player, quest, "button").get("value")),
                "Incorrect JS branch for " + source);
    }
    private static TriggerGraph graph(String source, boolean once) {
        return new TriggerGraph(List.of(
                new TriggerGraph.Node("clicked", "event", 20, 50, Map.of("event", "click", "cooldown", "1")),
                new TriggerGraph.Node("check", "js", 230, 50, Map.of("mode", "script", "script", source, "once", Boolean.toString(once))),
                new TriggerGraph.Node("yes", "set_property", 600, 0, Map.of("control", "button", "property", "value", "value", "TRUE")),
                new TriggerGraph.Node("no", "set_property", 600, 150, Map.of("control", "button", "property", "value", "value", "FALSE"))),
                List.of(new TriggerGraph.Edge("clicked", "check", "next"),
                        new TriggerGraph.Edge("check", "yes", "true"), new TriggerGraph.Edge("check", "no", "false")));
    }
    private static QuestPresentation.Control control(TriggerGraph graph) {
        return new QuestPresentation.Control("button", "button", "检查经验等级", 20, 190, 180, 28, "", Map.of(), graph);
    }
    private static void exportInterfaces(ServerPlayer player, Map<String, String> context) throws Exception {
        var gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
        var routes = new TreeMap<String, Integer>();
        var dispatcher = player.server.getCommands().getDispatcher();
        for (String name : List.of("xero_quest", "xero_toast", "xero_structure", "xero_anecdote")) {
            var root = dispatcher.getRoot().getChild(name);
            require(root != null, "Missing command root " + name);
            for (int permission : new int[]{0, 2, 4})
                for (String usage : dispatcher.getAllUsage(root, player.createCommandSourceStack().withPermission(permission), true))
                    routes.putIfAbsent("/" + name + (usage.isBlank() ? "" : " " + usage), permission);
        }
        Files.writeString(OUTPUT.resolve("commands-runtime.json"), gson.toJson(routes));
        var examples = new ArrayList<Map<String, String>>();
        for (var kind : QuestScriptReference.Kind.values())
            for (var example : QuestScriptReference.examples(kind))
                examples.add(Map.of("kind", kind.name(), "id", example.id(), "source", example.source()));
        Files.writeString(OUTPUT.resolve("script-reference-examples.json"), gson.toJson(examples));
        Files.writeString(OUTPUT.resolve("script-graph-context.json"), gson.toJson(context));
    }
    private static void selectPredicate() throws Exception {
        set(graphEditor, "selected", "check");
        ((Set<String>) field(graphEditor, "selectedIds")).add("check");
        call(graphEditor, "init");
    }
    private static void desktop(Minecraft game) {
        game.options.guiScale().set(2);
        game.getWindow().setWindowed(1920, 1080);
        game.getWindow().setWidth(1920);
        game.getWindow().setHeight(1080);
        game.resizeDisplay();
    }

    private static ClientPreferences draft() throws Exception {
        return (ClientPreferences) field(field(settings, "draft"), "local");
    }

    private static void verifySettingsDraft(Minecraft game) throws Exception {
        var live = ClientPreferences.get();
        live.reducedMotion = true;
        var state = field(settings, "draft");
        var originalQuest = live.lastSelectedQuestId;
        live.lastSelectedQuestId = "settings-test";
        var liveDefault = live.defaultView;
        var view = (StyledChoiceButton<String>) buttonChoice(settings, "default-view");
        view.select("overview");
        button(settings, "config-mail_inventory").onPress();
        button(settings, "config-hud").onPress();
        require(draft().defaultView.equals("overview") && live.defaultView.equals(liveDefault)
                && draft().mailboxInventoryButton != live.mailboxInventoryButton && draft().trackingHud != live.trackingHud,
                "General settings escaped their draft");
        button(settings, "inventory-placement").onPress();
        require(game.screen.getClass().getSimpleName().equals("InventoryPlacementScreen"), "Placement did not open");
        var oldPosition = live.taskInventoryPosition;
        var newPosition = new InventoryEntryPosition("bottom_right", 11, 12);
        set(game.screen, "task", newPosition);
        button(game.screen, "placement-save").onPress();
        require(draft().taskInventoryPosition.equals(newPosition) && live.taskInventoryPosition.equals(oldPosition),
                "Placement was not staged");
        button(settings, "config-tab-motion").onPress();
        button(settings, "config-reduced_motion").onPress();
        button(settings, "popup-duration-more").onPress();
        require(draft().reducedMotion && draft().popupAnimationMillis == 150, "Motion controls did not stage");
        button(settings, "mailbox-animation-editor").onPress();
        button(game.screen, "mail-animation-save").onPress();
        require(field(state, "mailbox") != null && game.screen == settings, "Mailbox animation did not stage");
        button(settings, "config-reset-tab").onPress();
        require(draft().popupAnimationMillis == 200 && !draft().reducedMotion
                && draft().defaultView.equals("overview"), "Motion reset affected another tab");
        button(settings, "config-tab-notifications").onPress();
        button(settings, "task-toast-icon-scale-more").onPress();
        button(settings, "config-hud_auto_avoid_minimap").onPress();
        ((StyledChoiceButton<String>) buttonChoice(settings, "hud-minimap-corner")).select("bottom_right");
        require(draft().taskToastIconScalePercent == 38 && !draft().hudAutoAvoidMinimap
                && draft().minimapCorner.equals("bottom_right"), "Notification settings did not stage");
        button(settings, "config-tab-appearance").onPress();
        button(settings, "journey-tab-underline-more").onPress();
        button(settings, "tracking-marker-scale-more").onPress();
        button(settings, "theme").onPress();
        var themeField = game.screen.children().stream().filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                .map(net.minecraft.client.gui.components.EditBox.class::cast).findFirst().orElseThrow();
        themeField.setValue("#a1b2c3");
        button(game.screen, "theme-save").onPress();
        require(game.screen == settings && ((Map<?, ?>) field(state, "themeColors")).containsValue("#a1b2c3"),
                "Theme draft did not stage");
        button(settings, "legendary-background").onPress();
        require(game.screen.getClass().getSimpleName().equals("LegendaryBackgroundScreen"), "Background editor did not open");
        var background = game.screen;
        var fields = (Map<String, net.minecraft.client.gui.components.EditBox>) field(background, "inputs");
        fields.get("background_scale").setValue("1.2");
        fields.get("background_offset_x").setValue("8");
        fields.get("background_offset_y").setValue("-4");
        ((StyledChoiceButton<String>) buttonChoice(background, "hot-background-mode")).select("contain");
        button(background, "hot-background-save").onPress();
        require(game.screen == settings && draft().legendaryBackgroundScale == 1.2
                && draft().legendaryBackgroundOffsetX == 8 && draft().legendaryBackgroundOffsetY == -4
                && draft().legendaryBackgroundMode.equals("contain") && live.legendaryBackgroundScale == 1,
                "Legendary background options did not stage");
        draft().legendaryBackground = "test.png";
        button(settings, "legendary-background-reset").onPress();
        require(draft().legendaryBackground.isEmpty() && draft().journeyTabUnderlineHeight == 4
                && draft().trackingMarkerScalePercent == 55, "Appearance controls did not stage");
        button(settings, "config-tab-tasks").onPress();
        boolean pagination = ClientQuestProgress.taskPagination();
        int size = ClientQuestProgress.tasksPerPage();
        button(settings, "task-pagination").onPress();
        button(settings, "task-page-size-more").onPress();
        button(settings, "config-quest_reward_sources").onPress();
        ((StyledChoiceButton<String>) buttonChoice(settings, "quest-context-menu-position")).select("fixed");
        button(settings, "quest-context-menu-x-more").onPress();
        button(settings, "quest-context-menu-y-less").onPress();
        require((boolean) field(state, "pagination") != pagination && (int) field(state, "pageSize") == size + 10
                && ClientQuestProgress.taskPagination() == pagination && ClientQuestProgress.tasksPerPage() == size
                && draft().questRewardSources && draft().fixedQuestContextMenuPosition
                && draft().questContextMenuXPercent == 55 && draft().questContextMenuYPercent == 20,
                "Task settings did not stage");
        button(settings, "config-tab-tools").onPress();
        draft().collapsedJournalGroups = List.of("test");
        button(settings, "collapsed-reset").onPress();
        button(settings, "keys").onPress();
        button(game.screen, "config-key-0").onPress();
        game.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_U, 0, 0);
        button(game.screen, "config-keys-apply").onPress();
        require(game.screen == settings && !((Map<?, ?>) field(state, "keys")).isEmpty()
                && draft().collapsedJournalGroups.isEmpty(), "Tool changes did not stage");
        button(settings, "config-cancel").onPress();
        button(game.screen, "overflow-cancel").onPress();
        require(game.screen == settings && draft().questRewardSources, "Continue editing lost the settings draft");
        button(settings, "config-reset-all").onPress();
        button(game.screen, "overflow-confirm").onPress();
        require(draft().defaultView.equals("journal") && draft().taskToastIconScalePercent == 33
                && draft().journeyTabUnderlineHeight == 3 && !draft().questRewardSources
                && draft().taskInventoryPosition.anchor().equals("top_left")
                && ((Map<?, ?>) field(state, "themeColors")).isEmpty(),
                "Reset all did not restore the affected settings");
        button(settings, "config-cancel").onPress();
        button(game.screen, "overflow-confirm").onPress();
        require(game.screen != settings && live.lastSelectedQuestId.equals("settings-test")
                && live.defaultView.equals(liveDefault) && ClientQuestProgress.taskPagination() == pagination,
                "Discard wrote live settings or erased unrelated state");
        settings = new QuestConfigScreen(null);
        game.setScreen(settings);
        ((StyledChoiceButton<String>) buttonChoice(settings, "default-view")).select("overview");
        button(settings, "config-save").onPress();
        require(game.screen != settings && ClientPreferences.get().defaultView.equals("overview")
                && ClientPreferences.get().lastSelectedQuestId.equals("settings-test"), "Save lost settings or unrelated state");
        ClientPreferences.get().defaultView = liveDefault;
        ClientPreferences.get().lastSelectedQuestId = originalQuest;
        ClientPreferences.get().reducedMotion = false;
        require(ClientPreferences.get().save(), "Could not restore smoke test settings");
    }

    private static boolean verifyPickupPositionSetting(Minecraft game) throws Exception {
        var preferences = draft();
        if (!layoutEditorOpened) {
            originalNoticeReducedMotion = ClientPreferences.get().reducedMotion;
            ClientPreferences.get().reducedMotion = true;
            button(game.screen, "notification-layout").onPress();
            require(game.screen instanceof HudNotificationLayoutScreen,
                    "Visual notice layout editor did not open");
            layoutEditorOpened = true;
            return false;
        }
        require(game.screen instanceof HudNotificationLayoutScreen,
                "Visual notice layout editor closed before interaction checks");
        int originalX = preferences.itemPickupToastXPercent;
        int originalY = preferences.itemPickupToastYPercent;
        int originalPickupScale = preferences.itemPickupToastScalePercent;
        int originalTaskTextScale = preferences.taskToastTextScalePercent;
        int originalPickupTextScale = preferences.itemPickupToastTextScalePercent;
        int originalMinimapWidth = preferences.minimapAvoidWidthPercent;
        int originalMinimapHeight = preferences.minimapAvoidHeightPercent;
        int originalTaskX = preferences.taskToastXPercent;
        int originalTaskY = preferences.taskToastYPercent;
        boolean originalAutoAvoid = preferences.hudAutoAvoidMinimap;
        String originalMinimapCorner = preferences.minimapCorner;
        int originalScale = preferences.taskToastScalePercent;
        boolean originalTaskBackground = preferences.taskToastBackgroundEnabled;
        int originalTaskBackgroundOpacity = preferences.taskToastBackgroundOpacityPercent;
        PopupAnimationProfile originalTaskAnimation = preferences.taskToastAnimation;
        var editor = (HudNotificationLayoutScreen) game.screen;
        capture(game, "notification-layout-editor-zh-1920");
        ((net.minecraft.client.gui.components.EditBox) field(editor, "textScaleInput")).setValue("145");
        require((int) field(editor, "taskTextScale") == 145,
                "Task notice text scale input did not update the preview");
        int[] minimap = (int[]) call(editor, "minimapAvoidRect");
        double mapHandleX = minimap[0] - 4, mapHandleY = minimap[1] + minimap[3] - 5;
        editor.mouseClicked(mapHandleX, mapHandleY, 0);
        editor.mouseDragged(mapHandleX - 24 * (double) call(editor, "sceneScale"),
                mapHandleY + 24 * (double) call(editor, "sceneScale"), 0,
                -24 * (double) call(editor, "sceneScale"), 24 * (double) call(editor, "sceneScale"));
        editor.mouseReleased(mapHandleX, mapHandleY, 0);
        require((int) field(editor, "minimapWidth") > originalMinimapWidth
                        && (int) field(editor, "minimapHeight") > originalMinimapHeight,
                "Minimap avoid area resize handle did not update its dimensions");
        int[] bounds = (int[]) call(editor, "selectedRect");
        double factor = (double) call(editor, "sceneScale");
        double sceneX = (double) call(editor, "sceneX"), sceneY = (double) call(editor, "sceneY");
        double centerX = bounds[0] + bounds[2] / 2.0, centerY = bounds[1] + bounds[3] / 2.0;
        editor.mouseClicked(centerX, centerY, 0);
        editor.mouseDragged(centerX + 36 * factor, centerY + 24 * factor, 0, 36 * factor, 24 * factor);
        editor.mouseReleased(centerX + 36 * factor, centerY + 24 * factor, 0);
        require((int) field(editor, "taskX") > 0 && (int) field(editor, "taskY") > originalTaskY,
                "Dragging task notice did not update its normalized position: "
                        + field(editor, "taskX") + "," + field(editor, "taskY"));
        bounds = (int[]) call(editor, "selectedRect");
        double scaleX = bounds[0] + bounds[2] - 2, scaleY = bounds[1] + bounds[3] - 2;
        editor.mouseClicked(scaleX, scaleY, 0);
        editor.mouseDragged(scaleX + 30 * factor, scaleY + 30 * factor, 0, 30 * factor, 30 * factor);
        editor.mouseReleased(scaleX + 30 * factor, scaleY + 30 * factor, 0);
        require((int) field(editor, "taskScale") > originalScale,
                "Dragging the lower-right handle did not resize the task notice");
        var taskBackgroundBox = editor.children().stream()
                .filter(net.minecraft.client.gui.components.Checkbox.class::isInstance)
                .map(net.minecraft.client.gui.components.Checkbox.class::cast)
                .filter(box -> box.getMessage().getString().equals(
                        net.minecraft.network.chat.Component.translatable(
                                "screen.xero_quest_journal.notification_layout.task_background").getString()))
                .findFirst().orElseThrow();
        taskBackgroundBox.onPress();
        ((net.minecraft.client.gui.components.EditBox) field(editor, "backgroundOpacityInput")).setValue("65");
        require((boolean) field(editor, "taskBackground")
                        && (int) field(editor, "taskBackgroundOpacity") == 65,
                "Task notice background controls did not update the preview: enabled="
                        + field(editor, "taskBackground") + ", opacity=" + field(editor, "taskBackgroundOpacity"));
        button(editor, "notification-task-animation").onPress();
        require(game.screen.getClass().getSimpleName().equals("PopupAnimationEditorScreen"),
                "Task notice animation editor did not open");
        ((net.minecraft.client.gui.components.EditBox[]) field(game.screen, "inputs"))[1].setValue("0.75");
        button(game.screen, "popup-animation-preview").onPress();
        require((boolean) field(game.screen, "playing"),
                "Task notice keyframe animation preview did not start");
        button(game.screen, "popup-animation-preview").onPress();
        button(game.screen, "popup-animation-save").onPress();
        require(game.screen == editor
                        && Math.abs(((PopupAnimationProfile) field(editor, "animation")).sample(0).scale() - .75) < .001
                        && preferences.taskToastAnimation.equals(originalTaskAnimation),
                "Task notice animation did not stage in the layout editor");
        button(editor, "notification-play-preview").onPress();
        require((boolean) field(editor, "previewPlaying"),
                "Visual layout editor did not play the task notice animation");
        button(editor, "notification-layout-pickup").onPress();
        ((net.minecraft.client.gui.components.EditBox) field(editor, "scaleInput")).setValue("135");
        require((int) field(editor, "pickupScale") == 135,
                "Pickup notice scale input did not update the visual preview");
        ((net.minecraft.client.gui.components.EditBox) field(editor, "textScaleInput")).setValue("160");
        require((int) field(editor, "pickupTextScale") == 160,
                "Pickup notice text scale input did not update the preview");
        ((net.minecraft.client.gui.components.EditBox) field(editor, "minimapWidthInput")).setValue("32");
        ((net.minecraft.client.gui.components.EditBox) field(editor, "minimapHeightInput")).setValue("29");
        require((int) field(editor, "minimapWidth") == 32 && (int) field(editor, "minimapHeight") == 29,
                "Minimap avoid area width/height numeric controls did not update");
        bounds = (int[]) call(editor, "selectedRect");
        centerX = bounds[0] + bounds[2] / 2.0;
        centerY = bounds[1] + bounds[3] / 2.0;
        editor.mouseClicked(centerX, centerY, 0);
        editor.mouseDragged(centerX + 42 * factor, centerY + 24 * factor, 0, 42 * factor, 24 * factor);
        editor.mouseReleased(centerX + 42 * factor, centerY + 24 * factor, 0);
        require((int) field(editor, "pickupX") != originalX || (int) field(editor, "pickupY") != originalY,
                "Dragging pickup notice did not update its normalized position");
        ((StyledChoiceButton<Integer>) buttonChoice(editor, "notification-minimap-corner")).select(2);
        var avoidBox = editor.children().stream().filter(net.minecraft.client.gui.components.Checkbox.class::isInstance)
                .map(net.minecraft.client.gui.components.Checkbox.class::cast).findFirst().orElseThrow();
        avoidBox.onPress();
        button(editor, "notification-layout-save").onPress();
        require(game.screen == settings, "Applying notice layout did not return to settings");
        require(preferences.itemPickupToastXPercent != originalX || preferences.itemPickupToastYPercent != originalY,
                "Pickup notice drag was not applied");
        require(preferences.taskToastXPercent > 0 && preferences.taskToastYPercent > originalTaskY,
                "Task notice drag was not applied");
        require(preferences.itemPickupToastScalePercent == 135 && preferences.minimapCorner.equals("bottom_left")
                        && !preferences.hudAutoAvoidMinimap && preferences.taskToastBackgroundEnabled
                        && preferences.taskToastBackgroundOpacityPercent == 65
                        && preferences.taskToastTextScalePercent == 145
                        && preferences.itemPickupToastTextScalePercent == 160
                        && preferences.minimapAvoidWidthPercent == 32
                        && preferences.minimapAvoidHeightPercent == 29,
                "Visual notice options did not apply");
        require(ClientPreferences.get().itemPickupToastXPercent == originalX
                        && ClientPreferences.get().taskToastAnimation.equals(originalTaskAnimation)
                        && Math.abs(preferences.taskToastAnimation.sample(0).scale() - .75) < .001,
                "Visual notice layout or task animation did not stage correctly");
        var legacy = new com.google.gson.Gson().fromJson("{\"taskToastScalePercent\":33}", ClientPreferences.class);
        require(legacy.itemPickupToastXPercent == 0 && legacy.itemPickupToastYPercent == 40
                        && legacy.itemPickupToastScalePercent == 100,
                "Legacy client preferences did not inherit pickup notice defaults");
        require(legacy.taskToastXPercent == 0 && legacy.taskToastYPercent == 20,
                "Legacy client preferences did not inherit task notice layout defaults");
        require(!legacy.taskToastBackgroundEnabled && legacy.taskToastBackgroundOpacityPercent == 45
                        && legacy.taskToastAnimation.sample(0).rotation() == 0,
                "Legacy client preferences did not inherit transparent task notice defaults");
        require(legacy.hudAutoAvoidMinimap && legacy.minimapCorner.equals("top_right"),
                "Legacy client preferences did not inherit minimap avoidance defaults");
        require(legacy.taskToastTextScalePercent == 100 && legacy.itemPickupToastTextScalePercent == 100
                        && legacy.minimapAvoidWidthPercent == 25 && legacy.minimapAvoidHeightPercent == 25,
                "Legacy client preferences did not inherit text and minimap size defaults");
        preferences.itemPickupToastXPercent = originalX;
        preferences.itemPickupToastYPercent = originalY;
        preferences.itemPickupToastScalePercent = originalPickupScale;
        preferences.taskToastTextScalePercent = originalTaskTextScale;
        preferences.itemPickupToastTextScalePercent = originalPickupTextScale;
        preferences.minimapAvoidWidthPercent = originalMinimapWidth;
        preferences.minimapAvoidHeightPercent = originalMinimapHeight;
        preferences.taskToastXPercent = originalTaskX;
        preferences.taskToastYPercent = originalTaskY;
        preferences.taskToastBackgroundEnabled = originalTaskBackground;
        preferences.taskToastBackgroundOpacityPercent = originalTaskBackgroundOpacity;
        preferences.taskToastAnimation = originalTaskAnimation;
        preferences.hudAutoAvoidMinimap = originalAutoAvoid;
        preferences.minimapCorner = originalMinimapCorner;
        preferences.taskToastScalePercent = originalScale;
        ClientPreferences.get().reducedMotion = originalNoticeReducedMotion;
        settings.resize(game, settings.width, settings.height);
        layoutEditorOpened = false;
        return true;
    }

    private static net.minecraft.client.gui.components.AbstractWidget buttonChoice(Screen screen, String id) {
        return screen.children().stream()
                .filter(net.minecraft.client.gui.components.AbstractWidget.class::isInstance)
                .map(net.minecraft.client.gui.components.AbstractWidget.class::cast)
                .filter(widget -> widget instanceof StyledChoiceButton<?> choice && choice.styleId().equals(id))
                .findFirst().orElseThrow();
    }

    private static void capture(Minecraft game, String name) throws Exception {
        capture(game, name, 1920, 1080);
    }

    private static void capture(Minecraft game, String name, int width, int height) throws Exception {
        require(game.getLanguageManager().getSelected().equals("zh_cn"), "Screenshot language is not Chinese");
        try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
            require(image.getWidth() == width && image.getHeight() == height,
                    "Screenshot is not " + width + "x" + height);
            image.writeToFile(OUTPUT.resolve(name + ".png"));
        }
    }
    private static MultiLineEditBox textBox(Screen screen) {
        return screen.children().stream().filter(MultiLineEditBox.class::isInstance)
                .map(MultiLineEditBox.class::cast).findFirst().orElseThrow();
    }
    private static StyledButton button(Screen screen, String id) {
        return screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                .filter(button -> button.styleId().equals(id)).findFirst().orElseThrow(() -> new AssertionError("Missing button " + id));
    }
    private static Field reflected(Object target, String name) throws Exception {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try { var field = type.getDeclaredField(name); field.setAccessible(true); return field; }
            catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(name);
    }
    private static Object field(Object target, String name) throws Exception { return reflected(target, name).get(target); }
    private static void set(Object target, String name, Object value) throws Exception { reflected(target, name).set(target, value); }
    private static Object call(Object target, String name) throws Exception {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try { var method = type.getDeclaredMethod(name); method.setAccessible(true); return method.invoke(target); }
            catch (NoSuchMethodException ignored) {}
        }
        throw new NoSuchMethodException(name);
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
