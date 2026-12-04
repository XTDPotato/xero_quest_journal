package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.io.QuestModPackage;
import xtdpotato.xero_quest_journal.core.network.QuestClientInbox;
import xtdpotato.xero_quest_journal.core.network.QuestModTransfer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static xtdpotato.xero_quest_journal.core.network.QuestModTransfer.*;

final class ClientModTransfer {
    enum Phase { OFFERED, DOWNLOADING, PAUSED, INSTALLING }

    private static final byte[] EMPTY = {};
    private static ClientPacketListener connection;
    private static boolean canPublish, queried;
    private static QuestModTransfer.Offer offer;
    private static UUID dismissed;
    private static Phase phase;
    private static Path file;
    private static int received;
    private static boolean waiting, started;
    private static long deadline;
    private static CompletableFuture<InstallResult> installation;
    private static Upload upload;
    private static Component publishStatus;

    private record InstallResult(String status) {}

    private static final class Upload {
        final UUID id = UUID.randomUUID();
        final InputStream source;
        final int size;
        int sent, accepted;
        long deadline = deadline();

        Upload(InputStream source, int size) {
            this.source = source;
            this.size = size;
        }
    }

    private ClientModTransfer() {}

    static Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.mod_transfer." + key, args);
    }

    static boolean canPublish() { return canPublish && supported(connection); }
    static QuestModTransfer.Offer offer() { return offer; }
    static boolean active() { return phase != null; }
    static boolean publishing() { return upload != null; }
    static Phase phase() { return phase; }
    static int received() { return received; }
    static Component publishStatus() { return publishStatus; }
    static int publishProgress() { return upload == null ? 0 : (int) (100L * upload.accepted / upload.size); }

    private static boolean supported(ClientPacketListener listener) {
        return listener != null && listener.hasChannel(Request.TYPE.id()) && listener.hasChannel(Event.TYPE.id());
    }

    static void publish(Path path, QuestModPackage.Inspection inspection, boolean update) {
        if (!canPublish() || upload != null) return;
        String name = path.getFileName().toString();
        try {
            if (!QuestModPackage.validName(name) || Files.size(path) != inspection.size()) {
                publishStatus = text("invalid");
                return;
            }
            upload = new Upload(Files.newInputStream(path), inspection.size());
            publishStatus = null;
            request(BEGIN, upload.id, upload.size, update, name, HexFormat.of().parseHex(inspection.sha256()));
        } catch (IOException failure) {
            publishStatus = text("storage");
        }
    }

    static void abortUpload() {
        if (upload == null) return;
        signal(ABORT, upload.id);
        finishUpload("cancelled");
    }

    static void withdraw() {
        if (canPublish() && offer != null) signal(WITHDRAW, offer.id());
    }

    static void start() {
        if (phase != Phase.OFFERED || offer == null) return;
        phase = Phase.DOWNLOADING;
        waiting = true;
        received = 0;
        deadline = deadline();
        signal(START, offer.id());
        try {
            var root = Minecraft.getInstance().gameDirectory.toPath().toRealPath();
            file = Files.createTempFile(QuestModPackage.directory(root.resolve("xero_quest_mod_downloads")), ".transfer-", ".part");
        } catch (IOException failure) {
            fail("storage", failure);
        }
    }

    static void togglePause() {
        if (phase == Phase.DOWNLOADING) {
            phase = Phase.PAUSED;
            signal(PAUSE, offer.id());
        } else if (phase == Phase.PAUSED) {
            phase = Phase.DOWNLOADING;
            deadline = deadline();
            signal(RESUME, offer.id());
            fetch();
        }
    }

    static void cancel() {
        if (!active() || phase == Phase.INSTALLING) return;
        if (phase != Phase.OFFERED) signal(CANCEL, offer.id());
        dismissed = offer.id();
        resetDownload();
        FfmpegDownloadOverlay.showNotice(text("cancelled"));
    }

    static void tick(Minecraft game) {
        var current = game.player == null ? null : game.getConnection();
        if (connection != current) {
            connection = current;
            queried = canPublish = false;
            offer = null;
            dismissed = null;
            resetDownload();
            finishUpload(null);
        }
        if (!supported(connection)) {
            while (QuestClientInbox.takeModTransfer() != null) { }
            return;
        }
        if (!queried) {
            queried = true;
            signal(CAPABILITY, NONE);
        }
        Event message;
        while ((message = QuestClientInbox.takeModTransfer()) != null) handle(message, game);
        if (upload != null && System.nanoTime() >= upload.deadline) {
            signal(ABORT, upload.id);
            finishUpload("timeout");
        }
        if (phase == Phase.INSTALLING && installation != null && installation.isDone()) {
            var result = installation.join();
            signal(result.status.equals("installed") ? COMPLETE : FAILED, offer.id());
            dismissed = offer.id();
            resetDownload();
            FfmpegDownloadOverlay.showNotice(text(result.status));
        } else if (phase == Phase.DOWNLOADING && waiting && System.nanoTime() >= deadline) {
            fail("timeout", null);
        }
    }

    private static void handle(Event message, Minecraft game) {
        if (message.op() == CAPABILITY) {
            canPublish = message.offset() == 1;
            return;
        }
        if (message.op() == OFFER) {
            var next = message.offer();
            if (!QuestModPackage.validName(next.name()) || next.file().size() <= 0
                    || next.file().size() > QuestModPackage.MAX_BYTES || !next.file().sha256().matches("[a-f0-9]{64}")) return;
            if (offer != null && next.id().equals(offer.id())) return;
            resetDownload();
            offer = next;
            if (!next.id().equals(dismissed)) {
                phase = Phase.OFFERED;
                FfmpegDownloadOverlay.showNotice(text("available", next.name(), next.publisher()));
            }
            return;
        }
        if (upload != null && message.id().equals(upload.id)) {
            if (message.op() == PUBLISHED) finishUpload("published");
            else if (message.op() == ERROR) finishUpload(errorKey(message.text()));
            else if (message.op() == UPLOAD && message.offset() == upload.sent) sendChunk();
            return;
        }
        if (offer == null || !offer.id().equals(message.id())) return;
        switch (message.op()) {
            case REMOVED -> {
                if (active()) FfmpegDownloadOverlay.showNotice(text("withdrawn"));
                resetDownload();
                offer = null;
            }
            case START -> {
                started = true;
                waiting = false;
                fetch();
            }
            case FETCH -> receive(message, game);
            case ERROR -> { if (active()) fail(errorKey(message.text()), null); }
            default -> { }
        }
    }

    private static void sendChunk() {
        upload.deadline = deadline();
        upload.accepted = upload.sent;
        if (upload.sent == upload.size) return;
        try {
            byte[] data = upload.source.readNBytes(Math.min(UPLOAD_CHUNK, upload.size - upload.sent));
            if (data.length == 0) throw new IOException("Upload file changed");
            int offset = upload.sent;
            upload.sent += data.length;
            request(UPLOAD, upload.id, offset, false, "", data);
        } catch (IOException failure) {
            signal(ABORT, upload.id);
            finishUpload("storage");
        }
    }

    private static void fetch() {
        if (phase != Phase.DOWNLOADING || !started || waiting) return;
        waiting = true;
        deadline = deadline();
        request(FETCH, offer.id(), received, false, "", EMPTY);
    }

    private static void receive(Event message, Minecraft game) {
        if ((phase != Phase.DOWNLOADING && phase != Phase.PAUSED) || !waiting || !started) return;
        waiting = false;
        if (message.offset() != received || message.data().length == 0
                || message.data().length > offer.file().size() - received) {
            fail("invalid", null);
            return;
        }
        try {
            Files.write(file, message.data(), StandardOpenOption.APPEND);
        } catch (IOException failure) {
            fail("storage", failure);
            return;
        }
        received += message.data().length;
        if (received == offer.file().size()) {
            phase = Phase.INSTALLING;
            var downloaded = file;
            var selected = offer;
            var gameDir = game.gameDirectory.toPath();
            file = null;
            installation = CompletableFuture.supplyAsync(() -> install(gameDir, downloaded, selected));
        } else {
            fetch();
        }
    }

    private static InstallResult install(Path gameDir, Path downloaded, QuestModTransfer.Offer selected) {
        boolean keep = false;
        try {
            if (!QuestModPackage.inspect(downloaded).equals(selected.file())) return new InstallResult("invalid");
            try {
                QuestModPackage.install(gameDir, downloaded, selected.name(), selected.file(), selected.update());
                return new InstallResult("installed");
            } catch (QuestModPackage.ReplaceFailed locked) {
                var retained = downloaded.resolveSibling(selected.id() + "-" + selected.name());
                Files.move(downloaded, retained, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                keep = true;
                XeroQuestJournal.LOGGER.info("Retained verified Mod update at {}", retained, locked);
                return new InstallResult("locked");
            }
        } catch (IOException | RuntimeException failure) {
            XeroQuestJournal.LOGGER.warn("Could not install distributed Mod {}", selected.name(), failure);
            return new InstallResult(failure instanceof QuestModPackage.InstallConflict ? "conflict" : "storage");
        } finally {
            if (!keep) delete(downloaded);
        }
    }

    private static void fail(String status, IOException cause) {
        if (offer != null) {
            signal(FAILED, offer.id());
            dismissed = offer.id();
        }
        if (cause != null) XeroQuestJournal.LOGGER.warn("Could not download distributed Mod", cause);
        resetDownload();
        FfmpegDownloadOverlay.showNotice(text(status));
    }

    private static void resetDownload() {
        phase = null;
        waiting = started = false;
        received = 0;
        installation = null;
        delete(file);
        file = null;
    }

    private static void finishUpload(String key) {
        if (upload != null) {
            try { upload.source.close(); }
            catch (IOException failure) { XeroQuestJournal.LOGGER.warn("Could not close Mod upload", failure); }
        }
        upload = null;
        publishStatus = key == null ? null : text(key);
    }

    private static void delete(Path path) {
        if (path == null) return;
        try { Files.deleteIfExists(path); }
        catch (IOException failure) { XeroQuestJournal.LOGGER.warn("Could not remove Mod download {}", path, failure); }
    }

    private static String errorKey(String key) {
        return switch (key) {
            case "busy", "invalid", "permission", "storage", "timeout", "unavailable" -> key;
            default -> "storage";
        };
    }

    private static long deadline() { return System.nanoTime() + 40_000_000_000L; }
    private static void signal(int op, UUID id) { request(op, id, 0, false, "", EMPTY); }

    private static void request(int op, UUID id, int offset, boolean update, String text, byte[] bytes) {
        if (supported(connection)) PacketDistributor.sendToServer(new Request(op, id, offset, update, text, bytes));
    }
}
