package xtdpotato.xero_quest_journal.core.io;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import xtdpotato.xero_quest_journal.XeroQuestJournal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.charset.CharacterCodingException;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class QuestChatHistory {
    public static final int MAX_TEXT = 1024;
    private static final int MAX_MESSAGES = 2000;
    private static final Gson JSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
    private final LinkedHashMap<Path, Cached> cache = new LinkedHashMap<>(32, .75f, true);
    private boolean reset;

    public record Message(UUID id, UUID sender, String name, UUID peer, long time, String kind, String text,
                          boolean recalled) {
        public Message recall() { return new Message(id, sender, name, peer, time, kind, text, true); }
    }

    public record History(String id, String name, List<Message> messages, Set<UUID> blocked,
                          Map<UUID, String> contacts) {
        public History append(Message message) {
            var updated = new ArrayList<>(messages.subList(Math.max(0, messages.size() - MAX_MESSAGES + 1),
                    messages.size()));
            updated.add(message);
            return new History(id, name, updated, blocked, contacts);
        }

        public History contact(UUID player, String name) {
            if (name.equals(contacts.get(player)) || contacts.size() >= MAX_MESSAGES && !contacts.containsKey(player))
                return this;
            var updated = new LinkedHashMap<>(contacts);
            updated.put(player, name);
            return new History(id, this.name, messages, blocked, updated);
        }

        public History block(UUID player, boolean block) {
            var updated = new HashSet<>(blocked);
            if (block) updated.add(player);
            else updated.remove(player);
            return new History(id, name, messages, updated, contacts);
        }

        public History replace(Message message) {
            return new History(id, name, messages.stream().map(row -> row.id.equals(message.id) ? message : row)
                    .toList(), blocked, contacts);
        }
    }

    private record Cached(BasicFileAttributes attributes, History history) {
        boolean matches(BasicFileAttributes other) {
            return attributes.size() == other.size()
                    && attributes.lastModifiedTime().equals(other.lastModifiedTime())
                    && java.util.Objects.equals(attributes.fileKey(), other.fileKey());
        }
    }

    // Windows reserves quotes in filenames. Unicode is safe without quoting the filename.
    public static String partyFile(String id) {
        if (id == null || !id.matches("[\\p{L}\\p{M}\\p{N}_. -]{1,64}")
                || id.startsWith(".") || id.endsWith(".") || !id.equals(id.strip())
                || id.equalsIgnoreCase("all")) throw new IllegalArgumentException("Invalid chat party ID");
        return "_" + id + ".json";
    }

    public boolean takeReset() {
        boolean result = reset;
        reset = false;
        return result;
    }

    public History read(Path path, String id, String name) throws IOException {
        QuestBooks.requireRegularPath(path);
        History empty = new History(id, name, List.of(), Set.of(), Map.of());
        if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
            cache.remove(path);
            return empty;
        }
        var attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile()) throw new IOException("Chat history is not a regular file");
        Cached entry = cache.get(path);
        History history;
        try {
            if (attributes.size() > 20_000_000) throw new IllegalArgumentException("Chat history exceeds size limit");
            history = entry != null && entry.matches(attributes) ? entry.history
                    : JSON.fromJson(Files.readString(path), History.class);
            if (history != null && history.id != null && !history.id.equals(id))
                throw new IOException("Chat history ID does not match its path");
            if (entry == null || history != entry.history) {
                validate(history);
                remember(path, attributes, history);
            }
        } catch (RuntimeException | CharacterCodingException invalid) {
            Files.delete(path);
            XeroQuestJournal.LOGGER.warn("Reset corrupt chat history {}", path);
            reset = true;
            write(path, empty);
            return empty;
        }
        return history.name.equals(name) ? history
                : new History(id, name, history.messages, history.blocked, history.contacts);
    }

    public void write(Path path, History history) throws IOException {
        QuestBooks.requireRegularPath(path);
        AtomicFiles.write(path, JSON.toJson(history), true);
        remember(path, Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS), history);
    }

    private void remember(Path path, BasicFileAttributes attributes, History history) {
        cache.put(path, new Cached(attributes, history));
        if (cache.size() > 24) cache.pollFirstEntry();
    }

    private static void validate(History history) {
        if (history == null || history.id == null || history.name == null || history.messages == null
                || history.blocked == null || history.contacts == null || history.messages.size() > MAX_MESSAGES
                || history.contacts.size() > MAX_MESSAGES || history.blocked.contains(null)
                || history.contacts.containsKey(null) || history.contacts.containsValue(null))
            throw new IllegalArgumentException("Invalid chat history");
        var ids = new HashSet<UUID>();
        UUID owner;
        try { owner = UUID.fromString(history.id); }
        catch (IllegalArgumentException channel) { owner = null; }
        for (Message message : history.messages) {
            if (message == null || message.id == null || !ids.add(message.id)
                    || message.sender == null || message.name == null || message.name.length() > 64
                    || message.text == null || message.text.length() > MAX_TEXT || message.time < 0
                    || !Set.of("text", "emote", "teleport", "accepted", "denied", "muted", "blocked", "unblocked", "joined", "mod_transfer")
                            .contains(message.kind)
                    || (owner != null && (!owner.equals(message.sender) || message.peer == null)))
                throw new IllegalArgumentException("Invalid chat message");
        }
    }
}
