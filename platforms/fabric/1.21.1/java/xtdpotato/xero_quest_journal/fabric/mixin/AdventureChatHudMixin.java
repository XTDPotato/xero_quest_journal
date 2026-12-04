package xtdpotato.xero_quest_journal.fabric.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xtdpotato.xero_quest_journal.client.XeroQuestClient;

@Mixin(ChatComponent.class)
public abstract class AdventureChatHudMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void xero$hideVanillaChat(CallbackInfo callback) {
        if (XeroQuestClient.hidesVanillaChat()) callback.cancel();
    }
}
