package xtdpotato.xero_quest_journal.core.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.io.QuestModPackage;
import xtdpotato.xero_quest_journal.core.io.QuestModPackage.Inspection;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class QuestModTransfer {
    public static final int UPLOAD_CHUNK = 24 * 1024, DOWNLOAD_CHUNK = 192 * 1024;
    public static final int CAPABILITY = 0, BEGIN = 1, UPLOAD = 2, ABORT = 3, OFFER = 4,
            START = 5, FETCH = 6, PAUSE = 7, RESUME = 8, CANCEL = 9, COMPLETE = 10,
            FAILED = 11, ERROR = 13, PUBLISHED = 14, WITHDRAW = 15, REMOVED = 16;
    public static final UUID NONE = new UUID(0, 0);
    private static final byte[] EMPTY = {};
    private static final long IDLE = 45_000, OFFER_LIFETIME = 24 * 60 * 60 * 1000;
    private static final Map<MinecraftServer, Session> SESSIONS = new HashMap<>();

    private QuestModTransfer() {}

    public record Offer(UUID id, String name, Inspection file, boolean update, String publisher) {}

    private static final class Upload {
        final UUID id;
        final UUID owner;
        final String name;
        final int size;
        final boolean update;
        final String digest;
        final Path path;
        int offset;
        long touched;
        CompletableFuture<Inspection> verification;

        Upload(Request request, ServerPlayer player) throws IOException {
            id = request.id;
            owner = player.getUUID();
            name = request.text;
            size = request.offset;
            update = request.flag;
            digest = java.util.HexFormat.of().formatHex(request.data);
            path = Files.createTempFile("xero-mod-upload-", ".part");
            touched = System.currentTimeMillis();
        }
    }

    private static final class Transfer {
        final UUID line = UUID.randomUUID();
        final String name;
        final long started = System.currentTimeMillis();
        long touched = started, lastReport;
        int offset, state = START;

        Transfer(ServerPlayer player) { name = player.getGameProfile().getName(); }
    }

    private static final class Session {
        Upload upload;
        Offer offer;
        Path file;
        long expires;
        final Map<UUID, Transfer> transfers = new HashMap<>();
        final Map<UUID, long[]> limits = new HashMap<>();

        boolean admit(ServerPlayer player, int op, long now) {
            long[] rate = limits.computeIfAbsent(player.getUUID(), ignored -> new long[3]);
            if (now - rate[0] >= 1000) {
                rate[0] = now;
                rate[1] = rate[2] = 0;
            }
            return op == FETCH || op == UPLOAD ? ++rate[1] <= 160 : ++rate[2] <= 18;
        }
    }

    static void register(PayloadRegistrar registrar) {
        var optional = registrar.optional();
        optional.playToServer(Request.TYPE, Request.CODEC, QuestModTransfer::handle);
        optional.playToClient(Event.TYPE, Event.CODEC, (event, context) -> QuestClientInbox.accept(event));
    }

    private static boolean allowed(ServerPlayer player) {
        return player.server.isSingleplayer() ? player.server.isSingleplayerOwner(player.getGameProfile())
                : player.hasPermissions(4);
    }

    public static void joined(ServerPlayer player) {
        send(player, new Event(CAPABILITY, NONE, allowed(player) ? 1 : 0, "", null, EMPTY));
        var session = SESSIONS.get(player.server);
        if (session != null && session.offer != null)
            announce(player, session.offer);
    }

    private static void handle(Request request, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !GuideNoteNetwork.hasChannel(player, Event.TYPE)) return;
        var session = SESSIONS.computeIfAbsent(player.server, ignored -> new Session());
        if (!session.admit(player, request.op, System.currentTimeMillis())) return;
        try {
            switch (request.op) {
                case CAPABILITY -> joined(player);
                case BEGIN, UPLOAD, ABORT, WITHDRAW -> {
                    if (allowed(player)) manage(player, session, request);
                    else error(player, request.id, "permission");
                }
                case START, FETCH, PAUSE, RESUME, CANCEL, COMPLETE, FAILED -> download(player, session, request);
                default -> { }
            }
        } catch (IOException failure) {
            XeroQuestJournal.LOGGER.warn("Mod transfer {} failed", request.id, failure);
            if (session.upload != null && session.upload.id.equals(request.id)
                    && session.upload.owner.equals(player.getUUID())) clearUpload(session);
            if (session.offer != null && session.offer.id.equals(request.id)) {
                var transfer = session.transfers.remove(player.getUUID());
                if (transfer != null) report(player.server, session.offer, player.getUUID(), transfer, FAILED, true);
            }
            error(player, request.id, "storage");
        }
    }

    private static void manage(ServerPlayer player, Session session, Request request) throws IOException {
        if (request.op == WITHDRAW) {
            if (session.offer != null && session.offer.id.equals(request.id)) withdraw(player.server, session);
            return;
        }
        if (request.op == BEGIN) {
            if (request.id.equals(NONE) || !QuestModPackage.validName(request.text)
                    || request.offset <= 0 || request.offset > QuestModPackage.MAX_BYTES || request.data.length != 32) {
                error(player, request.id, "invalid");
            } else if (session.upload != null || session.offer != null && !session.transfers.isEmpty()) {
                error(player, request.id, "busy");
            } else {
                session.upload = new Upload(request, player);
                signal(player, UPLOAD, request.id, 0, "");
            }
            return;
        }
        var upload = session.upload;
        if (upload == null || !upload.id.equals(request.id) || !upload.owner.equals(player.getUUID())) {
            error(player, request.id, "unavailable");
            return;
        }
        if (request.op == ABORT) {
            clearUpload(session);
            return;
        }
        int remaining = upload.size - upload.offset;
        if (upload.verification != null || request.offset != upload.offset || request.data.length == 0
                || request.data.length > remaining) {
            clearUpload(session);
            error(player, request.id, "invalid");
            return;
        }
        Files.write(upload.path, request.data, StandardOpenOption.APPEND);
        upload.offset += request.data.length;
        upload.touched = System.currentTimeMillis();
        signal(player, UPLOAD, request.id, upload.offset, "");
        if (upload.offset == upload.size) {
            upload.verification = CompletableFuture.supplyAsync(() -> {
                try { return QuestModPackage.inspect(upload.path); }
                catch (IOException invalid) { return null; }
            });
        }
    }

    private static void download(ServerPlayer player, Session session, Request request) throws IOException {
        var offer = session.offer;
        if (offer == null || !offer.id.equals(request.id)) {
            error(player, request.id, "unavailable");
            return;
        }
        UUID user = player.getUUID();
        var transfer = session.transfers.get(user);
        if (request.op == START && transfer == null) {
            transfer = new Transfer(player);
            session.transfers.put(user, transfer);
            report(player.server, offer, user, transfer, START, false);
            signal(player, START, offer.id, 0, "");
            return;
        }
        if (transfer == null) return;
        transfer.touched = System.currentTimeMillis();
        switch (request.op) {
            case FETCH -> {
                if (transfer.state == PAUSE || request.offset != transfer.offset || transfer.offset >= offer.file.size()) return;
                byte[] data = new byte[Math.min(DOWNLOAD_CHUNK, offer.file.size() - transfer.offset)];
                try (var file = new RandomAccessFile(session.file.toFile(), "r")) {
                    file.seek(transfer.offset);
                    file.readFully(data);
                }
                send(player, new Event(FETCH, offer.id, transfer.offset, "", null, data));
                transfer.offset += data.length;
                if (transfer.touched - transfer.lastReport >= 750 || transfer.offset == offer.file.size())
                    report(player.server, offer, user, transfer, FETCH, false);
            }
            case PAUSE, RESUME -> {
                if (transfer.state == request.op) return;
                transfer.state = request.op;
                report(player.server, offer, user, transfer, request.op, false);
            }
            case CANCEL, FAILED, COMPLETE -> {
                if (request.op == COMPLETE && transfer.offset != offer.file.size()) return;
                session.transfers.remove(user);
                report(player.server, offer, user, transfer, request.op, true);
            }
            default -> { }
        }
    }

    public static void tick(MinecraftServer server) {
        var session = SESSIONS.get(server);
        if (session == null || server.getTickCount() % 4 != 0) return;
        long now = System.currentTimeMillis();
        var upload = session.upload;
        if (upload != null) {
            var owner = server.getPlayerList().getPlayer(upload.owner);
            if (upload.verification != null && upload.verification.isDone()) {
                Inspection verified = upload.verification.getNow(null);
                if (owner == null || !allowed(owner) || verified == null || verified.size() != upload.size
                        || !verified.sha256().equals(upload.digest)) {
                    if (owner != null) error(owner, upload.id, "invalid");
                    clearUpload(session);
                } else if (!session.transfers.isEmpty()) {
                    error(owner, upload.id, "busy");
                    clearUpload(session);
                } else {
                    withdraw(server, session);
                    session.file = upload.path;
                    session.offer = new Offer(upload.id, upload.name, verified, upload.update, owner.getGameProfile().getName());
                    session.expires = now + OFFER_LIFETIME;
                    session.upload = null;
                    signal(owner, PUBLISHED, upload.id, verified.size(), "");
                    for (var player : server.getPlayerList().getPlayers()) announce(player, session.offer);
                }
            } else if (now - upload.touched > IDLE) {
                if (owner != null) error(owner, upload.id, "timeout");
                clearUpload(session);
            }
        }
        if (session.offer == null) return;
        if (now > session.expires) {
            withdraw(server, session);
            return;
        }
        session.transfers.entrySet().removeIf(entry -> {
            var transfer = entry.getValue();
            if (transfer.state == PAUSE || now - transfer.touched <= IDLE) return false;
            var player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) error(player, session.offer.id, "timeout");
            report(server, session.offer, entry.getKey(), transfer, FAILED, true);
            return true;
        });
    }

    public static void left(ServerPlayer player) {
        var session = SESSIONS.get(player.server);
        if (session == null) return;
        var transfer = session.transfers.remove(player.getUUID());
        if (transfer != null) report(player.server, session.offer, player.getUUID(), transfer, FAILED, true);
        session.limits.remove(player.getUUID());
        if (session.upload != null && session.upload.owner.equals(player.getUUID())) clearUpload(session);
    }

    public static void stopped(MinecraftServer server) {
        var session = SESSIONS.remove(server);
        if (session == null) return;
        clearUpload(session);
        delete(session.file);
    }

    private static void withdraw(MinecraftServer server, Session session) {
        if (session.offer == null) return;
        session.transfers.forEach((id, transfer) -> report(server, session.offer, id, transfer, CANCEL, true));
        session.transfers.clear();
        for (var player : server.getPlayerList().getPlayers())
            signal(player, REMOVED, session.offer.id, 0, "");
        delete(session.file);
        session.offer = null;
        session.file = null;
    }

    private static void clearUpload(Session session) {
        var upload = session.upload;
        if (upload == null) return;
        session.upload = null;
        if (upload.verification == null) delete(upload.path);
        else upload.verification.whenComplete((result, failure) -> delete(upload.path));
    }

    private static void delete(Path file) {
        if (file == null) return;
        try { Files.deleteIfExists(file); }
        catch (IOException error) { XeroQuestJournal.LOGGER.warn("Could not remove Mod transfer cache {}", file, error); }
    }

    private static void report(MinecraftServer server, Offer offer, UUID user, Transfer transfer, int phase, boolean end) {
        transfer.lastReport = System.currentTimeMillis();
        QuestChatNetwork.modTransfer(server, transfer.line, user, transfer.name, transfer.started, offer.name,
                transfer.offset, offer.file.size(), phase, end);
    }

    private static void announce(ServerPlayer player, Offer offer) {
        send(player, new Event(OFFER, offer.id, 0, "", offer, EMPTY));
    }

    private static void error(ServerPlayer player, UUID id, String key) { signal(player, ERROR, id, 0, key); }

    private static void signal(ServerPlayer player, int op, UUID id, int offset, String text) {
        send(player, new Event(op, id, offset, text, null, EMPTY));
    }

    private static void send(ServerPlayer player, Event message) {
        if (GuideNoteNetwork.hasChannel(player, Event.TYPE)) PacketDistributor.sendToPlayer(player, message);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(XeroQuestJournal.MOD_ID, name);
    }

    public record Request(int op, UUID id, int offset, boolean flag, String text, byte[] data) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(QuestModTransfer.id("mod_transfer_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of((buf, value) -> {
            buf.writeByte(value.op);
            buf.writeUUID(value.id);
            buf.writeVarInt(value.offset);
            buf.writeBoolean(value.flag);
            buf.writeUtf(value.text, 104);
            buf.writeByteArray(value.data);
        }, buf -> new Request(buf.readUnsignedByte(), buf.readUUID(), buf.readVarInt(), buf.readBoolean(),
                buf.readUtf(104), buf.readByteArray(UPLOAD_CHUNK)));
        @Override public Type<Request> type() { return TYPE; }
    }

    public record Event(int op, UUID id, int offset, String text, Offer offer, byte[] data) implements CustomPacketPayload {
        public static final Type<Event> TYPE = new Type<>(QuestModTransfer.id("mod_transfer_event"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Event> CODEC = StreamCodec.of((buf, value) -> {
            buf.writeByte(value.op);
            buf.writeUUID(value.id);
            buf.writeVarInt(value.offset);
            buf.writeUtf(value.text, 104);
            if (value.op == OFFER) {
                var offer = value.offer;
                buf.writeUtf(offer.name, 104);
                buf.writeVarInt(offer.file.size());
                buf.writeUtf(offer.file.sha256(), 64);
                buf.writeCollection(offer.file.metadata().ids(), (out, mod) -> out.writeUtf(mod, 64));
                buf.writeUtf(offer.file.metadata().version(), 48);
                buf.writeBoolean(offer.update);
                buf.writeUtf(offer.publisher, 64);
            }
            buf.writeByteArray(value.data);
        }, buf -> {
            int op = buf.readUnsignedByte();
            UUID id = buf.readUUID();
            int offset = buf.readVarInt();
            String text = buf.readUtf(104);
            Offer offer = null;
            if (op == OFFER) {
                String name = buf.readUtf(104);
                int size = buf.readVarInt();
                String sha = buf.readUtf(64);
                var ids = buf.readCollection(net.minecraft.network.FriendlyByteBuf.limitValue(java.util.ArrayList::new, 16),
                        in -> in.readUtf(64));
                var metadata = new QuestModPackage.Metadata(java.util.List.copyOf(ids), buf.readUtf(48));
                offer = new Offer(id, name, new Inspection(metadata, sha, size), buf.readBoolean(), buf.readUtf(64));
            }
            return new Event(op, id, offset, text, offer, buf.readByteArray(DOWNLOAD_CHUNK));
        });
        @Override public Type<Event> type() { return TYPE; }
    }
}
