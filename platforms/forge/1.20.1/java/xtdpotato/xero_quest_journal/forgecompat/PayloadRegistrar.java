package xtdpotato.xero_quest_journal.forgecompat;

import java.util.function.BiConsumer;

public final class PayloadRegistrar {
    public PayloadRegistrar optional() {
        // Legacy Forge negotiates the mod's shared wire channel at login.
        return this;
    }

    public <T extends CustomPacketPayload> void playToServer(CustomPacketPayload.Type<T> type,
                                                              StreamCodec<RegistryFriendlyByteBuf, T> codec,
                                                              BiConsumer<T, IPayloadContext> handler) {
        ForgeNetworkBridge.registerServer(type, codec, handler);
    }

    public <T extends CustomPacketPayload> void playToClient(CustomPacketPayload.Type<T> type,
                                                              StreamCodec<RegistryFriendlyByteBuf, T> codec,
                                                              BiConsumer<T, IPayloadContext> handler) {
        ForgeNetworkBridge.registerClient(type, codec, handler);
    }
}
