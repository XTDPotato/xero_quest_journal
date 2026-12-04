package xtdpotato.xero_quest_journal.forgecompat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.resources.ResourceLocation;

public final class PacketDistributor {
    private PacketDistributor() {
    }

    public static boolean hasClientChannel(ClientPacketListener listener, ResourceLocation id) {
        return listener != null && ForgeNetworkBridge.hasRemote(listener.getConnection());
    }

    public static boolean hasServerChannel(ServerPlayer player, ResourceLocation id) {
        return player.connection != null && ForgeNetworkBridge.hasRemote(player.connection.connection);
    }

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        ForgeNetworkBridge.sendToPlayer(player, payload);
    }

    public static void sendToServer(CustomPacketPayload payload) {
        ForgeNetworkBridge.sendToServer(payload);
    }
}
