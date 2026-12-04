package xtdpotato.xero_quest_journal.fabric.mixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xtdpotato.xero_quest_journal.core.runtime.AdventureTime;

@Mixin(Mob.class)
public abstract class AdventureMobSpawnMixin {
    @Inject(method = "checkSpawnRules", at = @At("HEAD"), cancellable = true)
    private void xero$checkTimeSkipSpawn(LevelAccessor world, MobSpawnType reason,
                                         CallbackInfoReturnable<Boolean> callback) {
        var mob = (Mob) (Object) this;
        if (world instanceof ServerLevelAccessor serverWorld && AdventureTime.blocksSpawn(mob,
                serverWorld.getLevel(), reason, mob.getX(), mob.getY(), mob.getZ())) {
            callback.setReturnValue(false);
        }
    }
}
