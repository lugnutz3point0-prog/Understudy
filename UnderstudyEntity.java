package dev.understudy.entity;

import dev.understudy.Config;
import dev.understudy.ModContent;
import dev.understudy.core.Animator;
import dev.understudy.core.Mind;
import dev.understudy.core.Profile;
import dev.understudy.world.Haunting;
import dev.understudy.world.Observer;
import dev.understudy.world.Senses;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.LongDoorInteractGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** The body. It decides nothing about who it is or what it knows; that lives in {@link Haunting}. */
public class UnderstudyEntity extends PathAwareEntity {
    public static final byte IDLE = 0, STALK = 1, STARE = 2, ATTACK = 3;
    private static final byte SWING_STATUS = 70;
    public static final int SWING_TICKS = 22, SWING_HITS_AT = 12;
    private static final int CORPSE_AT = Animator.SWARM_END + 60;

    private static final TrackedData<Byte> MODE =
            DataTracker.registerData(UnderstudyEntity.class, TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Boolean> CROUCHED =
            DataTracker.registerData(UnderstudyEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Integer> DYING =
            DataTracker.registerData(UnderstudyEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> CLIMBING =
            DataTracker.registerData(UnderstudyEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Float> AWARENESS =
            DataTracker.registerData(UnderstudyEntity.class, TrackedDataHandlerRegistry.FLOAT);

    // client-side animation blending
    public float stalkBlend, lastStalkBlend, stareBlend, lastStareBlend, crouchBlend, lastCrouchBlend,
            climbBlend, lastClimbBlend;
    public int swingAge = -1;

    // server-side behaviour
    private int serverSwing = -1;
    private int repath, unseenTicks, stuck, mitesOut;
    private Mind.Intent lastIntent = Mind.Intent.WATCH;
    private BlockPos destination;
    private int provokedTicks, outOfCombat = 600;
    private long stareStarted = -1;
    private double stareDistance;
    private ServerPlayerEntity staredAt;
    private boolean attackedDuringStare;

    public UnderstudyEntity(EntityType<? extends UnderstudyEntity> type, World world) {
        super(type, world);
        setPersistent();
        experiencePoints = 500;
        if (getNavigation() instanceof MobNavigation nav) {
            nav.setCanOpenDoors(true);
            nav.setCanSwim(true);
        }
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.MAX_HEALTH, 1000) // a Warden has 500
                .add(EntityAttributes.MOVEMENT_SPEED, 0.3)
                .add(EntityAttributes.ATTACK_DAMAGE, 14)
                .add(EntityAttributes.ATTACK_KNOCKBACK, 0.6)
                .add(EntityAttributes.ARMOR, 8)
                .add(EntityAttributes.KNOCKBACK_RESISTANCE, 1)
                .add(EntityAttributes.STEP_HEIGHT, 1.1)
                .add(EntityAttributes.FOLLOW_RANGE, 64);
    }

    @Override
    public void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(1, new LongDoorInteractGoal(this, true));
    }

    @Override
    public void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(MODE, IDLE);
        builder.add(CROUCHED, false);
        builder.add(DYING, -1);
        builder.add(CLIMBING, false);
        builder.add(AWARENESS, 0f);
    }

    public byte mode() { return dataTracker.get(MODE); }

    public int dyingTicks() { return dataTracker.get(DYING); }

    public boolean isDying() { return dyingTicks() >= 0; }

    public float awareness() { return dataTracker.get(AWARENESS); }

    public boolean crouched() { return dataTracker.get(CROUCHED); }

    private void setMode(byte mode) { dataTracker.set(MODE, mode); }

    // ---- never goes away ----

    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) { return false; }

    @Override
    public boolean cannotDespawn() { return true; }

    @Override
    public boolean canUsePortals(boolean allowVehicles) { return false; } // the director follows instead

    @Override
    public boolean startRiding(Entity vehicle, boolean force, boolean emitEvent) { return false; } // no boat traps

    @Override
    public boolean isPushable() { return false; }

    @Override
    public boolean isClimbing() {
        // pillaring up does not help
        return !isDying() && horizontalCollision && mode() != STARE;
    }

    @Override
    public EntityDimensions getBaseDimensions(EntityPose pose) {
        if (getDataTracker() != null) {
            if (isDying() && dyingTicks() > 30) return EntityDimensions.changing(1.4f, 0.55f).withEyeHeight(0.3f);
            if (crouched()) return EntityDimensions.changing(0.6f, 1.9f).withEyeHeight(1.6f);
        }
        return EntityDimensions.changing(0.6f, 2.9f).withEyeHeight(2.7f);
    }

    @Override
    public void onTrackedDataSet(TrackedData<?> data) {
        super.onTrackedDataSet(data);
        if (CROUCHED.equals(data) || DYING.equals(data) && dyingTicks() >= 30 && dyingTicks() <= 32) {
            calculateDimensions();
        }
    }

    // ---- ticking ----

    @Override
    public void tick() {
        super.tick();
        if (getEntityWorld() instanceof ServerWorld world) {
            if (isDying()) dyingTick(world);
            return;
        }
        lastStalkBlend = stalkBlend;
        lastStareBlend = stareBlend;
        lastCrouchBlend = crouchBlend;
        lastClimbBlend = climbBlend;
        stalkBlend = approach(stalkBlend, mode() == STALK || mode() == ATTACK ? (mode() == STALK ? 1 : 0.6f) : 0, 0.08f);
        // freezing is fast, relaxing is slow
        stareBlend = approach(stareBlend, mode() == STARE ? 1 : 0, mode() == STARE ? 0.2f : 0.04f);
        crouchBlend = approach(crouchBlend, crouched() ? 1 : 0, 0.1f);
        climbBlend = approach(climbBlend, dataTracker.get(CLIMBING) ? 1 : 0, 0.15f);
        if (swingAge >= 0 && ++swingAge > SWING_TICKS) swingAge = -1;
    }

    private static float approach(float v, float target, float step) {
        return v < target ? Math.min(target, v + step) : Math.max(target, v - step);
    }

    @Override
    public void handleStatus(byte status) {
        if (status == SWING_STATUS) swingAge = 0;
        else super.handleStatus(status);
    }

    @Override
    public void mobTick(ServerWorld world) {
        super.mobTick(world);
        Haunting haunting = Haunting.get();
        if (haunting == null || isDying()) return;
        if (!haunting.isBody(this)) { // a stale copy from an unloaded chunk
            discard();
            return;
        }
        haunting.memory.health = getHealth();
        Profile known = haunting.subjectProfile();
        if (known != null && age % 40 == 0) dataTracker.set(AWARENESS, known.knowledge() / 100f);
        outOfCombat++;
        if (provokedTicks > 0) provokedTicks--;
        updateCrouch(world);
        dataTracker.set(CLIMBING, isClimbing() && !isOnGround()); // clients cannot work this out
        regenerate();

        ServerPlayerEntity subject = haunting.subject();
        if (subject == null || subject.getEntityWorld() != world || subject.isSpectator() || subject.isCreative()
                || !subject.isAlive()) {
            getNavigation().stop();
            setMode(IDLE);
            serverSwing = -1;
            return;
        }
        Profile profile = haunting.subjectProfile();

        swing(world);
        if (age % 3 == 0) think(world, haunting, subject, profile);
        act(world, haunting, subject, profile);
    }

    private void updateCrouch(ServerWorld world) {
        if (age % 5 != 0) return;
        BlockPos p = getBlockPos();
        boolean low = !world.getBlockState(p.up(2)).getCollisionShape(world, p.up(2)).isEmpty()
                || !getNavigation().isIdle() && !world.getBlockState(p.up(2).offset(getHorizontalFacing()))
                        .getCollisionShape(world, p.up(2).offset(getHorizontalFacing())).isEmpty();
        dataTracker.set(CROUCHED, low);
    }

    private void regenerate() {
        // recovers only up to the next quarter, so real damage stays dealt
        if (outOfCombat < 600 || age % 20 != 0 || mode() == STARE) return;
        float cap = (float) Math.ceil(getHealth() / 250f) * 250f;
        if (getHealth() < cap) heal(1);
    }

    private void think(ServerWorld world, Haunting haunting, ServerPlayerEntity subject, Profile profile) {
        Mind.Situation s = new Mind.Situation();
        Vec3d here = new Vec3d(getX(), getY(), getZ());
        s.distance = distanceTo(subject);
        s.subjectSees = Senses.sees(subject, getEyePos()) || Senses.sees(subject, here.add(0, 1.2, 0));
        s.seen = s.subjectSees || Senses.anyoneSees(world, here, getHeight());
        s.dark = world.getLightLevel(subject.getBlockPos()) < 7;
        s.underground = !world.isSkyVisible(subject.getBlockPos()) && subject.getY() < 55;
        s.night = world.isNight();
        s.playerStill = subject.getVelocity().horizontalLengthSquared() < 0.002;
        s.alone = world.getPlayers().stream().noneMatch(o -> o != subject && !o.isSpectator()
                && o.squaredDistanceTo(subject) < 24 * 24);
        s.healthFraction = subject.getHealth() / subject.getMaxHealth();
        Profile.Pos predicted = profile.predictNext(Observer.pos(world, subject.getBlockPos()));
        s.canPredict = predicted != null;
        s.provoked = provokedTicks > 0;
        unseenTicks = s.seen ? 0 : unseenTicks + 3;

        Mind.Intent intent = haunting.mind.decide(s, haunting.memory.stage, profile, 3);
        if (intent != lastIntent) {
            onIntent(world, haunting, subject, intent);
            lastIntent = intent;
            destination = null;
            repath = 0;
        }
        judgeReaction(world, profile, subject, s);
    }

    private void onIntent(ServerWorld world, Haunting haunting, ServerPlayerEntity subject, Mind.Intent intent) {
        if (intent == Mind.Intent.STARE && lastIntent != Mind.Intent.ATTACK) {
            haunting.spotted(subject.getUuid());
            if (stareStarted < 0) {
                stareStarted = world.getTime();
                stareDistance = distanceTo(subject);
                staredAt = subject;
                attackedDuringStare = false;
            }
        }
        if (intent == Mind.Intent.ATTACK) {
            playSound(ModContent.CLICK, 1.0f, 0.7f);
        } else if (intent == Mind.Intent.CREEP && haunting.memory.stage.ordinal() >= Mind.Stage.INTIMATE.ordinal()
                && random.nextInt(4) == 0) {
            playSound(ModContent.CLICK, 0.35f, 0.9f);
        }
    }

    /** Four seconds after being seen, note what they did about it. */
    private void judgeReaction(ServerWorld world, Profile profile, ServerPlayerEntity subject, Mind.Situation s) {
        if (stareStarted < 0 || world.getTime() - stareStarted < 80) return;
        if (subject == staredAt) {
            Profile.Reaction r = attackedDuringStare ? Profile.Reaction.ATTACKED
                    : s.distance > stareDistance + 6 ? Profile.Reaction.FLED
                    : s.distance < stareDistance - 4 ? Profile.Reaction.APPROACHED : Profile.Reaction.FROZE;
            profile.reacted(r, Observer.pos(world, subject.getBlockPos()));
        }
        stareStarted = -1;
    }

    private void act(ServerWorld world, Haunting haunting, ServerPlayerEntity subject, Profile profile) {
        Mind.Stage stage = haunting.memory.stage;
        double distance = distanceTo(subject);
        repath--;
        switch (haunting.mind.intent()) {
            case STARE -> {
                setMode(STARE);
                getNavigation().stop();
                face(subject);
            }
            case WATCH -> {
                if (distance < stage.minDist * 0.6 && repath <= 0) { // too close, fade back
                    goTo(subject, Senses.hiddenSpot(subject, feet(subject), stage.minDist, stage.maxDist), 0.9);
                    repath = 40;
                }
                if (getNavigation().isIdle()) {
                    setMode(IDLE);
                    face(subject);
                } else {
                    setMode(STALK);
                }
            }
            case CREEP -> {
                setMode(STALK);
                getLookControl().lookAt(subject, 30, 30);
                if (repath <= 0 || destination == null) {
                    double near = Math.max(stage.minDist, distance * 0.55);
                    goTo(subject, Senses.hiddenSpot(subject, feet(subject), near, near + 6), 0.75);
                    repath = 60;
                }
                checkStuck(world, haunting, subject);
            }
            case AMBUSH -> {
                setMode(STALK);
                if (repath <= 0) {
                    Profile.Pos next = profile.predictNext(Observer.pos(world, subject.getBlockPos()));
                    if (next != null) {
                        Vec3d there = new Vec3d(next.x() + 0.5, next.y(), next.z() + 0.5);
                        goTo(subject, Senses.hiddenSpot(subject, there, 0, 8), 1.1);
                    }
                    repath = 100;
                }
                if (getNavigation().isIdle()) face(subject);
                checkStuck(world, haunting, subject);
            }
            case WITHDRAW -> {
                setMode(STALK);
                if (destination == null) {
                    goTo(subject, Senses.hiddenSpot(subject, feet(subject),
                            Math.max(stage.minDist, distance + 6), stage.maxDist + 12), 1.35);
                }
                // once nobody can see it, it is simply somewhere else
                if (unseenTicks > 30 && destination != null && distance < stage.minDist
                        && !Senses.anyoneSees(world, Vec3d.ofBottomCenter(destination), 2.9)
                        && !Senses.anyoneSees(world, feet(this), getHeight())) {
                    requestTeleport(destination.getX() + 0.5, destination.getY(), destination.getZ() + 0.5);
                    getNavigation().stop();
                }
            }
            case ATTACK -> {
                setMode(ATTACK);
                face(subject);
                getLookControl().lookAt(subject, 60, 60);
                if (serverSwing < 0) {
                    if (distance < 3.0 && canSee(subject)) {
                        serverSwing = 0;
                        world.sendEntityStatus(this, SWING_STATUS);
                        playSound(ModContent.CLICK, 0.8f, 0.55f);
                        getNavigation().stop();
                    } else if (repath <= 0) {
                        getNavigation().startMovingTo(subject, stage == Mind.Stage.HUNT ? 1.2 : 1.0);
                        repath = 8;
                    }
                }
            }
        }
    }

    /** The telegraphed blow: wind up, then hit only if they are still there. */
    private void swing(ServerWorld world) {
        if (serverSwing < 0) return;
        serverSwing++;
        if (serverSwing == SWING_HITS_AT) {
            Haunting h = Haunting.get();
            ServerPlayerEntity target = h == null ? null : h.subject();
            if (target != null && target.getEntityWorld() == world && distanceTo(target) < 3.4 && canSee(target)) {
                var attribute = getAttributeInstance(EntityAttributes.ATTACK_DAMAGE);
                if (attribute != null) attribute.setBaseValue(Config.attackDamage);
                tryAttack(world, target);
            }
        }
        if (serverSwing > SWING_TICKS) serverSwing = -1;
    }

    private static Vec3d feet(Entity e) {
        return new Vec3d(e.getX(), e.getY(), e.getZ());
    }

    private void face(LivingEntity target) {
        getLookControl().lookAt(target, 10, 40);
        double dx = target.getX() - getX(), dz = target.getZ() - getZ();
        float want = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90;
        // the head turns first; the body only follows when the neck runs out
        float diff = net.minecraft.util.math.MathHelper.wrapDegrees(want - bodyYaw);
        if (Math.abs(diff) > 100 || mode() == ATTACK) {
            float turn = Math.max(-6, Math.min(6, diff));
            setBodyYaw(bodyYaw + turn);
            setYaw(bodyYaw);
        }
    }

    private void goTo(ServerPlayerEntity subject, BlockPos spot, double speed) {
        destination = spot;
        if (spot != null) getNavigation().startMovingTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, speed);
    }

    private void checkStuck(ServerWorld world, Haunting haunting, ServerPlayerEntity subject) {
        if (destination == null) return;
        boolean arrived = squaredDistanceTo(Vec3d.ofBottomCenter(destination)) < 4;
        stuck = !arrived && getNavigation().isIdle() ? stuck + 1 : 0;
        if (stuck > 60 && unseenTicks > 60 && !Senses.anyoneSees(world, feet(this), getHeight())
                && !Senses.anyoneSees(world, Vec3d.ofBottomCenter(destination), 2.9)) {
            requestTeleport(destination.getX() + 0.5, destination.getY(), destination.getZ() + 0.5);
            stuck = 0;
        }
    }

    // ---- being hurt ----

    @Override
    public boolean damage(ServerWorld world, DamageSource source, float amount) {
        if (source.isOf(DamageTypes.GENERIC_KILL) || source.isOf(DamageTypes.OUT_OF_WORLD)) {
            return super.damage(world, source, amount);
        }
        if (isDying()) return false;
        // Lava pits, suffocation, drops and cacti do not work. Someone has to actually fight it.
        if (source.getAttacker() == null) return false;

        Haunting haunting = Haunting.get();
        float resisted = amount;
        if (haunting != null && source.getSource() != null) {
            // it adapts to whatever keeps hitting it, up to 35%
            String kind = Registries.ENTITY_TYPE.getId(source.getSource().getType()).toString();
            if (source.getSource() instanceof LivingEntity living) {
                kind = Registries.ITEM.getId(living.getMainHandStack().getItem()).toString();
            }
            int hits = haunting.memory.woundsByType.getOrDefault(kind, 0);
            resisted = amount * (1 - Math.min(0.35f, hits * 0.008f));
            haunting.memory.woundsByType.put(kind, hits + 1);
        }
        boolean hurt = super.damage(world, source, resisted);
        if (hurt) {
            outOfCombat = 0;
            if (source.getAttacker() instanceof ServerPlayerEntity player && haunting != null) {
                Profile p = haunting.memory.profile(player.getUuid());
                p.attacksOnIt++;
                if (player.getUuid().equals(haunting.memory.subject)) {
                    provokedTicks = 160;
                    attackedDuringStare = true;
                } else if (player.distanceTo(this) < 5 && serverSwing < 0) {
                    // someone else getting between them gets hit too
                    tryAttack(world, player);
                }
            }
        }
        return hurt;
    }

    // ---- death ----

    public void beginDying() {
        if (isDying()) return;
        dataTracker.set(DYING, 0);
        setMode(IDLE);
        serverSwing = -1;
        getNavigation().stop();
        setInvulnerable(true);
        playSound(ModContent.DEATH, 2.0f, 1.0f);
        Haunting haunting = Haunting.get();
        if (haunting != null && haunting.isBody(this) && getEntityWorld() instanceof ServerWorld world) {
            haunting.died(world);
        }
    }

    private void dyingTick(ServerWorld world) {
        int t = dyingTicks();
        if (t >= CORPSE_AT) return;
        dataTracker.set(DYING, t + 1);
        setVelocity(0, getVelocity().y, 0); // no sliding, but it still falls
        getNavigation().stop();

        int total = Config.miteCount;
        if (t >= Animator.SWARM_START && t < Animator.SWARM_END && total > 0) {
            float progress = (t - Animator.SWARM_START + 1f) / (Animator.SWARM_END - Animator.SWARM_START);
            // a trickle, then a flood, then a trickle
            int due = Math.round(total * progress * progress * (3 - 2 * progress));
            while (mitesOut < due) spawnMite(world, mitesOut++);
        }
        if (t == CORPSE_AT - 1) {
            Haunting haunting = Haunting.get();
            if (haunting != null && haunting.isBody(this)) {
                haunting.dropBook(world, feet(this).add(0, 0.6, 0));
                haunting.memory.body = null;
                haunting.changed();
            }
            net.minecraft.entity.ExperienceOrbEntity.spawn(world, feet(this), 500);
        }
    }

    /** Out of the mouth first, then from the back. */
    private void spawnMite(ServerWorld world, int index) {
        MiteEntity mite = ModContent.MITE.create(world, net.minecraft.entity.SpawnReason.EVENT);
        if (mite == null) return;
        double yaw = Math.toRadians(bodyYaw);
        double along = index % 3 == 0 ? 1.3 : 0.3 + random.nextDouble() * 0.6;
        double x = getX() - Math.sin(yaw) * along, z = getZ() + Math.cos(yaw) * along;
        mite.refreshPositionAndAngles(x, getY() + (index % 3 == 0 ? 0.15 : 0.45), z, random.nextFloat() * 360, 0);
        double a = random.nextDouble() * Math.PI * 2;
        mite.setVelocity(Math.cos(a) * 0.08, 0.06, Math.sin(a) * 0.08);
        mite.scatterTo(getX() + Math.cos(a) * 4, getY(), getZ() + Math.sin(a) * 4);
        world.spawnEntity(mite);
        if (index % 4 == 0) {
            world.playSound(null, x, getY(), z, ModContent.CHITTER, SoundCategory.HOSTILE, 0.8f,
                    0.8f + random.nextFloat() * 0.5f);
        }
    }

    @Override
    public void writeCustomData(WriteView view) {
        super.writeCustomData(view);
        view.putInt("Dying", dyingTicks());
        view.putInt("MitesOut", mitesOut);
    }

    @Override
    public void readCustomData(ReadView view) {
        super.readCustomData(view);
        dataTracker.set(DYING, view.getInt("Dying", -1));
        mitesOut = view.getInt("MitesOut", 0);
        if (isDying()) {
            setInvulnerable(true);
            calculateDimensions();
        }
    }
}
