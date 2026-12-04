package xtdpotato.xero_quest_journal.core.network;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Side-neutral mailbox populated by client-bound payload handlers.
 * Keeping Minecraft client classes out of the network registration makes the
 * same payload table safe to load on a dedicated server.
 */
public final class QuestClientInbox {
    public record CatalogData(long revision, String json) {}

    private static QuestNetwork.ProgressSnapshotPayload snapshot;
    private static List<QuestNetwork.ProgressSnapshotPayload> snapshotChunks;
    private static CatalogData catalog;
    private static long catalogAssemblyRevision = -1;
    private static String[] catalogChunks;
    private static QuestNetwork.MailboxSnapshotPayload mailbox;
    private static QuestNetwork.MailboxTemplateCatalogPayload mailTemplates;
    private static final java.util.ArrayDeque<QuestNetwork.MailboxNoticePayload> mailboxNotices =
            new java.util.ArrayDeque<>();
    private static final java.util.ArrayDeque<QuestNetwork.ToastPayload> toasts =
            new java.util.ArrayDeque<>();
    private static final java.util.ArrayDeque<QuestNetwork.ItemPickupNoticePayload> itemPickups =
            new java.util.ArrayDeque<>();
    private static final java.util.ArrayDeque<QuestNetwork.AnecdotePayload> anecdotes =
            new java.util.ArrayDeque<>();
    private static AnecdoteNetwork.Snapshot anecdoteSnapshot;
    private static AnecdoteNetwork.Result anecdoteResult;
    private static GuideNoteNetwork.State guideNotes;
    private static final Map<Long, GuideNoteNetwork.State> guideResults = new LinkedHashMap<>();
    private static final java.util.ArrayDeque<GuideNoteNetwork.Notice> guideNotices = new java.util.ArrayDeque<>();
    private static NotificationSoundNetwork.State notificationSounds;
    private static final java.util.ArrayDeque<QuestLanguageNetwork.State> questLanguages = new java.util.ArrayDeque<>();
    private static final java.util.ArrayDeque<QuestChatNetwork.State> chats = new java.util.ArrayDeque<>();
    private static final java.util.ArrayDeque<QuestChatNetwork.PreviewPayload> chatPreviews = new java.util.ArrayDeque<>();
    private static final java.util.ArrayDeque<QuestChatEmoteNetwork.Reply> chatEmotes = new java.util.ArrayDeque<>();
    private static final java.util.ArrayDeque<QuestModTransfer.Event> modTransfers = new java.util.ArrayDeque<>();

    public static synchronized void accept(QuestModTransfer.Event event) {
        if (modTransfers.size() >= 32) modTransfers.removeFirst();
        modTransfers.addLast(event);
    }

    public static synchronized QuestModTransfer.Event takeModTransfer() { return modTransfers.pollFirst(); }

    public static synchronized void accept(QuestChatEmoteNetwork.Reply reply) {
        if (chatEmotes.size() >= 64) chatEmotes.removeFirst();
        chatEmotes.addLast(reply);
    }

    public static synchronized QuestChatEmoteNetwork.Reply takeChatEmote() { return chatEmotes.pollFirst(); }

    public static synchronized void accept(QuestChatNetwork.PreviewPayload preview) {
        if (chatPreviews.size() >= 64) chatPreviews.removeFirst();
        chatPreviews.addLast(preview);
    }

    public static synchronized QuestChatNetwork.PreviewPayload takeChatPreview() { return chatPreviews.pollFirst(); }

    public static synchronized void accept(QuestChatNetwork.State state) {
        if (chats.size() >= 24) chats.removeFirst();
        chats.addLast(state);
    }

    public static synchronized QuestChatNetwork.State takeChat() { return chats.pollFirst(); }

    public static synchronized void accept(QuestLanguageNetwork.State state) {
        if (questLanguages.size() >= 8) questLanguages.removeFirst();
        questLanguages.addLast(state);
    }

    public static synchronized QuestLanguageNetwork.State takeQuestLanguages() {
        return questLanguages.pollFirst();
    }
    private static QuestNetwork.OpenScreenPayload openScreen;
    private static final java.util.ArrayDeque<QuestNetwork.LocatedQuestPayload> locatedQuests =
            new java.util.ArrayDeque<>();
    private static QuestUiThemeNetwork.State uiTheme;
    private static QuestDailyNetwork.State daily;
    private static QuestPlayerNetwork.State questPlayers;
    private static QuestRankNetwork.State questRank;
    private static AdventureProfileNetwork.State adventureProfile;
    private static AdventureProfileNetwork.LookState adventureLook;

    public static synchronized void accept(AdventureProfileNetwork.LookState state) { adventureLook = state; }

    public static synchronized AdventureProfileNetwork.LookState takeAdventureLook() {
        var result = adventureLook;
        adventureLook = null;
        return result;
    }

    public static synchronized void accept(AdventureProfileNetwork.State state) { adventureProfile = state; }

    public static synchronized AdventureProfileNetwork.State takeAdventureProfile() {
        var result = adventureProfile;
        adventureProfile = null;
        return result;
    }
    private static List<QuestRankNetwork.Row> questRankChunks;
    private static long questRankToken;

    public static synchronized void accept(QuestRankNetwork.State state) {
        if (state.first()) {
            questRankToken = state.token();
            questRankChunks = new java.util.ArrayList<>();
        }
        if (questRankChunks == null || state.token() != questRankToken) return;
        questRankChunks.addAll(state.rows());
        if (state.last()) {
            questRank = new QuestRankNetwork.State(state.token(), state.personal(), state.shared(), true, true,
                    List.copyOf(questRankChunks));
            questRankChunks = null;
        }
    }

    public static synchronized QuestRankNetwork.State takeQuestRank() {
        var state = questRank;
        questRank = null;
        return state;
    }
    private static List<QuestPlayerNetwork.Player> questPlayerChunks;
    private static long questPlayerToken;
    private static final java.util.ArrayDeque<QuestNetwork.AutomaticClaimPayload> automaticClaims =
            new java.util.ArrayDeque<>();
    private static final Map<Long, String> actionResults = new LinkedHashMap<>();
    private static final Map<Long, QuestNetwork.MailboxActionResultPayload> mailboxActionResults = new LinkedHashMap<>();

    private QuestClientInbox() {
    }

    public static synchronized void accept(QuestPlayerNetwork.State state) {
        if (state.first()) {
            questPlayerToken = state.token();
            questPlayerChunks = new java.util.ArrayList<>();
        }
        if (questPlayerChunks == null || state.token() != questPlayerToken) return;
        questPlayerChunks.addAll(state.players());
        if (state.last()) {
            questPlayers = new QuestPlayerNetwork.State(state.token(), state.hasQuest(), true, true,
                    List.copyOf(questPlayerChunks));
            questPlayerChunks = null;
        }
    }

    public static synchronized QuestPlayerNetwork.State takeQuestPlayers() {
        var state = questPlayers;
        questPlayers = null;
        return state;
    }

    public static synchronized void accept(QuestNetwork.ProgressSnapshotPayload payload) {
        if (payload.chunkCount() == 1) {
            snapshot = payload;
            snapshotChunks = null;
            return;
        }
        if (payload.chunkIndex() == 0 || snapshotChunks == null
                || snapshotChunks.size() != payload.chunkCount()) {
            snapshotChunks = new java.util.ArrayList<>(
                    java.util.Collections.nCopies(payload.chunkCount(), null));
        }
        snapshotChunks.set(payload.chunkIndex(), payload);
        if (snapshotChunks.stream().anyMatch(java.util.Objects::isNull)) return;
        Map<String, xtdpotato.xero_quest_journal.core.runtime.QuestRuntime.View> views = new LinkedHashMap<>();
        for (var chunk : snapshotChunks) views.putAll(chunk.views());
        snapshot = new QuestNetwork.ProgressSnapshotPayload(0, 1, payload.taskPagination(), views, payload.tracked(),
                payload.focusGroup(), payload.tasksPerPage());
        snapshotChunks = null;
    }

    public static synchronized void accept(QuestNetwork.ActionResultPayload payload) {
        actionResults.put(payload.requestId(), payload.result());
        while (actionResults.size() > 64) actionResults.remove(actionResults.keySet().iterator().next());
    }

    public static synchronized void accept(QuestNetwork.AutomaticClaimPayload payload) {
        if (!payload.questId().isBlank() && automaticClaims.stream()
                .anyMatch(existing -> existing.questId().equals(payload.questId()))) {
            return;
        }
        if (automaticClaims.size() >= 64) automaticClaims.removeFirst();
        automaticClaims.addLast(payload);
    }

    public static synchronized QuestNetwork.AutomaticClaimPayload takeAutomaticClaim() {
        return automaticClaims.pollFirst();
    }

    public static synchronized void discardAutomaticClaims(String questId) {
        if (questId == null || questId.isBlank()) return;
        automaticClaims.removeIf(payload -> payload.questId().equals(questId));
    }

    public static synchronized void accept(QuestNetwork.CatalogPayload payload) {
        if (payload.chunkCount() == 1) {
            catalog = new CatalogData(payload.revision(), payload.json());
            catalogAssemblyRevision = -1;
            catalogChunks = null;
            return;
        }
        if (catalogAssemblyRevision != payload.revision()
                || catalogChunks == null || catalogChunks.length != payload.chunkCount()) {
            catalogAssemblyRevision = payload.revision();
            catalogChunks = new String[payload.chunkCount()];
        }
        catalogChunks[payload.chunkIndex()] = payload.json();
        for (String chunk : catalogChunks) {
            if (chunk == null) return;
        }
        StringBuilder json = new StringBuilder();
        for (String chunk : catalogChunks) json.append(chunk);
        catalog = new CatalogData(payload.revision(), json.toString());
        catalogAssemblyRevision = -1;
        catalogChunks = null;
    }

    public static synchronized void accept(QuestNetwork.MailboxSnapshotPayload payload) {
        mailbox = payload;
    }

    public static synchronized void accept(QuestNetwork.MailboxTemplateCatalogPayload payload) {
        mailTemplates = payload;
    }

    public static synchronized void accept(QuestNetwork.MailboxNoticePayload payload) {
        if (mailboxNotices.size() >= 16) mailboxNotices.removeFirst();
        mailboxNotices.addLast(payload);
    }

    public static synchronized QuestNetwork.MailboxNoticePayload takeMailboxNotice() {
        return mailboxNotices.pollFirst();
    }

    public static synchronized void accept(QuestNetwork.ToastPayload payload) {
        if (toasts.size() >= 16) toasts.removeFirst();
        toasts.addLast(payload);
    }

    public static synchronized QuestNetwork.ToastPayload takeToast() {
        return toasts.pollFirst();
    }

    public static synchronized void accept(QuestNetwork.ItemPickupNoticePayload payload) {
        if (itemPickups.size() >= 32) itemPickups.removeFirst();
        itemPickups.addLast(payload);
    }

    public static synchronized QuestNetwork.ItemPickupNoticePayload takeItemPickup() {
        return itemPickups.pollFirst();
    }

    public static synchronized void accept(QuestNetwork.AnecdotePayload payload) {
        anecdotes.addLast(payload);
    }

    public static synchronized QuestNetwork.AnecdotePayload takeAnecdote() {
        return anecdotes.pollFirst();
    }

    public static synchronized void accept(AnecdoteNetwork.Snapshot payload) { anecdoteSnapshot = payload; }
    public static synchronized void accept(GuideNoteNetwork.State payload) {
        if (payload.sequence() == 0) guideNotes = payload;
        else {
            if (!payload.json().isEmpty()) guideNotes = null;
            guideResults.put(payload.sequence(), payload);
            while (guideResults.size() > 16) guideResults.remove(guideResults.keySet().iterator().next());
        }
    }
    public static synchronized GuideNoteNetwork.State takeGuideResult(long sequence) {
        return guideResults.remove(sequence);
    }
    public static synchronized void accept(GuideNoteNetwork.Notice payload) {
        if (guideNotices.size() >= 32) guideNotices.removeFirst();
        guideNotices.addLast(payload);
    }
    public static synchronized GuideNoteNetwork.Notice takeGuideNotice() { return guideNotices.pollFirst(); }
    public static synchronized void accept(NotificationSoundNetwork.State payload) { notificationSounds = payload; }
    public static synchronized NotificationSoundNetwork.State takeNotificationSounds() {
        var next = notificationSounds;
        notificationSounds = null;
        return next;
    }
    public static synchronized GuideNoteNetwork.State takeGuideNotes() {
        var next = guideNotes;
        guideNotes = null;
        return next;
    }
    public static synchronized AnecdoteNetwork.Snapshot takeAnecdoteSnapshot() {
        var next = anecdoteSnapshot;
        anecdoteSnapshot = null;
        return next;
    }
    public static synchronized void accept(AnecdoteNetwork.Result payload) { anecdoteResult = payload; }
    public static synchronized AnecdoteNetwork.Result takeAnecdoteResult() {
        var next = anecdoteResult;
        anecdoteResult = null;
        return next;
    }

    public static synchronized void accept(QuestNetwork.MailboxActionResultPayload payload) {
        mailboxActionResults.put(payload.requestId(), payload);
        while (mailboxActionResults.size() > 64) {
            mailboxActionResults.remove(mailboxActionResults.keySet().iterator().next());
        }
    }

    public static synchronized void accept(QuestNetwork.OpenScreenPayload payload) {
        openScreen = payload;
    }

    public static synchronized void accept(QuestNetwork.LocatedQuestPayload payload) {
        locatedQuests.removeIf(existing -> existing.questId().equals(payload.questId()));
        if (locatedQuests.size() >= 64) locatedQuests.removeFirst();
        locatedQuests.addLast(payload);
    }

    public static synchronized QuestNetwork.LocatedQuestPayload takeLocatedQuest() {
        return locatedQuests.pollFirst();
    }

    public static synchronized void accept(QuestDailyNetwork.State payload) { daily = payload; }
    public static synchronized QuestDailyNetwork.State takeDaily() {
        var next = daily;
        daily = null;
        return next;
    }

    public static synchronized void accept(QuestUiThemeNetwork.State payload) { uiTheme = payload; }
    public static synchronized QuestUiThemeNetwork.State takeUiTheme() {
        var next = uiTheme;
        uiTheme = null;
        return next;
    }

    public static synchronized CatalogData takeCatalog() {
        var next = catalog;
        catalog = null;
        return next;
    }
    public static synchronized QuestNetwork.ProgressSnapshotPayload takeSnapshot() {
        QuestNetwork.ProgressSnapshotPayload next = snapshot;
        snapshot = null;
        return next;
    }

    public static synchronized QuestNetwork.MailboxSnapshotPayload takeMailbox() {
        var next = mailbox;
        mailbox = null;
        return next;
    }

    public static synchronized QuestNetwork.MailboxTemplateCatalogPayload takeMailTemplates() {
        var next = mailTemplates;
        mailTemplates = null;
        return next;
    }

    public static synchronized Map<Long, String> takeActionResults() {
        Map<Long, String> next = Map.copyOf(actionResults);
        actionResults.clear();
        return next;
    }

    public static synchronized Map<Long, QuestNetwork.MailboxActionResultPayload> takeMailboxActionResults() {
        Map<Long, QuestNetwork.MailboxActionResultPayload> next = Map.copyOf(mailboxActionResults);
        mailboxActionResults.clear();
        return next;
    }

    public static synchronized QuestNetwork.OpenScreenPayload takeOpenScreen() {
        var next = openScreen;
        openScreen = null;
        return next;
    }
    private static QuestGenerationNetwork.Offer generationOffer;
    public static synchronized void accept(QuestGenerationNetwork.Offer offer) { generationOffer = offer; }
    public static synchronized QuestGenerationNetwork.Offer generationOffer() { return generationOffer; }
    public static synchronized void clearGenerationOffer() { generationOffer = null; }
    private static QuestBookNetwork.Active activeBook;
    public static synchronized void accept(QuestBookNetwork.Active value) { activeBook = value; }
    public static synchronized QuestBookNetwork.Active takeActiveBook() {
        var next = activeBook;
        activeBook = null;
        return next;
    }

    public static synchronized void clear() {
        adventureProfile = null;
        adventureLook = null;
        questPlayers = null;
        questPlayerChunks = null;
        activeBook = null;
        generationOffer = null;
        locatedQuests.clear();
        uiTheme = null;
        daily = null;
        snapshot = null;
        snapshotChunks = null;
        catalog = null;
        catalogAssemblyRevision = -1;
        catalogChunks = null;
        mailbox = null;
        mailTemplates = null;
        openScreen = null;
        toasts.clear();
        itemPickups.clear();
        anecdotes.clear();
        anecdoteSnapshot = null;
        anecdoteResult = null;
        automaticClaims.clear();
        guideNotes = null;
        guideResults.clear();
        guideNotices.clear();
        notificationSounds = null;
        mailboxNotices.clear();
        actionResults.clear();
        mailboxActionResults.clear();
    }
}
