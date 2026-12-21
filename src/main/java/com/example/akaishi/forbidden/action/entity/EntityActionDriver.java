package com.example.akaishi.forbidden.action.entity;

import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionController;
import com.example.akaishi.forbidden.action.core.ActionHost;
import com.example.akaishi.forbidden.action.core.ActionInstance;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import com.example.akaishi.forbidden.action.net.ActionNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

/**
 * 通用服务端实体/BOSS 动作驱动器：统一管理起手锁、唯一命中帧复核、收势后摇与硬直取消。
 *
 * <p>设计约束：
 * <ul>
 *   <li>仅在服务端推进状态与唯一命中帧；所有瞬时状态不落盘，读档时调用 {@link #reset()} 恢复待机。</li>
 *   <li>每次启停/硬直/重置/缓冲衔接都会递增 {@code revision}，防止反伤、跨阶段切换等同步重入回调继续执行旧挥砍。</li>
 *   <li>唯一命中帧触发前强制复核存活、维度、可攻击性、目标 UUID 一致性与宿主自定义条件（距离/视线/掩体），
 *       不绕过 {@code GuardedBoss}/{@code BossHealthGuard} 合法扣血链。</li>
 * </ul>
 */
public final class EntityActionDriver<E extends LivingEntity> {
    public enum CancelReason {
        DEAD,
        TARGET_LOST,
        PRECONDITION_FAILED,
        STAGGERED,
        INTERRUPTED,
        RESET
    }

    /** 起手瞬间冻结的世界位置、水平朝向与锁定目标 UUID。 */
    public record LockedPose(Vec3 origin, Vec3 direction, @Nullable UUID targetId) {
        public static final LockedPose EMPTY = new LockedPose(Vec3.ZERO, Vec3.ZERO, null);
    }

    /** 宿主业务回调（均为默认空实现，按需覆写）。 */
    public interface Handler<E extends LivingEntity> {
        /** 每 tick 复核动作前置条件（如地面/悬停档、未进过场、未切阶段）；返回 {@code false} 立即取消动作。 */
        default boolean canExecute(E entity, ActionInstance instance, @Nullable LivingEntity target) {
            return true;
        }

        /** 唯一命中帧触发前复核锁定目标（距离、视线、可攻击性等）；返回 {@code false} 时本次落空但保留收势。 */
        default boolean verifyTarget(E entity, ActionInstance instance, LivingEntity target) {
            return target.isAlive() && target.level() == entity.level() && entity.hasLineOfSight(target);
        }

        /** 活跃动作每 tick 推进回调（位移、朝向锁定、预警粒子/音效等）。 */
        default void onTick(E entity, ActionInstance instance, double age,
                            @Nullable LivingEntity target, LockedPose pose) {
        }

        /** 唯一命中帧回调：经 {@link ActionInstance#tryMarkImpact(int)} 与目标复核后保证每个标记只触发一次。 */
        default void onImpact(E entity, ActionInstance instance, int impactIndex, int impactTick,
                              @Nullable LivingEntity target, LockedPose pose) {
        }

        /** 动作自然走完收势帧时回调。 */
        default void onComplete(E entity, ActionSpec completedSpec) {
        }

        /** 动作被中途取消或硬直打断时回调。 */
        default void onCancel(E entity, ActionSpec cancelledSpec, CancelReason reason) {
        }
    }

    private final E entity;
    private final ActionController controller;
    private final ActionChannel primaryChannel;
    private boolean strictMobTargetLock = true;
    private int revision;
    private LockedPose lockedPose = LockedPose.EMPTY;
    @Nullable
    private UUID bufferedTargetId;
    private boolean staggered;
    private long nextActionGameTime;

    public EntityActionDriver(E entity, ActionController controller, ActionChannel primaryChannel) {
        this.entity = Objects.requireNonNull(entity, "entity");
        this.controller = Objects.requireNonNull(controller, "controller");
        this.primaryChannel = Objects.requireNonNull(primaryChannel, "primaryChannel");
    }

    public EntityActionDriver(E entity, ActionController controller) {
        this(entity, controller, ActionChannel.FULL_BODY);
    }

    public static <H extends LivingEntity & ActionHost> EntityActionDriver<H> forHost(H host) {
        return new EntityActionDriver<>(host, host.actionController(), ActionChannel.FULL_BODY);
    }

    public static <H extends LivingEntity & ActionHost> EntityActionDriver<H> forHost(H host, ActionChannel channel) {
        return new EntityActionDriver<>(host, host.actionController(), channel);
    }

    /** 将 {@link ActionController} 的状态变化自动绑定到 {@link ActionNetwork#broadcast}。 */
    public EntityActionDriver<E> bindNetworkSync() {
        controller.setSyncListener((channel, instance) -> ActionNetwork.broadcast(entity, channel, instance));
        return this;
    }

    /** 配置当实体为 {@link Mob} 且切目标/丢目标时是否强制判定目标丢失（默认 {@code true}，防止换目标继承旧挥砍）。 */
    public EntityActionDriver<E> strictMobTargetLock(boolean enabled) {
        this.strictMobTargetLock = enabled;
        return this;
    }

    public ActionController controller() {
        return controller;
    }

    public ActionChannel primaryChannel() {
        return primaryChannel;
    }

    public int revision() {
        return revision;
    }

    public LockedPose lockedPose() {
        return lockedPose;
    }

    public boolean isStaggered() {
        return staggered && isBusy();
    }

    @Nullable
    public ActionInstance active() {
        return controller.active(primaryChannel);
    }

    @Nullable
    public ActionSpec activeSpec() {
        ActionInstance inst = active();
        return inst == null ? null : inst.spec();
    }

    public boolean isBusy() {
        return controller.isBusy(primaryChannel);
    }

    public boolean isOnCooldown(long gameTime) {
        return gameTime < nextActionGameTime;
    }

    public void setCooldownUntil(long gameTime) {
        this.nextActionGameTime = Math.max(this.nextActionGameTime, gameTime);
    }

    /** 只读查询当前动作经过 rate 缩放后的时刻（非活跃返回 0）。 */
    public double actionAge(float partialTick) {
        ActionInstance current = active();
        return current == null ? 0.0 : current.age(entity.level().getGameTime(), partialTick);
    }

    /** 只读查询当前动作归一化进度 {@code [0, 1]}（非活跃返回 0）。 */
    public float actionProgress(float partialTick) {
        ActionInstance current = active();
        return current == null ? 0f : current.progress(entity.level().getGameTime(), partialTick);
    }

    public boolean inActiveWindow(float partialTick) {
        ActionInstance current = active();
        return current != null && current.inActiveWindow(entity.level().getGameTime(), partialTick);
    }

    public boolean inCancelWindow(float partialTick) {
        ActionInstance current = active();
        return current != null && current.inCancelWindow(entity.level().getGameTime(), partialTick);
    }

    /** 将实体躯干与头部水平朝向锁定至起手方向（与 {@code AgaitolosRoyalDuel#face} 同口径）。 */
    public void faceLockedDirection() {
        Vec3 dir = lockedPose.direction();
        if (dir.horizontalDistanceSqr() <= 1.0E-6) {
            return;
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        entity.setYRot(yaw);
        entity.setYHeadRot(yaw);
        entity.setYBodyRot(yaw);
    }

    /** 在主通道上启动新动作并建立起手锁（位置、水平朝向与可选目标 UUID）。 */
    public boolean start(ActionSpec spec, @Nullable LivingEntity target) {
        return start(spec, target, 1.0, 0);
    }

    public boolean start(ActionSpec spec, @Nullable LivingEntity target, double rate, int variant) {
        return startInternal(spec, target, rate, variant, false);
    }

    /** 忽略收势冷却强制起手（适用于 BOSS 切阶段/强插转场）；仍受 {@link ActionController} 优先级仲裁约束。 */
    public boolean startForced(ActionSpec spec, @Nullable LivingEntity target, double rate, int variant) {
        return startInternal(spec, target, rate, variant, true);
    }

    private boolean startInternal(ActionSpec spec, @Nullable LivingEntity target, double rate, int variant, boolean ignoreCooldown) {
        Objects.requireNonNull(spec, "spec");
        validateChannel(spec);
        if (!(entity.level() instanceof ServerLevel serverLevel) || !entity.isAlive()) {
            return false;
        }
        long now = serverLevel.getGameTime();
        if (!ignoreCooldown && now < nextActionGameTime) {
            return false;
        }
        if (!controller.tryStart(spec, now, rate, variant)) {
            return false;
        }
        latchStartPose(target, false);
        return true;
    }

    /**
     * 尝试立即起手；若当前正忙，则写入有界输入缓冲（3–5 tick），进入 {@code cancelWindow} 或收势结束时自动衔接。
     */
    public boolean requestOrBuffer(ActionSpec spec, @Nullable LivingEntity target, double rate, int variant, int bufferTicks) {
        Objects.requireNonNull(spec, "spec");
        validateChannel(spec);
        if (!(entity.level() instanceof ServerLevel serverLevel) || !entity.isAlive()) {
            return false;
        }
        long now = serverLevel.getGameTime();
        if (now < nextActionGameTime) {
            return false;
        }
        if (controller.tryStart(spec, now, rate, variant)) {
            latchStartPose(target, false);
            return true;
        }
        this.bufferedTargetId = target == null ? null : target.getUUID();
        controller.requestOrBuffer(spec, now, rate, variant, bufferTicks);
        return false;
    }

    /**
     * 强制进入硬直状态：立即取消当前动作、清空目标锁并在主通道写入硬直动作规格。
     */
    public boolean stagger(ActionSpec staggerSpec, int recoveryDelayTicks, @Nullable Handler<E> handler) {
        Objects.requireNonNull(staggerSpec, "staggerSpec");
        validateChannel(staggerSpec);
        if (!(entity.level() instanceof ServerLevel serverLevel) || !entity.isAlive()) {
            return false;
        }
        cancelInternal(CancelReason.STAGGERED, handler);
        long now = serverLevel.getGameTime();
        if (!controller.tryStart(staggerSpec, now, 1.0, 0)) {
            return false;
        }
        latchStartPose(null, true);
        this.nextActionGameTime = now + staggerSpec.durationTicks() + Math.max(0, recoveryDelayTicks);
        return true;
    }

    /** 服务端每 tick 推进：复核状态 → 活跃回调 → 唯一命中帧结算 → 到期收势与缓冲衔接。 */
    public void tick(@Nullable Handler<E> handler) {
        if (!(entity.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        long now = serverLevel.getGameTime();
        if (!entity.isAlive()) {
            cancelInternal(CancelReason.DEAD, handler);
            return;
        }
        ActionInstance current = controller.active(primaryChannel);
        if (current == null) {
            if (lockedPose != LockedPose.EMPTY || staggered) {
                lockedPose = LockedPose.EMPTY;
                staggered = false;
            }
            controller.tick(now, null);
            ActionInstance bufferedStarted = controller.active(primaryChannel);
            if (bufferedStarted != null) {
                activateBufferedPose(serverLevel);
            }
            return;
        }

        int expectedRevision = this.revision;
        LivingEntity lockedTarget = resolveAndValidateTarget(serverLevel, lockedPose.targetId());
        if (lockedPose.targetId() != null && lockedTarget == null) {
            cancelInternal(CancelReason.TARGET_LOST, handler);
            return;
        }
        if (handler != null && !handler.canExecute(entity, current, lockedTarget)) {
            cancelInternal(CancelReason.PRECONDITION_FAILED, handler);
            return;
        }

        if (handler != null && !current.isCancelled()) {
            handler.onTick(entity, current, current.age(now, 0f), lockedTarget, lockedPose);
            if (this.revision != expectedRevision || !entity.isAlive() || current.isCancelled()) {
                return;
            }
        }

        ActionSpec activeSpec = current.spec();
        LockedPose activePose = this.lockedPose;
        controller.tick(now, (inst, index, impactTick) -> {
            if (handler == null || inst != current || this.revision != expectedRevision
                    || !entity.isAlive() || inst.isCancelled()) {
                return;
            }
            if (activePose.targetId() != null) {
                LivingEntity targetNow = resolveAndValidateTarget(serverLevel, activePose.targetId());
                if (targetNow == null || !handler.verifyTarget(entity, inst, targetNow)) {
                    return;
                }
                handler.onImpact(entity, inst, index, impactTick, targetNow, activePose);
            } else {
                handler.onImpact(entity, inst, index, impactTick, null, activePose);
            }
        });

        if (this.revision == expectedRevision) {
            ActionInstance afterTick = controller.active(primaryChannel);
            if (afterTick != current) {
                this.lockedPose = LockedPose.EMPTY;
                this.staggered = false;
                if (handler != null) {
                    handler.onComplete(entity, activeSpec);
                }
                // 校验 onComplete 未触发新取消/重置；若输入缓冲已无缝衔接新动作，则立即建立新起手锁
                if (this.revision == expectedRevision && afterTick != null
                        && controller.active(primaryChannel) == afterTick) {
                    activateBufferedPose(serverLevel);
                }
            }
        }
    }

    /** 主动取消主通道动作。 */
    public void cancel(CancelReason reason, @Nullable Handler<E> handler) {
        cancelInternal(reason == null ? CancelReason.INTERRUPTED : reason, handler);
    }

    /** 读档、脱战或阶段切换重置：清空所有瞬时动作状态与锁定目标，绝不留半截攻击态。 */
    public void reset() {
        this.revision++;
        this.lockedPose = LockedPose.EMPTY;
        this.bufferedTargetId = null;
        this.staggered = false;
        this.nextActionGameTime = 0L;
        this.controller.clearAll();
    }

    private void validateChannel(ActionSpec spec) {
        if (spec.channel() != primaryChannel) {
            throw new IllegalArgumentException("ActionSpec channel " + spec.channel()
                    + " does not match driver primary channel " + primaryChannel);
        }
    }

    private void latchStartPose(@Nullable LivingEntity target, boolean isStagger) {
        Vec3 origin = entity.position();
        Vec3 direction = resolveHorizontalDirection(entity, target);
        UUID targetId = target == null ? null : target.getUUID();
        this.lockedPose = new LockedPose(origin, direction, targetId);
        this.bufferedTargetId = null;
        this.staggered = isStagger;
        this.revision++;
    }

    private void activateBufferedPose(ServerLevel serverLevel) {
        LivingEntity resolved = resolveAndValidateTarget(serverLevel, this.bufferedTargetId);
        if (resolved == null && entity instanceof Mob mob) {
            LivingEntity mobTarget = mob.getTarget();
            if (mobTarget != null && mobTarget.isAlive() && mobTarget.level() == serverLevel && mob.canAttack(mobTarget)) {
                resolved = mobTarget;
            }
        }
        latchStartPose(resolved, false);
    }

    private void cancelInternal(CancelReason reason, @Nullable Handler<E> handler) {
        ActionInstance existing = controller.active(primaryChannel);
        this.revision++;
        this.lockedPose = LockedPose.EMPTY;
        this.bufferedTargetId = null;
        this.staggered = false;
        boolean removed = controller.cancel(primaryChannel);
        if (removed && existing != null && handler != null) {
            handler.onCancel(entity, existing.spec(), reason);
        }
    }

    @Nullable
    private LivingEntity resolveAndValidateTarget(ServerLevel level, @Nullable UUID id) {
        if (id == null) {
            return null;
        }
        Entity candidate = level.getEntity(id);
        if (!(candidate instanceof LivingEntity living) || !living.isAlive() || living.level() != level) {
            return null;
        }
        if (entity instanceof Mob mob) {
            if (!mob.canAttack(living)) {
                return null;
            }
            if (strictMobTargetLock) {
                LivingEntity currentTarget = mob.getTarget();
                if (currentTarget == null || !id.equals(currentTarget.getUUID())) {
                    return null;
                }
            }
        }
        return living;
    }

    private static Vec3 resolveHorizontalDirection(LivingEntity entity, @Nullable LivingEntity target) {
        if (target != null) {
            Vec3 delta = target.position().subtract(entity.position());
            Vec3 planar = new Vec3(delta.x, 0.0, delta.z);
            if (planar.lengthSqr() > 1.0E-4) {
                return planar.normalize();
            }
        }
        Vec3 facing = Vec3.directionFromRotation(0f, entity.getYRot());
        Vec3 planar = new Vec3(facing.x, 0.0, facing.z);
        return planar.lengthSqr() > 1.0E-4 ? planar.normalize() : new Vec3(0.0, 0.0, 1.0);
    }
}
