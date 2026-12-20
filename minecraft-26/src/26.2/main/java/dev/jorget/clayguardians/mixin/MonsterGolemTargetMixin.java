package dev.jorget.clayguardians.mixin;

import dev.jorget.clayguardians.Guardian;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
abstract class MonsterGolemTargetMixin {
    @Shadow @Final protected GoalSelector targetSelector;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void clayguardians$targetFiredGolems(EntityType<?> type, Level level, CallbackInfo ci) {
        Mob mob = (Mob) (Object) this;
        if (!(level instanceof ServerLevel) || (!(mob instanceof Monster)
                && !Guardian.isHostileCube(type))
                || mob instanceof Creeper || mob instanceof NeutralMob) return;

        // Vanilla retaliation and the usual higher-priority targets still win.
        targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(
                mob, Guardian.class, 10, true, false,
                (target, server) -> target instanceof Guardian guardian && guardian.fired()
        ));
    }
}
