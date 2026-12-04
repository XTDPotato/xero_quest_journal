package xtdpotato.xero_quest_journal.core.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.io.QuestLanguages;

import java.util.Map;
import java.util.WeakHashMap;

public final class QuestLanguageNetwork {
    public static final int FETCH = 0, SAVE = 1, DELETE = 2;
    private static final Map<Object, Long> LAST_FETCH = new WeakHashMap<>();

    private QuestLanguageNetwork() {}

    public static void register(PayloadRegistrar registrar) {
        registrar.optional().playToClient(State.TYPE, State.CODEC, (state, context) -> QuestClientInbox.accept(state));
        registrar.optional().playToServer(Request.TYPE, Request.CODEC, (request, context) -> {
            if (!(context.player() instanceof ServerPlayer player)
                    || !GuideNoteNetwork.hasChannel(player, State.TYPE)) return;
            if (request.action() == FETCH) {
                long now = System.nanoTime();
                Long previous = LAST_FETCH.get(player.connection);
                if (previous != null && now - previous < 250_000_000L) return;
                LAST_FETCH.put(player.connection, now);
                context.reply(new State(request.id(), "loaded", QuestLanguages.snapshot()));
                return;
            }
            if (!player.hasPermissions(2)) {
                context.reply(new State(request.id(), "permission", ""));
                return;
            }
            String result = switch (request.action()) {
                case SAVE -> QuestLanguages.edit(request.locale(), request.key(), request.value(), false);
                case DELETE -> QuestLanguages.edit(request.locale(), request.key(), "", true);
                default -> "invalid";
            };
            context.reply(new State(request.id(), result, result.equals("saved") ? QuestLanguages.snapshot() : ""));
            if (result.equals("saved")) broadcast(player.server, player);
        });
    }

    public static void broadcast(MinecraftServer server, ServerPlayer except) {
        var state = new State(0, "loaded", QuestLanguages.snapshot());
        for (var player : server.getPlayerList().getPlayers()) {
            if (player != except && GuideNoteNetwork.hasChannel(player, State.TYPE))
                PacketDistributor.sendToPlayer(player, state);
        }
    }

    public record Request(long id, int action, String locale, String key, String value) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                XeroQuestJournal.MOD_ID, "quest_lang_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of(
                (buf, request) -> {
                    buf.writeVarLong(request.id);
                    buf.writeByte(request.action);
                    buf.writeUtf(request.locale, QuestLanguages.MAX_LOCALE);
                    buf.writeUtf(request.key, QuestLanguages.MAX_KEY);
                    buf.writeUtf(request.value, QuestLanguages.MAX_VALUE);
                }, buf -> new Request(buf.readVarLong(), buf.readUnsignedByte(), buf.readUtf(QuestLanguages.MAX_LOCALE),
                        buf.readUtf(QuestLanguages.MAX_KEY), buf.readUtf(QuestLanguages.MAX_VALUE)));

        @Override public Type<Request> type() { return TYPE; }
    }

    public record State(long id, String result, String json) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                XeroQuestJournal.MOD_ID, "quest_lang_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of(
                (buf, state) -> {
                    buf.writeVarLong(state.id);
                    buf.writeUtf(state.result, 24);
                    buf.writeUtf(state.json, QuestLanguages.MAX_SNAPSHOT);
                }, buf -> new State(buf.readVarLong(), buf.readUtf(24), buf.readUtf(QuestLanguages.MAX_SNAPSHOT)));

        @Override public Type<State> type() { return TYPE; }
    }
}
