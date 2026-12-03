package xtdpotato.xero_quest_journal.core.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.runtime.QuestProgressData;

import java.util.List;

public final class NotificationSoundNetwork {
    public static final List<String> SOUNDS = List.of("advancement", "recipe", "off");
    public static final List<String> SERVER_CHOICES = List.of("local", "advancement", "recipe", "off");

    private NotificationSoundNetwork() {}

    public static void register(PayloadRegistrar registrar) {
        registrar.optional().playToClient(State.TYPE, State.CODEC,
                (payload, context) -> QuestClientInbox.accept(payload));
    }

    public static void send(ServerPlayer player) {
        if (!GuideNoteNetwork.hasChannel(player, State.TYPE)) return;
        var progress = QuestProgressData.global(player.server);
        PacketDistributor.sendToPlayer(player, new State(progress.notificationSound("guide"),
                progress.notificationSound("mail")));
    }

    public record State(String guide, String mail) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                XeroQuestJournal.MOD_ID, "notification_sounds"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of(
                (b, state) -> { b.writeUtf(state.guide, 16); b.writeUtf(state.mail, 16); },
                b -> new State(b.readUtf(16), b.readUtf(16)));

        public State {
            if (!SERVER_CHOICES.contains(guide)) guide = "local";
            if (!SERVER_CHOICES.contains(mail)) mail = "local";
        }

        @Override public Type<State> type() { return TYPE; }
    }
}
