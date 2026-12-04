package xtdpotato.xero_quest_journal.fabric.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xtdpotato.xero_quest_journal.client.XeroQuestClient;

@Mixin(GameRenderer.class)
public abstract class AdventureCameraRenderMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void xero$hideTimeCameraHands(CallbackInfo callback) {
        if (XeroQuestClient.hidesTimeCameraHands()) callback.cancel();
    }
}
