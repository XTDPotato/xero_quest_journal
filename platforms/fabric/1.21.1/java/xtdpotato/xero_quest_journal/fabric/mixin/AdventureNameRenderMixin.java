package xtdpotato.xero_quest_journal.fabric.mixin;

import net.minecraft.client.renderer.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xtdpotato.xero_quest_journal.client.XeroQuestClient;

@Mixin(EntityRenderer.class)
public abstract class AdventureNameRenderMixin {
    @Inject(method = "renderNameTag", at = @At("HEAD"), cancellable = true)
    private void xero$hidePhotoNames(CallbackInfo callback) {
        if (XeroQuestClient.hidesPhotoNames()) callback.cancel();
    }
}
