package dev.understudy.world;

import com.mojang.serialization.Codec;
import dev.understudy.UnderstudyMod;
import dev.understudy.core.Memory;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateType;

import java.util.List;

/** Saves the creature's memory with the world. */
public final class HauntState extends PersistentState {
    public final Memory memory;

    private HauntState(Memory memory) {
        this.memory = memory;
    }

    private static final Codec<HauntState> CODEC = Codec.STRING.listOf().xmap(HauntState::decode,
            state -> state.memory.save());

    private static HauntState decode(List<String> parts) {
        try {
            return new HauntState(Memory.load(parts));
        } catch (IllegalStateException e) {
            UnderstudyMod.LOG.error("The creature's memory could not be read; it starts over", e);
            return new HauntState(new Memory());
        }
    }

    public static final PersistentStateType<HauntState> TYPE =
            new PersistentStateType<>(UnderstudyMod.ID, () -> new HauntState(new Memory()), CODEC, null);
}
