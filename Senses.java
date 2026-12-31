package dev.understudy.world;

import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.RaycastContext;

/** What players can see, and where a tall thing can stand without being seen. */
public final class Senses {
    private static final double SIGHT = 96;

    /** True if this player has the point on screen with nothing opaque in the way. */
    public static boolean sees(ServerPlayerEntity player, Vec3d point) {
        ServerWorld world = (ServerWorld) player.getEntityWorld();
        Vec3d eye = player.getEyePos();
        Vec3d to = point.subtract(eye);
        double dist = to.length();
        if (dist > SIGHT) return false;
        // half of a wide horizontal field of view, a little generous
        if (dist > 1.5 && player.getRotationVec(1).dotProduct(to.multiply(1 / dist)) < 0.5) return false;
        if (dist > 20 && world.getLightLevel(BlockPos.ofFloored(point)) <= 3
                && !player.hasStatusEffect(StatusEffects.NIGHT_VISION)) return false;
        return clear(world, eye, point, player);
    }

    public static boolean clear(ServerWorld world, Vec3d from, Vec3d to, Entity viewer) {
        return world.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.VISUAL,
                RaycastContext.FluidHandling.NONE, viewer)).getType() == HitResult.Type.MISS;
    }

    /** Would anyone see a body standing with its feet here? */
    public static boolean anyoneSees(ServerWorld world, Vec3d feet, double height) {
        for (ServerPlayerEntity player : world.getServer().getPlayerManager().getPlayerList()) {
            if (player.getEntityWorld() != world || player.isSpectator()) continue;
            if (sees(player, feet.add(0, height * 0.95, 0)) || sees(player, feet.add(0, height * 0.55, 0))
                    || sees(player, feet.add(0, 0.2, 0))) return true;
        }
        return false;
    }

    public static boolean standable(ServerWorld world, BlockPos feet) {
        if (!world.shouldTickEntityAt(feet)) return false; // never load or wake chunks
        BlockPos below = feet.down();
        if (!world.getBlockState(below).isSideSolidFullSquare(world, below, Direction.UP)) return false;
        if (!world.getFluidState(feet).isEmpty()) return false;
        return world.isSpaceEmpty(new Box(feet.getX() + 0.2, feet.getY(), feet.getZ() + 0.2,
                feet.getX() + 0.8, feet.getY() + 1.95, feet.getZ() + 0.8));
    }

    /**
     * A hidden place between min and max blocks from the centre, preferring behind the player and in the dark.
     * Returns null if there is no such place right now.
     */
    public static BlockPos hiddenSpot(ServerPlayerEntity player, Vec3d centre, double min, double max) {
        ServerWorld world = (ServerWorld) player.getEntityWorld();
        Random random = player.getRandom();
        BlockPos best = null;
        double bestScore = -1;
        int found = 0;
        for (int i = 0; i < 48 && found < 6; i++) {
            double behind = Math.toRadians(player.getYaw() + 180 + (random.nextDouble() - 0.5) * 240);
            double r = min + random.nextDouble() * Math.max(1, max - min);
            int x = (int) Math.floor(centre.x - Math.sin(behind) * r);
            int z = (int) Math.floor(centre.z + Math.cos(behind) * r);
            int startY = (int) Math.floor(centre.y) + 6;
            for (int y = startY; y > startY - 16; y--) {
                BlockPos pos = new BlockPos(x, y, z);
                if (!standable(world, pos)) continue;
                Vec3d feet = Vec3d.ofBottomCenter(pos);
                if (anyoneSees(world, feet, 2.9)) break;
                found++;
                double score = random.nextDouble();
                if (world.getLightLevel(pos) < 6) score += 1;
                if (!clear(world, player.getEyePos(), feet.add(0, 2, 0), player)) score += 1;
                if (Math.abs(y - centre.y) < 3) score += 0.5;
                if (score > bestScore) {
                    bestScore = score;
                    best = pos;
                }
                break;
            }
        }
        return best;
    }
}
