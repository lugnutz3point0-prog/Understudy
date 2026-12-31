package dev.understudy;

import dev.understudy.entity.UnderstudyEntity;
import dev.understudy.world.Haunting;
import dev.understudy.world.Observer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class UnderstudyMod implements ModInitializer {
    public static final String ID = "understudy";
    public static final Logger LOG = LoggerFactory.getLogger(ID);

    public static Identifier id(String path) {
        return Identifier.of(ID, path);
    }

    @Override
    public void onInitialize() {
        Config.load();
        ModContent.register();
        Haunting.register();
        Observer.register();
        Commands.register();

        // It does not die the way other things die: the body stays and something comes out of it.
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!(entity instanceof UnderstudyEntity creature)) return true;
            if (source.isOf(DamageTypes.GENERIC_KILL) || source.isOf(DamageTypes.OUT_OF_WORLD)) return true;
            creature.setHealth(1);
            creature.beginDying();
            return false;
        });
    }
}
