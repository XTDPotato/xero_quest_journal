package xtdpotato.xero_quest_journal.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import xtdpotato.xero_quest_journal.platform.PlatformServices;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.io.AtomicFiles;

import java.nio.file.*;
import java.util.Set;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.UUID;

public final class ClientPreferences {
    public static final int DEFAULT_POPUP_ANIMATION_MILLIS = 200;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static ClientPreferences current;
    public boolean inventoryButton = true;
    public Boolean mailboxInventoryButton;
    public InventoryEntryPosition taskInventoryPosition, mailInventoryPosition;
    public boolean trackingHud = true;
    public int trackingMarkerScalePercent = 50;
    public int journeyTabUnderlineHeight = 3;
    public String journalPalette = "classic";
    public boolean reducedMotion;
    public String guideNotificationSound = "advancement";
    public String mailNotificationSound = "recipe";
    public String timeTickSound = "click";
    public int timeTickVolume = 50;
    public boolean questRewardSources;
    public int popupAnimationMillis = DEFAULT_POPUP_ANIMATION_MILLIS;
    public int taskToastScalePercent = 33;
    public int taskToastIconScalePercent = 33;
    public int taskToastTextScalePercent = 100;
    public int taskToastXPercent;
    public int taskToastYPercent = 20;
    public boolean taskToastBackgroundEnabled;
    public int taskToastBackgroundOpacityPercent = 45;
    public PopupAnimationProfile taskToastAnimation = PopupAnimationProfile.defaults();
    public int taskToastAnimationMillis;

    int taskToastAnimationMillis() {
        return taskToastAnimationMillis == 0 ? popupAnimationMillis : Math.clamp(taskToastAnimationMillis, 100, 2000);
    }
    public int itemPickupToastXPercent;
    public int itemPickupToastYPercent = 40;
    public int itemPickupToastScalePercent = 100;
    public int itemPickupToastTextScalePercent = 100;
    public int minimapAvoidWidthPercent = 25;
    public int minimapAvoidHeightPercent = 25;
    public int minimapAvoidXPercent = -1, minimapAvoidYPercent = -1;
    public boolean hudAutoAvoidMinimap = true;
    public String minimapCorner = "top_right";
    public PopupAnimationProfile popupAnimation = PopupAnimationProfile.defaults();
    public String defaultView = "journal";
    public String legendaryBackground = "";
    public String legendaryBackgroundType = "image";
    public String legendaryBackgroundMode = "cover";
    public double legendaryBackgroundScale = 1.0;
    public int legendaryBackgroundOffsetX, legendaryBackgroundOffsetY;
    public String legendaryBackgroundMusic = "";
    public String lastTaskTemplate = "";
    public String lastSelectedQuestId = "";
    public String lastSelectedQuestCategory = "active";
    public java.util.List<String> collapsedJournalGroups = java.util.List.of();
    public int inventoryX = 6;
    public int inventoryY = 6;
    public boolean fixedQuestContextMenuPosition;
    public int questContextMenuXPercent = 50;
    public int questContextMenuYPercent = 25;
    public Set<String> questSearchScopes = Set.of("title", "description");
    public Map<String, Set<String>> questSearchFilters = Map.of();
    public Map<String, String> questPlayerNotes = Map.of();
    public Map<String, String> lastQuestChat = Map.of();
    java.util.List<String> chatFavoriteEmotes = java.util.List.of();
    java.util.List<String> chatCustomEmotes = java.util.List.of();
    java.util.List<String> chatEmoteGroups = QuestChatEmotes.DEFAULT_GROUPS;
    private Set<UUID> restoredQuestChatDrafts = new LinkedHashSet<>();
    public int photoTabsXPercent, photoTabsYPercent;
    public MailComposeScreen.DraftState mailDraft;
    JournalPalette palette() { return JournalPalette.byId(journalPalette); }

    boolean restoredQuestChatDraft(UUID message) {
        return restoredQuestChatDrafts.contains(message);
    }

    void markQuestChatDraftRestored(UUID message) {
        if (restoredQuestChatDrafts.add(message)) save();
    }

    public static ClientPreferences get() {
        if (current == null) {
            try {
                current = Files.exists(file()) ? GSON.fromJson(Files.readString(file()), ClientPreferences.class) : null;
            } catch (Exception exception) {
                XeroQuestJournal.LOGGER.warn("Unable to load client preferences", exception);
            }
            if (current == null) {
                current = new ClientPreferences();
            }
            current.validate();
        }
        return current;
    }

    public boolean save() {
        try {
            validate();
            AtomicFiles.write(file(), GSON.toJson(this), true);
            return true;
        } catch (Exception exception) {
            XeroQuestJournal.LOGGER.warn("Unable to save client preferences", exception);
            return false;
        }
    }

    static JsonObject snapshot(ClientPreferences preferences) {
        return GSON.toJsonTree(preferences).getAsJsonObject();
    }

    static ClientPreferences fromSnapshot(JsonObject snapshot) {
        var result = GSON.fromJson(snapshot, ClientPreferences.class);
        result.validate();
        return result;
    }

    static boolean saveSettings(JsonObject original, JsonObject draft, Iterable<String> settings) {
        JsonObject merged = snapshot(get());
        for (String key : settings) {
            var before = original.get(key);
            var after = draft.get(key);
            if (!java.util.Objects.equals(before, after)) merged.add(key, after == null ? JsonNull.INSTANCE : after);
        }
        var saved = fromSnapshot(merged);
        if (!saved.save()) return false;
        current = saved;
        return true;
    }

    private void validate() {
        journalPalette = palette().id();
        var sounds = xtdpotato.xero_quest_journal.core.network.NotificationSoundNetwork.SOUNDS;
        if (guideNotificationSound == null || !sounds.contains(guideNotificationSound)) guideNotificationSound = "advancement";
        if (mailNotificationSound == null || !sounds.contains(mailNotificationSound)) mailNotificationSound = "recipe";
        if (timeTickSound == null || !Set.of("click", "note", "off").contains(timeTickSound)) timeTickSound = "click";
        timeTickVolume = Math.clamp(timeTickVolume, 0, 100);
        journeyTabUnderlineHeight = Math.clamp(journeyTabUnderlineHeight, 1, 5);
        if (!"overview".equals(defaultView)) defaultView = "journal";
        if (legendaryBackground == null || legendaryBackground.length() > 4096) legendaryBackground = "";
        if (legendaryBackgroundType == null || !Set.of("image", "video").contains(legendaryBackgroundType))
            legendaryBackgroundType = "image";
        if (legendaryBackgroundMode == null || !Set.of("cover", "contain", "stretch", "adaptive").contains(legendaryBackgroundMode))
            legendaryBackgroundMode = "cover";
        if (!Double.isFinite(legendaryBackgroundScale)) legendaryBackgroundScale = 1;
        legendaryBackgroundScale = Math.clamp(legendaryBackgroundScale, .1, 10);
        legendaryBackgroundOffsetX = Math.clamp(legendaryBackgroundOffsetX, -10000, 10000);
        legendaryBackgroundOffsetY = Math.clamp(legendaryBackgroundOffsetY, -10000, 10000);
        if (legendaryBackgroundMusic == null || legendaryBackgroundMusic.length() > 4096)
            legendaryBackgroundMusic = "";
        if (lastTaskTemplate == null || !lastTaskTemplate.matches("[A-Za-z0-9_.-]{0,64}")) lastTaskTemplate = "";
        if (lastSelectedQuestId == null || lastSelectedQuestId.length() > 128
                || !lastSelectedQuestId.matches("[A-Za-z0-9_.-]*")) lastSelectedQuestId = "";
        if (lastSelectedQuestCategory == null || lastSelectedQuestCategory.length() > 64
                || !lastSelectedQuestCategory.matches("[A-Za-z0-9_.-]+"))
            lastSelectedQuestCategory = "active";
        collapsedJournalGroups = collapsedJournalGroups == null ? java.util.List.of()
                : collapsedJournalGroups.stream().filter(java.util.Objects::nonNull)
                .filter(id -> !id.isBlank() && id.length() <= 128).distinct().limit(65536).toList();
        inventoryX = Math.clamp(inventoryX, 0, 16384);
        inventoryY = Math.clamp(inventoryY, 0, 16384);
        questContextMenuXPercent = Math.clamp(questContextMenuXPercent, 0, 100);
        questContextMenuYPercent = Math.clamp(questContextMenuYPercent, 0, 100);
        Set<String> validSearchScopes = Set.of("title", "description", "subtitle", "internal");
        questSearchScopes = questSearchScopes == null ? Set.of("title", "description")
                : questSearchScopes.stream().filter(validSearchScopes::contains)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        questSearchFilters = QuestSearchFilters.sanitize(questSearchFilters);
        if (questPlayerNotes == null) questPlayerNotes = Map.of();
        if (lastQuestChat == null) lastQuestChat = Map.of();
        chatFavoriteEmotes = QuestChatEmotes.validate(chatFavoriteEmotes, java.util.List.of(), false);
        chatEmoteGroups = QuestChatEmotes.validate(chatEmoteGroups, QuestChatEmotes.DEFAULT_GROUPS, true);
        chatCustomEmotes = chatCustomEmotes == null ? java.util.List.of() : chatCustomEmotes.stream()
                .filter(id -> id != null && xtdpotato.xero_quest_journal.core.io.QuestChatEmoteFiles.validId(id))
                .distinct().limit(1024).toList();
        if (restoredQuestChatDrafts == null) restoredQuestChatDrafts = new LinkedHashSet<>();
        if (mailboxInventoryButton == null) mailboxInventoryButton = inventoryButton;
        taskInventoryPosition = taskInventoryPosition == null ? new InventoryEntryPosition("top_left", inventoryX, inventoryY)
                : new InventoryEntryPosition(taskInventoryPosition.anchor(), taskInventoryPosition.x(), taskInventoryPosition.y());
        mailInventoryPosition = mailInventoryPosition == null ? new InventoryEntryPosition("top_left", inventoryX + 24, inventoryY)
                : new InventoryEntryPosition(mailInventoryPosition.anchor(), mailInventoryPosition.x(), mailInventoryPosition.y());
        popupAnimationMillis = Math.clamp(popupAnimationMillis <= 0 ? DEFAULT_POPUP_ANIMATION_MILLIS
                : popupAnimationMillis, 100, 2000);
        taskToastScalePercent = Math.clamp(taskToastScalePercent <= 0 ? 33 : taskToastScalePercent, 10, 200);
        taskToastIconScalePercent = Math.clamp(
                taskToastIconScalePercent <= 0 ? 33 : taskToastIconScalePercent, 10, 200);
        taskToastTextScalePercent = Math.clamp(
                taskToastTextScalePercent <= 0 ? 100 : taskToastTextScalePercent, 50, 200);
        taskToastXPercent = Math.clamp(taskToastXPercent, 0, 100);
        taskToastYPercent = Math.clamp(taskToastYPercent < 0 ? 20 : taskToastYPercent, 0, 100);
        taskToastBackgroundOpacityPercent = Math.clamp(
                taskToastBackgroundOpacityPercent <= 0 ? 45 : taskToastBackgroundOpacityPercent, 5, 100);
        itemPickupToastXPercent = Math.clamp(itemPickupToastXPercent, 0, 100);
        itemPickupToastYPercent = Math.clamp(itemPickupToastYPercent < 0 ? 40 : itemPickupToastYPercent, 0, 100);
        itemPickupToastScalePercent = Math.clamp(
                itemPickupToastScalePercent <= 0 ? 100 : itemPickupToastScalePercent, 50, 200);
        itemPickupToastTextScalePercent = Math.clamp(
                itemPickupToastTextScalePercent <= 0 ? 100 : itemPickupToastTextScalePercent, 50, 200);
        minimapAvoidWidthPercent = Math.clamp(
                minimapAvoidWidthPercent <= 0 ? 25 : minimapAvoidWidthPercent, 5, 50);
        minimapAvoidHeightPercent = Math.clamp(
                minimapAvoidHeightPercent <= 0 ? 25 : minimapAvoidHeightPercent, 5, 50);
        minimapAvoidXPercent = Math.clamp(minimapAvoidXPercent, -1, 100);
        minimapAvoidYPercent = Math.clamp(minimapAvoidYPercent, -1, 100);
        if (minimapCorner == null || !Set.of("top_left", "top_right", "bottom_left", "bottom_right")
                .contains(minimapCorner)) minimapCorner = "top_right";
        trackingMarkerScalePercent = Math.clamp(
                trackingMarkerScalePercent <= 0 ? 50 : trackingMarkerScalePercent, 25, 200);
        try {
            popupAnimation = popupAnimation == null ? PopupAnimationProfile.defaults()
                    : new PopupAnimationProfile(popupAnimation.keyframes());
            taskToastAnimation = taskToastAnimation == null ? PopupAnimationProfile.defaults()
                    : new PopupAnimationProfile(taskToastAnimation.keyframes());
            var oldDefault = new PopupAnimationProfile(java.util.List.of(
                    new PopupAnimationProfile.Keyframe(0, .88, 0, 8, -2, 0, "smooth"),
                    new PopupAnimationProfile.Keyframe(1, 1, 0, 0, 0, 1, "smooth")));
            if (popupAnimation.keyframes().equals(oldDefault.keyframes()))
                popupAnimation = PopupAnimationProfile.defaults();
        } catch (RuntimeException invalid) {
            popupAnimation = PopupAnimationProfile.defaults();
        }
    }

    public static net.minecraft.client.gui.screens.Screen openDefault(net.minecraft.client.gui.screens.Screen parent) {
        return "overview".equals(get().defaultView) ? QuestScreen.overview(parent) : QuestScreen.resume(parent);
    }

    private static Path file() {
        return PlatformServices.configDir().resolve("xero_quest/ui/client.json");
    }
}
