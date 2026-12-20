package dev.jorget.clayguardians;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public final class Guardian extends PathfinderMob {
    private static final EntityDataAccessor<Boolean> FIRED =
            SynchedEntityData.defineId(Guardian.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Long> VISUAL_CUE =
            SynchedEntityData.defineId(Guardian.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> WET_SINCE =
            SynchedEntityData.defineId(Guardian.class, EntityDataSerializers.LONG);
    public enum Motion {
        NONE(0), ACTIVATE(25), ATTACK_RIGHT(16), ATTACK_LEFT(16), SLAM(30),
        HURT(10), REPAIR(29), REPAIR_CRACKED(29);
        private final int durationTicks;
        Motion(int durationTicks) { this.durationTicks = durationTicks; }
    }

    private static final Motion[] MOTIONS = Motion.values();
    private final GuardianWatch watch;
    private int visualStrikes;
    private double meleeDamageOffset;
    private ResourceKey<Level> homeDimension;
    private int wetTicks;

    public Guardian(EntityType<? extends Guardian> type, Level level) {
        super(type, level);
        watch = new GuardianWatch(this);
        goalSelector.addGoal(1, watch.alarmGoal());
        goalSelector.addGoal(4, watch.patrolGoal());
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 24.0)
                .add(Attributes.MOVEMENT_SPEED, 0.24)
                .add(Attributes.ATTACK_DAMAGE, 5.0)
                .add(Attributes.FOLLOW_RANGE, GuardianWatch.WATCH_RANGE)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.35);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(FIRED, true);
        builder.define(VISUAL_CUE, 0L);
        builder.define(WET_SINCE, -1L);
    }

    public boolean fired() { return entityData.get(FIRED); }
    public void setFired(boolean fired) { entityData.set(FIRED, fired); }
    public boolean cracked() { return getHealth() <= getMaxHealth() * 0.5f; }

    public void playActivation() {
        playMotion(Motion.ACTIVATE);
    }

    private void playMotion(Motion motion) {
        if (level() instanceof ServerLevel) {
            entityData.set(VISUAL_CUE, (level().getGameTime() << 4) | motion.ordinal());
        }
    }

    public float motionAge(long packed, float partialTick) {
        return Math.max(0, level().getGameTime() - (packed >>> 4) + partialTick);
    }

    public Motion currentMotion(float partialTick) {
        long packed = entityData.get(VISUAL_CUE);
        Motion motion = MOTIONS[(int) (packed & 15)];
        return motionAge(packed, partialTick) < motion.durationTicks ? motion : Motion.NONE;
    }

    public float currentMotionAge(float partialTick) {
        return motionAge(entityData.get(VISUAL_CUE), partialTick);
    }

    public float wetMotionAge(float partialTick) {
        long since = entityData.get(WET_SINCE);
        return since < 0 ? -1 : Math.max(0, level().getGameTime() - since + partialTick);
    }

    private Motion nextStrike() {
        int stroke = visualStrikes & 3;
        return stroke == 3 ? Motion.SLAM : (stroke & 1) == 0 ? Motion.ATTACK_RIGHT : Motion.ATTACK_LEFT;
    }

    @Override public double getAttributeValue(Holder<Attribute> attribute) {
        double base = super.getAttributeValue(attribute);
        return attribute.equals(Attributes.ATTACK_DAMAGE) ? Math.max(0, base + meleeDamageOffset) : base;
    }

    @Override public boolean doHurtTarget(ServerLevel server, Entity target) {
        Difficulty difficulty = server.getDifficulty();
        if (!fired() || difficulty == Difficulty.PEACEFUL) return false;

        // Roll once per attack and retain vanilla damage, armor and knockback handling.
        double previousOffset = meleeDamageOffset;
        meleeDamageOffset = switch (difficulty) {
            case EASY -> -3 + getRandom().nextInt(2);    // 2–3 damage with default attributes
            case NORMAL -> -1 + getRandom().nextInt(3);  // 4–6 damage with default attributes
            case HARD -> 1 + getRandom().nextInt(2);     // 6–7 damage with default attributes
            case PEACEFUL -> 0;
        };
        boolean hit;
        try {
            hit = super.doHurtTarget(server, target);
        } finally {
            meleeDamageOffset = previousOffset;
        }
        if (hit) {
            var strike = nextStrike();
            if (currentMotion(0) != strike) playMotion(strike);
            visualStrikes++;
        }
        return hit;
    }

    @Override public boolean hurtServer(ServerLevel server, DamageSource source, float amount) {
        boolean hurt = super.hurtServer(server, source, amount);
        if (hurt && isAlive() && entityData.get(WET_SINCE) < 0) playMotion(Motion.HURT);
        return hurt;
    }

    public void establishHome(BlockPos position) {
        homeDimension = level().dimension();
        setHomeTo(position.immutable(), GuardianWatch.SMALL_RADIUS);
        if (watch != null) watch.reset();
    }

    private static final Identifier SLIME_ID = Identifier.withDefaultNamespace("slime");
    private static final Identifier MAGMA_CUBE_ID = Identifier.withDefaultNamespace("magma_cube");

    public static boolean isHostileCube(EntityType<?> type) {
        var key = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return SLIME_ID.equals(key) || MAGMA_CUBE_ID.equals(key);
    }

    static boolean targetsCreature(LivingEntity target) {
        return target instanceof Monster || isHostileCube(target.getType());
    }

    boolean eligibleThreat(LivingEntity target) {
        return fired() && target.isAlive() && targetsCreature(target) && target instanceof Enemy && !(target instanceof Creeper)
                && watch.inTerritory(target.blockPosition());
    }

    private boolean mayPursue(LivingEntity target) {
        return eligibleThreat(target) && (watch.inTerritory(blockPosition()) || watch.isAlarming());
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new SeekRainShelterGoal(this));
        goalSelector.addGoal(2, new MoveTowardsRestrictionGoal(this, 1.02));
        goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.13, false) {
            @Override protected void checkAndPerformAttack(LivingEntity target) {
                Motion strike = nextStrike();
                int windup = strike == Motion.SLAM ? 16 : 7;
                // Start the cosmetic wind-up before an in-range hit; vanilla still
                // controls every actual attack, cooldown, reach, and damage roll.
                if (getTicksUntilNextAttack() == windup && mayPursue(target)
                        && isWithinMeleeAttackRange(target) && getSensing().hasLineOfSight(target)) {
                    playMotion(strike);
                }
                super.checkAndPerformAttack(target);
            }
        });
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.67) {
            @Override public boolean canUse() {
                return (watch == null || !watch.hasPatrolHere()) && super.canUse();
            }
        });
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 7.0f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Mob.class, 10, true,
                false, (target, level) -> mayPursue(target)));
    }

    @Override public void tick() {
        if (level() instanceof ServerLevel world && isAlive()) {
            // Existing guardians pick up a home when they first load. Across a portal,
            // establish a new home rather than walking toward coordinates in another world.
            if (!hasHome() || (homeDimension != null && !homeDimension.equals(level().dimension()))) {
                establishHome(blockPosition());
            } else if (homeDimension == null) {
                homeDimension = level().dimension();
            }
            watch.tick(world);
            var target = getTarget();
            if (target != null && !mayPursue(target)) {
                setTarget(null);
                getNavigation().stop();
            }
        }
        super.tick();
        if (!(level() instanceof ServerLevel server) || !isAlive()) return;
        if (!fired() && (isInWater() || server.isRainingAt(blockPosition()))) {
            if (entityData.get(WET_SINCE) < 0) entityData.set(WET_SINCE, level().getGameTime());
            if (++wetTicks >= 40) {
                wetTicks = 0;
                hurtServer(server, damageSources().generic(), 2.0f);
                server.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 0.6, getZ(),
                        9, 0.32, 0.42, 0.32, 0.09);
            }
        } else {
            wetTicks = 0;
            entityData.set(WET_SINCE, -1L);
        }
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        // Old mixture remains usable from existing saves, but is no longer obtainable.
        var repairMaterial = fired() ? Items.BRICK : Items.CLAY_BALL;
        boolean canRepair = stack.is(repairMaterial) || stack.is(ClayGuardians.MENDING_SLIP);
        if (!canRepair || !isAlive() || getHealth() >= getMaxHealth()) {
            return super.mobInteract(player, hand);
        }
        if (level() instanceof ServerLevel server) {
            boolean before = cracked();
            heal(8.0f);
            playMotion(before && !cracked() ? Motion.REPAIR_CRACKED : Motion.REPAIR);
            if (!player.getAbilities().instabuild) stack.shrink(1);
            server.playSound(null, blockPosition(), SoundEvents.DECORATED_POT.placeSound().orElseThrow().value(), SoundSource.NEUTRAL, 0.9f, 1.3f);
            server.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 0.75, getZ(),
                    11, 0.32, 0.41, 0.32, 0.08);
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putBoolean("Fired", fired());
        if (homeDimension != null) out.store("clay_home_dimension", Level.RESOURCE_KEY_CODEC, homeDimension);
        if (watch.resumePoint() != null) out.store("clay_patrol_next", BlockPos.CODEC, watch.resumePoint());
        if (watch.bellRings() > 0) out.putInt("clay_bell_rings", watch.bellRings());
    }

    @Override protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        setFired(in.getBooleanOr("Fired", true));
        homeDimension = in.read("clay_home_dimension", Level.RESOURCE_KEY_CODEC).orElse(null);
        watch.restorePoint(in.read("clay_patrol_next", BlockPos.CODEC).orElse(null));
        watch.restoreBellRings(in.getIntOr("clay_bell_rings", 0));
    }
}
