package dev.jorget.clayguardians;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;

/** Raw clay avoids rain without changing the existing wet damage or home logic. */
final class SeekRainShelterGoal extends Goal {
    private static final int SEARCH_RADIUS = 9;
    private static final int MAX_ROOF_HEIGHT = 18;
    private static final int MAX_PATH_ATTEMPTS = 18;
    private static final int PATH_TICKS = 125;
    private static final double SPEED = 1.18;

    private final Guardian guardian;
    private BlockPos destination;
    private Path route;
    private long nextSearch;
    private long travelDeadline;
    private boolean waiting;

    SeekRainShelterGoal(Guardian guardian) {
        this.guardian = guardian;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    private boolean active(ServerLevel level) {
        BlockPos at = guardian.blockPosition();
        return !guardian.fired() && guardian.isAlive() && level.isRaining()
            && level.hasChunkAt(at)
            && level.getBiome(at).value().getPrecipitationAt(at, level.getSeaLevel()) == Biome.Precipitation.RAIN;
    }

    @Override public boolean canUse() {
        if (!(guardian.level() instanceof ServerLevel level) || !active(level)) return false;
        BlockPos here = guardian.blockPosition();
        if (covered(level, here)) {
            destination = here;
            route = null;
            waiting = true;
            return true;
        }
        long now = level.getGameTime();
        if (now < nextSearch) return false;
        nextSearch = now + 30 + guardian.getRandom().nextInt(11);

        var candidates = new ArrayList<BlockPos>();
        for (BlockPos p : BlockPos.betweenClosed(here.offset(-SEARCH_RADIUS, -2, -SEARCH_RADIUS),
                                                here.offset(SEARCH_RADIUS, 2, SEARCH_RADIUS))) {
            if (here.distSqr(p) > SEARCH_RADIUS * SEARCH_RADIUS || p.equals(here)
                    || (guardian.hasHome() && !guardian.isWithinHome(p))
                    || !standable(level, p) || !covered(level, p)) continue;
            candidates.add(p.immutable());
        }
        candidates.sort(Comparator.comparingDouble(p -> here.distSqr(p)));
        int attempts = 0;
        for (BlockPos p : candidates) {
            if (++attempts > MAX_PATH_ATTEMPTS) break;
            Path path = guardian.getNavigation().createPath(p, 0);
            if (path == null || !path.canReach() || path.getNodeCount() == 0
                    || !p.equals(path.getNodePos(path.getNodeCount() - 1))) continue;
            boolean usable = true;
            for (int i = 0; i < path.getNodeCount(); i++) {
                BlockPos step = path.getNodePos(i);
                if (!level.hasChunkAt(step) || (guardian.hasHome() && !guardian.isWithinHome(step))
                        || !level.getFluidState(step).isEmpty()) {
                    usable = false;
                    break;
                }
            }
            if (!usable) continue;
            destination = p;
            route = path;
            waiting = false;
            return true;
        }
        return false;
    }

    @Override public void start() {
        var navigation = guardian.getNavigation();
        if (waiting) navigation.stop();
        else {
            travelDeadline = guardian.level().getGameTime() + PATH_TICKS;
            if (!navigation.moveTo(route, SPEED)) travelDeadline = 0;
        }
    }

    @Override public boolean canContinueToUse() {
        if (!(guardian.level() instanceof ServerLevel level) || !active(level)) return false;
        if (waiting) return covered(level, guardian.blockPosition());
        if (destination == null || !covered(level, destination)) return false;
        // The last real movement step can complete the path before this goal's next tick.
        if (covered(level, guardian.blockPosition())) return true;
        return level.getGameTime() < travelDeadline && !guardian.getNavigation().isDone();
    }

    @Override public void tick() {
        if (!waiting && guardian.level() instanceof ServerLevel level && covered(level, guardian.blockPosition())) {
            waiting = true;
            guardian.getNavigation().stop();
        }
    }

    @Override public void stop() {
        guardian.getNavigation().stop();
        waiting = false;
        route = null;
        destination = null;
    }

    private static boolean standable(ServerLevel level, BlockPos p) {
        if (!level.hasChunkAt(p)) return false;
        var below = p.below();
        var upper = p.above();
        var floor = level.getBlockState(below);
        var feet = level.getBlockState(p);
        var head = level.getBlockState(upper);
        return floor.isFaceSturdy(level, below, Direction.UP) && floor.getFluidState().isEmpty()
            && feet.getFluidState().isEmpty() && head.getFluidState().isEmpty()
            && feet.getCollisionShape(level, p).isEmpty() && head.getCollisionShape(level, upper).isEmpty()
            && !feet.is(Blocks.FIRE) && !feet.is(Blocks.SOUL_FIRE) && !feet.is(Blocks.POWDER_SNOW);
    }

    private boolean covered(ServerLevel level, BlockPos p) {
        if (!level.hasChunkAt(p) || level.isRainingAt(p)
                || level.isRainingAt(p.above()) || !level.getFluidState(p).isEmpty()
                || (p.equals(guardian.blockPosition()) && guardian.isInWater())) return false;
        var above = new BlockPos.MutableBlockPos();
        for (int dy = 2; dy <= MAX_ROOF_HEIGHT; dy++) {
            above.set(p.getX(), p.getY() + dy, p.getZ());
            var roof = level.getBlockState(above);
            if (!roof.getCollisionShape(level, above).isEmpty() && roof.getFluidState().isEmpty()) return true;
        }
        return false;
    }
}
