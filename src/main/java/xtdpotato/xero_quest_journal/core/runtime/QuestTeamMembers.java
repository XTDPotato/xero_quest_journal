package xtdpotato.xero_quest_journal.core.runtime;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import xtdpotato.xero_quest_journal.XeroQuestJournal;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class QuestTeamMembers {
    private QuestTeamMembers() {}

    public record ChatParty(String id, String name) {}

    public static ChatParty chatParty(ServerPlayer player) {
        Object party = FtbParty.teamFor(player);
        if (party != null) {
            try {
                var api = FtbParty.ACCESS.isParty().getDeclaringClass();
                var id = api.getMethod("getId").invoke(party);
                var name = (net.minecraft.network.chat.Component) api.getMethod("getName").invoke(party);
                return new ChatParty(id.toString(), name.getString());
            } catch (ReflectiveOperationException | LinkageError failure) {
                FtbParty.report(failure);
            }
        }
        var team = player.getTeam();
        return team == null ? null : new ChatParty(team.getName(), team.getDisplayName().getString());
    }

    static Set<UUID> of(ServerPlayer author) {
        var party = FtbParty.find(author);
        if (party.isPresent()) return party.get();
        var team = author.getTeam();
        if (team == null) return Set.of();
        var ids = new HashSet<UUID>();
        var roster = QuestProgressData.global(author.server).playerNames();
        for (String name : team.getPlayers()) {
            var online = author.server.getPlayerList().getPlayerByName(name);
            if (online != null) {
                ids.add(online.getUUID());
                continue;
            }
            var candidates = roster.entrySet().stream().filter(entry -> name.equals(entry.getValue())).limit(2).toList();
            if (candidates.size() == 1) ids.add(candidates.getFirst().getKey());
        }
        return ids;
    }

    /** The optional integration uses only public FTB Teams API, so modpacks without it still load. */
    private record FtbParty(Method api, Method ready, Method manager, Method team, Method isParty, Method members) {
        private static final FtbParty ACCESS = load();
        private static boolean warned;

        private static FtbParty load() {
            if (!ModList.get().isLoaded("ftbteams")) return null;
            try {
                var api = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI").getMethod("api");
                var type = api.getReturnType();
                var manager = type.getMethod("getManager");
                var team = Class.forName("dev.ftb.mods.ftbteams.api.Team");
                return new FtbParty(api, type.getMethod("isManagerLoaded"), manager,
                        manager.getReturnType().getMethod("getTeamForPlayerID", UUID.class),
                        team.getMethod("isPartyTeam"), team.getMethod("getMembers"));
            } catch (ReflectiveOperationException | LinkageError failure) {
                report(failure);
                return null;
            }
        }

        static Optional<Set<UUID>> find(ServerPlayer author) {
            Object party = teamFor(author);
            if (party == null) return Optional.empty();
            try {
                var ids = new HashSet<UUID>();
                for (Object member : (Collection<?>) ACCESS.members.invoke(party))
                    if (member instanceof UUID id) ids.add(id);
                return Optional.of(ids);
            } catch (ReflectiveOperationException | LinkageError failure) {
                report(failure);
                return Optional.empty();
            }
        }

        private static Object teamFor(ServerPlayer author) {
            var access = ACCESS;
            if (access == null) return null;
            try {
                Object api = access.api.invoke(null);
                if (!(boolean) access.ready.invoke(api)) return null;
                var team = (Optional<?>) access.team.invoke(access.manager.invoke(api), author.getUUID());
                return team.isPresent() && (boolean) access.isParty.invoke(team.get()) ? team.get() : null;
            } catch (ReflectiveOperationException | LinkageError failure) {
                report(failure);
                return null;
            }
        }

        private static void report(Throwable failure) {
            if (warned) return;
            warned = true;
            XeroQuestJournal.LOGGER.warn("Could not read the FTB Teams party for quest progress", failure);
        }
    }
}
