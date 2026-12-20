package dev.jorget.clayguardians;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

final class GuardianWatch {
    static final int SMALL_RADIUS = 12;
    static final int WATCH_RANGE = 24;
    private static final int BELL_RANGE = 48;
    private static final double IMMEDIATE_RANGE_SQ = 4.5 * 4.5;
    private static final double SIGNAL_RANGE_SQ = 6 * 6;
    private static final int QUIET_TICKS = 120;

    private final Guardian guard;
    private List<BlockPos> route = List.of();
    private BlockPos routeHome;
    private int index;
    private int nextScan;
    private int retryWalkAt;
    private int nextBellSearch;
    private int lastThreat = Integer.MIN_VALUE / 2;
    private boolean signalled;
    private boolean onBellRun;
    private BlockPos nextSaved;
    private int bellRings;

    GuardianWatch(Guardian guard) { this.guard = guard; }
    Goal alarmGoal() { return new Alarm(); }
    Goal patrolGoal() { return new Patrol(); }
    boolean isAlarming() { return onBellRun; }
    boolean hasPatrolHere() { return !route.isEmpty() && guard.tickCount >= retryWalkAt; }
    BlockPos resumePoint() { return nextSaved; }
    void restorePoint(BlockPos resumePoint) { nextSaved = resumePoint; }
    int bellRings() { return bellRings; }
    void restoreBellRings(int count) { bellRings = count; }

    void reset() {
        route = List.of();
        routeHome = null;
        nextSaved = null;
        nextScan = 0;
        retryWalkAt = 0;
        onBellRun = false;
        signalled = false;
    }

    void tick(ServerLevel server) {
        if (guard.fired() && guard.hasHome() && guard.tickCount >= nextScan) {
            nextScan = guard.tickCount + (route.isEmpty() ? 200 : 550) + Math.floorMod(guard.getId(), 31);
            if (!guard.getHomePosition().equals(routeHome) || guard.getTarget() == null) {
                refresh(server);
            }
        }
        var target = guard.getTarget();
        if (onBellRun || target != null && target.isAlive()) lastThreat = guard.tickCount;
        if (guard.tickCount - lastThreat > QUIET_TICKS) signalled = false;
        if (onBellRun && (target == null || guard.distanceToSqr(target) > IMMEDIATE_RANGE_SQ)) {
            var near = server.getEntitiesOfClass(Mob.class, guard.getBoundingBox().inflate(4.5),
                    e -> guard.eligibleThreat(e) && guard.distanceToSqr(e) <= IMMEDIATE_RANGE_SQ
                         && guard.getSensing().hasLineOfSight(e)).stream()
                    .min(Comparator.comparingDouble(e -> guard.distanceToSqr(e)));
            near.ifPresent(guard::setTarget);
        }
    }

    private void refresh(ServerLevel server) {
        BlockPos home = guard.getHomePosition();
        boolean sameHome = home.equals(routeHome);
        var found = PatrolPerimeter.find(server, home);
        if (!found.equals(route)) {
            route = found;
            int restored = nextSaved == null || !sameHome && routeHome != null ? -1 : route.indexOf(nextSaved);
            index = restored >= 0 ? restored : nearestTo(guard.blockPosition());
            nextSaved = route.isEmpty() ? null : route.get(index);
            retryWalkAt = 0;
        }
        routeHome = home;
        int radius = SMALL_RADIUS;
        if (!route.isEmpty()) {
            double far = 0;
            for (var point : route) far = Math.max(far, home.distSqr(point));
            radius = (int) Math.ceil(Math.sqrt(far)) + SMALL_RADIUS + 1;
        }
        if (guard.getHomeRadius() != radius) guard.setHomeTo(home, radius);
    }

    private int nearestTo(BlockPos position) {
        double closest = Double.POSITIVE_INFINITY;
        int result = 0;
        for (int i = 0; i < route.size(); i++) {
            double distance = position.distSqr(route.get(i));
            if (distance < closest) {
                closest = distance;
                result = i;
            }
        }
        return result;
    }

    boolean inTerritory(BlockPos pos) {
        if (!guard.hasHome()) return true;
        var home = guard.getHomePosition();
        if (route.isEmpty()) return home.distSqr(pos) < SMALL_RADIUS * SMALL_RADIUS;
        if (Math.abs(home.getY() - pos.getY()) > 10 || !guard.isWithinHome(pos)) return false;
        boolean inside = false;
        BlockPos previous = route.getLast();
        for (BlockPos point : route) {
            if (pos.distSqr(point) <= SMALL_RADIUS * SMALL_RADIUS) return true;
            if ((point.getZ() > pos.getZ()) != (previous.getZ() > pos.getZ())
                    && pos.getX() < point.getX() + (previous.getX() - point.getX())
                    * (pos.getZ() - point.getZ()) / (double)(previous.getZ() - point.getZ())) inside = !inside;
            previous = point;
        }
        return inside;
    }

    private record BellPath(BlockPos bell, Path path) {}

    private BellPath nearestReachableBell(ServerLevel server) {
        BlockPos from = guard.blockPosition();
        var bells = new ArrayList<BlockPos>();
        for (int cx = (from.getX() - BELL_RANGE) >> 4; cx <= (from.getX() + BELL_RANGE) >> 4; cx++) {
            for (int cz = (from.getZ() - BELL_RANGE) >> 4; cz <= (from.getZ() + BELL_RANGE) >> 4; cz++) {
                var chunk = server.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (var entry : chunk.getBlockEntities().entrySet()) {
                    if (entry.getValue() instanceof BellBlockEntity && from.distSqr(entry.getKey()) <= BELL_RANGE * BELL_RANGE)
                        bells.add(entry.getKey().immutable());
                }
            }
        }
        bells.sort(Comparator.comparingDouble(from::distSqr));
        for (var pos : bells.subList(0, Math.min(7, bells.size()))) {
            Set<BlockPos> land = new HashSet<>();
            for (Direction side : Direction.Plane.HORIZONTAL) {
                for (int dy = -2; dy <= 0; dy++) {
                    var p = pos.relative(side).offset(0, dy, 0);
                    var chunk = server.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
                    if (chunk != null && chunk.getBlockState(p.below()).isFaceSturdy(server, p.below(), Direction.UP)
                            && chunk.getBlockState(p).getCollisionShape(server, p).isEmpty()
                            && chunk.getBlockState(p.above()).getCollisionShape(server, p.above()).isEmpty()
                            && chunk.getFluidState(p).isEmpty() && chunk.getFluidState(p.above()).isEmpty())
                        land.add(p);
                }
            }
            if (land.isEmpty()) continue;
            Path path = guard.getNavigation().createPath(land, 0);
            if (isLoadedPath(server, path)) return new BellPath(pos, path);
            // The vanilla default path limit is the target detection range, smaller than
            // the bell search. Try a bounded longer path to the best approach positions.
            for (var point : land.stream().sorted(Comparator.comparingDouble(from::distSqr)).limit(4).toList()) {
                path = guard.getNavigation().createPath(point, 0, BELL_RANGE + 12);
                if (isLoadedPath(server, path)) return new BellPath(pos, path);
            }
        }
        return null;
    }

    private static boolean isLoadedPath(ServerLevel server, Path path) {
        if (path == null || !path.canReach()) return false;
        for (int i = 0; i < path.getNodeCount(); i++) {
            var point = path.getNodePos(i);
            if (server.getChunkSource().getChunkNow(point.getX() >> 4, point.getZ() >> 4) == null)
                return false;
        }
        return true;
    }

    private final class Alarm extends Goal {
        private BellPath chosen;
        private LivingEntity observed;
        private int timeout;
        private boolean completed;
        Alarm() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse() {
            if (!(guard.level() instanceof ServerLevel server) || !guard.fired() || signalled
                    || guard.tickCount < nextBellSearch || !inTerritory(guard.blockPosition())) return false;
            LivingEntity target = guard.getTarget();
            if (target == null || !target.isAlive() || guard.distanceToSqr(target) < SIGNAL_RANGE_SQ
                    || !guard.getSensing().hasLineOfSight(target)) return false;
            nextBellSearch = guard.tickCount + 40;
            chosen = nearestReachableBell(server);
            if (chosen == null) return false;
            observed = target;
            return true;
        }
        @Override public void start() {
            onBellRun = true;
            completed = false;
            timeout = guard.tickCount + 460;
            guard.setAggressive(true);
            guard.getNavigation().moveTo(chosen.path(), 1.25);
        }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public boolean canContinueToUse() {
            var target = guard.getTarget();
            // The previously sighted hostile may naturally leave the mob's combat
            // tracking radius while it runs toward a distant bell.
            return chosen != null && observed != null && !observed.isRemoved() && observed.isAlive()
                    && !completed && guard.tickCount < timeout
                    && (target == null || !target.isAlive() || guard.distanceToSqr(target) > IMMEDIATE_RANGE_SQ);
        }
        @Override public void tick() {
            if (!(guard.level() instanceof ServerLevel server) || chosen == null) return;
            var bell = chosen.bell();
            var chunk = server.getChunkSource().getChunkNow(bell.getX() >> 4, bell.getZ() >> 4);
            if (chunk == null) { completed = true; return; }
            var block = chunk.getBlockState(bell).getBlock();
            if (!(block instanceof BellBlock bellBlock)) { completed = true; return; }
            if (guard.position().distanceToSqr(Vec3.atCenterOf(bell)) <= 6.25
                    && guard.position().distanceToSqr(Vec3.atBottomCenterOf(chosen.path().getTarget())) < 1.25) {
                if (chunk.getBlockEntity(bell) instanceof BellBlockEntity entity) {
                    boolean rang = !entity.shaking && bellBlock.attemptToRing(guard, server, bell, null);
                    if (rang || entity.shaking) {
                        signalled = true;
                        if (rang && bellRings < Integer.MAX_VALUE) bellRings++;
                        server.sendParticles(ParticleTypes.NOTE, bell.getX() + .5, bell.getY() + 1.15,
                                bell.getZ() + .5, 6, .28, .10, .28, .45);
                    }
                }
                completed = true;
            } else if (guard.getNavigation().isDone()) {
                completed = true;
            }
        }
        @Override public void stop() {
            onBellRun = false;
            guard.setAggressive(false);
            guard.getNavigation().stop();
            nextBellSearch = Math.max(nextBellSearch, guard.tickCount + 60);
            chosen = null;
            observed = null;
        }
    }

    private final class Patrol extends Goal {
        private int deadline;
        private boolean blocked;
        Patrol() { setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse() {
            return guard.fired() && guard.getTarget() == null && hasPatrolHere();
        }
        @Override public boolean canContinueToUse() { return !blocked && canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { blocked = false; advance(); }
        @Override public void tick() {
            if (blocked || route.isEmpty()) return;
            if (guard.tickCount >= deadline || guard.getNavigation().isDone()) advance();
        }
        private void advance() {
            if (route.isEmpty() || !(guard.level() instanceof ServerLevel server)) { blocked = true; return; }
            int size = route.size();
            int reached = index;
            for (int i = 0; i < 5; i++) {
                var near = route.get(reached);
                if (guard.position().distanceToSqr(Vec3.atBottomCenterOf(near)) > .90) break;
                reached = (reached + 1) % size;
            }
            int end = reached;
            // Group a few steps going straight. End at the bend, not across the fence.
            for (int i = 0; i < 3; i++) {
                var a = route.get((end + size - 1) % size);
                var b = route.get(end);
                var c = route.get((end + 1) % size);
                if (b.getX() - a.getX() != c.getX() - b.getX()
                        || b.getZ() - a.getZ() != c.getZ() - b.getZ()) break;
                end = (end + 1) % size;
            }
            BlockPos point = route.get(end);
            Path path = loadedPath(server, point);
            if (path == null && end != reached) {
                end = reached;
                point = route.get(end);
                path = loadedPath(server, point);
            }
            if (path == null) {
                blocked = true;
                retryWalkAt = guard.tickCount + 55;
                return;
            }
            index = end;
            nextSaved = point;
            deadline = guard.tickCount + 100;
            if (!guard.getNavigation().moveTo(path, .96)) {
                if (guard.position().distanceToSqr(Vec3.atBottomCenterOf(point)) <= 1.3) {
                    index = (index + 1) % size;
                } else {
                    blocked = true;
                    retryWalkAt = guard.tickCount + 55;
                }
            }
        }
        private Path loadedPath(ServerLevel server, BlockPos point) {
            if (server.getChunkSource().getChunkNow(point.getX() >> 4, point.getZ() >> 4) == null)
                return null;
            var path = guard.getNavigation().createPath(point, 0);
            return path != null && path.canReach() ? path : null;
        }
        @Override public void stop() { guard.getNavigation().stop(); }
    }
}
