package com.example.akaishi.forbidden.action.client.cue;

import com.example.akaishi.forbidden.action.client.render.ActionAnchorSnapshot;
import com.example.akaishi.forbidden.action.core.ActionCue;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import com.example.akaishi.forbidden.action.core.ActionTimelineProfile;
import com.example.akaishi.forbidden.action.net.ActionNetwork;
import com.example.akaishi.forbidden.action.net.ActionNetwork.ClientAction;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.visual.api.client.effect.VisualEffectPlayer;
import com.example.akaishi.forbidden.visual.api.client.particle.GpuParticles;
import com.example.akaishi.forbidden.weapon.ForgedWeaponActions;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 四合一动作表现统一调度器（动作时间轴 × 声明式 VFX / GPU 粒子 × 音效 × 镜头/微顿帧）。
 *
 * <p>严格由 {@code ActionPoseEvents#onClientTick} 驱动与清理，不另挂事件监听，不产生额外网络包：
 * 直接消费 {@link ActionNetwork#activeClientActions(net.minecraft.world.level.Level)} 的同步实例，
 * 并在每个客户端实例生命周期内保证每条 {@link ActionCue} 至多触发一次。</p>
 */
public final class ActionCueDispatcher {
    private static final int MAX_TRACKED_INSTANCES = 128;
    /** 迟到观察者首次看到已进行超过该 tick 的动作时，跳过已过期的历史 Cue，避免补播爆发。 */
    private static final float LATE_JOIN_SKIP_THRESHOLD = 4.0f;

    private static final Map<Long, Float> LAST_AGE_BY_INSTANCE = new HashMap<>();
    private static final Set<Long> LIVE_IDS_SCRATCH = new HashSet<>();

    private ActionCueDispatcher() {
    }

    /** 每客户端 tick 推进全部活跃同步动作的 Cue 时间轴。 */
    public static void tick(ClientLevel level) {
        if (level == null) {
            clear();
            return;
        }
        List<ClientAction> active = ActionNetwork.activeClientActions(level);
        if (active.isEmpty()) {
            if (!LAST_AGE_BY_INSTANCE.isEmpty()) {
                LAST_AGE_BY_INSTANCE.clear();
            }
            return;
        }

        long now = level.getGameTime();
        LIVE_IDS_SCRATCH.clear();
        for (ClientAction action : active) {
            ActionSpec spec = action.spec();
            if (ActionTimelineProfile.effectiveCues(spec).isEmpty()) continue;
            long instId = action.instanceId();
            LIVE_IDS_SCRATCH.add(instId);

            float currentAge = (float) action.age(now, 0f);
            Float previous = LAST_AGE_BY_INSTANCE.get(instId);
            if (previous == null) {
                if (LAST_AGE_BY_INSTANCE.size() >= MAX_TRACKED_INSTANCES) {
                    LAST_AGE_BY_INSTANCE.clear();
                }
                if (currentAge > LATE_JOIN_SKIP_THRESHOLD) {
                    LAST_AGE_BY_INSTANCE.put(instId, currentAge);
                    continue;
                }
                previous = -1f;
            }
            if (currentAge <= previous) continue;

            Entity actor = level.getEntity(action.entityId());
            if (actor == null || actor.isRemoved() || !actor.getUUID().equals(action.entityUuid())) {
                LAST_AGE_BY_INSTANCE.put(instId, currentAge);
                continue;
            }

            List<ActionCue> due = ActionTimelineProfile.cuesBetween(spec, previous, currentAge);
            if (!due.isEmpty()) {
                Vec3 forward = horizontalForward(actor.getLookAngle());
                for (ActionCue cue : due) {
                    Vec3 anchorPos = resolveEntityAnchor(actor, spec, cue, forward);
                    dispatchCue(level, cue, anchorPos, forward, 1.0f);
                }
            }
            LAST_AGE_BY_INSTANCE.put(instId, currentAge);
        }

        LAST_AGE_BY_INSTANCE.keySet().retainAll(LIVE_IDS_SCRATCH);
    }

    /** 开发排练台（{@code ActionPreviewScene}）单条 Cue 实时回放入口。 */
    public static void firePreviewCue(ClientLevel level, ActionCue cue, Vec3 origin, Vec3 forward, float scale) {
        if (level == null || cue == null || origin == null) return;
        Vec3 dir = horizontalForward(forward);
        float safeScale = Float.isFinite(scale) ? Math.max(0.25f, Math.min(3f, scale)) : 1f;
        Vec3 pos = switch (cue.anchor()) {
            case ORIGIN -> origin.add(0, 1.1 * safeScale + cue.yOffset() * safeScale, 0);
            case FORWARD, WEAPON_TIP -> origin.add(dir.scale(cue.forwardOffset() * safeScale))
                    .add(0, 1.05 * safeScale + cue.yOffset() * safeScale, 0);
            case FEET -> origin.add(dir.scale(cue.forwardOffset() * safeScale))
                    .add(0, 0.06 + cue.yOffset() * safeScale, 0);
        };
        dispatchCue(level, cue, pos, dir, safeScale);
    }

    public static void clear() {
        LAST_AGE_BY_INSTANCE.clear();
        LIVE_IDS_SCRATCH.clear();
    }

    private static void dispatchCue(ClientLevel level, ActionCue cue, Vec3 pos, Vec3 forward, float sceneScale) {
        switch (cue.kind()) {
            case VISUAL_EFFECT -> {
                if (cue.targetId() == null) return;
                VisualEffectPlayer.Params params = VisualEffectPlayer.Params.optical(
                        cue.colorRgb(), cue.accentRgb(), cue.scale() * sceneScale, 0.95f,
                        forward, cue.durationTicks(), cue.intensity());
                VisualEffectPlayer.play(cue.targetId(), pos, params);
            }
            case GPU_PARTICLE -> {
                int c0 = cue.colorRgb() >= 0 ? (0xFF000000 | cue.colorRgb()) : 0xFFE6F2FF;
                int c1 = cue.accentRgb() >= 0 ? (0xFF000000 | cue.accentRgb()) : 0xFF86C5FF;
                float lifeSec = Math.max(0.2f, cue.durationTicks() / 20f);
                float radius = cue.scale() * sceneScale;
                float speed = cue.intensity() * sceneScale;
                float size = Math.max(0.03f, Math.min(0.16f, 0.055f * sceneScale + radius * 0.025f));
                ActionCue.ParticlePreset preset = cue.particlePreset() == null
                        ? ActionCue.ParticlePreset.BURST : cue.particlePreset();
                switch (preset) {
                    case BURST -> {
                        GpuParticles.emit(GpuParticles.EmitRequest.burst(
                                pos.x, pos.y, pos.z, cue.count(), speed, radius,
                                c0, c1, lifeSec, size, 1.8f, GpuParticles.Mode.SPARK));
                        if (cue.count() >= 64) {
                            GpuParticles.addForceField(new GpuParticles.ForceField(
                                    pos.x, pos.y, pos.z, Math.max(3.5f, radius * 4.5f),
                                    speed * 1.1f, 2.2f, 0.6f, Math.min(1.2f, lifeSec)));
                        }
                    }
                    case VORTEX -> {
                        GpuParticles.emit(GpuParticles.EmitRequest.vortex(
                                pos.x, pos.y, pos.z, cue.count(), Math.max(0.4f, radius), speed * 0.45f,
                                c0, c1, lifeSec, size, 4.8f, 1.9f));
                        GpuParticles.addForceField(new GpuParticles.ForceField(
                                pos.x, pos.y, pos.z, Math.max(4.5f, radius * 3.2f),
                                -2.8f, 6.2f, 1.2f, Math.min(1.8f, lifeSec)));
                    }
                    case FOUNTAIN -> GpuParticles.emit(GpuParticles.EmitRequest.fountain(
                            pos.x, pos.y, pos.z, (float) forward.x, 0.65f, (float) forward.z,
                            cue.count(), speed, 32f, c0, c1, lifeSec, size));
                }
            }
            case SOUND -> {
                if (cue.targetId() == null) return;
                if (ForbiddenVisualConfig.SPEC.isLoaded() && !ForbiddenVisualConfig.SPELL_SOUNDS.get()) return;
                SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(cue.targetId());
                if (sound == null) return;
                float volScale = ForbiddenVisualConfig.SPEC.isLoaded()
                        ? ForbiddenVisualConfig.SPELL_SOUND_VOLUME.get().floatValue() : 0.8f;
                float volume = cue.intensity() * volScale;
                if (volume > 0.005f) {
                    level.playLocalSound(pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, cue.scale(), false);
                }
            }
            case CAMERA_IMPULSE -> ActionCueFeedback.triggerCameraImpulse(
                    level, pos, cue.intensity(), cue.scale() * 12f);
            case HITSTOP -> ActionCueFeedback.triggerHitstop(
                    level, pos, cue.durationTicks(), cue.intensity());
        }
    }

    private static Vec3 resolveEntityAnchor(Entity actor, ActionSpec spec, ActionCue cue, Vec3 forward) {
        if (cue.anchor() == ActionCue.Anchor.WEAPON_TIP) {
            ForgedWeaponActions.Template tpl = ForgedWeaponActions.template(spec);
            if (tpl != null) {
                ActionAnchorSnapshot.Sample sample = ActionAnchorSnapshot.peek(actor.getUUID(), tpl.pose().anchor());
                if (sample != null) {
                    return sample.tip().add(0, cue.yOffset(), 0);
                }
            }
        }
        return switch (cue.anchor()) {
            case ORIGIN -> actor.position().add(0, actor.getBbHeight() * 0.5 + cue.yOffset(), 0);
            case FORWARD, WEAPON_TIP -> actor.position()
                    .add(forward.scale(cue.forwardOffset()))
                    .add(0, actor.getBbHeight() * 0.52 + cue.yOffset(), 0);
            case FEET -> actor.position()
                    .add(forward.scale(cue.forwardOffset()))
                    .add(0, 0.06 + cue.yOffset(), 0);
        };
    }

    private static Vec3 horizontalForward(Vec3 look) {
        if (look == null) return new Vec3(0, 0, 1);
        Vec3 flat = new Vec3(look.x, 0, look.z);
        return flat.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : flat.normalize();
    }
}
