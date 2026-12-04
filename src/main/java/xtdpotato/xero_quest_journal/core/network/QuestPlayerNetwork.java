package xtdpotato.xero_quest_journal.core.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.common.UsernameCache;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.io.QuestRepository;
import xtdpotato.xero_quest_journal.core.runtime.QuestProgressData;
import xtdpotato.xero_quest_journal.core.runtime.QuestRuntime;
import xtdpotato.xero_quest_journal.core.runtime.QuestSteps;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Shares the selected quest's status and the active tracking targets with journal viewers. */
public final class QuestPlayerNetwork {
    private static final int CHUNK_SIZE = 96;
    private static final Map<ServerPlayer, Integer> lastPoll = new WeakHashMap<>();
    private static final Map<MinecraftServer, Boolean> migratedRoster = new WeakHashMap<>();

    private QuestPlayerNetwork() {}

    public static void register(PayloadRegistrar registrar) {
        var optional = registrar.optional();
        optional.playToServer(Request.TYPE, Request.CODEC, QuestPlayerNetwork::reply);
        optional.playToClient(State.TYPE, State.CODEC, (state, context) -> QuestClientInbox.accept(state));
    }

    private static void reply(Request request, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer viewer)
                || !GuideNoteNetwork.hasChannel(viewer, State.TYPE)
                || !QuestBookNetwork.allowsBackgroundSync(viewer)
                || request.revision() != QuestRepository.revision()) return;
        var server = viewer.server;
        int now = server.getTickCount();
        Integer previous = lastPoll.get(viewer);
        if (previous != null && now - previous < 5) return;
        lastPoll.put(viewer, now);
        var data = QuestProgressData.get(server);
        var quest = request.quest().isEmpty() ? null : QuestRepository.find(request.quest());
        if (quest != null && QuestRuntime.hidden(data, viewer, quest)) quest = null;
        var roster = QuestProgressData.global(server);
        Map<UUID, ServerPlayer> online = new HashMap<>();
        for (var player : server.getPlayerList().getPlayers()) {
            online.put(player.getUUID(), player);
            roster.rememberPlayer(player.getUUID(), player.getGameProfile().getName());
        }
        if (quest != null && migratedRoster.putIfAbsent(server, true) == null) importNames(server, roster);

        List<Player> rows = new ArrayList<>();
        var names = quest == null ? online.keySet().stream().collect(java.util.stream.Collectors.toMap(
                id -> id, id -> online.get(id).getGameProfile().getName())) : roster.playerNames();
        Map<String, Boolean> visible = new HashMap<>();
        boolean valid = quest != null && QuestSteps.valid(quest);
        for (var entry : names.entrySet()) {
            UUID id = entry.getKey();
            var player = online.get(id);
            var tracks = player == null ? List.<String>of() : QuestRuntime.tracked(player).stream()
                    .filter(target -> visible.computeIfAbsent(target, key -> {
                        var definition = QuestRepository.find(key);
                        return definition != null && !QuestRuntime.hidden(data, viewer, definition);
                    })).toList();
            if (quest == null && tracks.isEmpty()) continue;
            boolean done = quest != null && data.entry(id, quest) != null;
            boolean unlocked = done || valid && QuestRuntime.unlocked(data, id, quest);
            rows.add(new Player(id, entry.getValue(), player != null, unlocked, done, tracks));
        }
        rows.sort(Comparator.comparing(Player::online).reversed()
                .thenComparing(Player::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Player::id));
        for (int start = 0; ; start += CHUNK_SIZE) {
            int end = Math.min(rows.size(), start + CHUNK_SIZE);
            context.reply(new State(request.token(), quest != null, start == 0, end == rows.size(),
                    List.copyOf(rows.subList(start, end))));
            if (end == rows.size()) break;
        }
    }

    private static void importNames(MinecraftServer server, QuestProgressData roster) {
        var directory = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
        if (!Files.isDirectory(directory)) return;
        var known = roster.playerNames();
        try (var files = Files.list(directory)) {
            files.map(path -> path.getFileName().toString()).filter(name -> name.endsWith(".dat"))
                    .forEach(name -> {
                        try {
                            UUID id = UUID.fromString(name.substring(0, name.length() - 4));
                            if (known.containsKey(id)) return;
                            String cached = UsernameCache.getLastKnownUsername(id);
                            if (cached != null) roster.rememberPlayer(id, cached);
                            else if (server.getProfileCache() != null) server.getProfileCache().get(id)
                                    .ifPresent(profile -> roster.rememberPlayer(id, profile.getName()));
                        } catch (IllegalArgumentException ignored) {
                            // Unrelated files in playerdata are not player profiles.
                        }
                    });
        } catch (IOException failure) {
            XeroQuestJournal.LOGGER.warn("Could not import legacy quest player names", failure);
        }
    }

    public record Player(UUID id, String name, boolean online, boolean unlocked, boolean completed,
                         List<String> tracked) {}

    public record Request(long token, long revision, String quest) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(id("quest_players_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of(
                (buffer, request) -> {
                    buffer.writeLong(request.token());
                    buffer.writeLong(request.revision());
                    buffer.writeUtf(request.quest(), 256);
                }, buffer -> new Request(buffer.readLong(), buffer.readLong(), buffer.readUtf(256)));

        @Override public Type<Request> type() { return TYPE; }
    }

    public record State(long token, boolean hasQuest, boolean first, boolean last,
                        List<Player> players) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(id("quest_players"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of(
                (buffer, state) -> {
                    buffer.writeLong(state.token());
                    buffer.writeBoolean(state.hasQuest());
                    buffer.writeBoolean(state.first());
                    buffer.writeBoolean(state.last());
                    buffer.writeVarInt(state.players().size());
                    for (var player : state.players()) {
                        buffer.writeUUID(player.id());
                        buffer.writeUtf(player.name(), 64);
                        buffer.writeByte((player.online() ? 1 : 0) | (player.unlocked() ? 2 : 0)
                                | (player.completed() ? 4 : 0));
                        buffer.writeVarInt(player.tracked().size());
                        for (String target : player.tracked()) buffer.writeUtf(target, 256);
                    }
                }, buffer -> {
                    long token = buffer.readLong();
                    boolean hasQuest = buffer.readBoolean(), first = buffer.readBoolean(), last = buffer.readBoolean();
                    int count = buffer.readVarInt();
                    if (count < 0 || count > CHUNK_SIZE) throw new IllegalArgumentException("Invalid player count");
                    List<Player> players = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        UUID id = buffer.readUUID();
                        String name = buffer.readUtf(64);
                        int flags = buffer.readUnsignedByte(), tracks = buffer.readVarInt();
                        if (tracks < 0 || tracks > 3) throw new IllegalArgumentException("Invalid tracking count");
                        List<String> targets = new ArrayList<>(tracks);
                        for (int j = 0; j < tracks; j++) targets.add(buffer.readUtf(256));
                        players.add(new Player(id, name, (flags & 1) != 0, (flags & 2) != 0,
                                (flags & 4) != 0, List.copyOf(targets)));
                    }
                    return new State(token, hasQuest, first, last, List.copyOf(players));
                });

        @Override public Type<State> type() { return TYPE; }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(XeroQuestJournal.MOD_ID, path);
    }
}
