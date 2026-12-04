package xtdpotato.xero_quest_journal.core.io;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.QuestConfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class QuestLanguages {
    public static final String FALLBACK = "en_us";
    public static final int MAX_KEY = 128, MAX_VALUE = 4096, MAX_LOCALE = 32, MAX_SNAPSHOT = 240_000;
    private static final Pattern LOCALE = Pattern.compile("[a-z]{2,8}(?:_[a-z0-9]{2,8}){1,3}");
    private static final Pattern KEY = Pattern.compile("lang\\.[a-z0-9_-]+(?:\\.[a-z0-9_-]+)*");
    private static final Pattern TOKEN = Pattern.compile("\\{(lang\\.[a-z0-9_.-]{1,123})}");
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
    private static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();
    private static final int MAX_FILE_BYTES = 768_000;
    private static volatile String snapshot = "{}";
    private static Map<String, Map<String, String>> languages = Map.of();

    private QuestLanguages() {}

    public static Path directory() { return QuestConfig.root().resolve("lang"); }

    public static void initialize() throws IOException {
        Path folder = directory();
        QuestBooks.requireRegularPath(folder);
        Files.createDirectories(folder);
        for (String locale : java.util.List.of(FALLBACK, "zh_cn")) {
            Path file = folder.resolve(locale + ".json");
            if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) AtomicFiles.write(file, "{}\n", false);
        }
        reload();
    }

    public static synchronized boolean reload() {
        try {
            QuestBooks.requireRegularPath(directory());
            Map<String, Map<String, String>> loaded = new TreeMap<>();
            try (var files = Files.list(directory())) {
                for (Path file : files.sorted().toList()) {
                    String name = file.getFileName().toString();
                    if (!name.endsWith(".json") || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) continue;
                    String locale = name.substring(0, name.length() - 5);
                    if (!validLocale(locale)) continue;
                    try {
                        if (Files.size(file) > MAX_FILE_BYTES) throw new IOException("Language file too large");
                        loaded.put(locale, readEntries(JsonParser.parseString(Files.readString(file)).getAsJsonObject()));
                    } catch (IOException | RuntimeException badFile) {
                        throw new IOException("Invalid language file: " + name, badFile);
                    }
                }
            }
            String json = encode(loaded);
            languages = loaded;
            snapshot = json;
            return true;
        } catch (IOException | RuntimeException failure) {
            XeroQuestJournal.LOGGER.warn("Could not load quest languages", failure);
            return false;
        }
    }

    public static String snapshot() { return snapshot; }

    public static Map<String, Map<String, String>> decode(String json) {
        Map<String, Map<String, String>> decoded = new TreeMap<>();
        var object = JsonParser.parseString(json).getAsJsonObject();
        object.entrySet().forEach(entry -> {
            if (!validLocale(entry.getKey())) throw new IllegalArgumentException("Invalid locale");
            decoded.put(entry.getKey(), readEntries(entry.getValue().getAsJsonObject()));
        });
        return Map.copyOf(decoded);
    }

    private static Map<String, String> readEntries(JsonObject json) {
        Map<String, String> entries = new TreeMap<>();
        json.entrySet().forEach(entry -> {
            var value = entry.getValue();
            if (!validKey(entry.getKey()) || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                    || value.getAsString().length() > MAX_VALUE) throw new IllegalArgumentException("Invalid language entry");
            entries.put(entry.getKey(), value.getAsString());
        });
        return Map.copyOf(entries);
    }

    private static String encode(Map<String, Map<String, String>> entries) {
        String json = COMPACT.toJson(entries);
        if (json.length() > MAX_SNAPSHOT || json.getBytes(StandardCharsets.UTF_8).length > MAX_FILE_BYTES)
            throw new IllegalArgumentException("Language library too large");
        return json;
    }

    public static synchronized String edit(String locale, String key, String value, boolean delete) {
        if (!validLocale(locale) || !validKey(key) || value.length() > MAX_VALUE) return "invalid";
        // Reload first so saving an entry will never overwrite edits made directly on disk.
        if (!reload()) return "failed";
        var updated = new TreeMap<>(languages);
        var entries = new TreeMap<>(updated.getOrDefault(locale, Map.of()));
        if (delete) {
            if (entries.remove(key) == null) return "missing";
        } else {
            entries.put(key, value);
        }
        updated.put(locale, entries);
        final String json;
        try {
            json = encode(updated);
        } catch (IllegalArgumentException tooLarge) {
            return "too_large";
        }
        try {
            Path file = directory().resolve(locale + ".json");
            QuestBooks.requireRegularPath(file);
            AtomicFiles.write(file, GSON.toJson(entries) + "\n", true);
        } catch (IOException failure) {
            XeroQuestJournal.LOGGER.warn("Could not save quest language {}", locale, failure);
            return "failed";
        }
        languages = updated;
        snapshot = json;
        return "saved";
    }

    public static boolean validLocale(String locale) {
        return locale != null && locale.length() <= MAX_LOCALE && LOCALE.matcher(locale).matches();
    }

    public static boolean validKey(String key) {
        return key != null && key.length() <= MAX_KEY && KEY.matcher(key).matches();
    }

    public static String substitute(String value, Function<String, String> lookup) {
        if (value == null || value.indexOf("{lang.") < 0) return value == null ? "" : value;
        var matcher = TOKEN.matcher(value);
        var result = new StringBuilder(value.length());
        while (matcher.find()) {
            String key = matcher.group(1);
            String translation = validKey(key) ? lookup.apply(key) : null;
            matcher.appendReplacement(result, Matcher.quoteReplacement(translation == null ? matcher.group() : translation));
        }
        return matcher.appendTail(result).toString();
    }
}
