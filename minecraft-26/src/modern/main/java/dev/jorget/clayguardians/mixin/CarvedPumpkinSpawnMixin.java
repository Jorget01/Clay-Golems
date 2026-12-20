package dev.jorget.clayguardians.mixin;

import dev.jorget.clayguardians.ClayGuardians;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CarvedPumpkinBlock.class)
abstract class CarvedPumpkinSpawnMixin {
    // Let vanilla golems check their own patterns first.
    @Inject(method = "onPlace", at = @At("TAIL"))
    private void clayguardians$spawn(BlockState state, Level level, BlockPos pos,
                                    BlockState previous, boolean moved, CallbackInfo ci) {
        if (!(level instanceof ServerLevel server) || moved || previous.is(Blocks.CARVED_PUMPKIN)
                || !state.is(Blocks.CARVED_PUMPKIN) || !server.getBlockState(pos).is(Blocks.CARVED_PUMPKIN)) return;

        BlockPos base = pos.below();
        BlockState material = server.getBlockState(base);
        boolean fired = material.is(Blocks.TERRACOTTA);
        if (!fired && !material.is(Blocks.CLAY)) return;

        var guardian = ClayGuardians.GUARDIAN.create(server, EntitySpawnReason.MOB_SUMMONED);
        if (guardian == null) return;
        float yaw = state.getValue(HorizontalDirectionalBlock.FACING).toYRot();
        guardian.snapTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, yaw, 0.0f);
        guardian.setYHeadRot(yaw);
        guardian.setYBodyRot(yaw);
        guardian.setFired(fired);
        guardian.setPersistenceRequired();
        guardian.establishHome(base);

        guardian.playActivation();
        if (!server.addFreshEntity(guardian)) return;
        server.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        server.setBlock(base, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        server.updateNeighborsAt(pos, Blocks.AIR);
        server.updateNeighborsAt(base, Blocks.AIR);
        server.levelEvent(2001, base, Block.getId(material));
        server.playSound(null, base, SoundEvents.DECORATED_POT.placeSound().orElseThrow().value(), SoundSource.BLOCKS, 0.9f, 0.86f);
    }
}
