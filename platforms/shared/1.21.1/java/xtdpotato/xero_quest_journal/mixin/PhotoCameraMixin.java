package xtdpotato.xero_quest_journal.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xtdpotato.xero_quest_journal.client.AdventureCameraScreen;
import xtdpotato.xero_quest_journal.client.AdventureTimeScreen;

@Mixin(Camera.class)
abstract class PhotoCameraMixin {
    @Shadow private boolean detached;
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void setPosition(Vec3 position);

    @Inject(method = "setup", at = @At("TAIL"))
    private void journalPhotoCamera(BlockGetter level, Entity entity, boolean thirdPerson, boolean mirror,
                                    float partialTick, CallbackInfo callback) {
        if (!(entity instanceof LivingEntity living)) return;
        var view = AdventureCameraScreen.viewFor(living);
        if (view != null) {
            detached = true;
            setRotation(view.yaw(), view.pitch());
            setPosition(view.position());
            return;
        }
        Camera camera = (Camera) (Object) this;
        var time = AdventureTimeScreen.camera(entity, camera.getPosition(), camera.getXRot());
        if (time != null) {
            detached = true;
            setRotation(camera.getYRot(), time.pitch());
            setPosition(time.position());
        }
    }
}
