package xtdpotato.xero_quest_journal.core.runtime;

import net.minecraft.server.level.ServerPlayer;
import xtdpotato.xero_quest_journal.core.io.QuestRepository;
import xtdpotato.xero_quest_journal.core.model.QuestDefinition;
import xtdpotato.xero_quest_journal.core.model.QuestFocusSeries;

/** A player may focus one quest series and follow its available tasks in order. */
public final class QuestFocus {
    private static long seriesRevision = Long.MIN_VALUE;
    private static QuestFocusSeries series;

    private QuestFocus() {}

    private static QuestFocusSeries series() {
        long revision = QuestRepository.revision();
        if (revision != seriesRevision) {
            series = new QuestFocusSeries(QuestRepository.all(), QuestRepository::groupOf);
            seriesRevision = revision;
        }
        return series;
    }

    private static boolean validScope(String scope) {
        String root = QuestFocusSeries.rootTask(scope);
        if (!root.isEmpty()) return QuestRepository.find(root) != null
                && QuestRepository.groupOf(root).isEmpty() && series().hasSuccessors(root);
        return QuestRepository.groups().stream().anyMatch(group -> group.id().equals(scope) && group.focusAvailable());
    }

    public static String group(ServerPlayer player) {
        var data = QuestProgressData.get(player.server);
        String groupId = data.focusGroup(player.getUUID());
        if (groupId.isBlank()) {
            // Migrate a legacy task focus only when its group opted into the new group-level setting.
            QuestDefinition legacy = QuestRepository.find(data.focused(player.getUUID()));
            if (legacy != null) {
                String legacyGroup = QuestRepository.groupOf(legacy.id());
                var definition = QuestRepository.groups().stream()
                        .filter(value -> value.id().equals(legacyGroup)).findFirst().orElse(null);
                if (definition != null && definition.focusAvailable()) {
                    data.focusGroup(player.getUUID(), legacyGroup);
                    groupId = legacyGroup;
                }
            }
        }
        if (!groupId.isBlank() && !validScope(groupId)) {
            data.focusGroup(player.getUUID(), "");
            data.focused(player.getUUID(), "");
            return "";
        }
        return groupId;
    }

    public static String current(ServerPlayer player) {
        var data = QuestProgressData.get(player.server);
        String groupId = group(player);
        if (groupId.isBlank()) return "";
        String id = data.focused(player.getUUID());
        if (eligible(player, groupId, QuestRepository.find(id))) return id;
        return advance(player, groupId, id);
    }

    public static boolean allows(ServerPlayer player, QuestDefinition quest) {
        String groupId = group(player);
        if (groupId.isBlank()) return true;
        return current(player).equals(quest.id());
    }

    public static boolean allowsReward(ServerPlayer player, QuestDefinition quest) {
        String groupId = group(player);
        return groupId.isBlank() || series().tasks(groupId).contains(quest.id());
    }

    public static String toggle(ServerPlayer player, String groupId) {
        var data = QuestProgressData.get(player.server);
        String currentGroup = group(player);
        if (!currentGroup.isBlank() && currentGroup.equals(groupId)) {
            data.focusGroup(player.getUUID(), "");
            data.focused(player.getUUID(), "");
            return "focus_off";
        }
        if (!currentGroup.isBlank()) return "focus_active";
        if (!validScope(groupId)) return "focus_unavailable";
        QuestDefinition first = firstEligible(player, groupId);
        if (first == null) return "locked";
        data.focusGroup(player.getUUID(), groupId);
        data.focused(player.getUUID(), first.id());
        return "focus_on";
    }

    public static String select(ServerPlayer player, QuestDefinition quest) {
        String groupId = group(player);
        if (!series().tasks(groupId).contains(quest.id())) return "focus_active";
        if (!eligible(player, groupId, quest)) return "locked";
        var data = QuestProgressData.get(player.server);
        data.focused(player.getUUID(), quest.id());
        return "tracked";
    }

    public static void advance(ServerPlayer player, String completedId) {
        String groupId = group(player);
        if (groupId.isBlank()) return;
        advance(player, groupId, completedId);
    }

    private static String advance(ServerPlayer player, String groupId, String previousId) {
        QuestDefinition first = series().successors(previousId).stream().map(QuestRepository::find)
                .filter(quest -> eligible(player, groupId, quest)).findFirst().orElse(null);
        if (first == null) first = firstEligible(player, groupId);
        // Retain the cursor while no task is available so a later unlock can resume the chain.
        if (first == null) return "";
        QuestProgressData.get(player.server).focused(player.getUUID(), first.id());
        return first.id();
    }

    private static QuestDefinition firstEligible(ServerPlayer player, String groupId) {
        return series().tasks(groupId).stream().map(QuestRepository::find)
                .filter(quest -> eligible(player, groupId, quest))
                .findFirst().orElse(null);
    }

    private static boolean eligible(ServerPlayer player, String groupId, QuestDefinition quest) {
        if (quest == null || !series().tasks(groupId).contains(quest.id())) return false;
        var data = QuestProgressData.get(player.server);
        return quest.trackable() && data.entry(player.getUUID(), quest) == null
                && QuestRuntime.unlocked(data, player, quest)
                && !QuestRuntime.hidden(data, player, quest)
                && QuestRuntime.triggersEnabled(data, player, quest)
                && QuestSteps.valid(quest);
    }
}
