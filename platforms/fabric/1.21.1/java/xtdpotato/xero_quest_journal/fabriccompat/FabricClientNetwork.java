package xtdpotato.xero_quest_journal.fabriccompat;

import java.util.function.BiConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import xtdpotato.xero_quest_journal.core.network.QuestChatNetwork;

@Environment(EnvType.CLIENT)
public final class FabricClientNetwork {
    private FabricClientNetwork() {}

    static void send(CustomPacketPayload payload) {
        if (ClientPlayNetworking.canSend(payload.type())) ClientPlayNetworking.send(payload);
    }

    public static boolean supports(ResourceLocation id) {
        if (ClientPlayNetworking.canSend(id)) return true;
        // Fabric advertises receivers. Use the chat request channel to identify a 0.3.0 peer.
        return ClientPlayNetworking.getGlobalReceivers().contains(id)
                && ClientPlayNetworking.canSend(QuestChatNetwork.Request.TYPE);
    }

    static <T extends CustomPacketPayload> void register(
            CustomPacketPayload.Type<T> type, BiConsumer<T, FabricPayloadContext> handler) {
        ClientPlayNetworking.registerGlobalReceiver(type, (payload, context) ->
                handler.accept(payload, new FabricPayloadContext(context.player(), context.responseSender()::sendPacket)));
    }
}
