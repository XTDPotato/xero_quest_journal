package xtdpotato.xero_quest_journal.mixin;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xtdpotato.xero_quest_journal.client.AdventureCameraScreen;

@Mixin(PlayerModel.class)
abstract class PhotoModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void journalPhotoPose(LivingEntity entity, float limbSwing, float swingAmount, float age,
                                  float headYaw, float headPitch, CallbackInfo callback) {
        AdventureCameraScreen.shapePlayer((PlayerModel<?>) (Object) this, entity);
    }
}
