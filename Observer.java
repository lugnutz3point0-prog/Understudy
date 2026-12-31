package dev.understudy.world;

import dev.understudy.compat.VoiceActivity;
import dev.understudy.core.Profile;
import dev.understudy.entity.UnderstudyEntity;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Watches. Everything that ends up in a book passes through here. */
public final class Observer {
    private static final class Watch {
        float yaw;
        double x, y, z;
        int stillTicks;
        boolean eating;
    }

    private record Door(UUID player, ServerWorld world, BlockPos pos, long checkAt) {}

    private static final Map<UUID, Watch> WATCHED = new HashMap<>();
    private static final List<Door> DOORS = new ArrayList<>();

    public static String dimension(World world) {
        return world.getRegistryKey().getValue().toString();
    }

    public static Profile.Pos pos(World world, BlockPos p) {
        return new Profile.Pos(dimension(world), p.getX(), p.getY(), p.getZ());
    }

    private static Profile profile(ServerPlayerEntity player) {
        Haunting h = Haunting.get();
        if (h == null || player.isSpectator() || player.isCreative()) return null;
        Profile p = h.memory.profile(player.getUuid());
        p.name = player.getName().getString();
        return p;
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(Observer::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WATCHED.remove(handler.player.getUuid()));

        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (!(player instanceof ServerPlayerEntity sp)) return;
            Profile p = profile(sp);
            if (p == null) return;
            String id = Registries.BLOCK.getId(state.getBlock()).toString();
            Profile.count(p.mined, id, 1);
            if (id.contains("diamond_ore") || id.contains("ancient_debris") || id.contains("emerald_ore")) {
                p.first("ore:" + id, pos(world, pos));
            }
        });

        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (player instanceof ServerPlayerEntity sp && !player.isSneaking() && profile(sp) instanceof Profile p) {
                BlockPos at = hit.getBlockPos();
                BlockState s = world.getBlockState(at);
                if (s.getBlock() instanceof DoorBlock door) {
                    p.doorsUsed++;
                    if (!door.isOpen(s)) {
                        DOORS.add(new Door(sp.getUuid(), (ServerWorld) world, at.toImmutable(),
                                world.getTime() + 200));
                    }
                } else {
                    BlockEntity be = world.getBlockEntity(at);
                    if (be instanceof Inventory) {
                        Profile.count(p.opened, Registries.BLOCK.getId(s.getBlock()).toString(), 1);
                    }
                }
            }
            return ActionResult.PASS;
        });

        ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((world, killer, victim, source) -> {
            if (killer instanceof ServerPlayerEntity sp && profile(sp) instanceof Profile p) {
                Profile.count(p.killed, Registries.ENTITY_TYPE.getId(victim.getType()).toString(), 1);
            }
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayerEntity sp && profile(sp) instanceof Profile p) {
                Haunting h = Haunting.get();
                String how = source.getAttacker() instanceof UnderstudyEntity ? "me" : source.getName();
                p.event("death", how, pos(sp.getEntityWorld(), sp.getBlockPos()));
                if (h != null) h.changed();
            }
        });

        EntitySleepEvents.START_SLEEPING.register((entity, bed) -> {
            if (entity instanceof ServerPlayerEntity sp && profile(sp) instanceof Profile p) {
                p.slept(pos(sp.getEntityWorld(), bed));
            }
        });

        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> {
            if (profile(sender) instanceof Profile p) p.chatMessages++; // the count only, never the words
        });
    }

    private static void tick(MinecraftServer server) {
        Haunting h = Haunting.get();
        if (h == null) return;
        long t = h.ticks;
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            Watch w = WATCHED.computeIfAbsent(player.getUuid(), k -> new Watch());
            Profile p = profile(player);
            if (p == null || !player.isAlive()) continue;
            if (t % 5 == 0) glance(player, w, p);
            if (t % 20 == 0) sample(server, player, w, p);
        }
        if (t % 20 == 0) checkDoors();
    }

    /** Sudden turns while standing their ground, and meals. */
    private static void glance(ServerPlayerEntity player, Watch w, Profile p) {
        float yaw = player.getYaw();
        float turned = Math.abs(MathHelper.wrapDegrees(yaw - w.yaw));
        double moved = player.squaredDistanceTo(w.x, w.y, w.z);
        if (turned > 130 && moved < 1 && w.stillTicks < 2400) p.lookBacks++;
        if (turned > 3 || moved > 0.05) w.stillTicks = 0;
        else w.stillTicks += 5;
        w.yaw = yaw;
        w.x = player.getX();
        w.y = player.getY();
        w.z = player.getZ();

        ItemStack using = player.getActiveItem();
        boolean eating = player.isUsingItem() && using.contains(DataComponentTypes.FOOD);
        if (eating && !w.eating) Profile.count(p.eaten, Registries.ITEM.getId(using.getItem()).toString(), 1);
        w.eating = eating;
    }

    private static void sample(MinecraftServer server, ServerPlayerEntity player, Watch w, Profile p) {
        int voice = VoiceActivity.drain(player.getUuid());
        if (w.stillTicks >= 2400) return; // away from the keyboard teaches it nothing
        ServerWorld world = (ServerWorld) player.getEntityWorld();
        BlockPos at = player.getBlockPos();
        boolean sky = world.isSkyVisible(at);
        boolean underground = !sky && at.getY() < 55;
        boolean alone = true;
        for (ServerPlayerEntity other : server.getPlayerManager().getPlayerList()) {
            if (other != player && other.getEntityWorld() == world && !other.isSpectator()
                    && other.squaredDistanceTo(player) < 32 * 32) alone = false;
        }
        Profile.Activity act = player.isGliding() ? Profile.Activity.GLIDE
                : player.getVehicle() != null ? Profile.Activity.RIDE
                : player.isSwimming() ? Profile.Activity.SWIM
                : player.isSprinting() ? Profile.Activity.SPRINT
                : player.isSneaking() ? Profile.Activity.SNEAK
                : w.stillTicks > 100 ? Profile.Activity.IDLE : Profile.Activity.WALK;
        Profile.Pos pos = pos(world, at);
        p.sample(pos, 20, act, underground, world.isNight(), !sky && !underground, alone);
        if (voice > 0) {
            int spoken = Math.min(20, voice * 2 / 5); // 50 packets per second of speech
            p.voiceTicks += spoken;
            if (underground) p.voiceUndergroundTicks += spoken;
        }
        ItemStack held = player.getMainHandStack();
        if (!held.isEmpty()) Profile.count(p.held, Registries.ITEM.getId(held.getItem()).toString(), 1);
        if (!pos.dim().equals("minecraft:overworld")) p.first("dim:" + pos.dim(), pos);
        world.getBiome(at).getKey().ifPresent(k -> p.first("biome:" + k.getValue(), pos));
    }

    private static void checkDoors() {
        DOORS.removeIf(d -> {
            if (d.world.getTime() < d.checkAt) return false;
            ServerPlayerEntity player = d.world.getServer().getPlayerManager().getPlayer(d.player);
            BlockState s = d.world.getBlockState(d.pos);
            if (player != null && s.getBlock() instanceof DoorBlock door && door.isOpen(s)
                    && player.squaredDistanceTo(d.pos.getX(), d.pos.getY(), d.pos.getZ()) > 64
                    && profile(player) instanceof Profile p) {
                p.doorsLeftOpen++;
            }
            return true;
        });
    }
}
