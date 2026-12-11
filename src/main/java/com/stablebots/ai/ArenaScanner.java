package com.stablebots.ai;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.Random;

/** Reads the terrain so bots use cover, high ground and open space instead of fighting in one spot. */
public final class ArenaScanner {
    private ArenaScanner() {}

    public enum Mode { COVER, HIGH_GROUND, FLANK }

    public static Vec3d pick(ServerWorld w, Vec3d me, Vec3d threat, Mode mode, Random r) {
        Vec3d best = null; double bestScore = -1e9;
        for (int i = 0; i < 16; i++) {
            double ang = i * Math.PI / 8 + r.nextDouble() * 0.3, rad = 3 + r.nextDouble() * 5;
            BlockPos g = ground(w, BlockPos.ofFloored(me.x + Math.cos(ang) * rad, me.y, me.z + Math.sin(ang) * rad));
            if (g == null) continue;
            Vec3d c = new Vec3d(g.getX() + .5, g.getY(), g.getZ() + .5);
            double score = (c.y - me.y) * (mode == Mode.HIGH_GROUND ? 2.5 : 0.7);
            boolean los = clear(w, c.add(0, 1.6, 0), threat.add(0, 1.6, 0));
            if (mode == Mode.COVER) score += los ? -3 : 4;
            double away = c.distanceTo(threat) - me.distanceTo(threat);
            if (mode == Mode.COVER) score += away * 0.6;
            else score -= Math.abs(c.distanceTo(threat) - 3.5) * 0.3;
            int open = openNeighbours(w, g);
            if (open < 3) score -= 3;      // don't back into corners
            score += open * 0.15 + r.nextDouble();
            if (score > bestScore) { bestScore = score; best = c; }
        }
        return best;
    }

    /** True if stepping along dir (unit vector) from pos won't walk off an edge or into lava/fire. */
    public static boolean safeStep(ServerWorld w, Vec3d pos, Vec3d dir) {
        if (dir.lengthSquared() < 1e-4) return true;
        Vec3d n = dir.normalize();
        BlockPos ahead = BlockPos.ofFloored(pos.x + n.x * 1.3, pos.y, pos.z + n.z * 1.3);
        for (int dy = 0; dy >= -3; dy--) {
            BlockPos p = ahead.add(0, dy, 0);
            BlockState s = w.getBlockState(p);
            if (hazard(s)) return false;
            if (s.isSolidBlock(w, p)) return true;
        }
        return false; // 3+ block drop
    }

    private static BlockPos ground(ServerWorld w, BlockPos start) {
        for (int dy = 2; dy >= -3; dy--) {
            BlockPos p = start.add(0, dy, 0);
            BlockState below = w.getBlockState(p.down());
            if (below.isSolidBlock(w, p.down()) && !hazard(below)
                    && w.getBlockState(p).isAir() && w.getBlockState(p.up()).isAir()) return p;
        }
        return null;
    }

    private static int openNeighbours(ServerWorld w, BlockPos p) {
        int n = 0;
        int[][] d = {{1,0},{-1,0},{0,1},{0,-1},{1,1},{-1,-1},{1,-1},{-1,1}};
        for (int[] o : d) if (w.getBlockState(p.add(o[0], 0, o[1])).isAir() && w.getBlockState(p.add(o[0], 1, o[1])).isAir()) n++;
        return n;
    }

    public static boolean clear(ServerWorld w, Vec3d a, Vec3d b) {
        var hit = w.raycast(new RaycastContext(a, b, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, net.minecraft.block.ShapeContext.absent()));
        return hit.getType() == HitResult.Type.MISS;
    }

    private static boolean hazard(BlockState s) {
        return s.isOf(Blocks.LAVA) || s.isOf(Blocks.FIRE) || s.isOf(Blocks.SOUL_FIRE) || s.isOf(Blocks.MAGMA_BLOCK)
                || s.isOf(Blocks.CACTUS) || s.isOf(Blocks.SWEET_BERRY_BUSH) || s.isOf(Blocks.CAMPFIRE);
    }
}
