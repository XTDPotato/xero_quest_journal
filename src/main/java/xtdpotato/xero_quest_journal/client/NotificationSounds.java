package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import xtdpotato.xero_quest_journal.core.network.NotificationSoundNetwork;
import xtdpotato.xero_quest_journal.core.network.QuestClientInbox;

final class NotificationSounds {
    private static NotificationSoundNetwork.State server = new NotificationSoundNetwork.State("local", "local");
    private static Object connection;

    private NotificationSounds() {}

    static void tick() {
        var current = Minecraft.getInstance().getConnection();
        if (current != connection) {
            connection = current;
            server = new NotificationSoundNetwork.State("local", "local");
        }
        var update = QuestClientInbox.takeNotificationSounds();
        if (current != null && update != null) server = update;
    }

    static String override(boolean guide) { return guide ? server.guide() : server.mail(); }

    static void play(boolean guide) {
        String choice = override(guide);
        if (choice.equals("local")) {
            var config = ClientPreferences.get();
            choice = guide ? config.guideNotificationSound : config.mailNotificationSound;
        }
        var sound = switch (choice) {
            case "advancement" -> SoundEvents.UI_TOAST_CHALLENGE_COMPLETE;
            case "recipe" -> SoundEvents.UI_TOAST_IN;
            default -> null;
        };
        if (sound != null) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, 1, 1));
    }
}
