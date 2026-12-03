package xtdpotato.xero_quest_journal.core.io;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.model.AnecdoteDefinition;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Each chronicle entry has its own JSON file in the server config directory. */
public final class AnecdoteStore {
    public record RecordRef(String entryId, String recordId) {}
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
    private static Map<String, AnecdoteDefinition> entries = Map.of();
    private static Map<String, RecordRef> generatedQuestRecords = Map.of();
    private static long revision;

    private AnecdoteStore() {}

    public static synchronized void refresh() {
        Path root = root();
        Map<String, AnecdoteDefinition> next = new LinkedHashMap<>();
        try {
            if (QuestBooks.enabled()) QuestBooks.requireRegularPath(root);
            Files.createDirectories(root);
            try (var paths = Files.list(root)) {
                for (Path path : paths.filter(file -> Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
                        .filter(file -> file.getFileName().toString().endsWith(".json"))
                        .sorted().toList()) {
                    try {
                        AnecdoteDefinition value = GSON.fromJson(Files.readString(path), AnecdoteDefinition.class);
                        if (value == null || !path.equals(file(value.id())))
                            throw new IllegalArgumentException("File name must match its anecdote ID");
                        if (next.putIfAbsent(value.id(), value) != null)
                            throw new IllegalArgumentException("Duplicate anecdote ID");
                    } catch (Exception invalid) {
                        XeroQuestJournal.LOGGER.warn("Ignoring invalid anecdote definition {}", path, invalid);
                    }
                }
            }
        } catch (Exception failure) {
            XeroQuestJournal.LOGGER.warn("Unable to read anecdote definitions from {}", root, failure);
        }
        var questRecords = new LinkedHashMap<String, RecordRef>();
        for (var entry : next.values()) for (var record : entry.records()) {
            if (!record.generatedQuestId().isBlank())
                questRecords.putIfAbsent(record.generatedQuestId(),
                        new RecordRef(entry.id(), record.id()));
        }
        entries = Map.copyOf(next);
        generatedQuestRecords = Map.copyOf(questRecords);
        revision++;
    }

    public static synchronized List<AnecdoteDefinition> all() {
        return entries.values().stream().sorted(Comparator.comparingInt(AnecdoteDefinition::order)
                .thenComparing(AnecdoteDefinition::id)).toList();
    }

    public static synchronized AnecdoteDefinition find(String id) {
        return entries.get(id);
    }

    public static synchronized long revision() { return revision; }

    public static synchronized RecordRef generatedRecord(String questId) {
        return generatedQuestRecords.get(questId);
    }

    public static Path root() { return QuestBooks.anecdotes(); }

    public static Path fileFor(String id) { return file(id); }

    public static synchronized String nextId() {
        for (int index = 1; index <= 100_000; index++) {
            String id = "anecdote_" + index;
            if (!entries.containsKey(id)) return id;
        }
        throw new IllegalStateException("No anecdote IDs available");
    }

    public static synchronized void save(AnecdoteDefinition value) throws Exception {
        if (value == null) throw new IllegalArgumentException("Missing anecdote");
        Path path = file(value.id());
        if (QuestBooks.enabled()) QuestBooks.requireRegularPath(path);
        AtomicFiles.write(path, GSON.toJson(value), true);
        refresh();
    }

    public static synchronized boolean delete(String id) throws Exception {
        Path path = file(id);
        if (QuestBooks.enabled()) QuestBooks.requireRegularPath(path);
        boolean removed = Files.deleteIfExists(path);
        if (removed) refresh();
        return removed;
    }

    public static synchronized List<AnecdoteDefinition> generatedEntries(String namespace) {
        String filter = namespace == null || namespace.equals("all") ? "" : namespace.strip();
        return all().stream().filter(AnecdoteStore::generatedEntry)
                .filter(entry -> filter.isBlank() || generatedNamespace(entry).equals(filter))
                .toList();
    }

    /** Deletes only generated chronicle files after keeping a recoverable copy of the batch. */
    public static synchronized List<String> deleteGenerated(List<AnecdoteDefinition> requested) throws Exception {
        if (requested == null || requested.isEmpty()) return List.of();
        Path root = root();
        var selected = new LinkedHashMap<Path, String>();
        for (var entry : requested) {
            if (entry == null || !generatedEntry(entry) || !entries.containsKey(entry.id())) continue;
            Path path = file(entry.id()).toAbsolutePath().normalize();
            if (!path.startsWith(root) || !Files.isRegularFile(path))
                throw new java.io.IOException("Generated anecdote source is missing");
            for (Path cursor = path; cursor != null; cursor = cursor.getParent())
                if (Files.isSymbolicLink(cursor))
                    throw new java.io.IOException("Symbolic link in generated anecdote path");
            selected.put(path, Files.readString(path));
        }
        if (selected.isEmpty()) return List.of();

        Path history = root.getParent().resolve("history");
        for (Path cursor = history; cursor != null; cursor = cursor.getParent())
            if (Files.isSymbolicLink(cursor))
                throw new java.io.IOException("Symbolic link in anecdote history path");
        Files.createDirectories(history);
        Path backup = history.resolve("generated-anecdotes-" + System.currentTimeMillis()
                + "-" + java.util.UUID.randomUUID() + ".json");
        JsonObject journal = new JsonObject();
        selected.forEach((path, source) -> journal.add(root.relativize(path).toString(),
                new JsonPrimitive(source)));
        AtomicFiles.write(backup, GSON.toJson(journal), false);

        var deleted = new ArrayList<Path>();
        try {
            for (Path path : selected.keySet()) {
                Files.delete(path);
                deleted.add(path);
            }
            refresh();
            return selected.keySet().stream().map(path -> path.getFileName().toString()
                    .replaceFirst("\\.json$", "")).toList();
        } catch (Exception failure) {
            for (Path path : deleted) AtomicFiles.write(path, selected.get(path), false);
            refresh();
            throw failure;
        }
    }

    private static boolean generatedEntry(AnecdoteDefinition entry) {
        return entry.id().startsWith("auto_anecdote_") && !entry.records().isEmpty()
                && entry.records().stream().allMatch(record ->
                record.generatedQuestId().startsWith("auto_anecdote_"));
    }

    private static String generatedNamespace(AnecdoteDefinition entry) {
        for (var record : entry.records()) {
            try {
                String source = QuestRepository.source(record.generatedQuestId());
                if (source == null || source.isBlank()) continue;
                var data = com.google.gson.JsonParser.parseString(source).getAsJsonObject();
                if (data.has("generatedNamespace") && data.get("generatedNamespace").isJsonPrimitive())
                    return data.get("generatedNamespace").getAsString();
            } catch (Exception ignored) {
            }
        }
        return "";
    }

    private static Path file(String id) {
        if (id == null || !id.matches("[a-z0-9_.-]{1,64}"))
            throw new IllegalArgumentException("Invalid anecdote ID");
        Path root = root();
        Path path = root.resolve(id + ".json").normalize();
        if (!path.startsWith(root)) throw new IllegalArgumentException("Invalid anecdote path");
        return path;
    }
}
