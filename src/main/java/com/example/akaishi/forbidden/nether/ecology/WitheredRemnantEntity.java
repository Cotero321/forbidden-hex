package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.core.BlockPos;
import com.example.akaishi.forbidden.nether.survival.EmberWoolBedBlock;
import com.example.akaishi.forbidden.nether.survival.UpperSettlementClock;
import com.example.akaishi.forbidden.nether.survival.UpperWeather;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TradeWithPlayerGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.UUID;

/** Living, neutral resident. Loaded-time routines, bounded stock, no automatic population replenishment. */
public final class WitheredRemnantEntity extends AbstractVillager implements GeoEntity {
    public static final double CHASE_LIMIT = 32.0;
    public static final int CHASE_TICKS = 400;
    public static final int ATTACK_WINDUP = 6;
    public static final int ATTACK_INTERVAL = 30;
    private static final EntityDataAccessor<Boolean> TRADING = SynchedEntityData.defineId(
            WitheredRemnantEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> ACTIVITY = SynchedEntityData.defineId(
            WitheredRemnantEntity.class, EntityDataSerializers.BYTE);
    private static final RawAnimation IDLE = clip("idle", true);
    private static final RawAnimation WALK = clip("walk", true);
    private static final RawAnimation TRADE = clip("trade", true);
    private static final RawAnimation ATTACK = clip("attack", false);
    private static final RawAnimation ARMED_ATTACK = clip("armed_attack", false);
    private static final RawAnimation ARMED_ATTACK_LEFT = clip("armed_attack_left", false);
    private static final RawAnimation HURT = clip("hurt", false);
    private static final RawAnimation WORK = clip("work", true);
    private static final RawAnimation WATCH = clip("watch", true);
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private final RemnantGrudges grudges = new RemnantGrudges();
    private final RemnantRoutine routine = new RemnantRoutine();
    private RemnantRoutine.Profession profession = RemnantRoutine.Profession.GROCER;
    @Nullable private BlockPos home;
    @Nullable private BlockPos assignedBed;
    @Nullable private BlockPos sheepShelter;
    private boolean wetAtWork;
    private boolean tendingFlock;
    @Nullable private BlockPos workPoint;
    @Nullable private BlockPos meetingPoint;
    @Nullable private BlockPos refugePoint;
    @Nullable private String homeDimension;
    @Nullable private MerchantMenu tradingMenu;
    private int anchorCheckTicks;
    private boolean workPointValid;
    private int chaseTicks;
    private int unseenTicks;
    private int alarmCooldown;
    private int safeTicks;
    private int attackCooldown;
    private int attackTicks;
    private int routinePathRequests;
    @Nullable private UUID attackTarget;

    public WitheredRemnantEntity(EntityType<? extends WitheredRemnantEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setCanPickUpLoot(false);
        setPathfindingMalus(BlockPathTypes.LAVA, -1.0F);
        setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, -1.0F);
        setPathfindingMalus(BlockPathTypes.DANGER_FIRE, 16.0F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 30.0)
                .add(Attributes.ARMOR, 6.0).add(Attributes.ATTACK_DAMAGE, 5.0)
                .add(Attributes.MOVEMENT_SPEED, 0.23).add(Attributes.FOLLOW_RANGE, 16.0);
    }

    private static RawAnimation clip(String action, boolean loop) {
        String name = "animation.withered_remnant." + action;
        return loop ? RawAnimation.begin().thenLoop(name) : RawAnimation.begin().thenPlay(name);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(TRADING, false);
        entityData.define(ACTIVITY, (byte) RemnantRoutine.Activity.REST.ordinal());
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new RetreatGoal());
        goalSelector.addGoal(2, new DefendGoal());
        goalSelector.addGoal(3, new TradeWithPlayerGoal(this));
        goalSelector.addGoal(4, new ReturnHomeGoal());
        goalSelector.addGoal(5, new RoutineGoal());
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.65) {
            @Override public boolean canUse() {
                return calm() && safeTicks == 0 && workPoint == null
                        && activity() != RemnantRoutine.Activity.REST && super.canUse();
            }
            @Override protected Vec3 getPosition() {
                Vec3 position = super.getPosition();
                return position != null && localPosition(BlockPos.containing(position)) ? position : null;
            }
        });
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 6.0F));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        // No nearest-player targeting: only an actual damaging attacker or bounded local alarm.
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 2, state -> state.setAndContinue(
                entityData.get(TRADING) ? TRADE : state.isMoving() ? WALK
                        : activity() == RemnantRoutine.Activity.WORK ? WORK
                        : activity() == RemnantRoutine.Activity.WATCH ? WATCH : IDLE))
                .triggerableAnim("attack", ATTACK)
                .triggerableAnim("armed_attack", ARMED_ATTACK)
                .triggerableAnim("armed_attack_left", ARMED_ATTACK_LEFT)
                .triggerableAnim("hurt", HURT));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animationCache; }

    @Override protected void customServerAiStep() {
        if (homeDimension != null && !homeDimension.equals(level().dimension().location().toString())) {
            interruptTrading();
            clearCombat();
            workPoint = meetingPoint = refugePoint = null;
            home = null;
            assignedBed = sheepShelter = null;
            wetAtWork = false;
            tendingFlock = false;
            clearRestriction();
        }
        if (home == null) setHome(blockPosition());
        grudges.tick();
        if (alarmCooldown > 0) alarmCooldown--;
        if (safeTicks > 0) safeTicks--;
        if (attackCooldown > 0) attackCooldown--;
        LivingEntity target = getTarget();
        if (target != null) {
            chaseTicks++;
            if (tickCount % 10 == 0) unseenTicks = getSensing().hasLineOfSight(target) ? 0 : unseenTicks + 10;
            if (!validThreat(target) || chaseTicks > CHASE_TICKS || unseenTicks > 200
                    || distanceToSqr(target) > CHASE_LIMIT * CHASE_LIMIT
                    || home.distToCenterSqr(position()) > CHASE_LIMIT * CHASE_LIMIT) clearCombat();
        }
        if (isTrading() && (!calmExceptTrading() || getTradingPlayer() == null
                || !getTradingPlayer().isAlive() || distanceToSqr(getTradingPlayer()) > 16.0
                || getTradingPlayer().level() != level()
                || hasGrudge(getTradingPlayer().getUUID()))) interruptTrading();
        if (--anchorCheckTicks <= 0) {
            anchorCheckTicks = RemnantNavigationBudget.nextPeriodicDelay(level().getGameTime(), getUUID().hashCode(), 40);
            workPointValid = workPoint != null && validWorkPoint(workPoint);
        }
        if (assignedBed != null && tickCount % 40 == Math.floorMod(getId(), 40)) {
            BlockPos outside = meetingPoint == null ? home : meetingPoint;
            wetAtWork = UpperWeather.rainingAt(level(), outside);
            tendingFlock = wetAtWork && sheepShelter != null && !UpperSettlementClock.isNight(level())
                    && UpperWeather.thunderingAt(level(), outside);
            if (tendingFlock) guideFlock();
        }
        if (isSleeping() && (assignedBed == null || !UpperSettlementClock.isNight(level()) || !calm()
                || !(level().getBlockState(assignedBed).getBlock() instanceof EmberWoolBedBlock))) stopSleeping();
        boolean working = calm() && safeTicks == 0 && activity() == RemnantRoutine.Activity.WORK
                && workPoint != null && workPoint.distToCenterSqr(position()) <= 4.0
                && workPointValid;
        routine.tick(working);
        if (working && routine.readyToRestock() && validWorkPoint(workPoint)
                && getOffers().stream().anyMatch(MerchantOffer::isOutOfStock)) {
            routine.didRestock();
            if (profession == RemnantRoutine.Profession.FARMER) RemnantTrades.rotateSeed(getOffers());
            getOffers().forEach(MerchantOffer::resetUses);
        }
        if (isTrading()) setActivity(RemnantRoutine.Activity.TRADE);
        else if (getTarget() != null) setActivity(getHealth() < getMaxHealth() * .3F
                ? RemnantRoutine.Activity.RETREAT : RemnantRoutine.Activity.DEFEND);
        else if (safeTicks > 0) setActivity(RemnantRoutine.Activity.RETURN);
        else if (workPoint == null) setActivity(routine.scheduled(Math.floorMod(getUUID().hashCode(), 400))
                == RemnantRoutine.Activity.REST ? RemnantRoutine.Activity.REST : RemnantRoutine.Activity.WATCH);
        super.customServerAiStep();
    }

    private boolean calmExceptTrading() { return getTarget() == null && attackTicks == 0; }
    private boolean calm() { return calmExceptTrading() && !isTrading(); }
    public boolean hasGrudge(UUID id) { return grudges.contains(id); }
    public int grudgeTicks(UUID id) { return grudges.remaining(id); }
    @Nullable public BlockPos home() { return home; }
    public RemnantRoutine.Activity activity() {
        return RemnantRoutine.Activity.values()[Math.max(0, Math.min(7, entityData.get(ACTIVITY)))];
    }
    public RemnantRoutine.Profession profession() { return profession; }
    /** Development telemetry only; never serialized, synchronized or used to decide behavior. */
    public int routinePathRequests() { return routinePathRequests; }
    private void setActivity(RemnantRoutine.Activity next) { entityData.set(ACTIVITY, (byte) next.ordinal()); }

    public void setHome(BlockPos pos) {
        home = pos.immutable();
        homeDimension = level().dimension().location().toString();
        restrictTo(home, 16);
    }

    /** Explicit settlement anchors only; no block creation, bed claims, livestock theft or global POI scan. */
    public void bindSettlement(BlockPos home, BlockPos work, BlockPos meeting, BlockPos refuge,
                               RemnantRoutine.Profession profession) {
        setHome(home);
        this.profession = profession;
        workPoint = boundedAnchor(work);
        meetingPoint = boundedAnchor(meeting);
        refugePoint = boundedAnchor(refuge);
        anchorCheckTicks = 0;
    }

    public void assignBed(BlockPos bed, BlockPos shelter) {
        assignedBed = boundedAnchor(bed);
        sheepShelter = profession == RemnantRoutine.Profession.HERDER ? boundedAnchor(shelter) : null;
    }

    private void guideFlock() {
        if (!calm() || sheepShelter.distToCenterSqr(position()) > 25 || !level().hasChunkAt(sheepShelter)
                || UpperWeather.rainingAt(level(), sheepShelter)) return;
        int rear = Integer.compare(sheepShelter.getZ(), home.getZ());
        var pen = new net.minecraft.world.phys.AABB(sheepShelter).inflate(3,1,0).expandTowards(0,0,4*rear);
        var nearby = level().getEntitiesOfClass(WitheredSheepEntity.class, pen,
                sheep -> !sheep.isLeashed() && !sheep.isPassenger() && !sheep.isInLove()
                        && sheep.getTarget() == null && UpperWeather.rainingAt(level(), sheep.blockPosition()));
        nearby.stream().limit(4).forEach(sheep -> {
            var target = sheepShelter.offset(Math.floorMod(sheep.getUUID().hashCode(), 5)-2,0,0);
            if (level().hasChunkAt(target) && level().getBlockState(target).isAir()
                    && !UpperWeather.rainingAt(level(), target))
                sheep.getNavigation().moveTo(target.getX()+.5, target.getY(), target.getZ()+.5, .9);
        });
    }

    private RemnantRoutine.Activity scheduled() {
        if (assignedBed == null) return routine.scheduled(Math.floorMod(getUUID().hashCode(),400));
        if (UpperSettlementClock.isNight(level()) || wetAtWork) return RemnantRoutine.Activity.REST;
        int time = Math.floorMod(UpperSettlementClock.time(level()),24000);
        return time < 1600 ? RemnantRoutine.Activity.WATCH : time < 10000 ? RemnantRoutine.Activity.WORK : RemnantRoutine.Activity.SOCIAL;
    }

    @Nullable private BlockPos boundedAnchor(BlockPos pos) {
        return home != null && Math.abs(pos.getY() - home.getY()) <= 8
                && home.distSqr(pos) <= CHASE_LIMIT * CHASE_LIMIT ? pos.immutable() : null;
    }

    private boolean safeAnchor(BlockPos pos) {
        if (!localPosition(pos) || !level().hasChunkAt(pos.below())) return false;
        var floor = level().getBlockState(pos.below());
        return floor.isFaceSturdy(level(), pos.below(), net.minecraft.core.Direction.UP)
                && floor.getFluidState().isEmpty() && !floor.is(Blocks.MAGMA_BLOCK)
                && level().getFluidState(pos).isEmpty() && level().getFluidState(pos.above()).isEmpty()
                && !level().getBlockState(pos).is(Blocks.FIRE) && !level().getBlockState(pos).is(Blocks.SOUL_FIRE)
                && !level().getBlockState(pos.above()).is(Blocks.FIRE) && !level().getBlockState(pos.above()).is(Blocks.SOUL_FIRE)
                && level().noCollision(this, getBoundingBox().move(Vec3.atBottomCenterOf(pos).subtract(position())));
    }

    private boolean validWorkPoint(BlockPos pos) {
        if (!safeAnchor(pos)) return false;
        for (var direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos station = pos.relative(direction);
            if (!level().hasChunkAt(station)) continue;
            var block = level().getBlockState(station);
            if (switch (profession) {
                case ARTISAN -> block.is(Blocks.CRAFTING_TABLE);
                case FARMER -> block.is(Blocks.COMPOSTER);
                case COOK -> block.is(Blocks.SMOKER);
                case WEAVER -> block.is(Blocks.LOOM);
                default -> block.is(Blocks.BARREL);
            }) return true;
        }
        return false;
    }

    private boolean validThreat(LivingEntity target) {
        return target.isAlive() && target.level() == level() && canAttack(target)
                && !(target instanceof Player player && (player.isCreative() || player.isSpectator()))
                && hasGrudge(target.getUUID());
    }

    private boolean localPosition(BlockPos pos) {
        return home != null && level().hasChunkAt(pos) && Math.abs(pos.getY() - home.getY()) <= 12
                && home.distToCenterSqr(Vec3.atBottomCenterOf(pos)) <= CHASE_LIMIT * CHASE_LIMIT;
    }

    private void clearCombat() {
        setTarget(null);
        setLastHurtByMob(null);
        attackTicks = 0;
        attackTarget = null;
        chaseTicks = 0;
        unseenTicks = 0;
        safeTicks = 400;
        getNavigation().stop();
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        boolean accepted = super.hurt(source, amount);
        if (!accepted || level().isClientSide || amount <= 0.0F || !isAlive()) return accepted;
        interruptTrading();
        attackTicks = 0;
        attackTarget = null;
        triggerAnim("main", "hurt");
        if (source.getEntity() instanceof LivingEntity attacker && attacker != this && canAttack(attacker)
                && !(attacker instanceof Player player && (player.isCreative() || player.isSpectator()))) {
            rememberAttacker(attacker);
            alertNeighbors(attacker);
        }
        return accepted;
    }

    private void rememberAttacker(LivingEntity attacker) {
        grudges.remember(attacker.getUUID());
        if (home == null) setHome(blockPosition());
        if (distanceToSqr(attacker) <= CHASE_LIMIT * CHASE_LIMIT) {
            if (getTarget() != attacker) { chaseTicks = 0; unseenTicks = 0; }
            setTarget(attacker);
        }
    }

    private void alertNeighbors(LivingEntity attacker) {
        if (alarmCooldown > 0 || attacker instanceof WitheredRemnantEntity) return;
        alarmCooldown = 100;
        level().getEntitiesOfClass(WitheredRemnantEntity.class, getBoundingBox().inflate(16.0),
                        other -> other != this && other.isAlive() && other.calm() && other.getHealth() >= other.getMaxHealth() * .3F
                                && other.distanceToSqr(this) <= 256.0 && other.getSensing().hasLineOfSight(attacker))
                .stream().sorted(Comparator.comparingDouble((WitheredRemnantEntity other) -> distanceToSqr(other))).limit(4)
                .forEach(other -> { other.interruptTrading(); other.rememberAttacker(attacker); });
        // Assistance deliberately does not call alertNeighbors: no recursive village-wide propagation.
    }

    @Override public void setTradingPlayer(@Nullable Player player) {
        super.setTradingPlayer(player);
        entityData.set(TRADING, player != null);
        tradingMenu = player != null && player.containerMenu instanceof MerchantMenu menu
                && menu.getOffers() == getOffers() ? menu : null;
        if (player != null) getNavigation().stop();
    }

    public void interruptTrading() {
        Player player = getTradingPlayer();
        // Vanilla MerchantMenu.removed returns both uncompleted input stacks to this player.
        if (player instanceof ServerPlayer serverPlayer && tradingMenu != null
                && player.containerMenu == tradingMenu) serverPlayer.closeContainer();
        setTradingPlayer(null);
        anchorCheckTicks = 0;
        workPointValid = false;
    }

    @Override public void die(DamageSource source) {
        if (!level().isClientSide) interruptTrading();
        super.die(source);
    }

    @Override public void remove(RemovalReason reason) {
        if (!level().isClientSide) interruptTrading();
        super.remove(reason);
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!isAlive() || isSleeping() || isBaby() || !calm() || safeTicks > 0 || player.isSpectator()
                || hasGrudge(player.getUUID())) return InteractionResult.PASS;
        if (getOffers().isEmpty()) return InteractionResult.PASS;
        if (!level().isClientSide) {
            setTradingPlayer(player);
            openTradingScreen(player, getDisplayName().copy().append(" · ").append(Component.translatable(
                    "entity.forbidden_hex.withered_remnant.profession." + profession.name().toLowerCase(java.util.Locale.ROOT))), 1);
            if (player.containerMenu instanceof MerchantMenu menu && menu.getOffers() == getOffers()) tradingMenu = menu;
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override protected void updateTrades() {
        RemnantTrades.currency().ifPresent(currency -> {
            getOffers().addAll(RemnantTrades.create(profession, currency));
            RemnantTrades.addLocalOffers(this, getOffers(), currency);
        });
    }
    @Override protected void rewardTradeXp(MerchantOffer offer) { }
    @Override public boolean showProgressBar() { return false; }
    @Override public boolean canRestock() { return true; }
    @Override @Nullable public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) { return null; }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("RemnantGrudges", grudges.save());
        if (home != null) tag.putLong("RemnantHome", home.asLong());
        if (homeDimension != null) tag.putString("RemnantHomeDimension", homeDimension);
        tag.put("RemnantRoutine", routine.save());
        tag.putString("RemnantProfession", profession.name());
        tag.putInt("RemnantTradeRevision", RemnantTrades.REVISION);
        if (assignedBed != null) tag.putLong("RemnantBed",assignedBed.asLong());
        if (sheepShelter != null) tag.putLong("SheepShelter",sheepShelter.asLong());
        if (workPoint != null) tag.putLong("RemnantWork", workPoint.asLong());
        if (meetingPoint != null) tag.putLong("RemnantMeeting", meetingPoint.asLong());
        if (refugePoint != null) tag.putLong("RemnantRefuge", refugePoint.asLong());
        tag.putInt("RemnantAttackCooldown", attackCooldown);
        tag.putInt("RemnantSafeTicks", safeTicks);
        tag.putInt("RemnantAlarmCooldown", alarmCooldown);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        grudges.load(tag.getList("RemnantGrudges", Tag.TAG_COMPOUND));
        home = null;
        clearRestriction();
        homeDimension = null;
        workPoint = meetingPoint = refugePoint = null;
        boolean sameDimension = !tag.contains("RemnantHomeDimension", Tag.TAG_STRING)
                || tag.getString("RemnantHomeDimension").equals(level().dimension().location().toString());
        if (sameDimension && tag.contains("RemnantHome", Tag.TAG_LONG)) setHome(BlockPos.of(tag.getLong("RemnantHome")));
        try { profession = RemnantRoutine.Profession.valueOf(tag.getString("RemnantProfession")); }
        catch (IllegalArgumentException ignored) { profession = RemnantRoutine.Profession.GROCER; }
        if (getOffers().isEmpty()) updateTrades();
        else {
            int revision = tag.getInt("RemnantTradeRevision");
            if (revision < 2 || (revision < 3 && profession == RemnantRoutine.Profession.GROCER))
                RemnantTrades.currency().ifPresent(currency -> RemnantTrades.extend(this, getOffers(), currency));
            if (revision < 4)
                RemnantTrades.currency().ifPresent(currency -> RemnantTrades.addLocalOffers(this, getOffers(), currency));
        }
        assignedBed = sheepShelter = null;
        routine.load(tag.getCompound("RemnantRoutine"));
        if (sameDimension && home != null) {
            if (tag.contains("RemnantBed",Tag.TAG_LONG)) assignedBed = boundedAnchor(BlockPos.of(tag.getLong("RemnantBed")));
            if (tag.contains("SheepShelter",Tag.TAG_LONG)) sheepShelter = boundedAnchor(BlockPos.of(tag.getLong("SheepShelter")));
            if (tag.contains("RemnantWork", Tag.TAG_LONG)) workPoint = boundedAnchor(BlockPos.of(tag.getLong("RemnantWork")));
            if (tag.contains("RemnantMeeting", Tag.TAG_LONG)) meetingPoint = boundedAnchor(BlockPos.of(tag.getLong("RemnantMeeting")));
            if (tag.contains("RemnantRefuge", Tag.TAG_LONG)) refugePoint = boundedAnchor(BlockPos.of(tag.getLong("RemnantRefuge")));
        }
        attackCooldown = Math.max(0, Math.min(ATTACK_INTERVAL, tag.getInt("RemnantAttackCooldown")));
        safeTicks = Math.max(0, Math.min(400, tag.getInt("RemnantSafeTicks")));
        alarmCooldown = Math.max(0, Math.min(100, tag.getInt("RemnantAlarmCooldown")));
        attackTicks = 0;
        attackTarget = null;
        setTarget(null);
        chaseTicks = 0;
        unseenTicks = 0;
        setTradingPlayer(null);
        anchorCheckTicks = 0;
        workPointValid = false;
    }

    private final class DefendGoal extends Goal {
        private int pathCooldown;
        DefendGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return getTarget() != null && validThreat(getTarget()) && !isTrading(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void stop() { attackTicks = 0; attackTarget = null; getNavigation().stop(); }
        @Override public void tick() {
            LivingEntity target = getTarget();
            if (target == null || !validThreat(target)) return;
            getLookControl().setLookAt(target, 30.0F, 30.0F);
            double reach = Math.pow(getBbWidth() + target.getBbWidth() + .5, 2);
            if (attackTicks > 0) {
                getNavigation().stop();
                if (--attackTicks == 0) {
                    if (target.getUUID().equals(attackTarget) && distanceToSqr(target) <= reach
                            && getSensing().hasLineOfSight(target) && doHurtTarget(target)) {
                        boolean weapon = getMainHandItem().getItem() instanceof SwordItem
                                || getMainHandItem().getItem() instanceof AxeItem
                                || getMainHandItem().getItem() instanceof TridentItem;
                        com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                                com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.mobAttack(
                                        weapon ? SoundEvents.PLAYER_ATTACK_SWEEP : SoundEvents.PLAYER_ATTACK_WEAK,
                                        net.minecraft.sounds.SoundSource.NEUTRAL, position(), 0.8F, 1.0F));
                    }
                    attackTarget = null;
                }
            } else if (attackCooldown == 0 && distanceToSqr(target) <= reach && getSensing().hasLineOfSight(target)) {
                attackTicks = ATTACK_WINDUP;
                attackTarget = target.getUUID();
                attackCooldown = ATTACK_INTERVAL;
                getNavigation().stop();
                boolean weapon = getMainHandItem().getItem() instanceof SwordItem
                        || getMainHandItem().getItem() instanceof AxeItem
                        || getMainHandItem().getItem() instanceof TridentItem;
                triggerAnim("main", weapon ? (getMainArm() == HumanoidArm.LEFT
                        ? "armed_attack_left" : "armed_attack") : "attack");
            } else if (--pathCooldown <= 0 && attackCooldown <= ATTACK_INTERVAL - 13 && localPosition(target.blockPosition())) {
                pathCooldown = 10;
                getNavigation().moveTo(target, 1.0);
            }
        }
    }

    private final class RetreatGoal extends Goal {
        @Nullable private Vec3 destination;
        RetreatGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() {
            LivingEntity target = getTarget();
            if (target == null || getHealth() >= getMaxHealth() * .3F || !validThreat(target)) return false;
            destination = refugePoint != null && safeAnchor(refugePoint)
                    && refugePoint.distToCenterSqr(target.position()) > distanceToSqr(target) + 4
                    ? Vec3.atBottomCenterOf(refugePoint)
                    : DefaultRandomPos.getPosAway(WitheredRemnantEntity.this, 8, 3, target.position());
            return destination != null && localPosition(BlockPos.containing(destination));
        }
        @Override public boolean canContinueToUse() { return getTarget() != null && getHealth() < getMaxHealth() * .3F && !getNavigation().isDone(); }
        @Override public void start() {
            interruptTrading();
            attackTicks = 0; attackTarget = null;
            getNavigation().moveTo(destination.x, destination.y, destination.z, 1.15);
        }
        @Override public void stop() { getNavigation().stop(); }
    }

    private final class ReturnHomeGoal extends Goal {
        private int retry;
        ReturnHomeGoal() { setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse() {
            if (retry > 0) { retry--; return false; }
            return calm() && (safeTicks > 0 || workPoint == null) && home != null && safeAnchor(home)
                    && home.distToCenterSqr(position()) > (safeTicks > 0 ? 4.0 : 100.0);
        }
        @Override public void start() {
            retry = 40;
            getNavigation().moveTo(home.getX() + .5, home.getY(), home.getZ() + .5, .8);
        }
        @Override public boolean canContinueToUse() { return calm() && !getNavigation().isDone() && home != null && home.distToCenterSqr(position()) > 4.0; }
        @Override public void stop() { getNavigation().stop(); }
    }

    private final class RoutineGoal extends Goal {
        @Nullable private BlockPos destination;
        @Nullable private RemnantSettlementRoutes.Network roadNetwork;
        @Nullable private RemnantSettlementRoutes.Cursor roadRoute;
        private final RemnantNavigationBudget navigationBudget = new RemnantNavigationBudget();
        private int socialRetry;
        private int anchorRetry;
        @Nullable private BlockPos nextAnchor;
        private RemnantRoutine.Activity planned;
        private boolean enteredHome;
        RoutineGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return calm() && safeTicks == 0 && home != null && workPoint != null; }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void stop() { getNavigation().stop(); navigationBudget.reset(); destination = null; roadNetwork = null; roadRoute = null; anchorRetry = 0; planned = null; enteredHome = false; }
        @Override public void tick() {
            if (isSleeping()) { getNavigation().stop(); setActivity(RemnantRoutine.Activity.REST); return; }
            var scheduled = scheduled();
            if (--anchorRetry <= 0 || scheduled != planned) {
                anchorRetry = RemnantNavigationBudget.nextPeriodicDelay(level().getGameTime(), getUUID().hashCode(), 40);
                // Mob runs goals before customServerAiStep. A first/resumed WORK goal must
                // not latch the uninitialized workstation cache's home fallback for 40 ticks.
                if (scheduled != planned && scheduled == RemnantRoutine.Activity.WORK)
                    workPointValid = workPoint != null && validWorkPoint(workPoint);
                if (scheduled != planned) enteredHome = home.distToCenterSqr(position()) <= 4.0
                        || refugePoint != null && refugePoint.distToCenterSqr(position()) <= 4.0;
                planned = scheduled;
                BlockPos candidate = switch (scheduled) {
                    case WORK -> workPointValid ? workPoint : home;
                    case SOCIAL, WATCH -> meetingPoint != null && safeAnchor(meetingPoint) ? meetingPoint : home;
                    case REST -> restDestination();
                    default -> home;
                };
                nextAnchor = candidate != null && safeAnchor(candidate) ? candidate : null;
            }
            BlockPos next = nextAnchor;
            if (next == null) { getNavigation().stop(); setActivity(RemnantRoutine.Activity.REST); return; }
            // Social partners must actually enter the shared four-block interaction area.
            double arrivalDistanceSqr = scheduled == RemnantRoutine.Activity.SOCIAL ? 1.0 : 4.0;
            boolean arrived = next.distToCenterSqr(position()) <= arrivalDistanceSqr && clearArrival(next);
            setActivity(!arrived || scheduled == RemnantRoutine.Activity.REST && !enteredHome ? RemnantRoutine.Activity.RETURN
                    : scheduled == RemnantRoutine.Activity.WORK && !next.equals(workPoint)
                    ? RemnantRoutine.Activity.REST : scheduled);
            if (!next.equals(destination)) {
                destination = next; navigationBudget.reset(); roadRoute = null;
                roadNetwork = RemnantSettlementRoutes.authored(home, workPoint, meetingPoint, refugePoint, profession);
            }
            if (!arrived && roadRoute != null && roadRoute.advance(position())) {
                getNavigation().stop(); navigationBudget.reset();
            }
            if (arrived && assignedBed != null && next.equals(refugePoint) && scheduled == RemnantRoutine.Activity.REST
                    && UpperSettlementClock.isNight(level()) && level().hasChunkAt(assignedBed) && assignedBed.distToCenterSqr(position()) <= 6) {
                var bed = level().getBlockState(assignedBed);
                if (bed.getBlock() instanceof EmberWoolBedBlock && bed.getValue(BedBlock.PART)==BedPart.HEAD
                        && !bed.getValue(BedBlock.OCCUPIED)) {
                    startSleeping(assignedBed);
                    getNavigation().stop();
                    return;
                }
            }
            if (arrived) getNavigation().stop();
            else if ((onGround() || isInWaterOrBubble() || isInLava() || isPassenger())
                    && navigationBudget.shouldRequest(level().getGameTime(), position(), getNavigation().isDone())) {
                boolean moving;
                if (roadNetwork != null && roadNetwork.contains(next)) {
                    // An explicit retry after sustained lack of progress must not reuse the
                    // navigation object's cached path through the very same new obstacle.
                    getNavigation().stop();
                    moving = followRoad(next);
                } else moving = followOriginal(next, scheduled);
                navigationBudget.attempted(level().getGameTime(), position(), moving, getUUID().hashCode());
            }
            if (arrived && scheduled == RemnantRoutine.Activity.SOCIAL && --socialRetry <= 0) {
                socialRetry = RemnantNavigationBudget.nextPeriodicDelay(level().getGameTime(), getUUID().hashCode() ^ 0x51a3, 80);
                level().getEntitiesOfClass(WitheredRemnantEntity.class, getBoundingBox().inflate(4),
                        other -> other != WitheredRemnantEntity.this && other.calm()
                                && other.activity() == RemnantRoutine.Activity.SOCIAL)
                        .stream().limit(2).findFirst().ifPresent(other -> getLookControl().setLookAt(other, 20, 20));
            }
        }

        private boolean clearArrival(BlockPos next) {
            // A nearby workstation behind a newly placed wall is not an arrived workstation.
            BlockPos current = blockPosition();
            for (int cx = Math.min(current.getX(), next.getX()) >> 4; cx <= Math.max(current.getX(), next.getX()) >> 4; cx++)
                for (int cz = Math.min(current.getZ(), next.getZ()) >> 4; cz <= Math.max(current.getZ(), next.getZ()) >> 4; cz++)
                    if (!level().hasChunkAt(new BlockPos(cx << 4, next.getY(), cz << 4))) return false;
            return level().clip(new net.minecraft.world.level.ClipContext(position().add(0, .5, 0),
                    Vec3.atCenterOf(next), net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, WitheredRemnantEntity.this))
                    .getType() == net.minecraft.world.phys.HitResult.Type.MISS;
        }

        private void countRequest() { if (routinePathRequests < Integer.MAX_VALUE) routinePathRequests++; }

        private boolean followOriginal(BlockPos next, RemnantRoutine.Activity scheduled) {
            countRequest();
            // Preserve custom settlements and the original exact social/REST arrival behavior.
            return scheduled == RemnantRoutine.Activity.SOCIAL
                    ? getNavigation().moveTo(getNavigation().createPath(next, 0), .65)
                    : scheduled == RemnantRoutine.Activity.REST
                    ? getNavigation().moveTo(getNavigation().createPath(next, 0, 32), .65)
                    : getNavigation().moveTo(next.getX() + .5, next.getY(), next.getZ() + .5, .65);
        }

        @Nullable private net.minecraft.world.level.pathfinder.Path completePath(BlockPos target) {
            if (!safeAnchor(target)) return null;
            countRequest();
            var path = getNavigation().createPath(target, 0, 32);
            return path != null && path.canReach() ? path : null;
        }

        private boolean followRoad(BlockPos target) {
            if (roadRoute == null) {
                // At most three local links. No structure search or forced world loading.
                for (BlockPos start : roadNetwork.nearest(position(), 3)) {
                    if (!safeAnchor(start)) continue;
                    var candidate = roadNetwork.route(start, target);
                    if (start.distToCenterSqr(position()) <= 1.0 && clearArrival(start)) {
                        candidate.advance(position()); roadRoute = candidate; break;
                    }
                    var connection = completePath(start);
                    if (connection != null && getNavigation().moveTo(connection, .65)) {
                        roadRoute = candidate; return true;
                    }
                }
                if (roadRoute == null) return directDetour(target);
            }
            BlockPos hop = roadRoute.next();
            var path = completePath(hop);
            if (path != null && getNavigation().moveTo(path, .65)) return true;
            roadRoute = null;
            // A real local detour may bypass a changed road. Partial paths do not complete a leg.
            return !hop.equals(target) && directDetour(target);
        }

        private boolean directDetour(BlockPos target) {
            var path = completePath(target);
            if (path != null && getNavigation().moveTo(path, .65)) return true;
            getNavigation().stop();
            return false;
        }

        private BlockPos restDestination() {
            if (tendingFlock && sheepShelter != null && !UpperSettlementClock.isNight(level())) {
                int towardHouse = Integer.compare(home.getZ(), sheepShelter.getZ());
                var gate = sheepShelter.offset(0,0,3*towardHouse);
                if (safeAnchor(gate)) { enteredHome = true; return gate; }
            }
            // Authored G14 homes place their open entrance three blocks toward the public road.
            // Latch this leg until the next activity, so a doorway turn cannot switch it back.
            if (assignedBed != null) { enteredHome = true; return refugePoint; }
            if (!enteredHome) {
                int approach = meetingPoint == null ? 0 : Integer.compare(meetingPoint.getZ(),home.getZ());
                BlockPos entrance = home.offset(0,0,3*approach);
                if (approach != 0 && safeAnchor(entrance) && entrance.distToCenterSqr(position()) > 4.0)
                    return entrance;
                enteredHome = true;
            }
            return refugePoint != null && safeAnchor(refugePoint) ? refugePoint : home;
        }
    }
}
