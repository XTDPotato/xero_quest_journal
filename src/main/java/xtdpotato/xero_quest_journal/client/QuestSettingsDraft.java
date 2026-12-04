package xtdpotato.xero_quest_journal.client;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;

final class QuestSettingsDraft {
    private static final Map<String, List<String>> FIELDS = Map.of(
            "general", List.of("defaultView", "inventoryButton", "mailboxInventoryButton", "trackingHud",
                    "taskInventoryPosition", "mailInventoryPosition", "inventoryX", "inventoryY"),
            "motion", List.of("reducedMotion", "popupAnimationMillis", "popupAnimation"),
            "notifications", List.of("taskToastScalePercent", "taskToastIconScalePercent", "taskToastTextScalePercent",
                    "taskToastXPercent", "taskToastYPercent", "taskToastBackgroundEnabled",
                    "taskToastBackgroundOpacityPercent", "taskToastAnimation", "taskToastAnimationMillis", "itemPickupToastXPercent",
                    "itemPickupToastYPercent", "itemPickupToastScalePercent", "itemPickupToastTextScalePercent",
                    "minimapAvoidWidthPercent", "minimapAvoidHeightPercent", "minimapAvoidXPercent",
                    "minimapAvoidYPercent", "hudAutoAvoidMinimap", "minimapCorner",
                    "guideNotificationSound", "mailNotificationSound", "timeTickSound", "timeTickVolume"),
            "appearance", List.of("journalPalette", "journeyTabUnderlineHeight", "trackingMarkerScalePercent", "legendaryBackground",
                    "legendaryBackgroundType", "legendaryBackgroundMode", "legendaryBackgroundScale",
                    "legendaryBackgroundOffsetX", "legendaryBackgroundOffsetY", "legendaryBackgroundMusic"),
            "tasks", List.of("questRewardSources", "fixedQuestContextMenuPosition",
                    "questContextMenuXPercent", "questContextMenuYPercent"),
            "tools", List.of("collapsedJournalGroups"));
    static final List<KeyMapping> KEYS = List.of(QuestKeyMappings.OPEN, QuestKeyMappings.OPEN_MAILBOX,
            QuestKeyMappings.OPEN_NEW_MAIL, QuestKeyMappings.TRACK_TASK, QuestKeyMappings.DISMISS_NEW_TASK,
            QuestKeyMappings.OPEN_CHAT);
    static final List<String> REI = List.of("task", "mail");

    private JsonObject original = ClientPreferences.snapshot(ClientPreferences.get());
    ClientPreferences local = ClientPreferences.fromSnapshot(original);
    Boolean pagination;
    Integer pageSize;
    Map<String, String> themeColors;
    MailboxAnimationStore.Config mailbox;
    final Map<KeyMapping, InputConstants.Key> keys = new LinkedHashMap<>();
    final Map<String, Boolean> rei = new LinkedHashMap<>();

    void reset(String tab, boolean author) {
        var snapshot = ClientPreferences.snapshot(local);
        var defaults = ClientPreferences.fromSnapshot(ClientPreferences.snapshot(new ClientPreferences()));
        var baseline = ClientPreferences.snapshot(defaults);
        for (String key : FIELDS.get(tab)) snapshot.add(key, baseline.get(key));
        local = ClientPreferences.fromSnapshot(snapshot);
        switch (tab) {
            case "motion" -> { if (author) mailbox = MailboxAnimationStore.defaults(); }
            case "appearance" -> { if (author) themeColors = Map.of(); }
            case "tasks" -> {
                if (author) {
                    var server = new xtdpotato.xero_quest_journal.core.QuestConfig.Defaults();
                    pagination = server.taskPagination;
                    pageSize = server.tasksPerPage;
                }
            }
            case "tools" -> {
                KEYS.forEach(key -> keys.put(key, key.getDefaultKey()));
                if (QuestReiShortcuts.available()) REI.forEach(kind -> rei.put(kind, true));
            }
        }
    }

    boolean saveLocal(net.minecraft.client.Options options) {
        var snapshot = ClientPreferences.snapshot(local);
        var fields = new ArrayList<String>();
        FIELDS.values().forEach(fields::addAll);
        if (fields.stream().anyMatch(key -> !java.util.Objects.equals(original.get(key), snapshot.get(key)))) {
            if (!ClientPreferences.saveSettings(original, snapshot, fields)) return false;
            original = snapshot;
        }
        if (mailbox != null) {
            if (!MailboxAnimationStore.save(mailbox)) return false;
            mailbox = null;
        }
        for (var entry : List.copyOf(rei.entrySet())) {
            QuestReiShortcuts.set(entry.getKey(), entry.getValue());
            rei.remove(entry.getKey());
        }
        if (!keys.isEmpty()) {
            keys.forEach(KeyMapping::setKey);
            KeyMapping.resetMapping();
            options.save();
            keys.clear();
        }
        return true;
    }
}
