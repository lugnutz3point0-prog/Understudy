package dev.understudy.entity;

import dev.understudy.ModContent;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.SpiderNavigation;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.world.World;

/** What was inside. Crawls out, scatters, then hunts whoever is near. */
public class MiteEntity extends PathAwareEntity {
    public static final int EMERGE_TICKS = 24;
    private static final int SCATTER_TICKS = 45, LIFETIME = 2400;

    public MiteEntity(EntityType<? extends MiteEntity> type, World world) {
        super(type, world);
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.MAX_HEALTH, 4)
                .add(EntityAttributes.MOVEMENT_SPEED, 0.3)
                .add(EntityAttributes.ATTACK_DAMAGE, 1)
                .add(EntityAttributes.FOLLOW_RANGE, 24);
    }

    @Override
    public void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(2, new MeleeAttackGoal(this, 1.15, true));
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.8));
        targetSelector.add(1, new ActiveTargetGoal<>(this, PlayerEntity.class, true) {
            @Override
            public boolean canStart() {
                return MiteEntity.this.age > SCATTER_TICKS && super.canStart();
            }
        });
    }

    public void scatterTo(double x, double y, double z) {
        getNavigation().startMovingTo(x, y, z, 1.0);
    }

    @Override
    public EntityNavigation createNavigation(World world) {
        return new SpiderNavigation(this, world);
    }

    @Override
    public boolean isClimbing() {
        return horizontalCollision;
    }

    @Override
    public void mobTick(ServerWorld world) {
        super.mobTick(world);
        if (age > LIFETIME && getTarget() == null) discard(); // burrows away; only the mites ever leave
    }

    @Override
    public SoundEvent getAmbientSound() {
        return ModContent.CHITTER;
    }

    @Override
    public int getMinAmbientSoundDelay() {
        return 140;
    }
}
