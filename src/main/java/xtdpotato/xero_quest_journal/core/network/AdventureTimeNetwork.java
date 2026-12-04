package xtdpotato.xero_quest_journal.core.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import xtdpotato.xero_quest_journal.XeroQuestJournal;

public final class AdventureTimeNetwork {
    public static final int DAY = 24000;
    public static final int LIMIT = 2 * DAY;
    public static final int IDLE = 0, VOTE = 1, RUNNING = 2, FINISHED = 3, TIED = 4, REJECTED = 5,
            INTERRUPTED = 6, UNAVAILABLE = 7;

    private static State latest;

    private AdventureTimeNetwork() {}

    public static void register(PayloadRegistrar registrar) {
        registrar.optional().playToClient(State.TYPE, State.CODEC, (state, context) -> {
            synchronized (AdventureTimeNetwork.class) {
                latest = state;
            }
        });
    }

    public static synchronized State take() {
        State state = latest;
        latest = null;
        return state;
    }

    public static void send(ServerPlayer player, State state) {
        if (GuideNoteNetwork.hasChannel(player, State.TYPE)) PacketDistributor.sendToPlayer(player, state);
    }

    public record State(int id, int phase, String requester, long current, long target,
                        int yes, int no, int voters, int seconds, boolean owner, boolean canVote)
            implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                XeroQuestJournal.MOD_ID, "adventure_time"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of(
                (buf, state) -> {
                    buf.writeVarInt(state.id);
                    buf.writeVarInt(state.phase);
                    buf.writeUtf(state.requester, 32);
                    buf.writeLong(state.current);
                    buf.writeLong(state.target);
                    buf.writeVarInt(state.yes);
                    buf.writeVarInt(state.no);
                    buf.writeVarInt(state.voters);
                    buf.writeVarInt(state.seconds);
                    buf.writeBoolean(state.owner);
                    buf.writeBoolean(state.canVote);
                }, buf -> new State(buf.readVarInt(), buf.readVarInt(), buf.readUtf(32),
                        buf.readLong(), buf.readLong(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                        buf.readVarInt(), buf.readBoolean(), buf.readBoolean()));

        @Override public Type<State> type() { return TYPE; }
    }
}
