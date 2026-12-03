package xtdpotato.xero_quest_journal.core.io;

import com.google.gson.Gson;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import xtdpotato.xero_quest_journal.core.model.GuideNote;
import xtdpotato.xero_quest_journal.core.model.GuideNote.Tab;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;

public final class GuideNoteStore {
    public static final int MAX_JSON = 220_000;
    private static final Gson GSON = new Gson();
    private GuideNoteStore() {}

    private static Path path(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("xero_quest_journal").resolve("guide_notes.json");
    }

    public static List<GuideNote> read(MinecraftServer server) throws IOException {
        Path file = path(server);
        if (Files.notExists(file)) return defaults();
        if (Files.size(file) > MAX_JSON * 4L) throw new IOException("Guide notes file is too large");
        return decode(Files.readString(file, StandardCharsets.UTF_8));
    }

    public static void write(MinecraftServer server, List<GuideNote> entries) throws IOException {
        AtomicFiles.write(path(server), encode(entries), true);
    }

    public static String encode(List<GuideNote> entries) {
        validate(entries);
        String json = GSON.toJson(entries);
        if (json.length() > MAX_JSON) throw new IllegalArgumentException("Guide notes are too large");
        return json;
    }

    public static List<GuideNote> decode(String json) {
        if (json.length() > MAX_JSON) throw new IllegalArgumentException("Guide notes are too large");
        List<GuideNote> entries = List.copyOf(Arrays.asList(GSON.fromJson(json, GuideNote[].class)));
        validate(entries);
        return entries;
    }

    private static void validate(List<GuideNote> entries) {
        if (entries.size() > 512) throw new IllegalArgumentException("Too many guide notes");
        var ids = new HashSet<String>();
        for (GuideNote entry : entries)
            if (!ids.add(entry.id())) throw new IllegalArgumentException("Duplicate guide note ID");
    }

    public static String revision(GuideNote entry) {
        if (entry == null) return "";
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(GSON.toJson(entry).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static List<GuideNote> place(List<GuideNote> entries, GuideNote current, GuideNote draft, int position) {
        var result = new ArrayList<>(entries);
        if (position == 0 && current != null) {
            result.set(result.indexOf(current), draft);
            return result;
        }
        result.remove(current);
        int insertion = result.size();
        int indexInGroup = 0;
        for (int i = 0; i < result.size(); i++) {
            GuideNote note = result.get(i);
            if (note.tab() != draft.tab() || !note.group().equals(draft.group())) continue;
            if (++indexInGroup == position) {
                insertion = i;
                break;
            }
            insertion = i + 1;
        }
        // Keep the group's anchor stable when its first member moves within the group.
        result.add(insertion, draft);
        if (current != null && current.tab() == draft.tab() && current.group().equals(draft.group())) {
            int oldAnchor = -1;
            var orderedGroup = new ArrayList<GuideNote>();
            for (GuideNote note : result) {
                if (note.tab() == draft.tab() && note.group().equals(draft.group())) orderedGroup.add(note);
            }
            for (int i = 0; i < entries.size(); i++) {
                GuideNote note = entries.get(i);
                if (note.tab() == draft.tab() && note.group().equals(draft.group())) {
                    if (oldAnchor < 0) oldAnchor = i;
                }
            }
            result.removeAll(orderedGroup);
            result.addAll(oldAnchor, orderedGroup);
        }
        return result;
    }

    private static List<GuideNote> defaults() {
        return List.of(
                sample("villager", Tab.PEOPLE, "overworld", "emerald"),
                sample("trader", Tab.PEOPLE, "overworld", "lead"),
                sample("golem", Tab.PEOPLE, "overworld", "iron_block"),
                sample("librarian", Tab.PEOPLE, "overworld", "lectern"),
                sample("cartographer", Tab.PEOPLE, "overworld", "filled_map"),
                sample("piglin", Tab.PEOPLE, "nether", "gold_ingot"),
                sample("strider", Tab.PEOPLE, "nether", "warped_fungus_on_a_stick"),
                sample("dragon", Tab.PEOPLE, "end", "dragon_head"),
                sample("daylight", Tab.KNOWLEDGE, "overworld", ""),
                sample("villages", Tab.KNOWLEDGE, "overworld", ""),
                sample("maps", Tab.KNOWLEDGE, "overworld", ""),
                sample("compasses", Tab.KNOWLEDGE, "overworld", ""),
                sample("portals", Tab.KNOWLEDGE, "nether", ""),
                sample("bartering", Tab.KNOWLEDGE, "nether", ""),
                sample("fortresses", Tab.KNOWLEDGE, "nether", ""),
                sample("strongholds", Tab.KNOWLEDGE, "end", ""),
                sample("gateways", Tab.KNOWLEDGE, "end", ""));
    }

    private static GuideNote sample(String id, Tab tab, String group, String icon) {
        String key = "@screen.xero_quest_journal.guide.sample." + id;
        return new GuideNote(id, tab, "@screen.xero_quest_journal.guide.group." + group,
                key + ".name", icon.isEmpty() ? "" : "minecraft:" + icon, "", "", key + ".body");
    }
}
