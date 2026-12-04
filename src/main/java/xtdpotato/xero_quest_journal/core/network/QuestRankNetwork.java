package xtdpotato.xero_quest_journal.core.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.runtime.QuestRankData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

public final class QuestRankNetwork {
    public static final int WATCH = 0, CLOSE = 1, SHARE = 2, HIDE = 3;
    private static final int CHUNK_SIZE = 96, LEASE_TICKS = 240;
    private static final Map<MinecraftServer, Viewers> VIEWERS = new WeakHashMap<>();

    private record Subscription(long token, int expiry) {}
    private static final class Viewers {
        final Map<UUID, Subscription> watching = new HashMap<>();
        boolean changed;
    }

    private QuestRankNetwork() {}

    static void register(PayloadRegistrar registrar) {
        var optional = registrar.optional();
        optional.playToServer(Request.TYPE, Request.CODEC, QuestRankNetwork::handle);
        optional.playToClient(State.TYPE, State.CODEC, (state, context) -> QuestClientInbox.accept(state));
    }

    public static void changed(MinecraftServer server) {
        var viewers = VIEWERS.get(server);
        if (viewers != null) viewers.changed = true;
    }

    public static void left(ServerPlayer player) {
        var viewers = VIEWERS.get(player.server);
        if (viewers != null) {
            viewers.watching.remove(player.getUUID());
            viewers.changed = true;
        }
    }

    public static void tick(MinecraftServer server) {
        var viewers = VIEWERS.get(server);
        if (viewers == null) return;
        viewers.watching.values().removeIf(watch -> watch.expiry() <= server.getTickCount());
        if (!viewers.changed || viewers.watching.isEmpty()) return;
        viewers.changed = false;
        var data = QuestRankData.get(server);
        Set<UUID> online = new HashSet<>();
        for (var player : server.getPlayerList().getPlayers()) online.add(player.getUUID());
        var rows = data.standings().stream()
                .map(row -> new Row(row.id(), row.name(), row.count(), row.rank(), online.contains(row.id()))).toList();
        for (var entry : viewers.watching.entrySet()) {
            var player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !GuideNoteNetwork.hasChannel(player, State.TYPE)) continue;
            send(player, entry.getValue().token(), data, rows);
        }
    }

    private static void handle(Request request, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)
                || !GuideNoteNetwork.hasChannel(player, State.TYPE)) return;
        var viewers = VIEWERS.computeIfAbsent(player.server, ignored -> new Viewers());
        var id = player.getUUID();
        var previous = viewers.watching.get(id);
        if (request.action() == WATCH) {
            viewers.watching.put(id, new Subscription(request.token(), player.server.getTickCount() + LEASE_TICKS));
            if (previous == null || previous.token() != request.token()) viewers.changed = true;
        } else if (previous != null && previous.token() == request.token()) {
            if (request.action() == CLOSE) viewers.watching.remove(id);
            else if (request.action() == SHARE || request.action() == HIDE) {
                QuestRankData.get(player.server).setShared(id, player.getGameProfile().getName(),
                        request.action() == SHARE);
                viewers.changed = true;
            }
        }
    }

    private static void send(ServerPlayer player, long token, QuestRankData data, List<Row> rows) {
        var id = player.getUUID();
        int personal = data.count(id);
        boolean shared = data.isShared(id);
        for (int start = 0; ; start += CHUNK_SIZE) {
            int end = Math.min(rows.size(), start + CHUNK_SIZE);
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new State(token, personal, shared, start == 0, end == rows.size(),
                            List.copyOf(rows.subList(start, end))));
            if (end == rows.size()) return;
        }
    }

    public record Row(UUID id, String name, int count, int rank, boolean online) {}

    public record Request(long token, int action) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(id("quest_rank_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of(
                (buffer, request) -> {
                    buffer.writeLong(request.token());
                    buffer.writeByte(request.action());
                }, buffer -> new Request(buffer.readLong(), buffer.readUnsignedByte()));

        @Override public Type<Request> type() { return TYPE; }
    }

    public record State(long token, int personal, boolean shared, boolean first, boolean last,
                        List<Row> rows) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(id("quest_rank_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of(
                (buffer, state) -> {
                    buffer.writeLong(state.token());
                    buffer.writeVarInt(state.personal());
                    buffer.writeBoolean(state.shared());
                    buffer.writeBoolean(state.first());
                    buffer.writeBoolean(state.last());
                    buffer.writeVarInt(state.rows().size());
                    for (var row : state.rows()) {
                        buffer.writeUUID(row.id());
                        buffer.writeUtf(row.name(), 64);
                        buffer.writeVarInt(row.count());
                        buffer.writeVarInt(row.rank());
                        buffer.writeBoolean(row.online());
                    }
                }, buffer -> {
                    long token = buffer.readLong();
                    int personal = buffer.readVarInt();
                    boolean shared = buffer.readBoolean(), first = buffer.readBoolean(), last = buffer.readBoolean();
                    int count = buffer.readVarInt();
                    if (count < 0 || count > CHUNK_SIZE) throw new IllegalArgumentException("Invalid ranking rows");
                    var rows = new ArrayList<Row>(count);
                    for (int i = 0; i < count; i++) rows.add(new Row(buffer.readUUID(), buffer.readUtf(64),
                            buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean()));
                    return new State(token, personal, shared, first, last, List.copyOf(rows));
                });

        @Override public Type<State> type() { return TYPE; }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(XeroQuestJournal.MOD_ID, path);
    }
}
