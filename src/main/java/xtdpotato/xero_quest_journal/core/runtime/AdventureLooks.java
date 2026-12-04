package xtdpotato.xero_quest_journal.core.runtime;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AdventureLooks {
    public static final String PHOTO = "@photo";
    public static final int PHOTO_SIZE = 32;
    public static final int PHOTO_LENGTH = PHOTO_SIZE * PHOTO_SIZE * 4;
    public static final int MAX_ENTRIES = 128;

    public record Entry(String id, boolean frame, String name, String icon, String condition,
                        int order, boolean unlockedByDefault) {}

    public record Appearance(String avatar, String frame, String photo) {
        static final Appearance DEFAULT = new Appearance("", "", "");
    }

    public record Choice(Entry entry, boolean unlocked) {}

    private static final class Collection {
        String avatar = "", frame = "", photo = "";
        final Map<String, Boolean> access = new LinkedHashMap<>();
    }

    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final Map<UUID, Collection> players = new LinkedHashMap<>();
    private final Runnable dirty;

    AdventureLooks(Runnable dirty) { this.dirty = dirty; }

    public Entry entry(String id) { return entries.get(id); }

    public List<Choice> choices(UUID player) {
        return entries.values().stream().sorted(Comparator.comparingInt(Entry::order).thenComparing(Entry::id))
                .map(entry -> new Choice(entry, unlocked(player, entry))).toList();
    }

    private Collection collection(UUID player) { return players.computeIfAbsent(player, id -> new Collection()); }

    private boolean unlocked(UUID player, Entry entry) {
        var state = players.get(player);
        return state == null ? entry.unlockedByDefault
                : state.access.getOrDefault(entry.id, entry.unlockedByDefault);
    }

    public Appearance selected(UUID player) {
        var state = players.get(player);
        if (state == null) return Appearance.DEFAULT;
        var avatar = entries.get(state.avatar);
        var frame = entries.get(state.frame);
        String selectedAvatar = state.avatar.equals(PHOTO) && !state.photo.isEmpty() ? PHOTO
                : avatar != null && !avatar.frame && unlocked(player, avatar) ? avatar.id : "";
        String selectedFrame = frame != null && frame.frame && unlocked(player, frame) ? frame.id : "";
        return new Appearance(selectedAvatar, selectedFrame, state.photo);
    }

    public Appearance portrait(UUID player) {
        var selected = selected(player);
        return new Appearance(selected.avatar.equals(PHOTO) ? PHOTO : icon(selected.avatar), icon(selected.frame),
                selected.avatar.equals(PHOTO) ? selected.photo : "");
    }

    private String icon(String id) { return id.isEmpty() ? "" : entries.get(id).icon; }

    public boolean put(Entry entry, boolean create) {
        var previous = entries.get(entry.id);
        var icon = ResourceLocation.tryParse(entry.icon);
        if (!entry.id.matches("[a-z0-9_][a-z0-9_.-]{0,47}") || entry.name.isBlank() || entry.name.length() > 64
                || entry.condition.length() > 180 || entry.icon.length() > 96 || icon == null
                || !BuiltInRegistries.ITEM.containsKey(icon) || icon.equals(ResourceLocation.withDefaultNamespace("air"))
                || create != (previous == null) || (create && entries.size() >= MAX_ENTRIES)
                || (previous != null && previous.frame != entry.frame)) return false;
        entries.put(entry.id, new Entry(entry.id, entry.frame, entry.name.strip(), icon.toString(),
                entry.condition.strip(), entry.order, entry.unlockedByDefault));
        dirty.run();
        return true;
    }

    public boolean remove(String id) {
        if (entries.remove(id) == null) return false;
        for (var player : players.values()) {
            player.access.remove(id);
            if (player.avatar.equals(id)) player.avatar = "";
            if (player.frame.equals(id)) player.frame = "";
        }
        dirty.run();
        return true;
    }

    public boolean access(UUID player, String id, boolean unlocked) {
        if (!entries.containsKey(id)) return false;
        var state = collection(player);
        state.access.put(id, unlocked);
        if (!unlocked) {
            if (state.avatar.equals(id)) state.avatar = "";
            if (state.frame.equals(id)) state.frame = "";
        }
        dirty.run();
        return true;
    }

    public boolean equip(UUID player, boolean frame, String id) {
        var state = collection(player);
        if (id.equals(PHOTO)) {
            if (frame || state.photo.isEmpty()) return false;
        } else if (!id.isEmpty()) {
            var entry = entries.get(id);
            if (entry == null || entry.frame != frame || !unlocked(player, entry)) return false;
        }
        if (frame) state.frame = id;
        else state.avatar = id;
        dirty.run();
        return true;
    }

    public boolean photo(UUID player, String value) {
        if (!validPhoto(value)) return false;
        var state = collection(player);
        state.photo = value;
        state.avatar = PHOTO;
        dirty.run();
        return true;
    }

    private static boolean validPhoto(String value) {
        if (value.length() != PHOTO_LENGTH) return false;
        try {
            return Base64.getDecoder().decode(value).length == PHOTO_SIZE * PHOTO_SIZE * 3;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    void migrate(UUID player, String previous) {
        int index = AdventureProfiles.AVATARS.indexOf(previous);
        if (index <= 0) return;
        String id = "legacy_" + previous.substring(previous.indexOf(':') + 1);
        if (entries.get(id) == null && !put(new Entry(id, false, "item." + previous.replace(':', '.'),
                previous, "", -100 + index, false), true)) return;
        if (entries.get(id).icon.equals(previous)) {
            access(player, id, true);
            equip(player, false, id);
        }
    }

    void load(CompoundTag root) {
        var catalog = root.getList("entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(catalog.size(), MAX_ENTRIES); i++) {
            var tag = catalog.getCompound(i);
            var entry = new Entry(tag.getString("id"), tag.getBoolean("frame"), tag.getString("name"),
                    tag.getString("icon"), tag.getString("condition"), tag.getInt("order"), tag.getBoolean("default"));
            if (!entry.id.isEmpty()) entries.put(entry.id, entry);
        }
        var states = root.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < states.size(); i++) {
            var tag = states.getCompound(i);
            if (!tag.hasUUID("id")) continue;
            var state = collection(tag.getUUID("id"));
            state.avatar = tag.getString("avatar");
            state.frame = tag.getString("frame");
            String photo = tag.getString("photo");
            state.photo = validPhoto(photo) ? photo : "";
            var access = tag.getCompound("access");
            for (String id : access.getAllKeys())
                if (entries.containsKey(id)) state.access.put(id, access.getBoolean(id));
        }
    }

    CompoundTag save() {
        var root = new CompoundTag();
        var catalog = new ListTag();
        entries.values().forEach(entry -> {
            var tag = new CompoundTag();
            tag.putString("id", entry.id);
            tag.putBoolean("frame", entry.frame);
            tag.putString("name", entry.name);
            tag.putString("icon", entry.icon);
            tag.putString("condition", entry.condition);
            tag.putInt("order", entry.order);
            tag.putBoolean("default", entry.unlockedByDefault);
            catalog.add(tag);
        });
        root.put("entries", catalog);
        var states = new ListTag();
        players.forEach((id, state) -> {
            var tag = new CompoundTag();
            tag.putUUID("id", id);
            tag.putString("avatar", state.avatar);
            tag.putString("frame", state.frame);
            tag.putString("photo", state.photo);
            var access = new CompoundTag();
            state.access.forEach(access::putBoolean);
            tag.put("access", access);
            states.add(tag);
        });
        root.put("players", states);
        return root;
    }
}
