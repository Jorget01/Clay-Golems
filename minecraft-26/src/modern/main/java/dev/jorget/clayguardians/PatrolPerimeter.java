package dev.jorget.clayguardians;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;

/** Finds the loaded, walkable outside of a nearby enclosure at a single standing height. */
final class PatrolPerimeter {
    static final int RADIUS = 80;
    private static final int ENTRY_RADIUS = 4;
    private static final int UNLOADED = -1;
    private static final int OPEN = 0;
    private static final int FENCE = 1;
    private static final int[] DX = {1, 0, -1, 0};
    private static final int[] DZ = {0, 1, 0, -1};

    private PatrolPerimeter() { }

    interface Grid {
        int barrier(int x, int z);
        boolean walkable(int x, int z);
    }

    static List<BlockPos> find(ServerLevel level, BlockPos home) {
        final int y = home.getY();
        return find(new Grid() {
            @Override public int barrier(int x, int z) {
                var pos = new BlockPos(x, y, z);
                if (!level.hasChunkAt(pos)) return UNLOADED;
                var state = level.getBlockState(pos);
                // Open gates are deliberate openings in a persistent fence line, not missing blocks.
                return state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS)
                    || state.getBlock() instanceof FenceGateBlock ? FENCE : OPEN;
            }

            @Override public boolean walkable(int x, int z) {
                var pos = new BlockPos(x, y, z);
                if (!level.hasChunkAt(pos)) return false;
                var feet = level.getBlockState(pos);
                var headPos = pos.above();
                var head = level.getBlockState(headPos);
                var floorPos = pos.below();
                var floor = level.getBlockState(floorPos);
                return feet.getFluidState().isEmpty() && head.getFluidState().isEmpty()
                    && feet.getCollisionShape(level, pos).isEmpty()
                    && head.getCollisionShape(level, headPos).isEmpty()
                    && !feet.is(Blocks.FIRE) && !feet.is(Blocks.SOUL_FIRE) && !feet.is(Blocks.POWDER_SNOW)
                    && floor.getFluidState().isEmpty() && floor.isFaceSturdy(level, floorPos, Direction.UP);
            }
        }, home);
    }

    /** Package-private pure entry point for fixtures, using real coordinates and BlockPos results. */
    static List<BlockPos> find(Grid grid, BlockPos home) {
        var planner = new Planner(grid, home);
        var origin = new Cell(home.getX(), home.getZ());
        if (planner.kind(origin) == UNLOADED) return List.of();

        // When the home is just outside its gate, try directly beside nearby actual fence blocks.
        var candidates = new HashSet<Cell>();
        for (int x = -ENTRY_RADIUS; x <= ENTRY_RADIUS; x++) {
            for (int z = -ENTRY_RADIUS; z <= ENTRY_RADIUS; z++) {
                Cell fence = origin.plus(x, z);
                if (planner.kind(fence) != FENCE) continue;
                for (int i = 0; i < 4; i++) {
                    Cell adjacent = fence.plus(DX[i], DZ[i]);
                    if (planner.kind(adjacent) == OPEN) candidates.add(adjacent);
                }
            }
        }
        // A home well inside a large plot need not be near any fence.
        var ordered = new ArrayList<>(candidates);
        ordered.sort(Comparator.comparingLong(origin::distance)
            .thenComparingInt(Cell::x).thenComparingInt(Cell::z));
        if (planner.kind(origin) == OPEN) {
            ordered.remove(origin);
            ordered.addFirst(origin);
        }
        for (Cell seed : ordered) {
            if (planner.rejected.contains(seed)) continue;
            Set<Cell> inside = planner.enclosed(seed);
            if (inside.isEmpty()) continue;
            List<BlockPos> path = planner.outside(inside, origin);
            if (!path.isEmpty()) return path;
            planner.rejected.addAll(inside);
        }
        return List.of();
    }

    private record Cell(int x, int z) {
        Cell plus(int dx, int dz) { return new Cell(x + dx, z + dz); }
        long distance(Cell other) {
            long xDelta = (long)x - other.x, zDelta = (long)z - other.z;
            return xDelta * xDelta + zDelta * zDelta;
        }
    }

    /** Clockwise directed grid edge with the enclosed area on its right. */
    private record Edge(Cell corner, int heading) {
        Cell end() { return corner.plus(DX[heading], DZ[heading]); }
        Cell outside() {
            return switch (heading) {
                case 0 -> corner.plus(0, -1);
                case 1 -> corner;
                case 2 -> corner.plus(-1, 0);
                default -> corner.plus(-1, -1);
            };
        }
    }

    private static final class Planner {
        private final Grid grid;
        private final BlockPos home;
        private final Map<Cell, Integer> cache = new HashMap<>();
        private final Set<Cell> rejected = new HashSet<>();
        Planner(Grid grid, BlockPos home) { this.grid = grid; this.home = home; }

        int kind(Cell c) {
            if (Math.abs((long)c.x - home.getX()) > RADIUS
                    || Math.abs((long)c.z - home.getZ()) > RADIUS) return UNLOADED;
            return cache.computeIfAbsent(c, p -> grid.barrier(p.x, p.z));
        }

        Set<Cell> enclosed(Cell seed) {
            var inside = new HashSet<Cell>();
            var queue = new ArrayDeque<Cell>();
            queue.add(seed);
            inside.add(seed);
            boolean leaks = false;
            while (!queue.isEmpty()) {
                Cell c = queue.removeFirst();
                // Unconnected diagonal corners can be gaps, not magically invisible fence segments.
                for (int x = -1; x <= 1; x++) {
                    for (int z = -1; z <= 1; z++) {
                        if (x == 0 && z == 0) continue;
                        Cell next = c.plus(x, z);
                        int k = kind(next);
                        if (k == UNLOADED || rejected.contains(next)) leaks = true;
                        else if (k == OPEN && inside.add(next)) queue.addLast(next);
                    }
                }
            }
            if (!leaks) return inside;
            rejected.addAll(inside);
            return Set.of();
        }

        List<BlockPos> outside(Set<Cell> inside, Cell origin) {
            var occupied = new HashSet<>(inside);
            for (Cell c : inside) {
                for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                    Cell p = c.plus(x, z);
                    if (kind(p) == FENCE) occupied.add(p);
                }
            }
            // Its northernmost edge is necessarily on the exterior, not on an inner hole.
            Cell firstCell = occupied.stream().min(Comparator.comparingInt(Cell::z)
                .thenComparingInt(Cell::x)).orElseThrow();
            var first = new Edge(firstCell, 0);
            var edge = first;
            var visited = new HashSet<Edge>();
            var route = new ArrayList<Cell>();
            do {
                if (!visited.add(edge)) return List.of();
                Cell step = edge.outside();
                if (!walkable(step)) return List.of();
                if (!route.isEmpty() && !append(route, step, occupied)) return List.of();
                if (route.isEmpty()) route.add(step);

                Cell nextCorner = edge.end();
                Edge next = null;
                // Right turn first at a shared vertex keeps the enclosed area on our right.
                for (int turn : new int[]{1, 0, 3, 2}) {
                    Edge proposed = new Edge(nextCorner, (edge.heading + turn) & 3);
                    if (!occupied.contains(proposed.outside()) && occupied.contains(inner(proposed))) {
                        next = proposed;
                        break;
                    }
                }
                if (next == null) return List.of();
                edge = next;
            } while (!edge.equals(first));
            if (!append(route, route.getFirst(), occupied)) return List.of();
            if (route.getLast().equals(route.getFirst())) route.removeLast();
            if (route.size() < 4) return List.of();

            int nearest = 0;
            for (int i = 1; i < route.size(); i++) {
                if (origin.distance(route.get(i)) < origin.distance(route.get(nearest))) nearest = i;
            }
            var result = new ArrayList<BlockPos>(route.size());
            for (int i = 0; i < route.size(); i++) {
                Cell c = route.get((nearest + i) % route.size());
                result.add(new BlockPos(c.x, home.getY(), c.z));
            }
            return List.copyOf(result);
        }

        private boolean walkable(Cell c) {
            return kind(c) == OPEN && grid.walkable(c.x, c.z);
        }

        private boolean append(ArrayList<Cell> path, Cell next, Set<Cell> occupied) {
            Cell last = path.getLast();
            if (last.equals(next)) return true;
            int dx = next.x - last.x, dz = next.z - last.z;
            if (Math.abs(dx) == 1 && Math.abs(dz) == 1) {
                Cell a = last.plus(dx, 0), b = last.plus(0, dz);
                if (!occupied.contains(a) && walkable(a)) path.add(a);
                else if (!occupied.contains(b) && walkable(b)) path.add(b);
                else return false;
            } else if (Math.abs(dx) + Math.abs(dz) != 1) return false;
            path.add(next);
            return true;
        }

        private Cell inner(Edge edge) {
            Cell out = edge.outside();
            return out.plus(DX[(edge.heading + 1) & 3], DZ[(edge.heading + 1) & 3]);
        }
    }
}
