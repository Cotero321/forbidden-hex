package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.engine.EngineDiagnostics;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.engine.EngineNetworkAoi;
import com.mojang.logging.LogUtils;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public record ReworkCastFx(UUID session, int revision, Phase phase, long worldTick, int casterId,
                           InteractionHand hand, Vec3 a, Vec3 b, int targetId, int effectIndex,
                           float amountRatio, int planDigest, short reason) {
    public enum Phase { BEGIN, CHARGE, COMMIT, PULSE, HIT, APPLIED, RESISTED, FAIL, STOP, SOUND, TRACE, LINK, ORBIT, ARM, ECHO, EROSION, HOLD,
        SCREEN, SCREEN_RIPPLE;
        public boolean visualOnly() {
            return switch (this) {
                case TRACE, LINK, ORBIT, ARM, ECHO, EROSION, HOLD, SCREEN, SCREEN_RIPPLE -> true;
                default -> false;
            };
        }
    }
    /** RESISTED reason for a confirmed physical wave obstruction, distinct from target refusal or chunk unload. */
    public static final short WAVE_OCCLUDED_REASON = -1;
    /** Negative, non-entity target: A is confirmed field geometry, never a legacy caster eye position. */
    public static final int FIELD_GEOMETRY = -2;
    /** First unobstructed launch segment. For 挥, A remains the sweep pivot. */
    public static final int PROJECT_OUTLET_TRACE = -3;
    /** For 挥 only, reason 1 permits joining two full-length rays across a clear fan of samples. */
    public static final short SWEEP_CLEAR = 1;
    /** On a 汲 HIT only. Damage can land without restoring any life. */
    public static final short SIPHON_RESTORED = 1;
    // Only negotiated projectile TRACE packets use a non-negative target. No entity ID is involved.
    // A turn, a reflection and a physical contact say nothing about the success of a spell effect.
    public enum TraceEnd {
        FLIGHT, CONTACT, PIERCE, TURN,
        DOWN(Direction.DOWN), UP(Direction.UP), NORTH(Direction.NORTH), SOUTH(Direction.SOUTH),
        WEST(Direction.WEST), EAST(Direction.EAST);

        private final Direction reflection;
        TraceEnd() { this(null); }
        TraceEnd(Direction reflection) { this.reflection = reflection; }
        public Direction reflection() { return reflection; }

        static TraceEnd bounce(Direction face) {
            return switch (face) {
                case DOWN -> DOWN;
                case UP -> UP;
                case NORTH -> NORTH;
                case SOUTH -> SOUTH;
                case WEST -> WEST;
                case EAST -> EAST;
            };
        }
    }
    private static final TraceEnd[] TRACE_ENDS = TraceEnd.values();
    private static final int LEGS = 3, FROM_OUTLET = 1, RETURNING = 2;
    private static final int TRACE_TARGETS = 3 * LEGS * TRACE_ENDS.length;
    /** SOUND alone uses these reason codes; existing phase/reason meanings and packet layout stay unchanged. */
    public enum Sound {
        RESULT(null), SCREEN_INTERCEPT("screen_intercept"), SCREEN_EXHAUSTED("screen_exhausted"),
        SCREEN_EXPIRE("screen_expire"), GUARD_TRANSFER_ALLY("guard_transfer_ally"),
        GUARD_TRANSFER_OWNER("guard_transfer_owner"), GUARD_DISCONNECT("guard_disconnect"),
        CONCEAL_EXPOSED("conceal_exposed"), DECOY_HIT("decoy_hit"), BOUNCE_WALL("bounce_wall"),
        RETURN_TURN("return_turn"), EMPOWER_SPENT("empower_spent"), RECOIL_REDUCE("recoil_reduce"),
        RECOIL_RETALIATE("recoil_retaliate"), SHIFT_DEPART("shift_depart"), SHIFT_BLOCKED("shift_blocked"),
        SENSE_FOUND("sense_found"), HOLD_CHARGE("hold_charge"), CHANNEL_STOP("channel_stop"),
        TRIGGER_ARM("trigger_arm"), SIPHON_RESTORE("siphon_restore"), CHARGE_READY("charge_ready"),
        MARK_TRIGGER("mark_trigger"), CHAIN_HOP("chain_hop");

        private final String cue;
        Sound(String cue) { this.cue = cue; }
        public String cue() { return cue; }
        public static Sound fromReason(int reason) {
            return reason >= 0 && reason < values().length ? values()[reason] : null;
        }
    }
    public boolean retainsAfterStop(Phase cue) {
        if (phase != Phase.STOP) throw new IllegalStateException("Expected a terminal receipt");
        return switch (cue) {
            case FAIL -> true;
            case APPLIED, HIT, RESISTED, COMMIT, PULSE, TRACE, LINK, SCREEN_RIPPLE ->
                    reason == ReworkCastSessions.Stop.COMPLETE.ordinal();
            default -> false;
        };
    }
    public record Seed(UUID session, int digest, CompoundTag core) {}
    private static final ResourceLocation EVENT = new ResourceLocation("forbidden_hex", "rework_cast_fx");
    private static final ResourceLocation CORE = new ResourceLocation("forbidden_hex", "rework_cast_fx_core");
    private static final Phase[] PHASES = Phase.values();
    private static Consumer<ReworkCastFx> events;
    private static Consumer<Seed> seeds;

    public static void listen(Consumer<ReworkCastFx> onEvent, Consumer<Seed> onSeed) {
        events = onEvent;
        seeds = onSeed;
    }

    public static void registerClientReceiver() {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, EVENT, (buffer, context) -> {
            var event = decode(buffer);
            if (event != null) context.queue(() -> { if (events != null) events.accept(event); });
        });
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CORE, (buffer, context) -> {
            if (buffer.readableBytes() < 22 || buffer.readableBytes() > 16384) return;
            UUID session = buffer.readUUID();
            int digest = buffer.readInt();
            var core = buffer.readNbt();
            if (core != null && !buffer.isReadable() && ReworkFxCore.digest(core) == digest)
                context.queue(() -> { if (seeds != null) seeds.accept(new Seed(session, digest, core)); });
        });
    }

    static ReworkCastFx decode(FriendlyByteBuf buffer) {
        if (buffer.readableBytes() != 97) return null;
        UUID session = buffer.readUUID();
        int revision = buffer.readInt();
        int phase = buffer.readUnsignedByte();
        long tick = buffer.readLong();
        int caster = buffer.readInt();
        int hand = buffer.readUnsignedByte();
        Vec3 start = new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
        Vec3 end = new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
        int target = buffer.readInt();
        int index = buffer.readUnsignedByte();
        float amount = buffer.readFloat();
        int digest = buffer.readInt();
        short reason = buffer.readShort();
        if (revision < 1 || phase >= PHASES.length || hand > 1 || index > 1 || !(amount >= 0 && amount <= 1)
                || !(start.distanceToSqr(end) <= 128d * 128d)
                || PHASES[phase] == Phase.ORBIT && (reason < 1 || reason > 7)
                || PHASES[phase] == Phase.HOLD && (reason < 0 || reason >= 60 || target != -1 || amount != 0)
                || (PHASES[phase] == Phase.SCREEN || PHASES[phase] == Phase.SCREEN_RIPPLE)
                    && (target != -1 || index != 0 || amount != 0 || Math.abs(start.distanceToSqr(end) - 1) > 1e-5
                    || (PHASES[phase] == Phase.SCREEN ? reason < 1 || reason > 200 : reason < 0 || reason > 1))
                || PHASES[phase] == Phase.EROSION && (target < 0 || reason < 0 || reason >= 4
                    || digest < 0 || digest >= com.example.akaishi.forbidden.magic.table.MagicInkTable.order().size())
                || PHASES[phase] == Phase.TRACE && (reason < 0 || reason >= ReworkSchedule.MAX_PULSES
                    || start.distanceToSqr(end) <= 1e-8 || target != -1 && target != PROJECT_OUTLET_TRACE
                    && (target < 0 || target >= TRACE_TARGETS) || amount != 0)
                || PHASES[phase] == Phase.SOUND && Sound.fromReason(reason) == null) return null;
        return new ReworkCastFx(session, revision, PHASES[phase], tick, caster,
                hand == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, start, end, target, index, amount, digest, reason);
    }

    static int traceTarget(int branch, boolean outlet, boolean returning, TraceEnd end) {
        if (branch < 0 || branch > 2) throw new IllegalArgumentException("Invalid projectile branch");
        int leg = returning ? RETURNING : outlet ? FROM_OUTLET : 0;
        return (branch * TRACE_ENDS.length + end.ordinal()) * LEGS + leg;
    }

    public int traceCarrier() {
        if (phase != Phase.TRACE || targetId < 0) return -1;
        return targetId / TRACE_ENDS.length / LEGS;
    }

    public boolean traceFromOutlet() {
        return phase == Phase.TRACE && (targetId == PROJECT_OUTLET_TRACE || targetId >= 0 && targetId % LEGS == FROM_OUTLET);
    }

    public boolean traceReturning() {
        return traceCarrier() >= 0 && targetId % LEGS == RETURNING;
    }

    public TraceEnd traceEnd() {
        return traceCarrier() < 0 ? TraceEnd.FLIGHT : TRACE_ENDS[targetId / LEGS % TRACE_ENDS.length];
    }

    ReworkCastFx legacyTrace() {
        if (phase != Phase.TRACE || targetId < 0) return this;
        return new ReworkCastFx(session, revision, phase, worldTick, casterId, hand, a, b,
                traceFromOutlet() ? PROJECT_OUTLET_TRACE : -1, effectIndex, amountRatio, planDigest, reason);
    }

    void encode(FriendlyByteBuf buffer) {
        buffer.writeUUID(session);
        buffer.writeInt(revision).writeByte(phase.ordinal()).writeLong(worldTick).writeInt(casterId)
                .writeByte(hand == InteractionHand.MAIN_HAND ? 0 : 1);
        buffer.writeDouble(a.x).writeDouble(a.y).writeDouble(a.z).writeDouble(b.x).writeDouble(b.y).writeDouble(b.z);
        buffer.writeInt(targetId).writeByte(effectIndex).writeFloat(amountRatio).writeInt(planDigest).writeShort(reason);
    }

    static void erosion(ServerLevel level, LivingEntity target, String ink, int pulse) {
        var order = com.example.akaishi.forbidden.magic.table.MagicInkTable.order();
        int index = order.indexOf(ink);
        if (index < 0 || pulse < 0 || pulse >= 4) return;
        var at = target.getBoundingBox().getCenter();
        var event = new ReworkCastFx(UUID.randomUUID(), 1, Phase.EROSION, level.getGameTime(), -1,
                InteractionHand.MAIN_HAND, at, at, target.getId(), 0, 1, index, (short)pulse);
        sendLocal(level, at, event);
    }

    static void resisted(ServerPlayer caster, LivingEntity target) {
        var level = caster.serverLevel();
        var contact = target.getBoundingBox().getCenter();
        var event = new ReworkCastFx(UUID.randomUUID(), 1, Phase.RESISTED, level.getGameTime(), caster.getId(),
                InteractionHand.MAIN_HAND, contact, contact, target.getId(), 0, 0, 0, (short)0);
        sendLocal(level, contact, event);
    }

    private static void sendLocal(ServerLevel level, Vec3 contact, ReworkCastFx event) {
        var hidden = hiddenRecipient(level, event);
        int culled = 0;
        for (var viewer : level.players()) {
            if (!maySee(viewer, event.casterId(), hidden)) continue;
            if (!EngineNetworkAoi.isConnected(viewer)) continue;
            if (!EngineNetworkAoi.isWithinRange(viewer.position(), contact, 96.0)) {
                culled++;
                continue;
            }
            try {
                if (!ReworkPresentationProtocol.supported(viewer)) continue;
                var buffer = new FriendlyByteBuf(Unpooled.buffer(97));
                event.encode(buffer);
                EngineNetwork.sendToPlayer(viewer, EVENT, buffer);
            } catch (RuntimeException failure) {
                LogUtils.getLogger().warn("Could not send spell contact feedback", failure);
            }
        }
        if (culled > 0) EngineDiagnostics.aoiCulled(EVENT, culled);
    }

    private static boolean maySee(ServerPlayer viewer, int casterId, LivingEntity hidden) {
        return hidden == null || viewer == hidden
                || viewer.getId() == casterId && ReworkStealth.revealedTo(viewer, hidden);
    }

    // TRACE encodes a branch in targetId, not an entity. Only personal receipts
    // can locate a hidden body. Field boundaries and other recipients remain public.
    private static LivingEntity hiddenRecipient(ServerLevel level, ReworkCastFx event) {
        if (event.targetId() < 0 || event.targetId() == event.casterId()) return null;
        return switch (event.phase()) {
            case PULSE, HIT, APPLIED, RESISTED, EROSION, LINK, SOUND ->
                    level.getEntity(event.targetId()) instanceof LivingEntity target
                            && ReworkStealth.hiddenBySupportedConcealment(target) ? target : null;
            default -> null;
        };
    }

    /** One settled world event, with no core snapshot or visual cue. Never called by generic state cleanup. */
    static void sound(ServerLevel level, Vec3 at, Sound sound) {
        if (sound == Sound.RESULT || !level.isLoaded(net.minecraft.core.BlockPos.containing(at))) return;
        var event = new ReworkCastFx(UUID.randomUUID(), 1, Phase.SOUND, level.getGameTime(), -1,
                InteractionHand.MAIN_HAND, at, at, -1, 0, 1, 0, (short) sound.ordinal());
        int culled = 0;
        for (var viewer : level.players()) {
            if (!EngineNetworkAoi.isConnected(viewer)) continue;
            if (!EngineNetworkAoi.isWithinRange(viewer.position(), at, 96.0)) {
                culled++;
                continue;
            }
            try {
                if (!ReworkPresentationProtocol.supported(viewer)) continue;
                var buffer = new FriendlyByteBuf(Unpooled.buffer(97));
                event.encode(buffer);
                EngineNetwork.sendToPlayer(viewer, EVENT, buffer);
            } catch (RuntimeException failure) {
                LogUtils.getLogger().warn("Could not send rework sound {}", sound, failure);
            }
        }
        if (culled > 0) EngineDiagnostics.aoiCulled(EVENT, culled);
    }

    /** State receipts belong to the original live owner and level; dimension/death/unload cleanup is silent. */
    static void sound(ServerPlayer owner, ServerLevel level, Vec3 at, Sound sound) {
        if (owner != null && owner.isAlive() && !owner.isRemoved() && owner.serverLevel() == level)
            sound(level, at, sound);
    }

    static final class Stream {
        private final UUID session = UUID.randomUUID();
        private final ServerPlayer caster;
        private final ServerLevel level;
        private final InteractionHand hand;
        private final CompoundTag core;
        private final int digest;
        private int revision;
        private boolean closed;
        private final boolean resultsOnly;
        private final boolean channel;
        private final boolean attached;
        private final boolean siphon;
        private final boolean singleMark;
        private boolean channelCommitted;
        private boolean settledOnce;
        private boolean failed;
        private ReworkCastFx screenState;
        // A reconnect or respawn can have the same UUID, but no client-side session.
        private final Set<ServerPlayer> observers = Collections.newSetFromMap(new IdentityHashMap<>());

        Stream(ServerPlayer caster, InteractionHand hand, ReworkPlanCompiler.Request request) {
            this(caster, hand, request, false);
        }

        Stream(ServerPlayer caster, InteractionHand hand, ReworkPlanCompiler.Request request, boolean resultsOnly) {
            this.caster = caster;
            this.level = caster.serverLevel();
            this.hand = hand;
            this.core = ReworkFxCore.snapshot(request);
            this.digest = ReworkFxCore.digest(core);
            this.resultsOnly = resultsOnly;
            var spell = ReworkSpellNormalizer.normalize(request.syntax());
            var delivery = spell.mainDelivery();
            this.singleMark = spell.effects().size() == 1
                    && spell.effects().get(0).key() == ReworkWordCatalog.WordKey.MARK;
            this.channel = delivery == ReworkWordCatalog.MainDelivery.CHANNEL;
            this.attached = delivery == ReworkWordCatalog.MainDelivery.ATTACH;
            this.siphon = request.wordInks().containsKey(ReworkWordCatalog.WordKey.SIPHON.word().id());
        }

        // A purchased screen lives beyond its casting session, even if the owner swaps the wand.
        private Stream(Stream cast) {
            caster = cast.caster;
            level = cast.level;
            hand = cast.hand;
            core = cast.core;
            digest = cast.digest;
            resultsOnly = false;
            channel = false;
            attached = false;
            siphon = false;
            singleMark = false;
        }

        Stream screen(Vec3 at, Vec3 normal, int ticks) {
            var screen = new Stream(this);
            screen.emitFrom(at.add(normal), Phase.SCREEN, at, -1, 0, (short) ticks);
            return screen;
        }

        /** Send the original clock only to newcomers, without replaying a cast or refilling a pool. */
        void syncScreen(Vec3 center) {
            if (closed || screenState == null || caster.level() != level) return;
            long elapsed = level.getGameTime() - screenState.worldTick();
            if (elapsed <= 0 || elapsed >= screenState.reason() || elapsed % 5 != 0) return;
            observers.removeIf(viewer -> viewer.isRemoved() || viewer.level() != level);
            int culled = 0;
            for (var player : level.players()) {
                if (observers.contains(player) || !EngineNetworkAoi.isConnected(player)) continue;
                if (EngineNetworkAoi.isWithinRange(player.position(), center, 96.0)) {
                    send(player, screenState);
                } else {
                    culled++;
                }
            }
            if (culled > 0) EngineDiagnostics.aoiCulled(EVENT, culled);
        }

        void ripple(Vec3 at, Vec3 normal, boolean exhausted) {
            emitFrom(at.add(normal), Phase.SCREEN_RIPPLE, at, -1, 0, (short)(exhausted ? 1 : 0));
        }

        void closeScreen() {
            origin(Phase.STOP, (short) ReworkCastSessions.Stop.COMPLETE.ordinal());
        }

        void emit(Phase phase, Vec3 end, int target, float ratio, short reason) {
            emitFrom(null, phase, end, target, ratio, reason);
        }

        boolean settledOnce() { return settledOnce; }

        /** Only a successfully installed trigger has a host receipt. A mark stays private. */
        void hostApplied(ReworkCompiledPlan plan, LivingEntity host) {
            if (closed || caster.level() != level || host.level() != level || !host.isAlive() || host.isRemoved()) return;
            var effect = ReworkTriggers.hostEffect(plan);
            boolean mark = effect.word().key() == ReworkWordCatalog.WordKey.MARK;
            // The arming cue is private even when concealment suppresses the visible mark.
            sound(Sound.TRIGGER_ARM, mark ? ReworkWandExit.castPoint(caster, hand) : host.getBoundingBox().getCenter());
            if (mark && (ReworkStealth.hiddenBySupportedConcealment(host) || host.isInvisible()
                    || host.isCrouching() || !caster.hasLineOfSight(host))) return;
            Vec3 at = mark ? host.getBoundingBox().getCenter() : host.position();
            emitFrom(at, Phase.APPLIED, at, mark ? host.getId() : -1, 1, (short)0, null,
                    plan.effects().indexOf(effect), mark);
        }

        // Confirmed path only. A trace is never an impact or an audio cue.
        void trace(Vec3 start, Vec3 end, int pulse) {
            if (start.distanceToSqr(end) > 1e-8)
                emitFrom(start, Phase.TRACE, end, -1, 0, (short)pulse);
        }

        void sweepTrace(Vec3 pivot, Vec3 tip, boolean first, boolean clear) {
            // Mark the actual first ray, even when it immediately hits and a result precedes this trace.
            if (pivot.distanceToSqr(tip) > 1e-8)
                emitFrom(pivot, Phase.TRACE, tip, first ? PROJECT_OUTLET_TRACE : -1, 0, clear ? SWEEP_CLEAR : 0);
        }

        void projectileTrace(Vec3 start, Vec3 end, int pulse, int branch, boolean outlet, boolean returning, TraceEnd kind) {
            if (start.distanceToSqr(end) > 1e-8)
                emitFrom(start, Phase.TRACE, end, traceTarget(branch, outlet, returning, kind), 0, (short)pulse);
        }

        void link(Vec3 from, LivingEntity previous, Vec3 to, LivingEntity next, int jump) {
            // A link reveals two positions. Its destination's receipt alone cannot authorize both.
            emitFrom(from, Phase.LINK, to, next.getId(), 0, (short)jump,
                    ReworkStealth.hiddenBySupportedConcealment(previous) ? previous : null);
        }

        void emitFrom(Vec3 start, Phase phase, Vec3 end, int target, float ratio, short reason) {
            emitFrom(start, phase, end, target, ratio, reason, null);
        }

        private void emitFrom(Vec3 start, Phase phase, Vec3 end, int target, float ratio, short reason,
                              LivingEntity hiddenStart) {
            emitFrom(start, phase, end, target, ratio, reason, hiddenStart, 0, false);
        }

        private void emitFrom(Vec3 start, Phase phase, Vec3 end, int target, float ratio, short reason,
                              LivingEntity hiddenStart, int effectIndex, boolean casterOnly) {
            if (closed) return;
            if (phase == Phase.FAIL) {
                if (failed) return;
                failed = true;
            }
            if (!channel && ratio > 0 && (phase == Phase.APPLIED || phase == Phase.HIT)) settledOnce = true;
            if (phase == Phase.COMMIT && channel) channelCommitted = true;
            if (phase == Phase.STOP && channelCommitted) {
                channelCommitted = false;
                if (caster.level() == level && caster.isAlive() && !caster.isRemoved())
                    sound(Sound.CHANNEL_STOP, caster.getEyePosition());
            }
            // Both entity and block marks use the common receipt path. Keep the flight public,
            // but never announce a private result (including its sound) to other viewers.
            if (singleMark && (phase == Phase.APPLIED || phase == Phase.RESISTED)) casterOnly = true;
            if (resultsOnly && phase != Phase.STOP && phase != Phase.SOUND && phase != Phase.HOLD) {
                if (phase != Phase.HIT && phase != Phase.APPLIED) return;
                phase = Phase.SOUND;
                reason = (short) Sound.RESULT.ordinal();
            }
            if (phase == Phase.STOP) closed = true;
            // A supplied start is already a confirmed segment, field, or surface normal.
            // Only hand-originated cues need a model-space fallback for an unseen hand.
            Vec3 origin = start != null ? start : castOrigin(phase, reason);
            // An attached carrier's release is at the wand. Its host may already be hidden.
            if (phase == Phase.COMMIT && target >= 0) {
                end = origin;
                target = -1;
            }
            if (phase == Phase.STOP || phase == Phase.FAIL && caster.level() != level) end = origin;
            var event = new ReworkCastFx(session, ++revision, phase, level.getGameTime(), caster.getId(), hand,
                    origin, end, target, effectIndex, ratio, digest, reason);
            if (phase == Phase.SCREEN) screenState = event;
            var hidden = hiddenRecipient(level, event);
            int culled = 0;
            for (var player : level.players()) {
                if (casterOnly && player != caster) continue;
                if (!EngineNetworkAoi.isConnected(player)) continue;
                if (!maySee(player, event.casterId(), hidden) || !maySee(player, event.casterId(), hiddenStart)) continue;
                if (player != caster && (phase == Phase.ARM
                        || phase == Phase.SOUND && (reason == Sound.TRIGGER_ARM.ordinal() || reason == Sound.SENSE_FOUND.ordinal()))) continue;
                boolean terminal = phase == Phase.STOP;
                if (terminal && !observers.contains(player)) continue;
                if (!terminal) {
                    if (caster.level() != level) continue;
                    if (!EngineNetworkAoi.isWithinSegmentRange(player.position(), origin, end, 96.0)) {
                        culled++;
                        continue;
                    }
                }
                send(player, event);
            }
            if (culled > 0) EngineDiagnostics.aoiCulled(EVENT, culled);
            if (closed) observers.clear();
        }

        private void send(ServerPlayer player, ReworkCastFx event) {
            try {
                if (!ReworkPresentationProtocol.supported(player)) return;
                if (!observers.contains(player)) {
                    var seed = new FriendlyByteBuf(Unpooled.buffer());
                    seed.writeUUID(session);
                    seed.writeInt(digest);
                    seed.writeNbt(core);
                    EngineNetwork.sendToPlayer(player, CORE, seed);
                    // A first interception can arrive before the next observer check.
                    if (screenState != null && event.phase() == Phase.SCREEN_RIPPLE)
                        sendEvent(player, screenState);
                }
                sendEvent(player, event);
                if (!closed) observers.add(player);
            } catch (RuntimeException failure) {
                LogUtils.getLogger().warn("Could not send rework visual {} for {}", event.phase(), session, failure);
            }
        }

        private static void sendEvent(ServerPlayer player, ReworkCastFx event) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer(97));
            var outbound = event.phase() == Phase.TRACE && event.traceCarrier() >= 0
                    && !ReworkPresentationProtocol.supportsProjectileTraceTracks(player)
                    ? event.legacyTrace() : event;
            outbound.encode(buffer);
            EngineNetwork.sendToPlayer(player, EVENT, buffer);
        }

        private Vec3 castOrigin(Phase phase, short reason) {
            if (caster.level() != level) return Vec3.ZERO;
            if (phase == Phase.COMMIT || phase == Phase.HOLD || phase == Phase.CHARGE
                    || phase == Phase.PULSE && attached
                    || phase == Phase.FAIL || phase == Phase.HIT && siphon && reason == SIPHON_RESTORED) {
                return ReworkWandExit.castPoint(caster, hand);
            }
            return caster.getEyePosition();
        }

        void origin(Phase phase, short reason) {
            Vec3 point = castOrigin(phase, reason);
            emitFrom(point, phase, point, -1, 0, reason);
        }
        void sound(Sound sound, Vec3 at) { emit(Phase.SOUND, at, -1, 1, (short) sound.ordinal()); }
    }
}
