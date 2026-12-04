package xtdpotato.xero_quest_journal.core.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.runtime.AdventureProfiles;
import xtdpotato.xero_quest_journal.core.runtime.AdventureProfiles.View;
import xtdpotato.xero_quest_journal.core.runtime.AdventureLooks;
import xtdpotato.xero_quest_journal.core.runtime.AdventureLooks.Appearance;
import xtdpotato.xero_quest_journal.core.runtime.AdventureLooks.Choice;
import xtdpotato.xero_quest_journal.core.runtime.AdventureLooks.Entry;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class AdventureProfileNetwork {
    public static final int VIEW = 0, EDIT = 1, ADJUST = 2, BREAKTHROUGH = 3, REDEEM = 4;
    public static final int CATALOG = 0, EQUIP = 1, PHOTO = 2, UPDATE_ENTRY = 3, REMOVE_ENTRY = 4;

    private AdventureProfileNetwork() {}

    static void register(PayloadRegistrar registrar) {
        var optional = registrar.optional();
        optional.playToServer(Request.TYPE, Request.CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player) handle(player, request);
        });
        optional.playToClient(State.TYPE, State.CODEC, (state, context) -> QuestClientInbox.accept(state));
        optional.playToServer(LookRequest.TYPE, LookRequest.CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player) handleLook(player, request);
        });
        optional.playToClient(LookState.TYPE, LookState.CODEC, (state, context) -> QuestClientInbox.accept(state));
    }

    private static void handleLook(ServerPlayer player, LookRequest request) {
        if (!GuideNoteNetwork.hasChannel(player, LookState.TYPE)) return;
        var looks = AdventureProfiles.get(player.server).looks();
        UUID id = player.getUUID();
        String result = switch (request.action) {
            case CATALOG -> "";
            case EQUIP -> looks.equip(id, request.frame, request.entryId) ? "saved" : "look_failed";
            case PHOTO -> looks.photo(id, request.photo) ? "saved" : "look_failed";
            case UPDATE_ENTRY -> player.hasPermissions(2) && request.entry != null
                    && looks.put(request.entry, false) ? "saved" : "look_failed";
            case REMOVE_ENTRY -> player.hasPermissions(2) && looks.remove(request.entryId) ? "saved" : "look_failed";
            default -> "look_failed";
        };
        PacketDistributor.sendToPlayer(player, new LookState(request.token, looks.selected(id), looks.choices(id), result));
    }

    private static void handle(ServerPlayer player, Request request) {
        if (!GuideNoteNetwork.hasChannel(player, State.TYPE)) return;
        var profiles = AdventureProfiles.get(player.server);
        boolean self = player.getUUID().equals(request.target);
        if (request.action != VIEW && !self) return;
        profiles.refresh(player, false);
        if (!self) {
            var target = player.server.getPlayerList().getPlayer(request.target);
            if (target != null) profiles.refresh(target, false);
        }
        String result = switch (request.action) {
            case VIEW -> "";
            case EDIT -> {
                profiles.edit(player.getUUID(), request.nickname, request.signature, request.option);
                player.refreshDisplayName();
                yield "saved";
            }
            case ADJUST -> profiles.adjust(player, request.option) ? "adjusted" : "adjust_failed";
            case BREAKTHROUGH -> profiles.refresh(player, true) ? "advanced" : "breakthrough_failed";
            case REDEEM -> profiles.redeem(player) ? "redeemed" : "redeem_failed";
            default -> null;
        };
        if (result != null)
            PacketDistributor.sendToPlayer(player, new State(request.token, profiles.view(player, request.target), result));
    }

    public record Request(long token, UUID target, int action, String nickname, String signature,
                          int option) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(id("adventure_profile_request_v2"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of((buf, r) -> {
            buf.writeVarLong(r.token);
            buf.writeUUID(r.target);
            buf.writeByte(r.action);
            buf.writeUtf(r.nickname, 64);
            buf.writeUtf(r.signature, 600);
            buf.writeVarInt(r.option);
        }, buf -> new Request(buf.readVarLong(), buf.readUUID(), buf.readUnsignedByte(), buf.readUtf(64),
                buf.readUtf(600), buf.readVarInt()));

        @Override public Type<Request> type() { return TYPE; }
    }

    public record State(long token, View view, String result) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(id("adventure_profile_state_v2"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of((buf, state) -> {
            var v = state.view;
            buf.writeVarLong(state.token);
            buf.writeUtf(v.nickname(), 64);
            buf.writeUtf(v.signature(), 600);
            writeAppearance(buf, v.appearance());
            buf.writeVarInt(v.card());
            buf.writeVarLong(v.xp());
            buf.writeVarInt(v.rank());
            buf.writeVarInt(v.worldLevel());
            buf.writeVarInt(v.naturalLevel());
            buf.writeVarInt(v.nextStage());
            buf.writeUtf(v.quest(), 256);
            buf.writeBoolean(v.ready());
            buf.writeVarLong(v.units());
            buf.writeLong(v.adjustAfter());
            buf.writeUtf(state.result, 32);
        }, buf -> new State(buf.readVarLong(), new View(buf.readUtf(64), buf.readUtf(600), readAppearance(buf),
                buf.readVarInt(), buf.readVarLong(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readUtf(256), buf.readBoolean(), buf.readVarLong(), buf.readLong()),
                buf.readUtf(32)));

        @Override public Type<State> type() { return TYPE; }
    }

    public record LookRequest(long token, int action, String entryId, boolean frame, String photo,
                              Entry entry) implements CustomPacketPayload {
        public static final Type<LookRequest> TYPE = new Type<>(id("adventure_look_request"));
        static final StreamCodec<RegistryFriendlyByteBuf, LookRequest> CODEC = StreamCodec.of((buf, r) -> {
            buf.writeVarLong(r.token);
            buf.writeByte(r.action);
            buf.writeUtf(r.entryId, 48);
            buf.writeBoolean(r.frame);
            buf.writeUtf(r.photo, AdventureLooks.PHOTO_LENGTH);
            buf.writeBoolean(r.entry != null);
            if (r.entry != null) writeEntry(buf, r.entry);
        }, buf -> new LookRequest(buf.readVarLong(), buf.readUnsignedByte(), buf.readUtf(48), buf.readBoolean(),
                buf.readUtf(AdventureLooks.PHOTO_LENGTH), buf.readBoolean() ? readEntry(buf) : null));

        @Override public Type<LookRequest> type() { return TYPE; }
    }

    public record LookState(long token, Appearance selected, List<Choice> choices,
                            String result) implements CustomPacketPayload {
        public static final Type<LookState> TYPE = new Type<>(id("adventure_look_state"));
        static final StreamCodec<RegistryFriendlyByteBuf, LookState> CODEC = StreamCodec.of((buf, state) -> {
            buf.writeVarLong(state.token);
            writeAppearance(buf, state.selected);
            buf.writeVarInt(state.choices.size());
            for (var choice : state.choices) {
                writeEntry(buf, choice.entry());
                buf.writeBoolean(choice.unlocked());
            }
            buf.writeUtf(state.result, 32);
        }, buf -> {
            long token = buf.readVarLong();
            var selected = readAppearance(buf);
            int count = buf.readVarInt();
            if (count < 0 || count > AdventureLooks.MAX_ENTRIES) throw new IllegalArgumentException("Invalid avatar catalog length");
            var choices = new ArrayList<Choice>(count);
            for (int i = 0; i < count; i++) choices.add(new Choice(readEntry(buf), buf.readBoolean()));
            return new LookState(token, selected, List.copyOf(choices), buf.readUtf(32));
        });
        @Override public Type<LookState> type() { return TYPE; }
    }

    private static void writeEntry(RegistryFriendlyByteBuf buf, Entry entry) {
        buf.writeUtf(entry.id(), 48);
        buf.writeBoolean(entry.frame());
        buf.writeUtf(entry.name(), 64);
        buf.writeUtf(entry.icon(), 96);
        buf.writeUtf(entry.condition(), 180);
        buf.writeInt(entry.order());
        buf.writeBoolean(entry.unlockedByDefault());
    }

    private static Entry readEntry(RegistryFriendlyByteBuf buf) {
        return new Entry(buf.readUtf(48), buf.readBoolean(), buf.readUtf(64), buf.readUtf(96),
                buf.readUtf(180), buf.readInt(), buf.readBoolean());
    }

    private static void writeAppearance(RegistryFriendlyByteBuf buf, Appearance appearance) {
        buf.writeUtf(appearance.avatar(), 96);
        buf.writeUtf(appearance.frame(), 96);
        buf.writeUtf(appearance.photo(), AdventureLooks.PHOTO_LENGTH);
    }

    private static Appearance readAppearance(RegistryFriendlyByteBuf buf) {
        return new Appearance(buf.readUtf(96), buf.readUtf(96), buf.readUtf(AdventureLooks.PHOTO_LENGTH));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(XeroQuestJournal.MOD_ID, path);
    }
}
