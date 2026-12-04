package xtdpotato.xero_quest_journal.core.runtime;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import xtdpotato.xero_quest_journal.core.io.QuestRepository;
import xtdpotato.xero_quest_journal.core.model.QuestDefinition;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AdventureProfiles extends SavedData {
    public static final List<String> AVATARS = List.of("", "minecraft:compass", "minecraft:emerald",
            "minecraft:amethyst_shard", "minecraft:golden_apple", "minecraft:spyglass", "minecraft:ender_eye");
    public static final int CARD_COUNT = 5;
    private static final String DEFAULT_LOOT = "generated_tier_6";
    private final Map<UUID, Profile> players = new HashMap<>();
    private final Map<Integer, String> quests = new HashMap<>();
    private final AdventureLooks looks = new AdventureLooks(this::setDirty);
    private String overflowTable = DEFAULT_LOOT;

    private static final class Profile {
        String nickname = "", signature = "", prize = "";
        int card, xp, cleared;
        long pending, units, adjustAfter;
        boolean lowered;
    }

    public record View(String nickname, String signature, AdventureLooks.Appearance appearance, int card, long xp, int rank,
                       int worldLevel, int naturalLevel, int nextStage, String quest, boolean ready,
                       long units, long adjustAfter) {}

    public static AdventureProfiles get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(AdventureProfiles::new, AdventureProfiles::load), "xero_quest_adventure");
    }

    public AdventureLooks looks() { return looks; }

    public String nickname(UUID id) {
        var profile = players.get(id);
        return profile == null ? "" : profile.nickname;
    }

    public View view(ServerPlayer viewer, UUID id) {
        var p = players.get(id);
        if (p == null) p = new Profile();
        boolean self = viewer.getUUID().equals(id);
        int rank = AdventureProgress.rank(p.xp, p.cleared);
        int natural = AdventureProgress.worldLevel(rank, p.cleared);
        int next = self && natural < AdventureProgress.MAX_STAGE ? natural + 1 : 0;
        String key = next == 0 ? "" : quest(next);
        return new View(p.nickname, p.signature, looks.portrait(id), p.card, AdventureProgress.addNonnegative(p.xp, p.pending), rank,
                natural - (p.lowered && natural >= 3 ? 1 : 0), natural, next, key,
                next != 0 && rank >= AdventureProgress.gate(next) && completed(viewer, key),
                self ? p.units : 0, self ? p.adjustAfter : 0);
    }

    public void edit(UUID id, String nickname, String signature, int card) {
        var p = profile(id);
        p.nickname = clean(nickname, 32, false).strip();
        p.signature = clean(signature, 300, true).strip();
        p.card = Math.clamp(card, 0, CARD_COUNT - 1);
        setDirty();
    }

    private static String clean(String value, int limit, boolean multiline) {
        var text = new StringBuilder();
        value.codePoints().filter(cp -> cp == '\n' && multiline
                        || !Character.isISOControl(cp) && cp != '\u00a7'
                        && !(cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE))
                .limit(limit).forEach(text::appendCodePoint);
        return text.toString();
    }

    private Profile profile(UUID id) { return players.computeIfAbsent(id, ignored -> new Profile()); }

    public void addXp(ServerPlayer player, int amount) {
        if (amount <= 0) return;
        var p = profile(player.getUUID());
        long total = (long) p.xp + amount;
        p.xp = (int) Math.min(total, AdventureProgress.MAX_XP);
        p.pending = AdventureProgress.addNonnegative(p.pending, total - p.xp);
        advance(player, p, false);
        setDirty();
    }

    public void setXp(ServerPlayer player, int xp) {
        var p = profile(player.getUUID());
        p.xp = Math.clamp(xp, 0, AdventureProgress.MAX_XP);
        p.pending = 0;
        advance(player, p, false);
        setDirty();
    }

    public void setRank(ServerPlayer player, int rank) {
        var p = profile(player.getUUID());
        for (int stage = 1; stage < AdventureProgress.MAX_STAGE; stage++) {
            if (rank > AdventureProgress.gate(stage)) p.cleared |= AdventureProgress.flag(stage);
        }
        setXp(player, AdventureProgress.threshold(rank));
    }

    public String quest(int stage) { return quests.getOrDefault(stage, "adventure_breakthrough_" + stage); }

    public void bind(int stage, String quest) {
        quests.put(stage, quest);
        setDirty();
    }

    public void setOverflowTable(String table) {
        overflowTable = table;
        setDirty();
    }

    private static boolean completed(ServerPlayer player, String key) {
        var quest = QuestRepository.find(key);
        return quest != null && QuestRuntime.completed(player, quest);
    }

    public boolean refresh(ServerPlayer player, boolean optional) {
        var p = players.get(player.getUUID());
        if (p == null) return false;
        boolean changed = advance(player, p, optional);
        if (changed) setDirty();
        return changed;
    }

    private boolean advance(ServerPlayer player, Profile p, boolean optional) {
        int before = p.cleared;
        for (int stage = 1; stage <= AdventureProgress.MAX_STAGE; stage++) {
            if ((p.cleared & AdventureProgress.flag(stage)) != 0) continue;
            if (stage == AdventureProgress.MAX_STAGE && !optional) break;
            if (AdventureProgress.rank(p.xp, p.cleared) < AdventureProgress.gate(stage)
                    || !completed(player, quest(stage))) break;
            p.cleared |= AdventureProgress.flag(stage);
        }
        if (p.pending != 0 && AdventureProgress.rank(p.xp, p.cleared) == AdventureProgress.MAX_RANK) {
            p.units = AdventureProgress.addNonnegative(p.units, AdventureProgress.overflowUnits(p.pending));
            p.pending = 0;
            return true;
        }
        return p.cleared != before;
    }

    public boolean adjust(ServerPlayer player, int expectedLevel) {
        var p = players.get(player.getUUID());
        if (p == null) return false;
        int natural = AdventureProgress.worldLevel(AdventureProgress.rank(p.xp, p.cleared), p.cleared);
        long now = System.currentTimeMillis();
        if (natural < 3 || now < p.adjustAfter || natural - (p.lowered ? 1 : 0) != expectedLevel) return false;
        p.lowered = !p.lowered;
        p.adjustAfter = now + AdventureProgress.WORLD_COOLDOWN;
        setDirty();
        return true;
    }

    public boolean redeem(ServerPlayer player) {
        var p = players.get(player.getUUID());
        if (p == null || p.units == 0) return false;
        if (p.prize.isBlank()) {
            var reward = QuestRewards.overflowItem(player, overflowTable);
            if (reward == null) return false;
            p.prize = reward.item();
            setDirty();
        }
        var id = ResourceLocation.tryParse(p.prize);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            p.prize = "";
            setDirty();
            return false;
        }
        var stack = new ItemStack(BuiltInRegistries.ITEM.get(id));
        if (stack.isEmpty()) return false;
        int count = (int) Math.min(p.units, stack.getMaxStackSize());
        stack.setCount(count);
        player.getInventory().add(stack);
        int delivered = count - stack.getCount();
        if (delivered == 0) return false;
        p.units -= delivered;
        if (stack.isEmpty()) p.prize = "";
        setDirty();
        return true;
    }

    public static AdventureProfiles load(CompoundTag root, HolderLookup.Provider registries) {
        var data = new AdventureProfiles();
        data.looks.load(root.getCompound("looks"));
        String table = root.getString("overflowTable");
        if (!table.isBlank()) data.overflowTable = table;
        var bindings = root.getCompound("breakthroughs");
        for (int stage = 1; stage <= AdventureProgress.MAX_STAGE; stage++) {
            String key = bindings.getString(Integer.toString(stage));
            if (!key.isBlank()) data.quests.put(stage, key);
        }
        var rows = root.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.getCompound(i);
            if (!row.hasUUID("id")) continue;
            var p = data.profile(row.getUUID("id"));
            p.nickname = row.getString("nickname");
            p.signature = row.getString("signature");
            data.looks.migrate(row.getUUID("id"), row.getString("avatar"));
            p.card = Math.clamp(row.getInt("card"), 0, CARD_COUNT - 1);
            p.xp = Math.clamp(row.getInt("xp"), 0, AdventureProgress.MAX_XP);
            p.cleared = row.getInt("cleared");
            p.pending = Math.max(0, row.getLong("pending"));
            p.units = Math.max(0, row.getLong("units"));
            p.prize = row.getString("prize");
            p.lowered = row.getBoolean("lowered");
            p.adjustAfter = row.getLong("adjustAfter");
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        var bindings = new CompoundTag();
        quests.forEach((stage, key) -> bindings.putString(stage.toString(), key));
        root.put("breakthroughs", bindings);
        root.putString("overflowTable", overflowTable);
        root.put("looks", looks.save());
        var rows = new ListTag();
        players.forEach((id, p) -> {
            var row = new CompoundTag();
            row.putUUID("id", id);
            row.putString("nickname", p.nickname);
            row.putString("signature", p.signature);
            row.putInt("card", p.card);
            row.putInt("xp", p.xp);
            row.putInt("cleared", p.cleared);
            row.putLong("pending", p.pending);
            row.putLong("units", p.units);
            row.putString("prize", p.prize);
            row.putBoolean("lowered", p.lowered);
            row.putLong("adjustAfter", p.adjustAfter);
            rows.add(row);
        });
        root.put("players", rows);
        return root;
    }
}
