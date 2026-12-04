package xtdpotato.xero_quest_journal.fabriccompat;

import java.util.function.BiConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.resources.ResourceLocation;
import xtdpotato.xero_quest_journal.forgecompat.*;

@Environment(EnvType.CLIENT)
final class FabricClientNetwork {
    private FabricClientNetwork() {}

    static boolean hasChannel(ResourceLocation id) {
        if (ClientPlayNetworking.canSend(id)) return true;
        if (!id.getNamespace().equals("xero_quest_journal")
                || !ClientPlayNetworking.getGlobalReceivers().contains(id)) return false;
        // Fabric advertises server receivers, not senders. Use each feature's request.
        String request = switch (id.getPath()) {
            case "adventure_profile_state_v2" -> "adventure_profile_request_v2";
            case "adventure_look_state" -> "adventure_look_request";
            case "adventure_time" -> "chat_request"; // Time uses commands, introduced alongside chat.
            case "chat_state" -> "chat_request";
            case "chat_emote_reply" -> "chat_emote_request";
            case "mod_transfer_event" -> "mod_transfer_request";
            case "quest_players" -> "quest_players_request";
            case "quest_rank_state" -> "quest_rank_request";
            default -> null;
        };
        return request != null && ClientPlayNetworking.canSend(new ResourceLocation(id.getNamespace(), request));
    }

    static void send(CustomPacketPayload payload) {
        if (!ClientPlayNetworking.canSend(payload.type().id())) return;
        ClientPlayNetworking.send(payload.type().id(), FabricNetwork.encode(payload));
    }

    static <T extends CustomPacketPayload> void register(CustomPacketPayload.Type<T> type,
            StreamCodec<RegistryFriendlyByteBuf, T> codec, BiConsumer<T, FabricPayloadContext> handler) {
        ClientPlayNetworking.registerGlobalReceiver(type.id(), (game, connection, buffer, sender) -> {
            var payload = codec.decode(new RegistryFriendlyByteBuf(buffer));
            game.execute(() -> handler.accept(payload,
                    new FabricPayloadContext(game.player, FabricNetwork::sendToServer)));
        });
    }
}
