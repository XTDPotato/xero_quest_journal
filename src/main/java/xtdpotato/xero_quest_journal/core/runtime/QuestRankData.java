package xtdpotato.xero_quest_journal.core.runtime;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Personal completion history for one world, spanning all of its quest books. */
public final class QuestRankData extends SavedData {
    private final Map<UUID, History> players = new HashMap<>();
    private List<Standing> standings;
    private Map<UUID, Integer> positions;

    private static final class History {
        final Set<String> completed = new HashSet<>();
        String name = "";
        boolean shared;
    }

    public record Standing(UUID id, String name, int count, int rank) {}

    public static QuestRankData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(QuestRankData::new, QuestRankData::load), "xero_quest_rank");
    }

    public boolean record(UUID id, String name, String book, String questKey) {
        var history = players.computeIfAbsent(id, ignored -> new History());
        boolean added = history.completed.add(book + "/" + questKey);
        if (added) invalidate();
        return remember(id, name) || added;
    }

    public boolean remember(UUID id, String name) {
        var history = players.get(id);
        if (history == null || history.name.equals(name)) return false;
        history.name = name;
        invalidate();
        return true;
    }

    public boolean setShared(UUID id, String name, boolean shared) {
        if (isShared(id) == shared) return remember(id, name);
        var history = players.computeIfAbsent(id, ignored -> new History());
        history.name = name;
        history.shared = shared;
        invalidate();
        return true;
    }

    public boolean isShared(UUID id) {
        var history = players.get(id);
        return history != null && history.shared;
    }

    public int count(UUID id) {
        var history = players.get(id);
        return history == null ? 0 : history.completed.size();
    }

    public List<Standing> standings() {
        if (standings == null) {
            var sorted = players.entrySet().stream().filter(entry -> entry.getValue().shared)
                    .sorted(Comparator.<Map.Entry<UUID, History>>comparingInt(entry -> entry.getValue().completed.size())
                            .reversed().thenComparing(Map.Entry::getKey)).toList();
            var rows = new ArrayList<Standing>(sorted.size());
            positions = new HashMap<>();
            for (var entry : sorted) {
                int rank = rows.size() + 1;
                rows.add(new Standing(entry.getKey(), entry.getValue().name, entry.getValue().completed.size(), rank));
                positions.put(entry.getKey(), rank);
            }
            standings = List.copyOf(rows);
        }
        return standings;
    }

    public int rank(UUID id) {
        standings();
        return positions.getOrDefault(id, 0);
    }

    private void invalidate() {
        standings = null;
        setDirty();
    }

    public static QuestRankData load(CompoundTag root, HolderLookup.Provider registries) {
        var data = new QuestRankData();
        var rows = root.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.getCompound(i);
            if (!row.hasUUID("id")) continue;
            var history = new History();
            history.name = row.getString("name");
            history.shared = row.getBoolean("shared");
            var completed = row.getList("completed", Tag.TAG_STRING);
            for (int j = 0; j < completed.size(); j++) history.completed.add(completed.getString(j));
            data.players.put(row.getUUID("id"), history);
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        var rows = new ListTag();
        players.forEach((id, history) -> {
            var row = new CompoundTag();
            row.putUUID("id", id);
            row.putString("name", history.name);
            row.putBoolean("shared", history.shared);
            var completed = new ListTag();
            history.completed.stream().sorted().map(StringTag::valueOf).forEach(completed::add);
            row.put("completed", completed);
            rows.add(row);
        });
        root.put("players", rows);
        return root;
    }
}
