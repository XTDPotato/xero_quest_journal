package xtdpotato.xero_quest_journal.core.network;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.io.GuideNoteStore;
import xtdpotato.xero_quest_journal.core.model.GuideNote;
import xtdpotato.xero_quest_journal.core.runtime.QuestProgressData;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

public final class GuideNoteNetwork {
    private static final Gson GSON = new Gson();
    private static final java.util.Map<ServerPlayer, Boolean> AUTHOR_VIEW = new java.util.WeakHashMap<>();
    public static final int MAX_DRAFT = 24_000;
    private GuideNoteNetwork() {}

    public static void register(PayloadRegistrar registrar) {
        // Older clients can still join and use the existing journal screens.
        var optional = registrar.optional();
        optional.playToServer(Request.TYPE, Request.CODEC, GuideNoteNetwork::handle);
        optional.playToClient(State.TYPE, State.CODEC, (payload, context) -> QuestClientInbox.accept(payload));
        optional.playToClient(Notice.TYPE, Notice.CODEC, (payload, context) -> QuestClientInbox.accept(payload));
    }

    public static List<GuideNote> visible(List<GuideNote> entries, QuestProgressData progress,
                                         java.util.UUID player, boolean author) {
        return author ? entries : entries.stream()
                .filter(note -> !note.requiresUnlock() || progress.guideNoteUnlocked(player, note.id())).toList();
    }

    private static State state(ServerPlayer player, List<GuideNote> entries, long sequence, String result) {
        var progress = QuestProgressData.global(player.server);
        return new State(sequence, result, GuideNoteStore.encode(
                visible(entries, progress, player.getUUID(),
                        player.hasPermissions(2) && AUTHOR_VIEW.getOrDefault(player, false))));
    }

    private static void sync(ServerPlayer player, List<GuideNote> entries) {
        if (hasChannel(player, State.TYPE)) PacketDistributor.sendToPlayer(player, state(player, entries, 0, "loaded"));
    }

    static boolean hasChannel(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return NetworkRegistry.hasChannel(player.connection.getConnection(), player.connection.protocol(), type.id());
    }

    public static String unlock(ServerPlayer player, String id) {
        try {
            var entries = GuideNoteStore.read(player.server);
            GuideNote note = entries.stream().filter(entry -> entry.id().equals(id)).findFirst().orElse(null);
            if (note == null) return "missing";
            if (!note.requiresUnlock() || !QuestProgressData.global(player.server).unlockGuideNote(player.getUUID(), id))
                return "already_unlocked";
            sync(player, entries);
            if (hasChannel(player, Notice.TYPE)) PacketDistributor.sendToPlayer(player, new Notice(id, note.label()));
            return "unlocked";
        } catch (IOException | RuntimeException error) {
            XeroQuestJournal.LOGGER.warn("Unable to unlock guide note {}", id, error);
            return "error";
        }
    }

    private static void handle(Request request, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        if (!request.id().isEmpty() && !player.hasPermissions(2)) {
            context.reply(new State(request.sequence(), "permission", ""));
            return;
        }
        try {
            var server = player.server;
            var entries = GuideNoteStore.read(server);
            String result = "loaded";
            if (request.id().isEmpty()) {
                if (request.draft().equals("author") && player.hasPermissions(2)) AUTHOR_VIEW.put(player, true);
                else AUTHOR_VIEW.remove(player);
            }
            if (!request.id().isEmpty()) {
                var current = entries.stream().filter(note -> note.id().equals(request.id())).findFirst().orElse(null);
                if (!Objects.equals(GuideNoteStore.revision(current), request.expected())) {
                    context.reply(state(player, entries, request.sequence(), "conflict"));
                    return;
                }
                if (request.draft().isEmpty()) {
                    if (current == null) throw new IllegalArgumentException("Missing guide note");
                    entries = entries.stream().filter(note -> !note.id().equals(request.id())).toList();
                    result = "deleted";
                } else {
                    JsonObject draft = GSON.fromJson(request.draft(), JsonObject.class);
                    GuideNote note = GSON.fromJson(draft, GuideNote.class);
                    if (note == null || !note.id().equals(request.id()))
                        throw new IllegalArgumentException("Invalid guide note draft");
                    int position = draft.has("position") ? draft.get("position").getAsInt() : 0;
                    if (position < 0 || position > 512) throw new IllegalArgumentException("Invalid note position");
                    entries = GuideNoteStore.place(entries, current, note, position);
                    result = "saved";
                }
                GuideNoteStore.write(server, entries);
                if (result.equals("deleted")) QuestProgressData.global(server).forgetGuideNote(request.id());
            }
            context.reply(state(player, entries, request.sequence(), result));
            if (!request.id().isEmpty()) {
                for (ServerPlayer other : server.getPlayerList().getPlayers()) {
                    if (other != player) sync(other, entries);
                }
            }
        } catch (IOException loadOrSaveError) {
            XeroQuestJournal.LOGGER.warn("Unable to access guide notes", loadOrSaveError);
            context.reply(new State(request.sequence(), "error", ""));
        } catch (RuntimeException invalid) {
            context.reply(new State(request.sequence(), "invalid", ""));
        }
    }

    public record Request(long sequence, String id, String expected, String draft) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                "xero_quest_journal", "guide_note_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of(
                (b, v) -> {
                    b.writeVarLong(v.sequence); b.writeUtf(v.id, 64);
                    b.writeUtf(v.expected, 64); b.writeUtf(v.draft, MAX_DRAFT);
                },
                b -> new Request(b.readVarLong(), b.readUtf(64), b.readUtf(64), b.readUtf(MAX_DRAFT)));
        public static Request load(long sequence) { return new Request(sequence, "", "", ""); }
        public static Request load(long sequence, boolean author) {
            return author ? new Request(sequence, "", "", "author") : load(sequence);
        }
        public static Request edit(long sequence, GuideNote original, GuideNote changed) {
            return edit(sequence, original, changed, 0);
        }
        public static Request edit(long sequence, GuideNote original, GuideNote changed, int position) {
            JsonObject draft = changed == null ? null : GSON.toJsonTree(changed).getAsJsonObject();
            if (draft != null && position != 0) draft.addProperty("position", position);
            return new Request(sequence, (changed == null ? original : changed).id(), GuideNoteStore.revision(original),
                    draft == null ? "" : GSON.toJson(draft));
        }
        public Request {
            if (draft.length() > MAX_DRAFT || draft.getBytes(StandardCharsets.UTF_8).length > 30_000)
                throw new IllegalArgumentException("Guide note draft is too large");
        }
        @Override public Type<Request> type() { return TYPE; }
    }

    public record Notice(String id, String label) implements CustomPacketPayload {
        public static final Type<Notice> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                XeroQuestJournal.MOD_ID, "guide_note_notice"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Notice> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.id, 64); b.writeUtf(v.label, 128); },
                b -> new Notice(b.readUtf(64), b.readUtf(128)));
        @Override public Type<Notice> type() { return TYPE; }
    }

    public record State(long sequence, String result, String json) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                "xero_quest_journal", "guide_note_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of(
                (b, v) -> {
                    b.writeVarLong(v.sequence); b.writeUtf(v.result, 24);
                    b.writeUtf(v.json, GuideNoteStore.MAX_JSON);
                },
                b -> new State(b.readVarLong(), b.readUtf(24), b.readUtf(GuideNoteStore.MAX_JSON)));
        @Override public Type<State> type() { return TYPE; }
    }
}
