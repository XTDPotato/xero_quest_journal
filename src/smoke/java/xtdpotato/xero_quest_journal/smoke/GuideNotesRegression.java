package xtdpotato.xero_quest_journal.smoke;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.client.AnimatedQuestScreen;
import xtdpotato.xero_quest_journal.client.ClientPreferences;
import xtdpotato.xero_quest_journal.client.QuestScreen;
import xtdpotato.xero_quest_journal.client.StyledButton;
import xtdpotato.xero_quest_journal.core.io.GuideNoteStore;
import xtdpotato.xero_quest_journal.core.model.GuideNote;
import xtdpotato.xero_quest_journal.core.network.GuideNoteNetwork;
import xtdpotato.xero_quest_journal.core.runtime.QuestProgressData;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

final class GuideNotesRegression {
    private static int stage, wait;
    private static CompletableFuture<Void> language;
    private static AnimatedQuestScreen notes;
    private static String savedId;
    private static CompletableFuture<Void> serverCheck;
    private static final String TEST_NOTE = "test_locked_guide";
    private static int pointerX = -1, pointerY = -1;
    private static final int[][] OVERVIEW_SAMPLES = {{500, 680}, {950, 670}, {1430, 630}};

    static boolean tick(Minecraft game, Path output) throws Exception {
        if (wait-- > 0 || game.screen instanceof AnimatedQuestScreen animated && animated.inputBlocked()) return false;
        switch (stage) {
            case 0 -> {
                game.getLanguageManager().setSelected("zh_cn");
                game.options.languageCode = "zh_cn";
                language = game.reloadResourcePacks();
            }
            case 1 -> {
                if (!language.isDone() || game.getOverlay() != null) return false;
                language.join();
                game.setScreen(QuestScreen.overview(null));
                wait = 5;
            }
            case 2 -> {
                capture(game, output, "guide-notes-overview-1080");
                button(game, "overview-journal");
                notes = (AnimatedQuestScreen) game.screen;
                require(notes.getClass().getSimpleName().equals("GuideNotesScreen"), "Overview opened the wrong screen");
            }
            case 3 -> {
                if (find(notes, "pending").getLong(notes) != 0) return false;
                require(value(notes, "status").equals("loaded"), "Guide notes load failed: " + value(notes, "status"));
                require(selected().id().equals("villager"), "Expected first character selected");
                wait = 4;
            }
            case 4 -> {
                capture(game, output, "guide-notes-people-1080");
                verifyOverlay(output);
                notes.mouseClicked(720, 176, 0);
                notes.mouseReleased(720, 176, 0);
                require(game.screen == notes, "Click reached the overview behind the notes");
                var row = row("trader");
                int x = coordinate(row, "x") + 12, y = find(notes, "top").getInt(notes) + coordinate(row, "offset") + 12;
                notes.mouseClicked(x, y, 0);
                notes.mouseReleased(x, y - 90, 0);
                require(selected().id().equals("villager"), "Outside release selected a card");
                pointerX = x;
                pointerY = y;
                wait = 6;
            }
            case 5 -> {
                require(value(value(notes, "hovered"), "note").equals(value(row("trader"), "note")), "Card hover not detected");
                require(selected().id().equals("villager"), "Hover changed selection");
                Object row = row("trader");
                click(notes, coordinate(row, "x") + 12, find(notes, "top").getInt(notes) + coordinate(row, "offset") + 12);
                require(selected().id().equals("trader"), "Release did not select the card");
                notes.keyPressed(GLFW.GLFW_KEY_E, 0, 0);
                notes.keyPressed(GLFW.GLFW_KEY_S, 0, 0);
                require(selected().id().equals("villages"), "Keyboard selection failed");
                pointerX = rowCenterX("maps");
                pointerY = rowCenterY("maps");
                wait = 5;
            }
            case 6 -> {
                require(value(value(notes, "hovered"), "note").equals(value(row("maps"), "note")), "Knowledge hover not detected");
                capture(game, output, "guide-notes-knowledge-hover-1080");
                pointerX = pointerY = -1;
                button(game, "guide-filter");
                wait = 3;
            }
            case 7 -> {
                capture(game, output, "guide-notes-filter-1080");
                int bottom = find(notes, "bottom").getInt(notes);
                click(notes, find(notes, "left").getInt(notes) + 12, bottom - 29);
                require(selected().id().equals("portals"), "Nether filter did not show Nether notes");
                notes.keyPressed(GLFW.GLFW_KEY_Q, 0, 0);
                require(selected().id().equals("trader"), "Tab selection was not retained");
                game.options.guiScale().set(4);
                game.resizeDisplay();
                ClientPreferences.get().reducedMotion = false;
                wait = 8;
            }
            case 8 -> {
                capture(game, output, "guide-notes-scale4-1080");
                int left = find(notes, "left").getInt(notes);
                int top = find(notes, "top").getInt(notes);
                Object scroll = value(notes, "listScroll");
                notes.mouseScrolled(left + 20, top + 10, 0, 1);
                require(find(scroll, "extension").getDouble(scroll) < -1, "Top edge did not overscroll");
                notes.mouseScrolled(left + 20, top + 10, 0, -3);
                wait = 12;
            }
            case 9 -> {
                Object scroll = value(notes, "listScroll");
                Object motion = value(scroll, "motion");
                require(find(motion, "position").getDouble(motion) > 10, "Wheel did not scroll");
                require(Math.abs(find(scroll, "extension").getDouble(scroll)) < 4, "Scroll did not rebound");
                ClientPreferences.get().reducedMotion = true;
                button(game, "guide-add");
                require(game.screen.getClass().getSimpleName().equals("GuideNoteEditorScreen"), "Add editor did not open");
                edit(game, "group_field", "Test group");
                edit(game, "label", "Test entry");
                edit(game, "image", "minecraft:compass");
                edit(game, "title", "Test heading");
                edit(game, "subtitle", "Test subtitle");
                body(game).setValue("First line\nSecond line");
                wait = 5;
            }
            case 10 -> {
                capture(game, output, "guide-notes-editor-scale4-1080");
                button(game, "guide-editor-save");
            }
            case 11 -> {
                if (game.screen != notes) return false;
                GuideNote saved = selected();
                savedId = saved.id();
                require(saved.group().equals("Test group") && saved.label().equals("Test entry")
                        && saved.icon().equals("minecraft:compass") && saved.title().equals("Test heading")
                        && saved.subtitle().equals("Test subtitle") && saved.body().equals("First line\nSecond line"),
                        "New entry fields or selected state did not round-trip");
                require(GuideNoteStore.read(game.getSingleplayerServer()).contains(saved), "New entry missing on disk");
                game.options.guiScale().set(2);
                game.resizeDisplay();
                wait = 14;
            }
            case 12 -> {
                notes.mouseClicked(rowCenterX(savedId), rowCenterY(savedId), 1);
                require(value(notes, "context") != null, "Entry context menu did not open");
                wait = 3;
            }
            case 13 -> {
                capture(game, output, "guide-notes-context-1080");
                context(0);
                edit(game, "label", "Discard this");
                button(game, "guide-editor-cancel");
                require(game.screen.getClass().getSimpleName().equals("QuestConfirmScreen"), "Cancel did not confirm");
                button(game, "overflow-confirm");
                require(game.screen == notes && selected().label().equals("Test entry"), "Discard changed the note");
                notes.mouseClicked(find(notes, "detailLeft").getInt(notes) + 8, find(notes, "top").getInt(notes) + 6, 1);
                context(1);
                require(game.screen.getFocused() instanceof MultiLineEditBox, "Detail edit did not focus the body");
                edit(game, "label", "Edited entry");
                body(game).setValue("Updated body");
                button(game, "guide-editor-save");
            }
            case 14 -> {
                if (game.screen != notes) return false;
                require(selected().label().equals("Edited entry") && selected().body().equals("Updated body"), "Edit did not persist");
                notes.onClose();
                require(game.screen instanceof QuestScreen, "Close did not return to overview");
                button(game, "overview-journal");
                notes = (AnimatedQuestScreen) game.screen;
            }
            case 15 -> {
                if (find(notes, "pending").getLong(notes) != 0) return false;
                require(((GuideNote) value(row(savedId), "note")).body().equals("Updated body"), "Reopen missed saved changes");
                int x = find(notes, "detailLeft").getInt(notes) + 8, y = find(notes, "top").getInt(notes) + 8;
                for (int i = 0; i < 12 && !selected().id().equals(savedId); i++) notes.keyPressed(GLFW.GLFW_KEY_D, 0, 0);
                require(selected().id().equals(savedId), "Could not select saved note");
                notes.mouseClicked(x, y, 1);
                context(2);
                button(game, "overflow-confirm");
            }
            case 16 -> {
                if (find(notes, "pending").getLong(notes) != 0) return false;
                require(GuideNoteStore.read(game.getSingleplayerServer()).stream().noneMatch(note -> note.id().equals(savedId)),
                        "Note deletion was not persisted");
                game.player.setPermissionLevel(0);
                wait = 5;
            }
            case 17 -> {
                require(notes.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                        .noneMatch(button -> button.styleId().equals("guide-add")), "Non-admin can see Add");
                notes.mouseClicked(rowCenterX("villager"), rowCenterY("villager"), 1);
                require(value(notes, "context") == null, "Non-admin opened entry context menu");
                var server = game.getSingleplayerServer();
                serverCheck = server.submit(() -> {
                    try {
                        var player = server.getPlayerList().getPlayers().getFirst();
                        var entries = GuideNoteStore.read(server);
                        var second = entries.get(1);
                        var reordered = GuideNoteStore.place(entries, second, second, 1);
                        require(reordered.getFirst().id().equals("trader"), "Guide position did not move to first");
                        var locked = new GuideNote(TEST_NOTE, GuideNote.Tab.KNOWLEDGE, "Test group",
                                "Hidden test entry", "", "", "", "Unlock content", true);
                        var updated = GuideNoteStore.place(reordered, null, locked, 1);
                        GuideNoteStore.write(server, updated);
                        var progress = QuestProgressData.get(server);
                        var other = new java.util.UUID(7, 11);
                        require(!GuideNoteNetwork.visible(updated, progress, player.getUUID(), false).contains(locked),
                                "Locked content sent before unlocking");
                        var commands = server.getCommands();
                        var source = player.createCommandSourceStack().withPermission(2);
                        commands.performPrefixedCommand(source, "xero_quest notification_sound guide recipe");
                        commands.performPrefixedCommand(source, "xero_quest guide_note unlock " + TEST_NOTE);
                        require(progress.guideNoteUnlocked(player.getUUID(), TEST_NOTE), "Unlock command failed");
                        require(!GuideNoteNetwork.visible(updated, progress, other, false).contains(locked),
                                "Another player received locked content");
                        require(GuideNoteNetwork.unlock(player, TEST_NOTE).equals("already_unlocked"), "Repeated unlock succeeded");
                        var loaded = QuestProgressData.load(progress.save(new net.minecraft.nbt.CompoundTag(),
                                server.registryAccess()), server.registryAccess());
                        require(loaded.guideNoteUnlocked(player.getUUID(), TEST_NOTE)
                                && loaded.notificationSound("guide").equals("recipe"), "World save lost unlock or sound");
                    } catch (java.io.IOException error) {
                        throw new IllegalStateException(error);
                    }
                });
                game.setScreen(null);
                wait = 12;
            }
            case 18 -> {
                if (!serverCheck.isDone()) return false;
                serverCheck.join();
                var toast = toastClass();
                require(findStatic(toast, "current").get(null) instanceof GuideNoteNetwork.Notice notice
                        && notice.id().equals(TEST_NOTE), "Unlock notice did not reach the client");
                require(!findStatic(toast, "clickable").getBoolean(null), "HUD notice intercepted gameplay input");
                var sounds = Class.forName("xtdpotato.xero_quest_journal.client.NotificationSounds");
                var override = sounds.getDeclaredMethod("override", boolean.class);
                override.setAccessible(true);
                require(override.invoke(null, true).equals("recipe"), "Server sound override did not reach client");
                capture(game, output, "guide-unlock-hud-1080");
                game.setScreen(QuestScreen.overview(null));
                wait = 5;
            }
            case 19 -> {
                var toast = toastClass();
                findStatic(toast, "started").setLong(null, System.nanoTime() - 3_500_000_000L);
                wait = 3;
            }
            case 20 -> {
                capture(game, output, "guide-unlock-link-1080");
                var toast = toastClass();
                int x = findStatic(toast, "right").getInt(null) - 14;
                int y = findStatic(toast, "top").getInt(null) + 14;
                var press = new net.neoforged.neoforge.client.event.ScreenEvent.MouseButtonPressed.Pre(game.screen, x, y, 0);
                var release = new net.neoforged.neoforge.client.event.ScreenEvent.MouseButtonReleased.Pre(game.screen, x, y, 0);
                xtdpotato.xero_quest_journal.client.XeroQuestClient.clickMailOnScreen(press);
                require(press.isCanceled() && game.screen instanceof QuestScreen, "Press prematurely opened the note");
                xtdpotato.xero_quest_journal.client.XeroQuestClient.releaseMailOnScreen(release);
                require(release.isCanceled() && game.screen != notes, "Click did not consume the notice");
                notes = (AnimatedQuestScreen) game.screen;
            }
            case 21 -> {
                if (find(notes, "pending").getLong(notes) != 0) return false;
                require(selected().id().equals(TEST_NOTE), "Notice did not select the unlocked note");
                require(findStatic(toastClass(), "current").get(null) == null, "Notice or duplicate remained after click");
                var opacity = toastClass().getDeclaredMethod("opacity", long.class, long.class, int.class);
                opacity.setAccessible(true);
                require((float) opacity.invoke(null, 3000L, 3200L, 200) == 1
                        && (float) opacity.invoke(null, 3200L, 3200L, 200) == 0
                        && (float) opacity.invoke(null, 9900L, 10000L, 200) == .5F
                        && (float) opacity.invoke(null, 10000L, 10000L, 200) == 0, "Notice lifetimes drifted");
                capture(game, output, "guide-unlock-opened-1080");
                return true;
            }
            default -> throw new IllegalStateException("Unexpected guide test stage " + stage);
        }
        stage++;
        return false;
    }

    private static Class<?> toastClass() throws ClassNotFoundException {
        return Class.forName("xtdpotato.xero_quest_journal.client.GuideNoteToast");
    }

    private static Field findStatic(Class<?> type, String key) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(key);
        field.setAccessible(true);
        return field;
    }

    private static Field find(Object target, String key) throws NoSuchFieldException {
        Field field = target.getClass().getDeclaredField(key);
        field.setAccessible(true);
        return field;
    }

    private static Object value(Object target, String key) throws Exception {
        require(target != null, "Missing " + key + " owner at guide test stage " + stage);
        return find(target, key).get(target);
    }

    private static GuideNote selected() throws Exception { return (GuideNote) value(notes, "selected"); }

    private static Object row(String id) throws Exception {
        for (Object row : (List<?>) value(notes, "rows")) {
            if (value(row, "note") instanceof GuideNote note && note.id().equals(id)) return row;
        }
        throw new IllegalStateException("Missing note row " + id);
    }

    private static int coordinate(Object row, String key) throws Exception { return find(row, key).getInt(row); }
    private static int rowCenterX(String id) throws Exception {
        Object row = row(id);
        return coordinate(row, "x") + coordinate(row, "w") / 2;
    }
    private static int rowCenterY(String id) throws Exception {
        Object row = row(id);
        var currentY = notes.getClass().getDeclaredMethod("rowY", row.getClass());
        currentY.setAccessible(true);
        return (int) currentY.invoke(notes, row) + coordinate(row, "h") / 2;
    }

    static void positionPointer(Minecraft game) {
        if (pointerX < 0 || game.screen != notes) return;
        try {
            find(game.mouseHandler, "xpos").setDouble(game.mouseHandler,
                    pointerX * game.getWindow().getScreenWidth() / (double) game.screen.width);
            find(game.mouseHandler, "ypos").setDouble(game.mouseHandler,
                    pointerY * game.getWindow().getScreenHeight() / (double) game.screen.height);
        } catch (ReflectiveOperationException missingField) {
            throw new IllegalStateException("Could not position the guide test pointer", missingField);
        }
    }
    private static void context(int action) throws Exception {
        click(notes, find(notes, "menuX").getInt(notes) + 10, find(notes, "menuY").getInt(notes) + action * 22 + 10);
    }
    private static void edit(Minecraft game, String key, String value) {
        game.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                .filter(box -> box.getMessage().getString().equals(
                        net.minecraft.network.chat.Component.translatable("screen.xero_quest_journal.guide." + key).getString()))
                .findFirst().orElseThrow().setValue(value);
    }
    private static MultiLineEditBox body(Minecraft game) {
        return game.screen.children().stream().filter(MultiLineEditBox.class::isInstance)
                .map(MultiLineEditBox.class::cast).findFirst().orElseThrow();
    }
    private static void button(Minecraft game, String id) {
        var button = game.screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                .filter(widget -> widget.styleId().equals(id)).findFirst().orElseThrow();
        click(game.screen, button.getX() + button.getWidth() / 2, button.getY() + button.getHeight() / 2);
    }
    private static void click(net.minecraft.client.gui.screens.Screen screen, int x, int y) {
        require(screen.mouseClicked(x, y, 0), "Click missed at stage " + stage + ": " + x + ", " + y);
        screen.mouseReleased(x, y, 0);
    }
    private static void capture(Minecraft game, Path output, String file) throws Exception {
        Files.createDirectories(output);
        try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
            require(image.getWidth() == 1920 && image.getHeight() == 1080, "Capture was not 1920x1080");
            image.writeToFile(output.resolve(file + ".png"));
        }
    }

    private static void verifyOverlay(Path output) throws Exception {
        try (var overview = NativeImage.read(Files.newInputStream(output.resolve("guide-notes-overview-1080.png")));
             var overlay = NativeImage.read(Files.newInputStream(output.resolve("guide-notes-people-1080.png")))) {
            int scrimAbgr = 0xFF231B18;
            for (int[] point : OVERVIEW_SAMPLES) {
                int before = overview.getPixelRGBA(point[0], point[1]);
                int after = overlay.getPixelRGBA(point[0], point[1]);
                for (int shift : new int[]{0, 8, 16}) {
                    int expected = Math.round((before >>> shift & 255) * .3F + (scrimAbgr >>> shift & 255) * .7F);
                    int actual = after >>> shift & 255;
                    require(Math.abs(expected - actual) <= 5, "Guide backdrop did not blend at 70% at "
                            + point[0] + ", " + point[1] + " (expected " + expected + ", actual " + actual + ")");
                }
            }
        }
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
