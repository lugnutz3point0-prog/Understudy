package dev.understudy.world;

import dev.understudy.Config;
import dev.understudy.ModContent;
import dev.understudy.core.Mind;
import dev.understudy.core.Profile;
import dev.understudy.entity.UnderstudyEntity;
import net.minecraft.block.BlockState;
import net.minecraft.block.DoorBlock;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.rule.GameRules;

import java.util.ArrayList;
import java.util.List;

/** Small, quiet, non-destructive signs that something was here. */
final class Evidence {
    private record Pending(long at, ServerWorld world, Vec3d pos, SoundEvent sound, float volume, float pitch) {}

    private final Haunting haunting;
    private final List<Pending> sounds = new ArrayList<>();
    private Vec3d lastSubjectPos;
    private int moving;
    private long quietUntil;

    Evidence(Haunting haunting) {
        this.haunting = haunting;
    }

    void tickSounds() {
        sounds.removeIf(p -> {
            if (haunting.ticks < p.at) return false;
            p.world.playSound(null, p.pos.x, p.pos.y, p.pos.z, p.sound, SoundCategory.HOSTILE, p.volume, p.pitch);
            return true;
        });
    }

    /** Called once a second. */
    void consider(ServerPlayerEntity subject, Profile profile) {
        Mind.Stage stage = haunting.memory.stage;
        ServerWorld world = (ServerWorld) subject.getEntityWorld();
        Vec3d pos = new Vec3d(subject.getX(), subject.getY(), subject.getZ());
        double step = lastSubjectPos == null ? 0 : pos.distanceTo(lastSubjectPos);
        lastSubjectPos = pos;
        boolean stopped = step < 0.3 && moving >= 5;
        moving = step > 2 ? moving + 1 : 0;

        if (stage == Mind.Stage.UNSEEN) return;
        var random = subject.getRandom();

        // They stop walking; the footsteps behind them take a moment longer to stop.
        if (stopped && haunting.ticks > quietUntil && random.nextInt(4) == 0 && subject.isOnGround()) {
            echoSteps(subject, world);
            rest(900);
            return;
        }

        UnderstudyEntity body = haunting.body();
        if (body != null && !body.isDying() && stage.ordinal() >= Mind.Stage.SHADOW.ordinal() && step < 0.3
                && body.squaredDistanceTo(subject) < 14 * 14 && random.nextInt(25) == 0
                && !Senses.sees(subject, body.getEyePos())) {
            world.playSound(null, body.getX(), body.getEyeY(), body.getZ(), ModContent.BREATH,
                    SoundCategory.HOSTILE, 0.5f, 0.85f + random.nextFloat() * 0.2f);
        }

        // Everything below happens at home while they are away from it.
        long now = world.getTime();
        if (now - haunting.memory.lastEvidence < 12000 - stage.ordinal() * 2000L) return;
        Profile.Pos home = profile.home();
        if (home == null || !home.dim().equals(Observer.dimension(world))) return;
        BlockPos h = new BlockPos(home.x(), home.y(), home.z());
        double away = pos.squaredDistanceTo(Vec3d.ofCenter(h));
        if (away < 24 * 24 || away > 128 * 128 || !world.shouldTickEntityAt(h) || random.nextInt(10) != 0) return;

        boolean done = switch (random.nextInt(stage.ordinal() >= Mind.Stage.SHADOW.ordinal() ? 3 : 1)) {
            case 0 -> openDoor(world, h, subject, profile);
            case 1 -> tally(world, h, subject, profile, "I left a count by where you live.");
            default -> gift(world, h, subject, profile);
        };
        if (done) haunting.memory.lastEvidence = now;
    }

    private void rest(int ticks) {
        quietUntil = haunting.ticks + ticks;
    }

    private void echoSteps(ServerPlayerEntity subject, ServerWorld world) {
        double yaw = Math.toRadians(subject.getYaw());
        double bx = Math.sin(yaw), bz = -Math.cos(yaw); // behind
        for (int i = 0; i < 3; i++) {
            double r = 7 - i * 0.9;
            Vec3d at = new Vec3d(subject.getX() + bx * r, subject.getY(), subject.getZ() + bz * r);
            BlockState under = world.getBlockState(BlockPos.ofFloored(at.x, at.y - 0.5, at.z));
            if (under.isAir()) continue;
            sounds.add(new Pending(haunting.ticks + 8 + i * 9L, world, at, under.getSoundGroup().getStepSound(),
                    0.45f, 0.75f));
        }
    }

    private boolean openDoor(ServerWorld world, BlockPos home, ServerPlayerEntity subject, Profile profile) {
        for (BlockPos p : BlockPos.iterateOutwards(home, 8, 3, 8)) {
            BlockState s = world.getBlockState(p);
            if (!s.isIn(BlockTags.WOODEN_DOORS) || !(s.getBlock() instanceof DoorBlock door) || door.isOpen(s)) continue;
            if (Senses.anyoneSees(world, Vec3d.ofBottomCenter(p), 1.8)) continue;
            door.setOpen(null, world, s, p.toImmutable(), true);
            profile.event("visit", "I opened a door at " + p.getX() + ", " + p.getY() + ", " + p.getZ()
                    + " while you were out.", Observer.pos(world, p));
            return true;
        }
        return false;
    }

    boolean tally(ServerWorld world, BlockPos near, ServerPlayerEntity subject, Profile profile, String note) {
        if (!Config.blockMarks || !world.getGameRules().getValue(GameRules.DO_MOB_GRIEFING)) return false;
        BlockPos spot = hiddenFloorNear(world, near, 6, subject);
        if (spot == null) return false;
        int count = haunting.memory.tallies % 5 + 1;
        world.setBlockState(spot, ModContent.TALLY.getDefaultState().with(TallyBlock.COUNT, count));
        haunting.memory.tallies++;
        profile.event("visit", note, Observer.pos(world, spot));
        return true;
    }

    private boolean gift(ServerWorld world, BlockPos home, ServerPlayerEntity subject, Profile profile) {
        var favourite = Profile.top(profile.mined);
        if (favourite == null) return false;
        ItemStack stack = new ItemStack(Registries.BLOCK.get(Identifier.of(favourite.getKey())));
        BlockPos spot = hiddenFloorNear(world, home, 5, subject);
        if (stack.isEmpty() || spot == null) return false;
        ItemEntity item = new ItemEntity(world, spot.getX() + 0.5, spot.getY() + 0.1, spot.getZ() + 0.5, stack,
                0, 0, 0);
        world.spawnEntity(item);
        profile.event("gift", favourite.getKey(), Observer.pos(world, spot));
        return true;
    }

    /** An empty, supported block near the position that nobody is looking at. */
    static BlockPos hiddenFloorNear(ServerWorld world, BlockPos centre, int radius, ServerPlayerEntity player) {
        var random = player.getRandom();
        for (int i = 0; i < 40; i++) {
            BlockPos p = centre.add(random.nextInt(radius * 2 + 1) - radius, random.nextInt(5) - 2,
                    random.nextInt(radius * 2 + 1) - radius);
            if (!world.shouldTickEntityAt(p) || !world.getBlockState(p).isAir()) continue;
            if (!world.getBlockState(p.down()).isSideSolidFullSquare(world, p.down(), Direction.UP)) continue;
            if (Senses.anyoneSees(world, Vec3d.ofBottomCenter(p), 0.3)) continue;
            return p;
        }
        return null;
    }
}
