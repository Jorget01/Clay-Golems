package dev.jorget.clayguardians;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

final class GuardianFigurine extends Item {
    private final boolean fired;

    GuardianFigurine(Properties properties, boolean fired) {
        super(properties);
        this.fired = fired;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getClickedFace() != Direction.UP) return InteractionResult.PASS;
        BlockPos at = context.getClickedPos().above();
        var level = context.getLevel();
        var player = context.getPlayer();
        if (player == null || !level.getBlockState(at).canBeReplaced()) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;

        Guardian guardian = ClayGuardians.GUARDIAN.create(server, EntitySpawnReason.SPAWN_ITEM_USE);
        if (guardian == null) return InteractionResult.FAIL;
        guardian.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, player.getYRot() + 180.0f, 0);
        if (!server.noCollision(guardian) || !server.getEntities(guardian, guardian.getBoundingBox(),
                entity -> !entity.isSpectator() && entity.isAlive() && entity.isPushable()).isEmpty()) {
            return InteractionResult.FAIL;
        }
        guardian.setFired(fired);
        guardian.setPersistenceRequired();
        guardian.establishHome(at);
        guardian.playActivation();
        if (!server.addFreshEntity(guardian)) return InteractionResult.FAIL;
        if (!player.getAbilities().instabuild) context.getItemInHand().shrink(1);
        server.playSound(null, at, SoundEvents.DECORATED_POT.placeSound().orElseThrow().value(), SoundSource.BLOCKS, 0.9f, 0.86f);
        return InteractionResult.SUCCESS;
    }
}
