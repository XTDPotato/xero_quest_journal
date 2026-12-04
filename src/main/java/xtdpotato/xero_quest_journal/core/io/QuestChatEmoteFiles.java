package xtdpotato.xero_quest_journal.core.io;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

public final class QuestChatEmoteFiles {
    public static final int SIDE = 64, MAX_BYTES = 20 * 1024;
    private static final Pattern HASH = Pattern.compile("[a-f0-9]{64}");
    private static final Pattern TOKEN = Pattern.compile("\\[xqc:([a-f0-9]{64})]");

    private QuestChatEmoteFiles() {}

    public static boolean validId(String id) { return HASH.matcher(id).matches(); }

    public static List<String> references(String text) {
        return TOKEN.matcher(text).results().map(match -> match.group(1)).distinct().toList();
    }

    public static String id(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static boolean png(byte[] data, int maxSide, long maxPixels) {
        if (data.length < 33) return false;
        var header = ByteBuffer.wrap(data);
        if (header.getLong() != 0x89504E470D0A1A0AL || header.getInt() != 13 || header.getInt() != 0x49484452)
            return false;
        int width = header.getInt(), height = header.getInt();
        return width > 0 && width <= maxSide && height > 0 && height <= maxSide && (long) width * height <= maxPixels;
    }

    public static boolean validData(String id, byte[] data) {
        return data.length <= MAX_BYTES && png(data, SIDE, SIDE * SIDE) && id(data).equals(id);
    }

    public static byte[] read(Path directory, String id) throws IOException {
        if (!validId(id)) return new byte[0];
        Path file = directory.resolve(id + ".png");
        if (!Files.isRegularFile(file) || Files.size(file) > MAX_BYTES) return new byte[0];
        try (var source = Files.newInputStream(file)) {
            byte[] data = source.readNBytes(MAX_BYTES + 1);
            return validData(id, data) ? data : new byte[0];
        }
    }

    public static void write(Path directory, String id, byte[] data) throws IOException {
        if (!validData(id, data)) throw new IOException("Invalid emote PNG");
        Files.createDirectories(directory);
        Path temp = Files.createTempFile(directory, ".emote-", ".tmp");
        try {
            Files.write(temp, data);
            try {
                Files.move(temp, directory.resolve(id + ".png"), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(temp, directory.resolve(id + ".png"), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
