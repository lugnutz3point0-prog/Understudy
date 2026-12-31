package dev.understudy;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.understudy.core.Mind;
import dev.understudy.core.Profile;
import dev.understudy.entity.UnderstudyEntity;
import dev.understudy.world.Haunting;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/** Operator tools for testing and server admins. Using them spoils the mystery. */
final class Commands {
    static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(
                CommandManager.literal("understudy")
                        .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
                        .then(CommandManager.literal("status").executes(Commands::status))
                        .then(CommandManager.literal("stage")
                                .then(CommandManager.argument("level", IntegerArgumentType.integer(0, 4))
                                        .executes(Commands::stage)))
                        .then(CommandManager.literal("target").executes(Commands::target))
                        .then(CommandManager.literal("summon").executes(Commands::summon))
                        .then(CommandManager.literal("book").executes(Commands::book))
                        .then(CommandManager.literal("reset").executes(Commands::reset))));
    }

    private static int say(CommandContext<ServerCommandSource> c, String text) {
        c.getSource().sendFeedback(() -> Text.literal(text), false);
        return 1;
    }

    private static int status(CommandContext<ServerCommandSource> c) {
        Haunting h = Haunting.get();
        Profile p = h.subjectProfile();
        UnderstudyEntity body = h.body();
        return say(c, "stage " + h.memory.stage
                + "\ndead " + h.memory.dead
                + "\nsubject " + (p == null ? "none" : p.name + ", knowledge " + p.knowledge() + "/100, day " + p.day())
                + "\nbody " + (body == null ? "none loaded" : body.getBlockPos().toShortString()
                        + ", health " + (int) body.getHealth() + ", " + h.mind.intent()));
    }

    private static int stage(CommandContext<ServerCommandSource> c) {
        Haunting h = Haunting.get();
        h.memory.stage = Mind.Stage.values()[IntegerArgumentType.getInteger(c, "level")];
        h.changed();
        return say(c, "stage " + h.memory.stage);
    }

    private static int target(CommandContext<ServerCommandSource> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = c.getSource().getPlayerOrThrow();
        Haunting h = Haunting.get();
        h.memory.subject = player.getUuid();
        h.memory.profile(player.getUuid()).name = player.getName().getString();
        h.changed();
        return say(c, "It is watching you.");
    }

    /** Puts it a few blocks in front of you, for testing. */
    private static int summon(CommandContext<ServerCommandSource> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = c.getSource().getPlayerOrThrow();
        Haunting h = Haunting.get();
        h.memory.dead = false;
        h.memory.subject = player.getUuid();
        double yaw = Math.toRadians(player.getYaw());
        BlockPos spot = BlockPos.ofFloored(player.getX() - Math.sin(yaw) * 8, player.getY(),
                player.getZ() + Math.cos(yaw) * 8);
        h.manifest(c.getSource().getWorld(), spot);
        return say(c, "Summoned. Creative players are ignored; switch to survival.");
    }

    private static int book(CommandContext<ServerCommandSource> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = c.getSource().getPlayerOrThrow();
        Haunting h = Haunting.get();
        if (h.memory.subject == null) h.memory.subject = player.getUuid();
        player.getInventory().insertStack(h.makeBook());
        return say(c, "Book written.");
    }

    private static int reset(CommandContext<ServerCommandSource> c) {
        Haunting h = Haunting.get();
        UnderstudyEntity body = h.body();
        if (body != null) body.discard();
        h.memory.profiles.clear();
        h.memory.woundsByType.clear();
        h.memory.subject = null;
        h.memory.body = null;
        h.memory.stage = Mind.Stage.UNSEEN;
        h.memory.health = -1;
        h.memory.dead = false;
        h.memory.tallies = h.memory.booksLeft = 0;
        h.memory.stageOfLastBook = -1;
        h.changed();
        return say(c, "It has forgotten everyone.");
    }
}
