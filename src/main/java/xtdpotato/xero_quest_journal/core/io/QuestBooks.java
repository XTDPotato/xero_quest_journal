package xtdpotato.xero_quest_journal.core.io;

import com.google.gson.Gson;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.QuestConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Owns the server's active definition directory, independently of world progress. */
public final class QuestBooks {
    public static final String DEFAULT = "default";
    private static final Gson GSON = new Gson();
    private static volatile boolean enabled;
    private static volatile Selection active = new Selection(DEFAULT, true);

    public record Book(String id, String name) {}
    private record Selection(String id, boolean push) {}

    private QuestBooks() {}

    public static boolean enabled() { return enabled; }
    public static String activeId() { return active.id(); }
    public static boolean push() { return active.push(); }

    private static Path config() { return QuestConfig.root().toAbsolutePath().normalize(); }
    private static Path library() { return config().resolve("_quests"); }
    private static Path serverFile() { return config().resolve("runtime/server_quest_book.json"); }
    public static Path groups() { return enabled ? groups(activeId()) : config().resolve("groups"); }
    public static Path anecdotes() {
        return enabled ? directory(activeId()).resolve("anecdotes") : config().resolve("anecdotes");
    }
    static Path groups(String id) { return directory(id).resolve("quest_groups"); }

    private static boolean validId(String id) {
        return id != null && id.matches("[a-z0-9][a-z0-9_-]{0,47}")
                && !id.matches("con|prn|aux|nul|com[0-9]|lpt[0-9]");
    }

    private static Path directory(String id) {
        if (!validId(id)) throw new IllegalArgumentException("Invalid quest book ID");
        return library().resolve(id);
    }

    private static boolean exists(String id) {
        return validId(id) && !Files.isSymbolicLink(library())
                && Files.isDirectory(directory(id), LinkOption.NOFOLLOW_LINKS);
    }

    public static void enable() {
        try {
            Path target = directory(DEFAULT);
            requireRegularPath(target);
            Files.createDirectories(target);
            migrate(config().resolve("groups"), target.resolve("quest_groups"));
            migrate(config().resolve("anecdotes"), target.resolve("anecdotes"));
            migrate(config().resolve("unlock_layout.json"), target.resolve("unlock_layout.json"));
            migrate(config().resolve("journal_order.json"), target.resolve("journal_order.json"));
            enabled = true;
        } catch (IOException failure) {
            throw new IllegalStateException("Could not migrate quest book directories", failure);
        }
    }

    private static void migrate(Path from, Path to) throws IOException {
        if (!Files.exists(from, LinkOption.NOFOLLOW_LINKS)) return;
        requireRegularPath(from);
        requireRegularPath(to);
        if (!Files.exists(to, LinkOption.NOFOLLOW_LINKS)) {
            Files.move(from, to);
        } else if (Files.isDirectory(from) && Files.isDirectory(to)) {
            try (var children = Files.list(from)) {
                for (Path child : children.toList()) migrate(child, to.resolve(child.getFileName()));
            }
            try (var children = Files.list(from)) {
                if (children.findAny().isPresent()) return;
            }
            Files.delete(from);
        } else {
            XeroQuestJournal.LOGGER.warn("Keeping legacy file {} because quest book already contains {}", from, to);
        }
    }

    static void requireRegularPath(Path path) throws IOException {
        for (Path part = path; part != null; part = part.getParent()) {
            if (Files.isSymbolicLink(part)) throw new IOException("Symbolic link in quest book path: " + part);
        }
    }

    public static List<Book> list() throws IOException {
        requireRegularPath(library());
        try (var paths = Files.list(library())) {
            return paths.map(path -> path.getFileName().toString()).filter(QuestBooks::exists)
                    .map(QuestBooks::book)
                    .sorted(Comparator.comparing((Book book) -> !book.id().equals(DEFAULT))
                            .thenComparing(book -> book.name().toLowerCase(Locale.ROOT)).thenComparing(Book::id))
                    .toList();
        }
    }

    private static Book book(String id) {
        Path file = directory(id).resolve("book.json");
        try {
            if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) <= 4096) {
                var book = GSON.fromJson(Files.readString(file), Book.class);
                return new Book(id, checkedName(book.name()));
            }
        } catch (IOException | RuntimeException failure) {
            XeroQuestJournal.LOGGER.warn("Could not read quest book name from {}", file, failure);
        }
        return new Book(id, id);
    }

    private static String checkedName(String name) {
        if (name == null || name.isBlank() || name.length() > 64
                || name.chars().anyMatch(c -> Character.isISOControl(c) || c == 0x00a7))
            throw new IllegalArgumentException("Invalid quest book name");
        return name.strip();
    }

    public static String create(String name) throws IOException {
        name = checkedName(name);
        if (list().size() >= 128) throw new IllegalArgumentException("Too many quest books");
        String id = "book_" + UUID.randomUUID().toString().replace("-", "");
        Path root = Files.createDirectory(directory(id));
        Path groups = root.resolve("quest_groups");
        Path anecdotes = root.resolve("anecdotes");
        try {
            Files.createDirectory(groups);
            Files.createDirectory(anecdotes);
            rename(id, name);
        } catch (IOException failure) {
            try {
                Files.deleteIfExists(anecdotes);
                Files.deleteIfExists(groups);
                Files.delete(root);
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
        return id;
    }

    public static void rename(String id, String name) throws IOException {
        if (!exists(id)) throw new IllegalArgumentException("Unknown quest book");
        Path file = directory(id).resolve("book.json");
        requireRegularPath(file);
        AtomicFiles.write(file, GSON.toJson(new Book(id, checkedName(name))), true);
    }

    public static boolean canDelete(String id) {
        return exists(id) && !id.equals(DEFAULT) && !id.equals(activeId()) && !id.equals(serverSelection().id());
    }

    public static void delete(String id) throws IOException {
        if (!canDelete(id)) throw new IllegalArgumentException("Quest book is in use");
        Path trash = library().resolve("_trash");
        requireRegularPath(trash);
        Files.createDirectories(trash);
        Files.move(directory(id), trash.resolve(id + "-" + UUID.randomUUID()));
    }

    public static QuestRepository.Scan preview(String id) {
        if (!exists(id)) throw new IllegalArgumentException("Unknown quest book");
        return QuestRepository.scan(groups(id), false);
    }

    private static Selection serverSelection() {
        Path file = serverFile();
        try {
            if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) <= 4096) {
                Selection value = GSON.fromJson(Files.readString(file), Selection.class);
                if (value != null && exists(value.id())) return value;
            }
        } catch (IOException | RuntimeException failure) {
            XeroQuestJournal.LOGGER.warn("Could not read server quest book choice", failure);
        }
        return new Selection(DEFAULT, true);
    }

    public static void worldStarted(MinecraftServer server) {
        var choice = WorldChoice.get(server);
        var selected = choice.id.isEmpty() ? serverSelection() : new Selection(choice.id, choice.push);
        try {
            if (exists(selected.id()) && activate(selected)) return;
        } catch (RuntimeException failure) {
            XeroQuestJournal.LOGGER.error("Could not open world quest book {}", selected.id(), failure);
        }
        if (!activate(new Selection(DEFAULT, true)) && !activeId().equals(DEFAULT))
            throw new IllegalStateException("Could not load the default quest book");
    }

    public static boolean select(MinecraftServer server, String id, boolean serverScope, boolean push)
            throws IOException {
        if (!server.isSameThread() || !exists(id) || QuestGenerator.running()) return false;
        synchronized (QuestRepository.class) {
            var scan = preview(id);
            if (!scan.problems().isEmpty()) return false;
            var next = new Selection(id, push);
            var world = WorldChoice.get(server);
            if (serverScope) {
                Path file = serverFile();
                requireRegularPath(file);
                AtomicFiles.write(file, GSON.toJson(next), true);
            }
            world.id = serverScope ? "" : id;
            world.push = push;
            world.setDirty();
            apply(next, scan);
            return true;
        }
    }

    private static boolean activate(Selection selection) {
        synchronized (QuestRepository.class) {
            var scan = preview(selection.id());
            if (!scan.problems().isEmpty()) return false;
            apply(selection, scan);
            return true;
        }
    }

    private static void apply(Selection selection, QuestRepository.Scan scan) {
        active = selection;
        QuestRepository.apply(scan);
        AnecdoteStore.refresh();
    }

    public static String progressFile(String legacyFile) {
        String id = activeId();
        return id.equals(DEFAULT) ? legacyFile : legacyFile + "__" + id;
    }

    private static final class WorldChoice extends SavedData {
        private String id = "";
        private boolean push = true;

        private static WorldChoice get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(
                    new Factory<>(WorldChoice::new, WorldChoice::load), "xero_quest_book");
        }

        private static WorldChoice load(CompoundTag tag, HolderLookup.Provider registries) {
            var choice = new WorldChoice();
            if (tag.contains("book")) choice.id = tag.getString("book");
            if (tag.contains("push")) choice.push = tag.getBoolean("push");
            return choice;
        }

        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putString("book", id);
            tag.putBoolean("push", push);
            return tag;
        }
    }
}
