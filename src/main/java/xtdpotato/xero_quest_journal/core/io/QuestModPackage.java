package xtdpotato.xero_quest_journal.core.io;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import com.google.gson.JsonParser;
import xtdpotato.xero_quest_journal.platform.PlatformServices;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipFile;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

public final class QuestModPackage {
    public static final int MAX_BYTES = 64 * 1024 * 1024;
    private static final int MAX_METADATA = 64 * 1024;
    private static final Set<String> RESERVED = Set.of("minecraft", "neoforge", "forge", "fabricloader", "java");

    public record Metadata(List<String> ids, String version) {}
    public record Inspection(Metadata metadata, String sha256, int size) {}
    public static final class InstallConflict extends IOException {
        InstallConflict(String message) { super(message); }
    }
    public static final class ReplaceFailed extends IOException {
        ReplaceFailed(IOException cause) { super(cause); }
    }

    private QuestModPackage() {}

    public static boolean validName(String name) {
        return name != null && name.matches("[\\p{L}\\p{N}_][\\p{L}\\p{N}_.+() -]{0,95}\\.jar")
                && !name.matches("(?i)(con|aux|nul|prn|com[0-9]|lpt[0-9])\\..*");
    }

    public static Inspection inspect(Path jar) throws IOException {
        if (!Files.isRegularFile(jar, NOFOLLOW_LINKS)) throw new IOException("Not a regular JAR");
        long size = Files.size(jar);
        if (size <= 0 || size > MAX_BYTES) throw new IOException("JAR size outside limit");
        return new Inspection(metadata(jar), sha256(jar), (int) size);
    }

    private static Metadata metadata(Path jar) throws IOException {
        try (var zip = new ZipFile(jar.toFile())) {
            boolean fabric = PlatformServices.isModLoaded("fabricloader");
            boolean forge = !fabric && !PlatformServices.isModLoaded("neoforge") && PlatformServices.isModLoaded("forge");
            String descriptor = fabric ? "fabric.mod.json" : forge ? "META-INF/mods.toml" : "META-INF/neoforge.mods.toml";
            var entry = zip.getEntry(descriptor);
            if (entry == null || entry.isDirectory() || entry.getSize() > MAX_METADATA)
                throw new IOException("Mod descriptor missing or too large: " + descriptor);
            byte[] data;
            try (var input = zip.getInputStream(entry)) {
                data = input.readNBytes(MAX_METADATA + 1);
            }
            if (data.length > MAX_METADATA) throw new IOException("Mod descriptor too large");
            if (fabric) {
                var config = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
                var idField = config.getAsJsonPrimitive("id");
                var versionField = config.getAsJsonPrimitive("version");
                if (idField == null || !idField.isString() || versionField == null || !versionField.isString())
                    throw new IOException("Missing Fabric Mod ID or version");
                String id = idField.getAsString();
                if (!id.matches("[a-z][a-z0-9_-]{1,63}") || RESERVED.contains(id))
                    throw new IOException("Invalid Fabric Mod ID");
                String version = versionField.getAsString();
                return new Metadata(List.of(id), version.matches("[\\p{L}\\p{N}_.+ -]{1,48}") ? version : "");
            }
            var config = new TomlParser().parse(new InputStreamReader(new ByteArrayInputStream(data), StandardCharsets.UTF_8));
            Object loader = config.get("modLoader");
            Object mods = config.get("mods");
            if (!(loader instanceof String name) || !Set.of("javafml", "lowcodefml").contains(name)
                    || !(mods instanceof List<?> list) || list.isEmpty() || list.size() > 16)
                throw new IOException("Unsupported NeoForge mod descriptor");
            var ids = new TreeSet<String>();
            var versions = new TreeSet<String>();
            for (Object item : list) {
                if (!(item instanceof UnmodifiableConfig mod) || !(mod.get("modId") instanceof String id)
                        || !id.matches("[a-z][a-z0-9_]{1,63}") || RESERVED.contains(id) || !ids.add(id))
                    throw new IOException("Invalid Mod ID");
                Object value = mod.get("version");
                if (value instanceof String version && version.equals("${file.jarVersion}")) {
                    var manifest = zip.getEntry("META-INF/MANIFEST.MF");
                    if (manifest != null && manifest.getSize() >= 0 && manifest.getSize() <= MAX_METADATA) {
                        try (var input = zip.getInputStream(manifest)) {
                            byte[] bytes = input.readNBytes(MAX_METADATA + 1);
                            if (bytes.length <= MAX_METADATA)
                                value = new java.util.jar.Manifest(new ByteArrayInputStream(bytes))
                                        .getMainAttributes().getValue("Implementation-Version");
                        }
                    }
                }
                if (value instanceof String version && version.matches("[\\p{L}\\p{N}_.+ -]{1,48}"))
                    versions.add(version);
            }
            String version = versions.size() == 1 ? versions.first() : "";
            return new Metadata(List.copyOf(ids), version);
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid mod descriptor", invalid);
        }
    }

    public static String sha256(Path path) throws IOException {
        try (var input = Files.newInputStream(path, NOFOLLOW_LINKS)) {
            var digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[32 * 1024];
            int count;
            long total = 0;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > MAX_BYTES) throw new IOException("JAR size outside limit");
                digest.update(buffer, 0, count);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    public static synchronized Path install(Path gameDir, Path jar, String filename, Inspection expected, boolean update) throws IOException {
        if (!validName(filename) || !expected.equals(inspect(jar))) throw new IOException("JAR verification failed");
        Path root = gameDir.toRealPath();
        Path mods = directory(root.resolve("mods"));
        var matches = new ArrayList<Path>();
        try (var files = Files.newDirectoryStream(mods, path -> path.getFileName().toString()
                .toLowerCase(Locale.ROOT).endsWith(".jar"))) {
            for (Path path : files) {
                if (!Files.isRegularFile(path, NOFOLLOW_LINKS)) continue;
                Metadata installed;
                try {
                    installed = metadata(path);
                } catch (IOException unreadable) {
                    continue;
                }
                if (!java.util.Collections.disjoint(installed.ids(), expected.metadata().ids())) {
                    if (!installed.ids().equals(expected.metadata().ids())) throw new InstallConflict("Mod ID set conflicts");
                    matches.add(path);
                }
            }
        }
        if (matches.size() > 1 || !matches.isEmpty() && !update) throw new InstallConflict("Existing Mod ID");
        Path target = matches.isEmpty() ? mods.resolve(filename) : matches.getFirst();
        if (matches.isEmpty() && Files.exists(target, NOFOLLOW_LINKS)) throw new InstallConflict("JAR filename already in use");
        if (!matches.isEmpty()) {
            if (Files.size(target) == expected.size() && sha256(target).equals(expected.sha256())) return target;
            Path backups = directory(root.resolve("xero_quest_mod_backups"));
            Path backup = Files.createTempFile(backups, target.getFileName().toString() + "-", ".bak");
            try {
                Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING, NOFOLLOW_LINKS);
            } catch (IOException failure) {
                Files.deleteIfExists(backup);
                throw failure;
            }
        }
        Path pending = Files.createTempFile(mods, ".xero_mod_", ".part");
        try {
            Files.copy(jar, pending, StandardCopyOption.REPLACE_EXISTING);
            if (!expected.sha256().equals(sha256(pending))) throw new IOException("Staged JAR changed");
            if (matches.isEmpty()) Files.move(pending, target);
            else {
                try {
                    Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException unavailable) {
                    throw new ReplaceFailed(unavailable);
                }
            }
        } finally {
            Files.deleteIfExists(pending);
        }
        return target;
    }

    public static Path directory(Path directory) throws IOException {
        if (!Files.exists(directory, NOFOLLOW_LINKS)) Files.createDirectory(directory);
        if (!Files.isDirectory(directory, NOFOLLOW_LINKS) || !directory.toRealPath().equals(directory))
            throw new IOException("Unsafe Mod directory");
        return directory;
    }
}
