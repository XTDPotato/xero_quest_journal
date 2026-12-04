package xtdpotato.xero_quest_journal.smoke;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import xtdpotato.xero_quest_journal.client.ClientQuestDefinitions;
import xtdpotato.xero_quest_journal.client.ClientQuestLanguage;
import xtdpotato.xero_quest_journal.client.QuestRichText;
import xtdpotato.xero_quest_journal.client.QuestScreen;
import xtdpotato.xero_quest_journal.client.QuestText;
import xtdpotato.xero_quest_journal.client.SmoothTextBox;
import xtdpotato.xero_quest_journal.client.StyledButton;
import xtdpotato.xero_quest_journal.client.StyledChoiceButton;
import xtdpotato.xero_quest_journal.core.QuestConfig;
import xtdpotato.xero_quest_journal.core.io.QuestLanguages;
import xtdpotato.xero_quest_journal.core.io.QuestRepository;

import java.nio.file.Files;
import java.nio.file.Path;

final class QuestLanguageRegression {
    private static final String TOKEN = "{lang.test.greeting}";
    private static final String OTHER = "{lang.test.shared}";
    private static final String PREFIX = "screen.xero_quest_journal.quest_lang.";
    private static int stage, ticks;

    private QuestLanguageRegression() {}

    static void seedStarter() throws Exception {
        if (!QuestRepository.all().isEmpty()) return;
        Path group = Files.createDirectories(QuestRepository.root().resolve("01_main"));
        String uid = "76b66c78-923a-4180-9782-7dd168f29780";
        Files.writeString(group.resolve("group_manifest.json"), """
                {
                  "id": "main",
                  "uid": "%s",
                  "name": "Main",
                  "description": "",
                  "type": "active"
                }
                """.formatted(uid));
        Files.writeString(group.resolve("intro.chapter.json"), """
                {
                  "id": "intro",
                  "uid": "%s",
                  "name": "Introduction",
                  "description": "",
                  "group": "main",
                  "quests": ["example_intro"]
                }
                """.formatted(uid));
        Files.writeString(group.resolve("quest_example_intro.html"), """
                <quest id="example_intro" uid="%s" name="Welcome" type="normal"
                       title-key="quest.xero_quest_journal.welcome"
                       description-key="quest.xero_quest_journal.welcome_description">
                    <content><p>Welcome to Xero Quest Journal.</p></content>
                </quest>
                """.formatted(uid));
        QuestRepository.reload();
    }

    static void verifyStartup() throws Exception {
        require(QuestRepository.all().isEmpty() && QuestRepository.groups().isEmpty(), "Fresh start contains examples");
        seedStarter();
        Path group = QuestRepository.root().resolve("01_main");
        Path example = group.resolve("quest_example_intro.html");
        String original = Files.readString(example);
        Path marker = QuestConfig.root().resolve("runtime/definitions_initialized");
        Files.writeString(marker, "starter\n");
        Files.writeString(example, original.replace("name=\"Welcome\"", "name=\"Custom\""));
        QuestConfig.ensureDefaults();
        require(Files.isRegularFile(example), "Edited starter was archived");
        Files.writeString(example, original);
        QuestConfig.ensureDefaults();
        QuestRepository.reload();
        require(QuestRepository.all().isEmpty() && QuestRepository.groups().isEmpty(), "Untouched starter remains active");
        try (var files = Files.list(QuestConfig.root().resolve("history"))) {
            require(files.anyMatch(folder -> Files.isRegularFile(folder.resolve("01_main/quest_example_intro.html"))),
                    "Original starter was not backed up");
        }
    }

    static boolean tick(Minecraft game, Path output) throws Exception {
        ticks++;
        if (ticks > 240) {
            Object status = "";
            if (game.screen != null && game.screen.getClass().getSimpleName().equals("QuestLanguageScreen")) {
                var field = game.screen.getClass().getDeclaredField("status");
                field.setAccessible(true);
                status = field.get(game.screen);
            }
            throw new AssertionError("Language regression stalled at stage " + stage + " with result " + status);
        }
        switch (stage) {
            case 0 -> {
                game.options.guiScale().set(3);
                game.resizeDisplay();
                require(game.getWindow().getWidth() == 1920 && game.getWindow().getHeight() == 1080
                        && game.getWindow().getGuiScale() == 3, "Expected 1920x1080 at GUI scale 3");
                require(ClientQuestDefinitions.find("example_intro") == null, "Client received starter task");
                game.setScreen(new QuestScreen());
            }
            case 1 -> {
                if (ticks < 8) return false;
                require(game.screen instanceof QuestScreen, "Journal did not open");
                var selected = QuestScreen.class.getDeclaredField("selected");
                selected.setAccessible(true);
                require(selected.get(game.screen) == null, "Empty journal selected a task");
                capture(game, output, "quest-empty-1080.png");
                Class<?> settings = Class.forName("xtdpotato.xero_quest_journal.client.QuestConfigScreen");
                var constructor = settings.getDeclaredConstructor(Screen.class);
                constructor.setAccessible(true);
                game.setScreen((Screen) constructor.newInstance(game.screen));
                var tab = settings.getDeclaredMethod("selectTab", String.class);
                tab.setAccessible(true);
                tab.invoke(game.screen, "tools");
                game.screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                        .filter(button -> button.styleId().equals("quest-lang-editor")).findFirst().orElseThrow().onPress();
                require(game.screen.getClass().getSimpleName().equals("QuestLanguageScreen"), "No tools entry");
            }
            case 2 -> {
                if (!button(game.screen, "add").active) return false;
                selectLocale(game.screen, "en_us");
                addEntry(game.screen, TOKEN, "Hello $1 <b>test</b>");
            }
            case 3 -> {
                if (ClientQuestLanguage.resolve(TOKEN).equals(TOKEN) || ticks < 5) return false;
                require(ClientQuestLanguage.resolve("Welcome " + TOKEN + " {lang.missing}")
                        .equals("Welcome Hello $1 <b>test</b> {lang.missing}"), "Inline expansion or unresolved key failed");
                require(QuestRichText.parse("<b>" + TOKEN + "</b>", Style.EMPTY).getString().strip()
                        .equals("Hello $1 <b>test</b>"), "Rich text expanded a translation as markup");
                require(QuestText.title(QuestRepository.parseMarkup("<quest id=\"test\" name=\"" + TOKEN
                        + "\"></quest>", false)).getString().equals("Hello $1 <b>test</b>"), "Task title did not resolve");
                require(Files.readString(QuestLanguages.directory().resolve("en_us.json")).contains("\"lang.test.greeting\""),
                        "Translation file was not saved");
                button(game.screen, "copy").onPress();
                require(game.keyboardHandler.getClipboard().equals(TOKEN), "Clipboard did not get the reference");
                addEntry(game.screen, OTHER, "Shared across languages");
            }
            case 4 -> {
                if (ClientQuestLanguage.resolve(OTHER).equals(OTHER) || ticks < 5) return false;
                selectLocale(game.screen, "zh_cn");
                addEntry(game.screen, TOKEN, "\u4efb\u52a1\u65e5\u5fd7");
            }
            case 5 -> {
                if (!button(game.screen, "copy").active || ticks < 8) return false;
                capture(game, output, "quest-language-editor-1080.png");
                game.getLanguageManager().setSelected("zh_cn");
                require(ClientQuestLanguage.resolve(TOKEN).equals("\u4efb\u52a1\u65e5\u5fd7"), "Selected locale did not take priority");
                require(ClientQuestLanguage.resolve(OTHER).equals("Shared across languages"), "Fallback locale failed");
                button(game.screen, "delete").onPress();
                require(game.screen.getClass().getSimpleName().equals("QuestConfirmScreen"), "Delete skipped confirmation");
                game.screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                        .filter(b -> b.styleId().equals("overflow-confirm")).findFirst().orElseThrow().onPress();
            }
            case 6 -> {
                if (ClientQuestLanguage.resolve(TOKEN).equals("\u4efb\u52a1\u65e5\u5fd7")) return false;
                require(ClientQuestLanguage.resolve(TOKEN).equals("Hello $1 <b>test</b>"), "Delete did not restore fallback");
                game.getLanguageManager().setSelected("en_us");
                return true;
            }
            default -> throw new AssertionError("Unexpected stage");
        }
        stage++;
        ticks = 0;
        return false;
    }

    private static void capture(Minecraft game, Path output, String file) throws Exception {
        Files.createDirectories(output);
        try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
            require(image.getWidth() == 1920 && image.getHeight() == 1080, "Wrong screenshot size");
            image.writeToFile(output.resolve(file));
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void selectLocale(Screen screen, String locale) {
        var choice = (StyledChoiceButton) screen.children().stream().filter(StyledChoiceButton.class::isInstance)
                .findFirst().orElseThrow();
        choice.select(locale);
    }

    private static void addEntry(Screen screen, String key, String value) {
        button(screen, "add").onPress();
        screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                .filter(box -> box.getMessage().getString().equals(Component.translatable(PREFIX + "key").getString()))
                .findFirst().orElseThrow().setValue(key);
        ((SmoothTextBox) screen.children().stream().filter(SmoothTextBox.class::isInstance)
                .findFirst().orElseThrow()).setValue(value);
        require(button(screen, "save").active, "Save is disabled");
        button(screen, "save").onPress();
    }

    private static StyledButton button(Screen screen, String key) {
        return screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                .filter(button -> button.getMessage().getString().equals(Component.translatable(PREFIX + key).getString()))
                .findFirst().orElseThrow();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError("Language regression stage " + stage + ": " + message);
    }
}
