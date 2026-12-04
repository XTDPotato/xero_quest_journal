package xtdpotato.xero_quest_journal.client.media;

import xtdpotato.xero_quest_journal.platform.PlatformServices;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.net.URI;
import java.net.HttpURLConnection;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.ZipFile;

public final class FfmpegInstallation {
    public static final URI OFFICIAL_PAGE = URI.create("https://ffmpeg.org/download.html");
    private static final long MAX_DOWNLOAD = 300L * 1024 * 1024;
    private static final long MAX_EXECUTABLE = 220L * 1024 * 1024;
    private static final Set<String> DOWNLOAD_HOSTS = Set.of("www.gyan.dev", "github.com",
            "release-assets.githubusercontent.com", "objects.githubusercontent.com");
    private static final Pattern BYTE_RANGE = Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)");

    private FfmpegInstallation() {}

    public static Path defaultFolder() {
        return PlatformServices.gameDir().resolve("ffmpeg").toAbsolutePath().normalize();
    }

    public static Path find() {
        Path settings = defaultFolder().resolve("directory.txt");
        try {
            if (Files.isRegularFile(settings) && Files.size(settings) < 8192) {
                var selected = findIn(Path.of(Files.readString(settings).strip()));
                if (selected != null) return selected;
            }
        } catch (IOException | IllegalArgumentException ignored) {
            // A deleted or invalid folder falls back to the game folder.
        }
        return findIn(defaultFolder());
    }

    private static Path findIn(Path root) {
        String os = os();
        String platform = os.contains("win") ? "windows" : os.contains("mac") ? "macos" : "linux";
        String arch = "aarch64".equals(cpu()) || "arm64".equals(cpu()) ? "arm64" : "x86_64";
        String name = platform.equals("windows") ? "ffmpeg.exe" : "ffmpeg";
        for (String directory : List.of("", "bin", platform + "-" + arch + "/bin",
                platform + "-" + arch, platform + "/bin", platform)) {
            Path file = root.resolve(directory).resolve(name).toAbsolutePath().normalize();
            if (Files.isRegularFile(file) && Files.isExecutable(file)) return file;
        }
        return null;
    }

    public static void select(Path folder) throws IOException {
        Path root = folder.toAbsolutePath().normalize();
        if (findIn(root) == null) throw new IOException("FFmpeg executable not found");
        Files.createDirectories(defaultFolder());
        Files.writeString(defaultFolder().resolve("directory.txt"), root.toString());
    }

    public static boolean canDownload() {
        return os().startsWith("windows") && List.of("amd64", "x86_64").contains(cpu());
    }

    public enum Source {
        RECOMMENDED("https://www.gyan.dev/ffmpeg/builds/ffmpeg-release-essentials.zip"),
        MIRROR("https://github.com/BtbN/FFmpeg-Builds/releases/download/latest/ffmpeg-master-latest-win64-gpl.zip");

        private final URI uri;
        Source(String url) { uri = URI.create(url); }
        public URI uri() { return uri; }
    }

    public static URI customSource(String url) {
        URI uri = URI.create(url.strip());
        if (!validUri(uri)) throw new IllegalArgumentException("Expected an HTTPS download link");
        return uri;
    }

    private static boolean validUri(URI uri) {
        return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                && uri.getUserInfo() == null && uri.getFragment() == null;
    }

    static void download(URI source, boolean custom, FfmpegDownload task) throws IOException, InterruptedException {
        if (!canDownload()) throw new IOException("Automatic download requires Windows x64");
        Path folder = defaultFolder();
        Files.createDirectories(folder);
        Path archive = Files.createTempFile(folder, "download-", ".zip");
        try {
            downloadArchive(source, custom, archive, task);
            Path executable = Files.createTempFile(folder, "install-", ".tmp");
            try {
                extract(archive, executable, task);
                task.install(executable, folder.resolve("ffmpeg.exe"));
            } finally {
                Files.deleteIfExists(executable);
            }
        } finally {
            Files.deleteIfExists(archive);
        }
    }

    private static void extract(Path archive, Path executable, FfmpegDownload task) throws IOException {
        try (var zip = new ZipFile(archive.toFile())) {
            var entry = zip.stream().filter(item -> !item.isDirectory() && item.getName()
                    .toLowerCase(Locale.ROOT).matches("(?:[^/]+/)*(?:bin/)?ffmpeg\\.exe"))
                    .findFirst().orElseThrow(() -> new IOException("FFmpeg executable not found in archive"));
            if (entry.getSize() <= 2 || entry.getSize() > MAX_EXECUTABLE)
                throw new IOException("Invalid FFmpeg executable size");
            try (var input = zip.getInputStream(entry); var output = Files.newOutputStream(executable)) {
                byte[] header = input.readNBytes(2);
                if (header.length != 2 || header[0] != 'M' || header[1] != 'Z')
                    throw new IOException("Invalid executable header");
                CRC32 checksum = new CRC32();
                checksum.update(header);
                output.write(header);
                byte[] buffer = new byte[65536];
                long copied = 2;
                for (int read; (read = input.read(buffer)) != -1; ) {
                    task.checkCancelled();
                    copied += read;
                    if (copied > entry.getSize()) throw new IOException("Invalid FFmpeg executable size");
                    checksum.update(buffer, 0, read);
                    output.write(buffer, 0, read);
                }
                if (copied != entry.getSize() || checksum.getValue() != entry.getCrc())
                    throw new IOException("Incomplete FFmpeg executable");
            }
        }
    }

    private static void downloadArchive(URI source, boolean custom, Path archive, FfmpegDownload task)
            throws IOException, InterruptedException {
        var transfer = new Transfer();
        while (true) {
            int revision = task.awaitResume();
            try {
                if (!transfer.complete) transferArchive(source, custom, archive, task, revision, transfer);
                task.beginInstall(revision, Files.size(archive));
                return;
            } catch (FfmpegDownload.PausedTransfer paused) {
                // Close the response while paused, then resume the same representation when supported.
            } catch (IOException error) {
                try {
                    task.checkpoint(revision);
                } catch (FfmpegDownload.PausedTransfer paused) {
                    continue;
                }
                throw error;
            }
        }
    }

    private static final class Transfer {
        String validator;
        URI endpoint;
        long total = -1;
        boolean complete;
    }

    private static void transferArchive(URI uri, boolean custom, Path archive, FfmpegDownload task,
                                        int revision, Transfer transfer) throws IOException {
        long size = Files.size(archive);
        for (int redirects = 0; redirects < 6; redirects++) {
            task.checkpoint(revision);
            if (!validUri(uri) || !custom && !DOWNLOAD_HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT)))
                throw new IOException("Unexpected FFmpeg download host");
            HttpURLConnection request = (HttpURLConnection) uri.toURL().openConnection();
            request.setInstanceFollowRedirects(false);
            request.setConnectTimeout(10000);
            request.setReadTimeout(15000);
            request.setRequestProperty("Accept-Encoding", "identity");
            request.setRequestProperty("Connection", "close");
            request.setRequestProperty("User-Agent", "XeroQuestJournal");
            boolean rangeRequested = size > 0 && transfer.validator != null && uri.equals(transfer.endpoint);
            if (rangeRequested) {
                request.setRequestProperty("Range", "bytes=" + size + "-");
                request.setRequestProperty("If-Range", transfer.validator);
            }
            try {
                int status = request.getResponseCode();
                task.checkpoint(revision);
                if (status >= 300 && status < 400 && request.getHeaderField("Location") != null) {
                    uri = uri.resolve(request.getHeaderField("Location"));
                    continue;
                }
                receive(request, uri, status, rangeRequested, size, archive, task, revision, transfer);
                return;
            } finally {
                request.disconnect();
            }
        }
        throw new IOException("Too many FFmpeg download redirects");
    }

    private static void receive(HttpURLConnection request, URI endpoint, int status, boolean rangeRequested,
                                long previousSize, Path archive, FfmpegDownload task, int revision, Transfer transfer)
            throws IOException {
        boolean append = status == 206 && rangeRequested;
        long total = request.getContentLengthLong();
        long received = 0;
        if (append) {
            String value = request.getHeaderField("Content-Range");
            var range = BYTE_RANGE.matcher(value == null ? "" : value);
            if (!range.matches()) throw new IOException("Invalid FFmpeg resume range");
            long expected = parseSize(range.group(3));
            if (parseSize(range.group(1)) != previousSize || parseSize(range.group(2)) != expected - 1
                    || expected <= previousSize || transfer.total >= 0 && transfer.total != expected
                    || total >= 0 && total != expected - previousSize)
                throw new IOException("Invalid FFmpeg resume range");
            total = expected;
            received = previousSize;
        } else if (status != 200) {
            throw new IOException("FFmpeg download failed: HTTP " + status);
        }
        if (total == 0 || total > MAX_DOWNLOAD) throw new IOException("Invalid FFmpeg download size");
        try (var input = request.getInputStream(); var output = Files.newOutputStream(archive,
                StandardOpenOption.WRITE, append ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING)) {
            transfer.endpoint = endpoint;
            transfer.total = total;
            String etag = request.getHeaderField("ETag");
            if (!append) transfer.validator = etag != null && etag.startsWith("\"") ? etag : null;
            task.update(revision, received, total);
            byte[] buffer = new byte[65536];
            while (true) {
                task.checkpoint(revision);
                int read = input.read(buffer);
                if (read == -1) break;
                task.checkpoint(revision);
                received += read;
                if (received > MAX_DOWNLOAD || total >= 0 && received > total)
                    throw new IOException("FFmpeg download exceeds size limit");
                output.write(buffer, 0, read);
                if (received == total) break;
                task.update(revision, received, total);
            }
        }
        if (received == 0 || total >= 0 && received != total)
            throw new IOException("Incomplete FFmpeg download");
        transfer.complete = true;
    }

    private static long parseSize(String value) throws IOException {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            throw new IOException("Invalid FFmpeg resume range", invalid);
        }
    }

    private static String os() { return System.getProperty("os.name").toLowerCase(Locale.ROOT); }
    private static String cpu() { return System.getProperty("os.arch").toLowerCase(Locale.ROOT); }
}
