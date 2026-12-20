package dev.jorget.clayguardians.mixin;

import dev.jorget.clayguardians.Guardian;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractCubeMob.class)
abstract class CubeGolemContactMixin {
    @Shadow protected abstract boolean isDealsDamage();
    @Shadow protected abstract void dealDamage(LivingEntity target);

    @Inject(method = "push", at = @At("TAIL"))
    private void clayguardians$cubeContact(Entity entity, CallbackInfo ci) {
        AbstractCubeMob cube = (AbstractCubeMob) (Object) this;
        if (cube.level() instanceof ServerLevel && Guardian.isHostileCube(cube.getType()) && entity instanceof Guardian guardian
                && guardian.fired() && cube.getTarget() == guardian && isDealsDamage()) {
            dealDamage(guardian);
        }
    }
}
