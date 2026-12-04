package xtdpotato.xero_quest_journal.core.network;

import com.google.gson.Gson;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.QuestConfig;
import xtdpotato.xero_quest_journal.core.io.QuestChatHistory;
import xtdpotato.xero_quest_journal.core.io.QuestChatHistory.History;
import xtdpotato.xero_quest_journal.core.io.QuestChatHistory.Message;
import xtdpotato.xero_quest_journal.core.runtime.QuestProgressData;
import xtdpotato.xero_quest_journal.core.runtime.QuestTeamMembers;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public final class QuestChatNetwork {
    public static final String WORLD = "world", ALL = "all", PARTY = "party";
    public static final int READ = 0, SEND = 1, RECALL = 2, TELEPORT = 3, ACCEPT = 4, DENY = 5, MUTE = 6, BLOCK = 7;
    public static final int SEND_EMOTE = 8;
    private static final int PAGE_SIZE = 42, MAX_STATE = 240_000;
    private static final long REQUEST_TIME = 5000, RECALL_TIME = 120_000;
    private static final Gson JSON = new Gson();
    private static final Map<MinecraftServer, Session> SESSIONS = new WeakHashMap<>();

    private QuestChatNetwork() {}

    public record Person(UUID id, String name, boolean online, boolean blocked, String nickname) {
        public Person(UUID id, String name, boolean online, boolean blocked) { this(id, name, online, blocked, ""); }
    }
    public record Line(Message message, boolean actionable) {}
    public record Preview(String channel, Message message, String peerName) {}
    private record ModStatus(String filename, int received, int total, int phase) {}
    public record View(String channel, String partyId, String partyName, List<Person> people, List<Line> lines,
                       boolean blocked, boolean blockedByPeer, boolean more, String result, boolean reset, long now) {}
    private record ThreadFile(Path path, String id, String name) {}
    private record Pair(UUID sender, UUID recipient) {}
    private record Pending(Pair pair, ServerPlayer sender, ServerPlayer recipient, long ends) {}

    public static void register(PayloadRegistrar registrar) {
        var optional = registrar.optional();
        optional.playToServer(Request.TYPE, Request.CODEC, QuestChatNetwork::handle);
        optional.playToClient(State.TYPE, State.CODEC, (state, context) -> QuestClientInbox.accept(state));
        optional.playToClient(PreviewPayload.TYPE, PreviewPayload.CODEC,
                (payload, context) -> QuestClientInbox.accept(payload));
        QuestChatEmoteNetwork.register(optional);
    }

    private static void handle(Request request, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !GuideNoteNetwork.hasChannel(player, State.TYPE)) return;
        var session = SESSIONS.computeIfAbsent(player.server, ignored -> new Session());
        long now = System.currentTimeMillis();
        if (!session.admit(player, request.action, now)) {
            if (request.action != READ) context.reply(new State(request.token, false, JSON.toJson(
                    new View(request.channel, "", "", List.of(), List.of(), false, false, false, "rate", false, now))));
            return;
        }
        View view;
        try {
            view = session.process(player, request, now);
        } catch (IOException failure) {
            XeroQuestJournal.LOGGER.warn("Could not access quest chat history", failure);
            view = new View(request.channel, "", "", List.of(), List.of(), false, false, false,
                    "storage", session.history.takeReset(), now);
        }
        context.reply(new State(request.token, request.action == READ && !request.message.isEmpty(), JSON.toJson(view)));
    }

    public static View decode(State state) { return JSON.fromJson(state.json, View.class); }

    static void modTransfer(MinecraftServer server, UUID id, UUID player, String name, long started,
                            String filename, int received, int total, int phase, boolean terminal) {
        var session = SESSIONS.computeIfAbsent(server, ignored -> new Session());
        var message = new Message(id, player, limit(name, 64), null, started, "mod_transfer",
                JSON.toJson(new ModStatus(filename, received, total, phase)), false);
        if (terminal) {
            session.modTransfers.remove(id);
            var file = allFile();
            try { session.history.write(file.path, session.read(file).append(message)); }
            catch (IOException failure) { XeroQuestJournal.LOGGER.warn("Could not save Mod transfer result", failure); }
        } else {
            session.modTransfers.put(id, message);
        }
        var preview = new Preview(ALL, message, "");
        for (var recipient : server.getPlayerList().getPlayers()) push(recipient, preview);
    }

    public static Component modTransferText(Message message) {
        try {
            var status = JSON.fromJson(message.text(), ModStatus.class);
            String key = switch (status.phase) {
                case QuestModTransfer.PAUSE -> "chat_paused";
                case QuestModTransfer.CANCEL -> "chat_cancelled";
                case QuestModTransfer.FAILED -> "chat_failed";
                case QuestModTransfer.COMPLETE -> "chat_complete";
                default -> "chat_progress";
            };
            int percent = (int) Math.clamp(100L * status.received / Math.max(1, status.total), 0L, 100L);
            return Component.translatable("screen.xero_quest_journal.mod_transfer." + key,
                    message.name(), status.filename, percent);
        } catch (RuntimeException invalid) {
            return Component.literal(message.name());
        }
    }

    public static void joined(ServerPlayer player) {
        if (player.server.getPlayerList().getPlayers().size() < 2) return;
        var session = SESSIONS.computeIfAbsent(player.server, ignored -> new Session());
        var file = worldFile(player.server);
        try {
            var local = session.add(file, session.read(file), player, null, "joined", "", System.currentTimeMillis());
            var preview = new Preview(WORLD, local.messages().getLast(), "");
            for (var recipient : player.server.getPlayerList().getPlayers())
                if (recipient != player) push(recipient, preview);
        } catch (IOException failure) {
            XeroQuestJournal.LOGGER.warn("Could not record journal chat login", failure);
        }
    }

    private static ThreadFile worldFile(MinecraftServer server) {
        return new ThreadFile(server.getWorldPath(LevelResource.ROOT)
                .resolve("xero_quest_journal/chat_history/_world.json"), WORLD, WORLD);
    }

    private static ThreadFile allFile() {
        return new ThreadFile(directory().resolve("_all.json"), ALL, ALL);
    }

    private static boolean push(ServerPlayer recipient, Preview preview) {
        if (!GuideNoteNetwork.hasChannel(recipient, PreviewPayload.TYPE)) return false;
        PacketDistributor.sendToPlayer(recipient, new PreviewPayload(JSON.toJson(preview)));
        return true;
    }

    private static void pushText(ServerPlayer sender, ServerPlayer target, String channel,
                                 String peerName, Message message) {
        if (channel.equals(ALL) || channel.equals(WORLD) || channel.equals(PARTY)) {
            var party = channel.equals(PARTY) ? party(sender) : null;
            for (var recipient : sender.server.getPlayerList().getPlayers()) {
                var recipientParty = party == null ? null : party(recipient);
                if (!channel.equals(PARTY) || recipientParty != null && party.id().equals(recipientParty.id()))
                    push(recipient, new Preview(channel, message, ""));
            }
            return;
        }
        push(sender, new Preview(channel, message, peerName));
        if (target != null && !push(target, new Preview(sender.getStringUUID(), message, name(sender))))
            privateNotice(target, sender, "new_private");
    }

    private static final class Session {
        private final QuestChatHistory history = new QuestChatHistory();
        private final Map<ServerPlayer, long[]> rate = new WeakHashMap<>();
        private final Map<UUID, Pending> requests = new HashMap<>();
        private final Map<Pair, Long> muted = new HashMap<>();
        private final Map<UUID, Long> nextTeleport = new HashMap<>();
        private final Map<UUID, Message> modTransfers = new HashMap<>();

        boolean admit(ServerPlayer player, int action, long now) {
            long[] limits = rate.computeIfAbsent(player, ignored -> new long[2]);
            int bucket = action == READ ? 0 : 1;
            if (limits[bucket] > now) return false;
            limits[bucket] = now + (bucket == 0 ? 200 : 350);
            return true;
        }

        View process(ServerPlayer player, Request request, long now) throws IOException {
            requests.values().removeIf(pending -> pending.ends <= now);
            muted.values().removeIf(until -> until <= now);
            nextTeleport.values().removeIf(until -> until <= now);
            UUID self = player.getUUID();
            var ownFile = personal(self, name(player));
            History own = read(ownFile);
            var party = party(player);
            UUID peer = uuid(request.channel);
            var target = peer == null || peer.equals(self) ? null : player.server.getPlayerList().getPlayer(peer);
            String peerName = target != null ? name(target) : own.contacts().get(peer == null ? self : peer);
            if (peer != null && peerName == null)
                peerName = QuestProgressData.global(player.server).playerNames().get(peer);
            if (peer != null && peerName == null || self.equals(peer)) peer = null;
            if (request.action == READ && target != null && peer != null) {
                var updated = own.contact(peer, peerName);
                if (updated != own) {
                    history.write(ownFile.path, updated);
                    own = updated;
                }
            }
            ThreadFile file = switch (request.channel) {
                case WORLD -> worldFile(player.server);
                case ALL -> allFile();
                case PARTY -> party == null ? null : new ThreadFile(directory().resolve(QuestChatHistory.partyFile(party.id())),
                        PARTY + ":" + party.id(), party.name());
                default -> peer == null ? null : ownFile;
            };
            List<Person> people = people(player, own);
            if (file == null) return view(request, party, people, List.of(), false, false, false, "unavailable", now);
            History local = peer == null ? read(file) : own;
            ThreadFile remoteFile = peer == null ? null : personal(peer, peerName);
            History remote = remoteFile == null ? null : read(remoteFile);
            boolean blocked = peer != null && own.blocked().contains(peer);
            boolean blockedByPeer = remote != null && remote.blocked().contains(self);
            String result = "";
            if (request.action != READ) {
                Pair outgoing = new Pair(self, peer);
                switch (request.action) {
                    case SEND, SEND_EMOTE -> {
                        String text = cleaned(request.text);
                        boolean emote = request.action == SEND_EMOTE;
                        if (blocked || blockedByPeer) result = "blocked_send";
                        else if (text.isBlank()) result = "empty_send";
                        else if (emote ? !QuestChatEmoteNetwork.availableId(text) : !QuestChatEmoteNetwork.available(text))
                            result = "emote_upload_failed";
                        else {
                            local = rememberContacts(player, peer, peerName, local, remoteFile, remote);
                            local = add(file, local, player, peer, emote ? "emote" : "text", text, now);
                            pushText(player, target, request.channel, peerName, local.messages().getLast());
                        }
                    }
                    case RECALL -> {
                        UUID messageId = uuid(request.message);
                        UUID recipient = peer;
                        Message message = local.messages().stream()
                                .filter(item -> item.id().equals(messageId) && item.sender().equals(self)
                                        && java.util.Objects.equals(item.peer(), recipient)).findFirst().orElse(null);
                        if (message == null || !message.kind().equals("text") && !message.kind().equals("emote") || message.recalled()
                                || now < message.time() || now - message.time() > RECALL_TIME) result = "recall_expired";
                        else {
                            local = local.replace(message.recall());
                            history.write(file.path, local);
                            pushText(player, target, request.channel, peerName, new Message(message.id(),
                                    message.sender(), message.name(), message.peer(), message.time(), message.kind(), "", true));
                        }
                    }
                    case BLOCK -> {
                        if (peer == null) result = "unavailable";
                        else {
                            local = rememberContacts(player, peer, peerName, local, remoteFile, remote);
                            local = add(file, local.block(peer, !blocked), player, peer,
                                    blocked ? "unblocked" : "blocked", "", now);
                            blocked = !blocked;
                            if (blocked) requests.values().removeIf(p -> p.pair.equals(outgoing)
                                    || p.pair.equals(new Pair(outgoing.recipient, outgoing.sender)));
                            if (blocked) privateNotice(target, player, "blocked_notice");
                        }
                    }
                    case TELEPORT -> {
                        if (blocked || blockedByPeer) result = "blocked_send";
                        else if (target == null || !GuideNoteNetwork.hasChannel(target, State.TYPE)) result = "offline";
                        else if (nextTeleport.containsKey(self)) result = "teleport_cooldown";
                        else if (muted.containsKey(outgoing)) result = "teleport_muted";
                        else {
                            local = rememberContacts(player, peer, peerName, local, remoteFile, remote);
                            local = add(file, local, player, peer, "teleport", "", now);
                            requests.put(local.messages().getLast().id(), new Pending(outgoing, player, target, now + REQUEST_TIME));
                            nextTeleport.put(self, now + REQUEST_TIME);
                            privateNotice(target, player, "teleport_notice");
                        }
                    }
                    case ACCEPT, DENY, MUTE -> {
                        UUID id = uuid(request.message);
                        Pending pending = requests.get(id);
                        if (peer == null || pending == null || pending.sender != target || pending.recipient != player
                                || blocked || blockedByPeer || !pending.pair.equals(new Pair(peer, self))) result = "teleport_expired";
                        else {
                            String decision = request.action == ACCEPT ? "accepted" : request.action == MUTE ? "muted" : "denied";
                            local = add(file, local, player, peer, decision, "", now);
                            requests.remove(id);
                            if (request.action == MUTE) muted.put(pending.pair, now + 60_000);
                            if (request.action == ACCEPT)
                                target.teleportTo(player.serverLevel(), player.getX(), player.getY(), player.getZ(),
                                        target.getYRot(), target.getXRot());
                            notice(target, decision, name(player));
                        }
                    }
                    default -> result = "unavailable";
                }
            }
            var messages = new ArrayList<Message>();
            for (Message message : local.messages())
                if (java.util.Objects.equals(message.peer(), peer)) messages.add(message);
            if (request.channel.equals(ALL)) {
                messages.addAll(modTransfers.values());
                messages.sort(Comparator.comparingLong(Message::time).thenComparing(Message::id));
            }
            if (remote != null) {
                for (Message message : remote.messages()) if (self.equals(message.peer())) messages.add(message);
                messages.sort(Comparator.comparingLong(Message::time).thenComparing(Message::id));
            }
            int end = messages.size();
            if (request.action == READ && !request.message.isEmpty()) {
                UUID before = uuid(request.message);
                for (int index = 0; index < messages.size(); index++)
                    if (messages.get(index).id().equals(before)) { end = index; break; }
            }
            int start = Math.max(0, end - PAGE_SIZE);
            var lines = new ArrayList<Line>(end - start);
            for (Message message : messages.subList(start, end)) {
                boolean ownMessage = message.sender().equals(self);
                if (message.recalled() && !ownMessage)
                    message = new Message(message.id(), message.sender(), message.name(), message.peer(),
                            message.time(), message.kind(), "", true);
                var pending = requests.get(message.id());
                lines.add(new Line(message, pending != null && pending.recipient == player
                        && player.server.getPlayerList().getPlayer(pending.sender.getUUID()) == pending.sender
                        && !blocked && !blockedByPeer));
            }
            return view(request, party, people, lines, blocked, blockedByPeer, start > 0, result, now);
        }

        private View view(Request request, QuestTeamMembers.ChatParty party, List<Person> people, List<Line> lines,
                          boolean blocked, boolean blockedByPeer, boolean more, String result, long now) {
            return new View(request.channel, party == null ? "" : party.id(), party == null ? "" : limit(party.name(), 64),
                    people, lines, blocked, blockedByPeer, more, result, history.takeReset(), now);
        }

        private History rememberContacts(ServerPlayer player, UUID peer, String peerName, History own,
                                         ThreadFile remoteFile, History remote) throws IOException {
            if (peer == null) return own;
            History updated = remote.contact(player.getUUID(), name(player));
            if (updated != remote) history.write(remoteFile.path, updated);
            return own.contact(peer, peerName);
        }

        private History add(ThreadFile file, History data, ServerPlayer player, UUID peer, String kind,
                            String text, long now) throws IOException {
            History updated = data.append(new Message(UUID.randomUUID(), player.getUUID(), name(player), peer,
                    now, kind, text, false));
            history.write(file.path, updated);
            return updated;
        }

        private History read(ThreadFile file) throws IOException { return history.read(file.path, file.id, file.name); }
    }

    private static List<Person> people(ServerPlayer viewer, History own) {
        Map<UUID, Person> known = new HashMap<>();
        var profiles = xtdpotato.xero_quest_journal.core.runtime.AdventureProfiles.get(viewer.server);
        own.contacts().forEach((id, name) -> known.put(id, new Person(id, limit(name, 64), false,
                own.blocked().contains(id), profiles.nickname(id))));
        for (var player : viewer.server.getPlayerList().getPlayers())
            if (GuideNoteNetwork.hasChannel(player, State.TYPE))
                known.put(player.getUUID(), new Person(player.getUUID(), name(player), true,
                        own.blocked().contains(player.getUUID()), profiles.nickname(player.getUUID())));
        known.remove(viewer.getUUID());
        return known.values().stream().sorted(Comparator.comparing(Person::online).reversed()
                .thenComparing(Person::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Person::id)).limit(250).toList();
    }

    private static QuestTeamMembers.ChatParty party(ServerPlayer player) {
        var party = QuestTeamMembers.chatParty(player);
        if (party != null) {
            try { QuestChatHistory.partyFile(party.id()); }
            catch (IllegalArgumentException invalid) { return null; }
        }
        return party;
    }

    private static String cleaned(String text) {
        var result = new StringBuilder(text.length());
        text.codePoints().filter(code -> code == '\n' || !Character.isISOControl(code) && code != '\u00a7'
                && Character.getType(code) != Character.SURROGATE).forEach(result::appendCodePoint);
        return result.toString().strip();
    }

    private static Path directory() { return QuestConfig.root().resolve("chat_history"); }
    private static ThreadFile personal(UUID id, String name) {
        return new ThreadFile(directory().resolve(id + ".json"), id.toString(), name);
    }
    private static String name(ServerPlayer player) { return limit(player.getGameProfile().getName(), 64); }
    private static String limit(String value, int max) {
        return value.substring(0, value.offsetByCodePoints(0, Math.min(max, value.codePointCount(0, value.length()))));
    }
    private static UUID uuid(String value) {
        if (value.length() != 36) return null;
        try { return UUID.fromString(value); }
        catch (IllegalArgumentException invalid) { return null; }
    }
    private static void notice(ServerPlayer player, String key, String name) {
        if (player != null) player.sendSystemMessage(Component.translatable("screen.xero_quest_journal.chat." + key, name));
    }

    private static void privateNotice(ServerPlayer recipient, ServerPlayer sender, String key) {
        notice(recipient, key, name(sender));
        if (recipient != null && GuideNoteNetwork.hasChannel(recipient, State.TYPE))
            PacketDistributor.sendToPlayer(recipient, new State(0, false, sender.getUUID().toString()));
    }
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(XeroQuestJournal.MOD_ID, path); }

    public record Request(long token, int action, String channel, String message, String text) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(id("chat_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of((buf, request) -> {
            buf.writeVarLong(request.token);
            buf.writeByte(request.action);
            buf.writeUtf(request.channel, 40);
            buf.writeUtf(request.message, 36);
            buf.writeUtf(request.text, QuestChatHistory.MAX_TEXT);
        }, buf -> new Request(buf.readVarLong(), buf.readUnsignedByte(), buf.readUtf(40), buf.readUtf(36),
                buf.readUtf(QuestChatHistory.MAX_TEXT)));
        @Override public Type<Request> type() { return TYPE; }
    }

    public record State(long token, boolean older, String json) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(id("chat_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of((buf, state) -> {
            buf.writeVarLong(state.token);
            buf.writeBoolean(state.older);
            buf.writeUtf(state.json, MAX_STATE);
        }, buf -> new State(buf.readVarLong(), buf.readBoolean(), buf.readUtf(MAX_STATE)));
        @Override public Type<State> type() { return TYPE; }
    }

    public record PreviewPayload(String json) implements CustomPacketPayload {
        public static final Type<PreviewPayload> TYPE = new Type<>(id("chat_preview"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PreviewPayload> CODEC = StreamCodec.of(
                (buf, payload) -> buf.writeUtf(payload.json, 8192), buf -> new PreviewPayload(buf.readUtf(8192)));
        public Preview event() { return JSON.fromJson(json, Preview.class); }
        @Override public Type<PreviewPayload> type() { return TYPE; }
    }
}
