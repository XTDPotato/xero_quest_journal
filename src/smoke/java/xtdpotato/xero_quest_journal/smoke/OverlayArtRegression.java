package xtdpotato.xero_quest_journal.smoke;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import xtdpotato.xero_quest_journal.client.ClientPreferences;
import xtdpotato.xero_quest_journal.client.AnecdoteToast;
import xtdpotato.xero_quest_journal.client.ItemPickupToast;
import xtdpotato.xero_quest_journal.client.QuestConfigScreen;
import xtdpotato.xero_quest_journal.client.QuestRewardPopupScreen;
import xtdpotato.xero_quest_journal.client.QuestScreen;
import xtdpotato.xero_quest_journal.client.StyledButton;
import xtdpotato.xero_quest_journal.client.StyledChoiceButton;
import xtdpotato.xero_quest_journal.client.XeroTips;
import xtdpotato.xero_quest_journal.core.model.QuestDefinition;
import xtdpotato.xero_quest_journal.core.network.QuestClientInbox;
import xtdpotato.xero_quest_journal.core.network.QuestNetwork;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

final class OverlayArtRegression {
    private static final QuestDefinition.Reward REWARD = new QuestDefinition.Reward("item", "minecraft:diamond", 2);
    private static final String[] SHOTS = {"settings-confirm", "journey-backdrops", "item-source",
            "reward-receipt", "status-toast", "pickup-toast", "anecdote-toast",
            "palette-menu", "night-settings", "night-confirm", "night-toast", "night-motion",
            "forest-settings", "deep_ocean-settings", "nether-settings", "amethyst-settings",
            "snow-settings", "copper-settings", "classic-settings"};
    private static final int[] PRESET_ACCENTS = {0xBCE39D, 0x9FE5DF, 0xF9B295, 0xDFC2FC, 0xE2F3F4, 0xFFD19E};
    private static int step;
    private static int wait;
    private static Screen journal;
    private static QuestConfigScreen nightSettings;

    static boolean tick(Minecraft game) throws Exception {
        if (step == SHOTS.length * 2) return true;
        if (wait-- > 0) return false;
        int scene = step / 2;
        if (step % 2 == 0) {
            if (step == 0) {
                game.options.pauseOnLostFocus = false;
                game.options.guiScale().set(4);
                game.getWindow().setWindowed(1920, 1080);
                game.getWindow().setWidth(1920);
                game.getWindow().setHeight(1080);
                game.resizeDisplay();
                ClientPreferences.get().reducedMotion = true;
                journal = QuestScreen.overview(null);
                game.setScreen(journal);
            }
            switch (scene) {
                case 0 -> {
                    var settings = new QuestConfigScreen(journal);
                    game.setScreen(settings);
                    game.setScreen(create("QuestConfirmScreen",
                            new Class<?>[]{Screen.class, Component.class, Runnable.class}, settings,
                            Component.translatable("screen.xero_quest_journal.config.reset_all_prompt"),
                            (Runnable) () -> {}));
                }
                case 1 -> game.setScreen(create("JourneyBackgroundScreen",
                        new Class<?>[]{Screen.class, List.class, Consumer.class}, journal, List.of(),
                        (Consumer<Object>) ignored -> {}));
                case 2 -> game.setScreen(new QuestRewardPopupScreen(journal, REWARD));
                case 3 -> game.setScreen(new QuestRewardPopupScreen(journal, "Fixture", List.of(REWARD,
                        new QuestDefinition.Reward("item", "minecraft:emerald", 3))));
                case 4 -> {
                    game.setScreen(null);
                    XeroTips.clear();
                    XeroTips.show(Component.translatable("screen.xero_quest_journal.action.focus_off"));
                }
                case 5 -> {
                    XeroTips.clear();
                    ItemPickupToast.enqueue(new QuestNetwork.ItemPickupNoticePayload(new ItemStack(Items.DIAMOND), 2, 2, 6));
                }
                case 6 -> {
                    ItemPickupToast.clear();
                    QuestClientInbox.accept(new QuestNetwork.AnecdotePayload());
                    AnecdoteToast.tick();
                }
                case 7 -> {
                    AnecdoteToast.clear();
                    var settings = openAppearance(game);
                    var palette = button(settings, "journal-palette");
                    settings.mouseClicked(palette.getX() + 10, palette.getY() + 10, 0);
                    settings.mouseReleased(palette.getX() + 10, palette.getY() + 10, 0);
                    if (!((StyledChoiceButton<?>) palette).isOpen()) throw new AssertionError("Palette menu did not open");
                }
                case 8 -> {
                    selectNight((StyledChoiceButton<?>) button(game.screen, "journal-palette"));
                    if (!ClientPreferences.get().journalPalette.equals("classic"))
                        throw new AssertionError("Selecting a palette bypassed Save");
                    button(game.screen, "config-save").onPress();
                    if (!ClientPreferences.get().journalPalette.equals("night"))
                        throw new AssertionError("Save did not apply the night palette");
                    nightSettings = openAppearance(game);
                    if (!((StyledChoiceButton<?>) button(nightSettings, "journal-palette")).value().toString().equals("NIGHT"))
                        throw new AssertionError("Night palette was not restored on reopening settings");
                }
                case 9 -> {
                    game.setScreen(nightSettings);
                    button(nightSettings, "config-reset-tab").onPress();
                    if (!((StyledChoiceButton<?>) button(nightSettings, "journal-palette")).value().toString().equals("CLASSIC")
                            || !ClientPreferences.get().journalPalette.equals("night"))
                        throw new AssertionError("Appearance reset was not staged");
                    button(nightSettings, "config-cancel").onPress();
                    if (game.screen == nightSettings) throw new AssertionError("Cancel needs a confirmation");
                }
                case 10 -> {
                    game.setScreen(null);
                    XeroTips.clear();
                    XeroTips.show(Component.translatable("screen.xero_quest_journal.action.focus_off"));
                }
                case 11 -> {
                    XeroTips.clear();
                    game.options.guiScale().set(2);
                    game.resizeDisplay();
                    var settings = openAppearance(game);
                    button(settings, "config-tab-motion").onPress();
                }
                default -> {
                    var settings = openAppearance(game);
                    var palette = (StyledChoiceButton<?>) button(settings, "journal-palette");
                    var options = palette.value().getClass().getEnumConstants();
                    int presetIndex = (scene - 10) % options.length;
                    select(palette, options[presetIndex]);
                    button(settings, "config-save").onPress();
                    String saved = options[presetIndex].toString().toLowerCase(Locale.ROOT);
                    if (!ClientPreferences.get().journalPalette.equals(saved))
                        throw new AssertionError("Could not save " + saved);
                    openAppearance(game);
                }
            }
            wait = 5;
        } else {
            try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
                if (image.getWidth() != 1920 || image.getHeight() != 1080)
                    throw new AssertionError("Overlay test requires a 1920 x 1080 framebuffer");
                if (scene >= 12 && scene <= 17) {
                    assertAccent(image, PRESET_ACCENTS[scene - 12], SHOTS[scene]);
                }
                image.writeToFile(Path.of("..", "build", "verification", "overlay-" + SHOTS[scene] + ".png"));
            }
            if (scene == 9) {
                button(game.screen, "overflow-confirm").onPress();
                if (!ClientPreferences.get().journalPalette.equals("night"))
                    throw new AssertionError("Discard changed the active palette");
            } else if (game.screen != null && scene < 7) {
                var overlay = game.screen;
                overlay.onClose();
                if (game.screen == overlay) throw new AssertionError("Overlay did not close: " + SHOTS[scene]);
            }
        }
        step++;
        return false;
    }

    private static QuestConfigScreen openAppearance(Minecraft game) {
        var settings = new QuestConfigScreen(journal);
        game.setScreen(settings);
        button(settings, "config-tab-appearance").onPress();
        return settings;
    }

    private static void assertAccent(com.mojang.blaze3d.platform.NativeImage image, int accent, String preset) {
        // The settings icon is an opaque pixel mark on a translucent header.
        for (int y = 22; y < 46; y++) {
            for (int x = 280; x < 320; x++) {
                int pixel = image.getPixelRGBA(x, y);
                int rgb = (pixel & 255) << 16 | pixel & 0xFF00 | pixel >>> 16 & 255;
                if (rgb == accent) return;
            }
        }
        throw new AssertionError("Header accent does not match " + preset);
    }

    private static StyledButton button(Screen screen, String id) {
        return screen.children().stream().filter(StyledButton.class::isInstance).map(StyledButton.class::cast)
                .filter(button -> button.styleId().equals(id)).findFirst().orElseThrow(() -> new AssertionError(id));
    }

    private static void selectNight(StyledChoiceButton<?> palette) {
        var options = palette.value().getClass().getEnumConstants();
        if (options.length != 8) throw new AssertionError("Expected eight theme presets");
        long distinct = java.util.Arrays.stream(options).map(Object::toString).distinct().count();
        if (distinct != 8) throw new AssertionError("Theme presets are not unique");
        for (Object option : options) {
            select(palette, option);
            if (palette.value() != option) throw new AssertionError("Could not select palette " + option);
        }
        select(palette, options[1]);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void select(StyledChoiceButton<?> palette, Object option) {
        ((StyledChoiceButton) palette).select(option);
    }

    private static Screen create(String type, Class<?>[] signature, Object... args) throws Exception {
        var constructor = Class.forName("xtdpotato.xero_quest_journal.client." + type).getDeclaredConstructor(signature);
        constructor.setAccessible(true);
        return (Screen) constructor.newInstance(args);
    }
}
