package dev.understudy.world;

import dev.understudy.Config;
import dev.understudy.ModContent;
import dev.understudy.UnderstudyMod;
import dev.understudy.core.BookWriter;
import dev.understudy.core.Memory;
import dev.understudy.core.Mind;
import dev.understudy.core.Profile;
import dev.understudy.entity.UnderstudyEntity;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.WrittenBookContentComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.RawFilteredPair;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.UUID;

/**
 * The director. The creature is a record in the world save; the entity is only the body it is currently using.
 * That is why it can never despawn: losing the body (chunk unload, dimension change) does not lose the creature.
 */
public final class Haunting {
    private static Haunting current;

    public final MinecraftServer server;
    private final HauntState state;
    public final Memory memory;
    public final Mind mind;
    private final Evidence evidence;
    private long arriveAt;
    /** Ticks of server uptime; unlike world time it cannot be changed by sleeping or /time. */
    public long ticks;

    private Haunting(MinecraftServer server) {
        this.server = server;
        this.state = server.getOverworld().getPersistentStateManager().getOrCreate(HauntState.TYPE);
        this.memory = state.memory;
        this.mind = new Mind(new java.util.Random());
        this.evidence = new Evidence(this);
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> current = new Haunting(server));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> current = null);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (current != null && current.server == server) current.tick();
        });
    }

    public static Haunting get() {
        return current;
    }

    public void changed() {
        state.markDirty();
    }

    public ServerPlayerEntity subject() {
        return memory.subject == null ? null : server.getPlayerManager().getPlayer(memory.subject);
    }

    public Profile subjectProfile() {
        return memory.subject == null ? null : memory.profile(memory.subject);
    }

    public boolean isBody(Entity entity) {
        return entity.getUuid().equals(memory.body);
    }

    public UnderstudyEntity body() {
        if (memory.body == null) return null;
        for (ServerWorld world : server.getWorlds()) {
            if (world.getEntity(memory.body) instanceof UnderstudyEntity e && !e.isRemoved()) return e;
        }
        return null;
    }

    private static boolean prey(ServerPlayerEntity p) {
        return !p.isSpectator() && !p.isCreative() && p.isAlive();
    }

    private void tick() {
        ticks++;
        evidence.tickSounds();
        if (ticks % 20 != 0) return;
        changed();
        long now = server.getOverworld().getTime();

        if (memory.dead) {
            if (Config.returnsAfterDays > 0 && now - memory.diedAt > Config.returnsAfterDays * 24000L) {
                memory.dead = false;
                memory.health = -1;
                memory.body = null;
            }
            return;
        }

        chooseSubject(now);
        ServerPlayerEntity subject = subject();
        if (subject == null) return;
        Profile profile = subjectProfile();
        Mind.Stage next = Mind.progress(memory.stage, profile, Config.pace);
        if (next != memory.stage) {
            memory.stage = next;
            UnderstudyMod.LOG.debug("The Understudy reaches stage {}", next);
        }

        if (!prey(subject)) return;
        keepBody(subject);
        if (Config.evidence) evidence.consider(subject, profile);
        considerBook(subject, profile, now);
    }

    /** Stays with one person. Only moves on if they have been gone for half an hour and someone else is here. */
    private void chooseSubject(long now) {
        if (subject() != null) {
            memory.subjectLastOnline = now;
            return;
        }
        if (memory.subject != null && now - memory.subjectLastOnline < 36000) return;
        ServerPlayerEntity best = null;
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            if (!prey(p)) continue;
            if (best == null || memory.profile(p.getUuid()).observedTicks
                    > memory.profile(best.getUuid()).observedTicks) best = p;
        }
        if (best != null) {
            memory.subject = best.getUuid();
            memory.subjectLastOnline = now;
        }
    }

    private void keepBody(ServerPlayerEntity subject) {
        ServerWorld world = (ServerWorld) subject.getEntityWorld();
        UnderstudyEntity body = body();
        if (body != null) {
            if (body.isDying()) return;
            boolean elsewhere = body.getEntityWorld() != world;
            double limit = Math.max(96, memory.stage.maxDist * 2.0);
            boolean lost = !elsewhere && (body.squaredDistanceTo(subject) > limit * limit
                    || !world.shouldTickEntityAt(body.getBlockPos()));
            if (!elsewhere && !lost) return;
            ServerWorld bodyWorld = (ServerWorld) body.getEntityWorld();
            if (Senses.anyoneSees(bodyWorld, new Vec3d(body.getX(), body.getY(), body.getZ()), 2.9)) return;
            memory.health = body.getHealth();
            body.discard();
            memory.body = null;
            // following through a portal takes it a while, less the better it knows you
            arriveAt = ticks + (elsewhere ? 1200 - memory.stage.ordinal() * 200 : 40);
            return;
        }
        if (ticks < arriveAt) return;
        BlockPos spot = Senses.hiddenSpot(subject, new Vec3d(subject.getX(), subject.getY(), subject.getZ()),
                memory.stage.minDist, memory.stage.maxDist);
        if (spot == null && memory.stage.minDist > 12) {
            spot = Senses.hiddenSpot(subject, new Vec3d(subject.getX(), subject.getY(), subject.getZ()), 12, 40);
        }
        if (spot != null) manifest(world, spot);
    }

    /** Gives the creature a body at the spot, replacing any current one. */
    public UnderstudyEntity manifest(ServerWorld world, BlockPos spot) {
        UnderstudyEntity old = body();
        if (old != null) {
            memory.health = old.getHealth();
            old.discard();
        }
        UnderstudyEntity e = ModContent.UNDERSTUDY.create(world, SpawnReason.EVENT);
        if (e == null) return null;
        e.refreshPositionAndAngles(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0, 0);
        if (memory.health > 0) e.setHealth(memory.health);
        memory.body = e.getUuid();
        world.spawnEntity(e);
        changed();
        return e;
    }

    private void considerBook(ServerPlayerEntity subject, Profile profile, long now) {
        if (memory.stage.ordinal() < Mind.Stage.SHADOW.ordinal() || profile.knowledge() < 35) return;
        boolean newStage = memory.stage.ordinal() > memory.stageOfLastBook;
        boolean update = memory.stage.ordinal() >= Mind.Stage.INTIMATE.ordinal() && now - memory.lastBook > 72000;
        if (!newStage && !update) return;

        ServerWorld world = (ServerWorld) subject.getEntityWorld();
        Profile.Pos home = profile.home();
        BlockPos spot = null;
        if (home != null && home.dim().equals(Observer.dimension(world))) {
            BlockPos h = new BlockPos(home.x(), home.y(), home.z());
            double away = subject.squaredDistanceTo(Vec3d.ofCenter(h));
            if (away > 144 && away < 128 * 128) spot = Evidence.hiddenFloorNear(world, h, 4, subject);
        } else {
            spot = Senses.hiddenSpot(subject, new Vec3d(subject.getX(), subject.getY(), subject.getZ()), 6, 14);
        }
        if (spot == null) return;
        dropBook(world, Vec3d.ofBottomCenter(spot));
        memory.stageOfLastBook = memory.stage.ordinal();
        memory.lastBook = now;
    }

    public ItemStack makeBook() {
        Profile profile = subjectProfile();
        if (profile == null) return ItemStack.EMPTY;
        BookWriter.Book book = BookWriter.write(profile, memory.stage, ++memory.booksLeft);
        List<RawFilteredPair<Text>> pages = book.pages().stream()
                .map(s -> RawFilteredPair.of((Text) Text.literal(s))).toList();
        ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
        stack.set(DataComponentTypes.WRITTEN_BOOK_CONTENT, new WrittenBookContentComponent(
                RawFilteredPair.of(book.title()), book.author(), 0, pages, true));
        return stack;
    }

    public void dropBook(ServerWorld world, Vec3d at) {
        ItemStack stack = makeBook();
        if (stack.isEmpty()) return;
        ItemEntity item = new ItemEntity(world, at.x, at.y + 0.2, at.z, stack, 0, 0, 0);
        item.setNeverDespawn();
        world.spawnEntity(item);
        changed();
    }

    /** It saw them looking at it. */
    public void spotted(UUID viewer) {
        Profile p = memory.profile(viewer);
        p.timesSeen++;
        mind.spotted();
    }

    public void died(ServerWorld world) {
        memory.dead = true;
        memory.diedAt = server.getOverworld().getTime();
        changed();
    }
}
