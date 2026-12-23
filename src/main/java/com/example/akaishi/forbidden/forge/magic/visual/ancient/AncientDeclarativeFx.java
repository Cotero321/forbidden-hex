package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.magic.ancient.AncientBladeWave;
import com.example.akaishi.forbidden.magic.ancient.AncientCastFx;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.ancient.AncientStatusFx;
import com.example.akaishi.forbidden.magic.ancient.AncientStrikeFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.effect.VisualEffectAssets;
import com.example.akaishi.forbidden.visual.api.client.effect.VisualEffectPlayer;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pseudo-UE5 declarative climax layer for the full Ancient Magic roster (T1–T4, all 64 spells).
 *
 * <p>Complements each spell's hand-crafted structural geometry (clipped meteor shells, shader beams,
 * blade arcs, prison claws, execution camera, prism darts, frost traps) with authored flipbooks,
 * astral-flow veils, flowing accent rings, isolated bloom, and tier-scaled SceneOptics while
 * protecting first-person sightlines and private utility spells.</p>
 */
public final class AncientDeclarativeFx {
    public static final ResourceLocation FX_METEOR_CATACLYSM = id("ancient_meteor_cataclysm");
    public static final ResourceLocation FX_SOLAR_JUDGEMENT = id("ancient_solar_judgement");
    public static final ResourceLocation FX_ABYSSAL_VERDICT = id("ancient_abyssal_verdict");

    public static final ResourceLocation FX_CAST_BLOOM = id("word_cast_bloom");
    public static final ResourceLocation FX_IMPACT_BLOOM = id("word_impact_bloom");
    public static final ResourceLocation FX_FIELD_SANCTUM = id("word_field_sanctum");
    public static final ResourceLocation FX_EMPOWER_CORONA = id("word_empower_corona");
    public static final ResourceLocation FX_ASTRAL_SCAN = id("word_astral_scan");
    public static final ResourceLocation FX_VORTEX_TEMPEST = id("word_vortex_tempest");
    public static final ResourceLocation FX_FORCE_SHOCKWAVE = id("word_force_shockwave");
    public static final ResourceLocation FX_GRAVITY_CRUSH = id("word_gravity_crush");
    public static final ResourceLocation FX_SKYFALL_PLUNGE = id("word_skyfall_plunge");
    public static final ResourceLocation FX_BLESSING_BLOOM = id("word_blessing_bloom");
    public static final ResourceLocation FX_BIND_SNARE = id("word_bind_snare");
    public static final ResourceLocation FX_BARRIER_RIPPLE = id("word_barrier_ripple");
    public static final ResourceLocation FX_TETHER_SURGE = id("word_tether_surge");
    public static final ResourceLocation FX_SEVER_EROSION = id("word_sever_erosion");
    public static final ResourceLocation FX_SWEEP_CRESCENT = id("word_sweep_crescent");
    public static final ResourceLocation FX_ARM_SIGIL = id("word_arm_sigil");
    public static final ResourceLocation FX_SPELL_CHAIN_ARC = id("spell_chain_arc_burst");

    private record DelayedFx(long fireTick, ResourceLocation assetId, Vec3 origin, VisualEffectPlayer.Params params) { }

    private static final int MAX_PER_TICK = 6;
    private static final int MAX_DELAYED = 64;
    private static final Map<Integer, Long> INSTANCE_THROTTLE = new LinkedHashMap<>();
    private static final ArrayDeque<DelayedFx> DELAYED = new ArrayDeque<>();
    private static long lastBurstTick = Long.MIN_VALUE;
    private static int spawnedThisTick;
    private static int multiHitsThisTick;

    private AncientDeclarativeFx() { }

    private static ResourceLocation id(String path) {
        return ResourceLocation.tryBuild("forbidden_hex", path);
    }

    public static boolean hasAsset(ResourceLocation assetId) {
        return assetId != null && VisualEffectAssets.get(assetId).isPresent();
    }

    public static void clear() {
        INSTANCE_THROTTLE.clear();
        DELAYED.clear();
        lastBurstTick = Long.MIN_VALUE;
        spawnedThisTick = 0;
        multiHitsThisTick = 0;
    }

    public static void tick(ClientLevel level) {
        if (DELAYED.isEmpty() || level == null) return;
        long now = level.getGameTime();
        DELAYED.removeIf(item -> {
            if (now < item.fireTick()) return false;
            if (ClientVisualBudget.detailScale(level, item.origin()) > 0f && admit(now)) {
                VisualEffectPlayer.play(item.assetId(), item.origin(), item.params());
            }
            return true;
        });
    }

    /** Triggered from AncientCastVisuals on confirmed world-cast events (Soul Prison creation, Rebirth, Meteor, etc.). */
    public static void onCastFx(ClientLevel level, AncientCastFx effect, boolean freshInstance) {
        if (level == null || effect == null) return;
        if (ClientVisualBudget.detailScale(level, effect.to()) <= 0f) return;
        long now = level.getGameTime();
        switch (effect.kind()) {
            case PRISON -> {
                if (!freshInstance || !admit(now)) return;
                float scale = Mth.clamp(effect.size() * 0.42f, 0.85f, 1.85f);
                VisualEffectPlayer.play(FX_ABYSSAL_VERDICT, effect.to().add(0, 0.55, 0),
                        VisualEffectPlayer.Params.optical(0xAB58CD, 0xF0D2FF, scale, 0.90f, null, 18, 0.52f));
            }
            case REBIRTH -> {
                if (!freshInstance || !admit(now)) return;
                VisualEffectPlayer.play(FX_SOLAR_JUDGEMENT, effect.to().add(0, 0.08, 0),
                        VisualEffectPlayer.Params.optical(0xFFE3A6, 0xFFFFFF, 1.05f, 0.92f, null, 18, 0.58f));
            }
            case METEOR -> {
                if (effect.instance() != 0 || !admit(now)) return;
                float scale = Mth.clamp(effect.size() * 0.40f, 0.90f, 2.0f);
                VisualEffectPlayer.play(FX_METEOR_CATACLYSM, effect.to().add(0, 0.06, 0),
                        VisualEffectPlayer.Params.optical(0xFF8A42, 0xFFF4D4, scale, 0.92f, null, 18, 0.65f));
            }
            case STORM -> {
                if (effect.instance() != 0 || !admit(now)) return;
                float scale = Mth.clamp(effect.size() * 0.40f, 0.85f, 1.9f);
                VisualEffectPlayer.play(FX_VORTEX_TEMPEST, effect.to().add(0, 0.06, 0),
                        VisualEffectPlayer.Params.optical(effect.rgb(), 0xE8FAFF, scale, 0.90f, null, 16, 0.50f));
            }
            default -> { }
        }
    }

    /** Triggered from AncientFxDirector on confirmed AncientSpellFx packets. */
    public static void onSpellFx(ClientLevel level, AncientSpellFx packet, boolean freshInstance) {
        if (level == null || packet == null) return;
        AncientSpell spell = packet.spell();
        var phase = packet.phase();
        if (phase == AncientSpellFx.Phase.STOP || phase == AncientSpellFx.Phase.FAIL) return;
        if (phase == AncientSpellFx.Phase.END && spell != AncientSpell.GREATER_HEAL) return;
        if (packet.flags() == AncientSpellFx.OUTLET_SIGNATURE) return;

        long now = level.getGameTime();
        int signature = packet.flags() & 0xff000000;
        Cue cue = Cue.from(packet.flags());
        int ink = spellInk(spell);
        int accent = VisualMath.mixRgb(spell.source().rgb(), 0xFFF6DC, 0.46f);
        boolean fpSelf = isFirstPersonSelf(level, packet.casterId());

        switch (spell) {
            // ======================== T4 ULTIMATES (16) ========================
            case METEOR -> {
                if (phase != AncientSpellFx.Phase.PULSE || cue != Cue.FIELD_PULSE) return;
                if (!checkThrottle(packet.instance(), now, 6) || !admit(now)) return;
                int spellAge = packet.flags() & 0xffff;
                boolean firstImpact = Math.abs(spellAge - Math.round(packet.p1())) <= 1;
                float radius = Math.max(2.0f, packet.p0());
                float scale = firstImpact
                        ? Mth.clamp(radius * 0.42f, 1.15f, 2.35f)
                        : Mth.clamp(radius * 0.28f, 0.78f, 1.55f);
                Vec3 at = packet.a().add(0, 0.08, 0);
                if (ClientVisualBudget.detailScale(level, at) <= 0f) return;
                VisualEffectPlayer.play(FX_METEOR_CATACLYSM, at,
                        VisualEffectPlayer.Params.optical(0xFF7B32, 0xFFF4D4, scale,
                                firstImpact ? 0.96f : 0.78f, null, firstImpact ? 24 : 14,
                                firstImpact ? 0.85f : 0.48f));
            }
            case ULTIMATE_FLASH -> {
                if (phase == AncientSpellFx.Phase.BEGIN) {
                    if (!checkThrottle(packet.instance(), now, 8) || !admit(now)) return;
                    Vec3 axis = packet.b().subtract(packet.a());
                    Vec3 dir = axis.lengthSqr() > 1e-4 ? axis.normalize() : new Vec3(0, 0, 1);
                    Vec3 muzzle = packet.a().add(dir.scale(fpSelf ? 1.85 : 1.05));
                    VisualEffectPlayer.play(FX_SOLAR_JUDGEMENT, muzzle,
                            VisualEffectPlayer.Params.optical(0xFFDF7A, 0xFFFFFF, fpSelf ? 0.68f : 0.96f,
                                    fpSelf ? 0.62f : 0.92f, dir, 22, 0.78f));
                    if (axis.lengthSqr() > 4.0 && admit(now)) {
                        VisualEffectPlayer.play(FX_TETHER_SURGE, muzzle,
                                VisualEffectPlayer.Params.span(0xFFE694, 0xFFFFFF, 0.95f,
                                        fpSelf ? 0.56f : 0.88f, packet.b(), 18, 0.52f));
                    }
                } else if (phase == AncientSpellFx.Phase.HIT) {
                    if (!checkThrottle(packet.instance() ^ 0x55AA, now, 4) || !admit(now)) return;
                    int crowd = nextCrowdRank(now);
                    Vec3 at = targetCenter(level, packet.targetId(), packet.b());
                    Vec3 axis = packet.b().subtract(packet.a());
                    VisualEffectPlayer.play(FX_SOLAR_JUDGEMENT, at,
                            crowdOptical(0xFFDF7A, 0xFFFFFF, 0.88f, 0.92f, axis, 18, 0.62f, crowd));
                }
            }
            case DISINTEGRATION_RAY -> {
                if (phase != AncientSpellFx.Phase.PULSE || (packet.flags() & 1) == 0) return;
                if (!checkThrottle(packet.instance(), now, 10) || !admit(now)) return;
                Vec3 at = packet.b();
                if (ClientVisualBudget.detailScale(level, at) <= 0f) return;
                Vec3 axis = packet.b().subtract(packet.a());
                VisualEffectPlayer.play(FX_ABYSSAL_VERDICT, at,
                        VisualEffectPlayer.Params.optical(0x9B88FF, 0xF5EEFF, 0.74f, 0.90f, axis, 16, 0.58f));
            }
            case ARCANE_STORM -> {
                if (cue != Cue.FIELD_PULSE) return;
                if (!checkThrottle(packet.instance(), now, 8) || !admit(now)) return;
                float scale = Mth.clamp(Math.max(2f, packet.p0()) * 0.42f, 0.95f, 2.2f);
                VisualEffectPlayer.play(FX_VORTEX_TEMPEST, packet.a().add(0, 0.08, 0),
                        VisualEffectPlayer.Params.optical(0x6FD3E8, 0xEEFCFF, scale, 0.92f, null, 18, 0.64f));
            }
            case FRENZY_WAVE -> {
                if (phase == AncientSpellFx.Phase.PULSE && freshInstance && signature != AncientStatusFx.SIGNATURE) {
                    if (!admit(now)) return;
                    Vec3 path = packet.b().subtract(packet.a());
                    double len = path.length();
                    if (len < 0.2) return;
                    Vec3 dir = path.scale(1.0 / len);
                    Vec3 start = packet.a().add(dir.scale(fpSelf ? 2.2 : 1.1)).add(0, -0.35, 0);
                    VisualEffectPlayer.play(FX_FORCE_SHOCKWAVE, start,
                            VisualEffectPlayer.Params.optical(0xC64BC6, 0xF8DCFF, 1.15f,
                                    fpSelf ? 0.56f : 0.90f, dir, 16, 0.55f));
                    int arriveDelay = 4 + Math.min(24, (int) Math.ceil(len));
                    schedule(now + arriveDelay, FX_FORCE_SHOCKWAVE, packet.b().add(0, -0.45, 0),
                            VisualEffectPlayer.Params.optical(0xC64BC6, 0xF8DCFF, 1.35f, 0.92f, dir, 16, 0.58f));
                } else if (signature == AncientStatusFx.SIGNATURE && phase == AncientSpellFx.Phase.BEGIN && freshInstance) {
                    if (!admit(now)) return;
                    int crowd = nextCrowdRank(now);
                    var target = resolveVisibleTarget(level, packet.targetId());
                    Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.5, 0) : packet.b();
                    VisualEffectPlayer.play(FX_SEVER_EROSION, at,
                            crowdOptical(0xC64BC6, 0xF8DCFF, 0.72f, 0.84f, null, 12, 0.34f, crowd)
                                    .withEntity(target != null ? target.getId() : -1,
                                            target != null ? new Vec3(0, target.getBbHeight() * 0.5, 0) : null));
                }
            }
            case REBIRTH -> {
                if (phase != AncientSpellFx.Phase.HIT || !freshInstance) return;
                if (!checkThrottle(packet.instance(), now, 10) || !admit(now)) return;
                var target = resolveVisibleTarget(level, packet.targetId());
                boolean selfTarget = isFirstPersonSelf(level, packet.targetId());
                Vec3 at = target != null ? target.position().add(0, 0.08, 0) : packet.b().add(0, 0.08, 0);
                VisualEffectPlayer.play(FX_SOLAR_JUDGEMENT, at,
                        VisualEffectPlayer.Params.optical(0xFFE3A6, 0xFFFFFF, selfTarget ? 0.92f : 1.25f,
                                selfTarget ? 0.56f : 0.96f, null, 24, 0.78f)
                                .withEntity(target != null ? target.getId() : -1, new Vec3(0, 0.08, 0)));
            }
            case GREATER_HEAL -> {
                if (phase == AncientSpellFx.Phase.END && signature == AncientStrikeFx.STRIKE && !freshInstance) {
                    if (!checkThrottle(packet.instance(), now, 10) || !admit(now)) return;
                    VisualEffectPlayer.play(FX_SOLAR_JUDGEMENT, packet.a().add(0, 0.08, 0),
                            VisualEffectPlayer.Params.optical(0x7CEBA8, 0xFFF4D0, 1.35f,
                                    fpSelf ? 0.62f : 0.94f, null, 22, 0.68f));
                } else if (phase == AncientSpellFx.Phase.HIT && freshInstance) {
                    if (!admit(now)) return;
                    int crowd = nextCrowdRank(now);
                    var target = resolveVisibleTarget(level, packet.targetId());
                    Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.5, 0) : packet.b();
                    VisualEffectPlayer.play(FX_BLESSING_BLOOM, at,
                            crowdOptical(0x7CEBA8, 0xFFF4D0, 0.92f, 0.90f, null, 14, 0.36f, crowd)
                                    .withEntity(target != null ? target.getId() : -1,
                                            target != null ? new Vec3(0, target.getBbHeight() * 0.5, 0) : null));
                }
            }
            case KILLING_CURSE -> {
                if (cue != Cue.ACTION || !freshInstance) return;
                if (!checkThrottle(packet.instance(), now, 8) || !admit(now)) return;
                Vec3 start = packet.a();
                Vec3 end = targetCenter(level, packet.targetId(), packet.b());
                if (start.distanceToSqr(end) > 0.36) {
                    VisualEffectPlayer.play(FX_TETHER_SURGE, start,
                            VisualEffectPlayer.Params.span(0x4EE878, 0xD2FFE0, 0.96f,
                                    fpSelf ? 0.68f : 0.94f, end, 18, 0.60f));
                }
                if ((packet.flags() & 1) != 0 && admit(now)) {
                    var target = resolveVisibleTarget(level, packet.targetId());
                    VisualEffectPlayer.play(FX_ABYSSAL_VERDICT, end,
                            VisualEffectPlayer.Params.optical(0x42D874, 0xE8FFE8, 1.15f, 0.96f,
                                    end.subtract(start), 22, 0.78f)
                                    .withEntity(target != null ? target.getId() : -1,
                                            target != null ? new Vec3(0, target.getBbHeight() * 0.5, 0) : null));
                }
            }
            case DEATH_MARK -> {
                if (phase != AncientSpellFx.Phase.HIT || !freshInstance) return;
                if (!checkThrottle(packet.instance(), now, 6) || !admit(now)) return;
                var target = resolveVisibleTarget(level, packet.targetId());
                Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.55, 0) : packet.b().add(0, 1.0, 0);
                VisualEffectPlayer.play(FX_ABYSSAL_VERDICT, at,
                        VisualEffectPlayer.Params.optical(0x7B32C8, 0xF0D2FF, 1.12f, 0.96f, null, 22, 0.74f)
                                .withEntity(target != null ? target.getId() : -1,
                                        target != null ? new Vec3(0, target.getBbHeight() * 0.55, 0) : null));
            }
            case TORMENT -> {
                if (cue == Cue.THORNS && freshInstance) {
                    if (!admit(now)) return;
                    int crowd = nextCrowdRank(now);
                    var target = resolveVisibleTarget(level, packet.targetId());
                    Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.5, 0) : packet.a();
                    VisualEffectPlayer.play(FX_SEVER_EROSION, at,
                            crowdOptical(0x8E64E8, 0xEFE6FF, 0.82f, 0.90f, null, 14, 0.40f, crowd)
                                    .withEntity(target != null ? target.getId() : -1,
                                            target != null ? new Vec3(0, target.getBbHeight() * 0.5, 0) : null));
                } else if (cue == Cue.FIELD && phase == AncientSpellFx.Phase.BEGIN && freshInstance) {
                    if (!checkThrottle(packet.instance(), now, 12) || !admit(now)) return;
                    float scale = Mth.clamp(Math.max(2f, packet.p0()) * 0.42f, 0.90f, 1.95f);
                    VisualEffectPlayer.play(FX_ARM_SIGIL, packet.a().add(0, 0.06, 0),
                            VisualEffectPlayer.Params.optical(0x7A6FE8, 0xEFE6FF, scale, 0.86f, null, 14, 0.36f));
                }
            }
            case COMBAT_STANCE -> {
                if (signature == AncientBladeWave.SIGNATURE && phase == AncientSpellFx.Phase.BEGIN && freshInstance) {
                    if (!checkThrottle(packet.instance(), now, 4) || !admit(now)) return;
                    Vec3 dir = packet.b().subtract(packet.a());
                    if (dir.lengthSqr() < 1e-4) return;
                    VisualEffectPlayer.play(FX_SWEEP_CRESCENT, packet.a(),
                            VisualEffectPlayer.Params.optical(0xB882FF, 0xFFF4FF, 1.25f,
                                    fpSelf ? 0.62f : 0.92f, dir, 14, 0.46f));
                } else if (signature == AncientStatusFx.SIGNATURE && phase == AncientSpellFx.Phase.COMMIT && freshInstance) {
                    if (!checkThrottle(packet.instance(), now, 8) || !admit(now)) return;
                    Vec3 at = targetCenter(level, packet.targetId(), packet.b());
                    VisualEffectPlayer.play(FX_ABYSSAL_VERDICT, at,
                            VisualEffectPlayer.Params.optical(0xC99BFF, 0xFFF6E0, 1.18f,
                                    fpSelf ? 0.68f : 0.96f, packet.b().subtract(packet.a()), 20, 0.72f));
                }
            }
            case GRAVITY_WELL -> {
                if (cue != Cue.FIELD_PULSE) return;
                if (!checkThrottle(packet.instance(), now, 10) || !admit(now)) return;
                float scale = Mth.clamp(Math.max(2f, packet.p0()) * 0.38f, 0.90f, 2.0f);
                // Gravity Well already runs GravitySceneLensRenderer; keep opticsStrength = 0 to avoid double warp.
                VisualEffectPlayer.play(FX_GRAVITY_CRUSH, packet.a().add(0, 0.45, 0),
                        VisualEffectPlayer.Params.optical(0x7D5CFF, 0xE6D8FF, scale, 0.88f, null, 16, 0f));
            }
            case SANCTUARY -> {
                if (cue != Cue.FIELD_PULSE && cue != Cue.FINISH) return;
                if (!checkThrottle(packet.instance(), now, 12) || !admit(now)) return;
                float scale = Mth.clamp(Math.max(2f, packet.p0()) * 0.40f, 1.0f, 2.1f);
                VisualEffectPlayer.play(FX_SOLAR_JUDGEMENT, packet.a().add(0, 0.08, 0),
                        VisualEffectPlayer.Params.optical(0xFFE8A4, 0xFFFFFF, scale,
                                fpSelf ? 0.64f : 0.90f, null, 18, 0.56f));
            }
            case MIRROR_WARD -> {
                if (phase != AncientSpellFx.Phase.HIT || !freshInstance) return;
                if (!admit(now)) return;
                Vec3 normal = packet.a().subtract(packet.b());
                VisualEffectPlayer.play(FX_BARRIER_RIPPLE, packet.b(),
                        VisualEffectPlayer.Params.optical(0xA6D8FF, 0xFFFFFF, 0.92f, 0.94f, normal, 14, 0.52f));
            }
            case IMPERIUS -> {
                if (signature != AncientStatusFx.SIGNATURE || phase != AncientSpellFx.Phase.BEGIN || !freshInstance) return;
                if (!admit(now)) return;
                var target = resolveVisibleTarget(level, packet.targetId());
                Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.5, 0) : packet.b();
                VisualEffectPlayer.play(FX_BIND_SNARE, at,
                        VisualEffectPlayer.Params.optical(0x7A6FE8, 0xECE4FF, 0.95f, 0.92f, null, 16, 0.44f)
                                .withEntity(target != null ? target.getId() : -1,
                                        target != null ? new Vec3(0, target.getBbHeight() * 0.5, 0) : null));
            }

            // ======================== T3 CORE BURSTS ========================
            case SELF_BURST -> {
                if (phase != AncientSpellFx.Phase.PULSE || cue != Cue.ACTION || !freshInstance) return;
                float scale = Mth.clamp(Math.max(2.5f, packet.p0()) * 0.40f, 1.0f, 2.2f);
                // Sync with AncientSelfBurstVisual.CHARGE = 3f detonation beat; keep first-person comfortable.
                schedule(now + 3, FX_METEOR_CATACLYSM, packet.a().add(0, 0.12, 0),
                        VisualEffectPlayer.Params.optical(0xFF6A2A, 0xFFE6C8, scale,
                                fpSelf ? 0.38f : 0.94f, null, 20, fpSelf ? 0.42f : 0.76f));
            }
            case CORE_ERUPTION, MAGMA_RIFT -> {
                if (cue != Cue.FIELD_PULSE) return;
                if (!checkThrottle(packet.instance(), now, 10) || !admit(now)) return;
                float scale = Mth.clamp(Math.max(1.8f, packet.p0()) * 0.38f, 0.85f, 1.95f);
                int rgb = spell == AncientSpell.MAGMA_RIFT ? 0xFF6E24 : 0xE67838;
                VisualEffectPlayer.play(FX_METEOR_CATACLYSM, packet.a().add(0, 0.08, 0),
                        VisualEffectPlayer.Params.optical(rgb, 0xFFF0C8, scale, 0.90f, null, 18, 0.64f));
            }
            case DRAGON_BOMB, WITHER_BOMB -> {
                if (cue != Cue.FIELD_PULSE) return;
                if (!checkThrottle(packet.instance(), now, 10) || !admit(now)) return;
                float scale = Mth.clamp(Math.max(1.8f, packet.p0()) * 0.36f, 0.82f, 1.85f);
                int rgb = spell == AncientSpell.DRAGON_BOMB ? 0xC050F0 : 0x5E7E4E;
                int hi = spell == AncientSpell.DRAGON_BOMB ? 0xF8D4FF : 0xC8E0B4;
                VisualEffectPlayer.play(FX_METEOR_CATACLYSM, packet.a().add(0, 0.08, 0),
                        VisualEffectPlayer.Params.optical(rgb, hi, scale, 0.88f, null, 16, 0.56f));
            }
            case THUNDERCLOUD -> {
                if (cue != Cue.LIGHTNING) return;
                if (!checkThrottle(packet.instance(), now, 4) || !admit(now)) return;
                VisualEffectPlayer.play(FX_SKYFALL_PLUNGE, packet.b().add(0, 0.06, 0),
                        VisualEffectPlayer.Params.optical(0x90E4FF, 0xFFFFFF, 1.08f, 0.96f, null, 16, 0.58f));
            }
            case HEALING_FIELD -> {
                if (cue == Cue.FIELD_PULSE) {
                    if (!checkThrottle(packet.instance(), now, 10) || !admit(now)) return;
                    float scale = Mth.clamp(Math.max(2f, packet.p0()) * 0.38f, 0.90f, 1.85f);
                    VisualEffectPlayer.play(FX_BLESSING_BLOOM, packet.a().add(0, 0.08, 0),
                            VisualEffectPlayer.Params.optical(0x7CEBA8, 0xFFF4D0, scale, 0.88f, null, 14, 0.38f));
                } else if (cue == Cue.HEAL && freshInstance) {
                    if (!admit(now)) return;
                    int crowd = nextCrowdRank(now);
                    var target = resolveVisibleTarget(level, packet.targetId());
                    Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.5, 0) : packet.b();
                    VisualEffectPlayer.play(FX_BLESSING_BLOOM, at,
                            crowdOptical(0x92DAB0, 0xFFF4D0, 0.68f, 0.82f, null, 10, 0.24f, crowd)
                                    .withEntity(target != null ? target.getId() : -1,
                                            target != null ? new Vec3(0, target.getBbHeight() * 0.5, 0) : null));
                }
            }
            case BULWARK, ORBITING_WARD -> {
                if (phase != AncientSpellFx.Phase.HIT) return;
                if (!checkThrottle(packet.instance(), now, 4) || !admit(now)) return;
                Vec3 normal = packet.a().subtract(packet.b());
                VisualEffectPlayer.play(FX_BARRIER_RIPPLE, packet.b(),
                        VisualEffectPlayer.Params.optical(ink, accent, 0.86f, 0.92f, normal, 12, 0.44f));
            }
            case GOLDEN_STASIS -> {
                if (phase != AncientSpellFx.Phase.BEGIN || !freshInstance) return;
                if (!checkThrottle(packet.instance(), now, 10) || !admit(now)) return;
                var target = resolveVisibleTarget(level, packet.targetId());
                boolean selfTarget = isFirstPersonSelf(level, packet.targetId());
                Vec3 at = target != null ? target.position().add(0, 0.08, 0) : packet.b().add(0, 0.08, 0);
                VisualEffectPlayer.play(FX_SOLAR_JUDGEMENT, at,
                        VisualEffectPlayer.Params.optical(0xF4C864, 0xFFF8D8, 0.76f,
                                selfTarget ? 0.42f : 0.88f, null, 16, 0.46f)
                                .withEntity(target != null ? target.getId() : -1, new Vec3(0, 0.08, 0)));
            }
            case SOUL_CHAIN -> {
                if (phase != AncientSpellFx.Phase.BEGIN || !freshInstance) return;
                if (packet.a().distanceToSqr(packet.b()) < 0.25 || !admit(now)) return;
                VisualEffectPlayer.play(FX_TETHER_SURGE, packet.a(),
                        VisualEffectPlayer.Params.span(ink, accent, 0.85f, 0.92f, packet.b(), 14, 0.40f));
            }
            case SOUL_ANCHOR -> {
                if (phase != AncientSpellFx.Phase.BEGIN || !freshInstance) return;
                if (!admit(now)) return;
                VisualEffectPlayer.play(FX_ARM_SIGIL, packet.b().add(0, 0.06, 0),
                        VisualEffectPlayer.Params.optical(ink, accent, 0.74f, 0.88f, null, 12, 0.30f));
            }
            case HEALING_BANE -> {
                if (cue != Cue.ACTION || !freshInstance) return;
                if (!admit(now)) return;
                float scale = Mth.clamp(Math.max(1.8f, packet.p0()) * 0.40f, 0.85f, 1.80f);
                VisualEffectPlayer.play(FX_SEVER_EROSION, packet.a().add(0, 0.2, 0),
                        VisualEffectPlayer.Params.optical(0x8842B8, 0xE6C8FF, scale, 0.92f, null, 14, 0.44f));
            }
            case VEX_SUMMON -> {
                if (phase != AncientSpellFx.Phase.BEGIN || !freshInstance) return;
                if (!admit(now)) return;
                VisualEffectPlayer.play(FX_ABYSSAL_VERDICT, packet.b().add(0, 0.6, 0),
                        VisualEffectPlayer.Params.optical(0x6E3EB8, 0xDFC4FF, 0.72f, 0.86f, null, 14, 0.40f));
            }

            // ======================== T2 COMBAT & UTILITY (16) ========================
            case CHAIN_LIGHTNING -> {
                if (phase != AncientSpellFx.Phase.PULSE || cue != Cue.ACTION || !freshInstance) return;
                int hop = packet.flags() & 3;
                Vec3 end = targetCenter(level, packet.targetId(), packet.b());
                Vec3 start = packet.a();
                int crowd = nextCrowdRank(now);
                var burstParams = crowdOptical(0x8AE8FF, 0xFFFFFF, 0.78f, 0.92f, end.subtract(start), 12, 0.36f, crowd);
                if (hop <= 0) {
                    if (admit(now)) VisualEffectPlayer.play(FX_SPELL_CHAIN_ARC, end, burstParams);
                } else {
                    schedule(now + hop, FX_SPELL_CHAIN_ARC, end, burstParams);
                    if (start.distanceToSqr(end) > 0.64) {
                        schedule(now + hop, FX_TETHER_SURGE, start,
                                VisualEffectPlayer.Params.span(0x7CE0FF, 0xFFFFFF, 0.68f, 0.88f, end, 10, 0.26f));
                    }
                }
            }
            case SONIC_BOOM -> {
                if (phase != AncientSpellFx.Phase.PULSE || !freshInstance) return;
                if (cue == Cue.ACTION) {
                    if (!admit(now)) return;
                    Vec3 axis = packet.b().subtract(packet.a());
                    Vec3 dir = axis.lengthSqr() > 1e-4 ? axis.normalize() : new Vec3(0, 0, 1);
                    Vec3 origin = packet.a().add(dir.scale(fpSelf ? 1.85 : 0.90));
                    VisualEffectPlayer.play(FX_FORCE_SHOCKWAVE, origin,
                            VisualEffectPlayer.Params.optical(0x6FD3E8, 0xEEFCFF, 0.92f,
                                    fpSelf ? 0.50f : 0.88f, dir, 12, 0.40f));
                } else if (cue == Cue.WALL_HIT) {
                    if (!admit(now)) return;
                    Vec3 normal = packet.b().subtract(packet.a());
                    VisualEffectPlayer.play(FX_FORCE_SHOCKWAVE, packet.a(),
                            VisualEffectPlayer.Params.optical(0x6FD3E8, 0xEEFCFF, 0.76f, 0.88f, normal, 10, 0.34f));
                }
            }
            case FLAME_BREATH -> {
                if (phase == AncientSpellFx.Phase.HIT) {
                    if (!checkThrottle(packet.instance() ^ 0x11, now, 3) || !admit(now)) return;
                    int crowd = nextCrowdRank(now);
                    Vec3 axis = packet.b().subtract(packet.a());
                    VisualEffectPlayer.play(FX_IMPACT_BLOOM, packet.b(),
                            crowdOptical(0xFF7A28, 0xFFE8A4, 0.72f, 0.90f, axis, 12, 0.34f, crowd));
                } else if (phase == AncientSpellFx.Phase.PULSE) {
                    if (!checkThrottle(packet.instance(), now, 8) || !admit(now)) return;
                    Vec3 axis = packet.b().subtract(packet.a());
                    Vec3 mid = packet.a().lerp(packet.b(), fpSelf ? 0.46 : 0.34);
                    VisualEffectPlayer.play(FX_FORCE_SHOCKWAVE, mid,
                            VisualEffectPlayer.Params.optical(0xFF8230, 0xFFECA8, 0.76f,
                                    fpSelf ? 0.40f : 0.76f, axis, 10, 0.30f));
                }
            }
            case FROST_TRAP -> {
                if (cue == Cue.FIELD_PULSE) {
                    if (!checkThrottle(packet.instance(), now, 6) || !admit(now)) return;
                    float scale = Mth.clamp(Math.max(1.2f, packet.p0()) * 0.42f, 0.78f, 1.48f);
                    VisualEffectPlayer.play(FX_BIND_SNARE, packet.a().add(0, 0.08, 0),
                            VisualEffectPlayer.Params.optical(0x7CE6FF, 0xF0FDFF, scale, 0.92f, null, 14, 0.40f));
                } else if (cue == Cue.FIELD && phase == AncientSpellFx.Phase.BEGIN && freshInstance) {
                    if (!checkThrottle(packet.instance(), now, 10) || !admit(now)) return;
                    float scale = Mth.clamp(Math.max(1.2f, packet.p0()) * 0.36f, 0.70f, 1.35f);
                    VisualEffectPlayer.play(FX_ARM_SIGIL, packet.a().add(0, 0.06, 0),
                            VisualEffectPlayer.Params.optical(0x64B8E8, 0xE6FAFF, scale, 0.78f, null, 10, 0.24f));
                }
            }
            case SHIELD_SPLINTER -> {
                if (phase != AncientSpellFx.Phase.PULSE || cue != Cue.SPLINTER || !freshInstance) return;
                if (!admit(now)) return;
                int stab = Math.round(packet.p0());
                boolean shielded = packet.p1() > 0;
                var target = resolveVisibleTarget(level, packet.targetId());
                Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.5, 0) : packet.b();
                Vec3 axis = at.subtract(packet.a());
                if (shielded) {
                    VisualEffectPlayer.play(FX_BARRIER_RIPPLE, at,
                            VisualEffectPlayer.Params.optical(0xD8A25A, 0xFFF2CC, stab >= 2 ? 0.92f : 0.70f,
                                    0.92f, axis.scale(-1), stab >= 2 ? 14 : 10, stab >= 2 ? 0.42f : 0.28f));
                } else {
                    VisualEffectPlayer.play(FX_SEVER_EROSION, at,
                            VisualEffectPlayer.Params.optical(0xC89054, 0xFFF0CC, stab >= 2 ? 0.94f : 0.68f,
                                    0.92f, axis, stab >= 2 ? 14 : 8, stab >= 2 ? 0.40f : 0.24f)
                                    .withEntity(target != null ? target.getId() : -1,
                                            target != null ? new Vec3(0, target.getBbHeight() * 0.5, 0) : null));
                }
            }
            case BLINK -> {
                if (phase != AncientSpellFx.Phase.PULSE || cue != Cue.ACTION || !freshInstance) return;
                if (admit(now)) {
                    VisualEffectPlayer.play(FX_CAST_BLOOM, packet.a().add(0, 0.45, 0),
                            VisualEffectPlayer.Params.optical(0x6FD3E8, 0xEEFCFF, 0.76f, 0.86f, null, 12, 0.32f));
                }
                if (packet.a().distanceToSqr(packet.b()) > 2.25 && admit(now)) {
                    VisualEffectPlayer.play(FX_TETHER_SURGE, packet.a().add(0, 0.55, 0),
                            VisualEffectPlayer.Params.span(0x6FD3E8, 0xFFFFFF, 0.70f,
                                    fpSelf ? 0.44f : 0.84f, packet.b().add(0, 0.55, 0), 10, 0.28f));
                }
                if (admit(now)) {
                    VisualEffectPlayer.play(FX_BLESSING_BLOOM, packet.b().add(0, 0.25, 0),
                            VisualEffectPlayer.Params.optical(0x6FD3E8, 0xFFFFFF, 0.74f,
                                    fpSelf ? 0.36f : 0.84f, null, 10, 0.28f));
                }
            }
            case SWAP -> {
                if (phase != AncientSpellFx.Phase.PULSE || cue != Cue.ACTION || !freshInstance) return;
                if (packet.a().distanceToSqr(packet.b()) > 0.64 && admit(now)) {
                    VisualEffectPlayer.play(FX_TETHER_SURGE, packet.a().add(0, 0.65, 0),
                            VisualEffectPlayer.Params.span(0xB9C6D8, 0xFFFFFF, 0.76f,
                                    fpSelf ? 0.48f : 0.86f, packet.b().add(0, 0.65, 0), 12, 0.34f));
                }
                if (admit(now)) {
                    VisualEffectPlayer.play(FX_CAST_BLOOM, packet.a().add(0, 0.45, 0),
                            VisualEffectPlayer.Params.optical(0xB9C6D8, 0xFFFFFF, 0.72f, 0.84f, null, 10, 0.26f));
                }
                if (admit(now)) {
                    VisualEffectPlayer.play(FX_CAST_BLOOM, packet.b().add(0, 0.45, 0),
                            VisualEffectPlayer.Params.optical(0xB9C6D8, 0xFFFFFF, 0.72f,
                                    fpSelf ? 0.40f : 0.84f, null, 10, 0.26f));
                }
            }
            case STUPEFY -> {
                if (phase != AncientSpellFx.Phase.PULSE || cue != Cue.ACTION || !freshInstance) return;
                if (!admit(now)) return;
                var target = resolveVisibleTarget(level, packet.targetId());
                Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.55, 0) : packet.b();
                VisualEffectPlayer.play(FX_IMPACT_BLOOM, at,
                        VisualEffectPlayer.Params.optical(0x7A6FE8, 0xF2EEFF, 0.76f, 0.90f,
                                at.subtract(packet.a()), 12, 0.34f)
                                .withEntity(target != null ? target.getId() : -1,
                                        target != null ? new Vec3(0, target.getBbHeight() * 0.55, 0) : null));
            }
            case SILENCE -> {
                if (signature != AncientStatusFx.SIGNATURE || phase != AncientSpellFx.Phase.BEGIN || !freshInstance) return;
                if (!admit(now)) return;
                var target = resolveVisibleTarget(level, packet.targetId());
                Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.55, 0) : packet.b();
                VisualEffectPlayer.play(FX_BIND_SNARE, at,
                        VisualEffectPlayer.Params.optical(0x8A78E8, 0xF0E8FF, 0.76f, 0.88f, null, 10, 0.28f)
                                .withEntity(target != null ? target.getId() : -1,
                                        target != null ? new Vec3(0, target.getBbHeight() * 0.55, 0) : null));
            }
            case DISARM -> {
                if (signature != AncientStatusFx.SIGNATURE || phase != AncientSpellFx.Phase.BEGIN || !freshInstance) return;
                if (!admit(now)) return;
                var target = resolveVisibleTarget(level, packet.targetId());
                Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.55, 0) : packet.b().add(0, 0.9, 0);
                VisualEffectPlayer.play(FX_SEVER_EROSION, at,
                        VisualEffectPlayer.Params.optical(0x9E8AE8, 0xF5F0FF, 0.74f, 0.88f, null, 10, 0.28f)
                                .withEntity(target != null ? target.getId() : -1,
                                        target != null ? new Vec3(0, target.getBbHeight() * 0.55, 0) : null));
            }
            case COUNTER_SIGIL -> {
                if (signature != AncientStatusFx.SIGNATURE) return;
                if (phase == AncientSpellFx.Phase.HIT) {
                    if (!checkThrottle(packet.instance() ^ 0x22, now, 4) || !admit(now)) return;
                    VisualEffectPlayer.play(FX_BARRIER_RIPPLE, packet.b(),
                            VisualEffectPlayer.Params.optical(0xFFE694, 0xFFFFFF, 0.84f, 0.92f,
                                    packet.b().subtract(packet.a()), 14, 0.40f));
                } else if (phase == AncientSpellFx.Phase.BEGIN && freshInstance) {
                    if (!admit(now)) return;
                    var target = resolveVisibleTarget(level, packet.targetId());
                    boolean selfTarget = isFirstPersonSelf(level, packet.targetId());
                    Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.55, 0) : packet.b();
                    VisualEffectPlayer.play(FX_EMPOWER_CORONA, at,
                            VisualEffectPlayer.Params.optical(0xFFE694, 0xFFFFFF, 0.66f,
                                    selfTarget ? 0.38f : 0.82f, null, 10, 0.22f)
                                    .withEntity(target != null ? target.getId() : -1,
                                            target != null ? new Vec3(0, target.getBbHeight() * 0.55, 0) : null));
                }
            }
            case WIND_SCREEN -> {
                if (phase != AncientSpellFx.Phase.HIT || !freshInstance) return;
                if (!admit(now)) return;
                Vec3 normal = packet.b().subtract(packet.a());
                VisualEffectPlayer.play(FX_BARRIER_RIPPLE, packet.a(),
                        VisualEffectPlayer.Params.optical(0x6FD3E8, 0xEEFCFF, 0.80f, 0.90f, normal, 12, 0.36f));
            }
            case PURGE_FIELD -> {
                if (phase != AncientSpellFx.Phase.PULSE || cue != Cue.ACTION || !freshInstance) return;
                if (!admit(now)) return;
                float scale = Mth.clamp(Math.max(1.5f, packet.p0()) * 0.36f, 0.82f, 1.65f);
                VisualEffectPlayer.play(FX_FIELD_SANCTUM, packet.a().add(0, 0.06, 0),
                        VisualEffectPlayer.Params.optical(0xFFE07A, 0xFFFFFF, scale, 0.90f, null, 14, 0.40f));
            }
            case RESCUE_HAND -> {
                if (cue != Cue.RESCUE || !freshInstance) return;
                var ally = resolveVisibleTarget(level, packet.targetId());
                boolean allySelf = isFirstPersonSelf(level, packet.targetId());
                Vec3 to = ally != null ? ally.position().add(0, ally.getBbHeight() * 0.55, 0) : packet.b();
                if (packet.a().distanceToSqr(to) > 0.64 && admit(now)) {
                    VisualEffectPlayer.play(FX_TETHER_SURGE, packet.a(),
                            VisualEffectPlayer.Params.span(0x82E4FF, 0xFFFFFF, 0.70f,
                                    (fpSelf || allySelf) ? 0.46f : 0.86f, to, 12, 0.30f));
                }
                if (admit(now)) {
                    VisualEffectPlayer.play(FX_BLESSING_BLOOM, to,
                            VisualEffectPlayer.Params.optical(0x82E4FF, 0xFFFFFF, 0.66f,
                                    allySelf ? 0.38f : 0.82f, null, 10, 0.24f)
                                    .withEntity(ally != null ? ally.getId() : -1,
                                            ally != null ? new Vec3(0, ally.getBbHeight() * 0.55, 0) : null));
                }
            }
            case LIFE_SIPHON -> {
                if (phase != AncientSpellFx.Phase.PULSE) return;
                if (!checkThrottle(packet.instance(), now, 10) || !admit(now)) return;
                Vec3 from = targetCenter(level, packet.targetId(), packet.b());
                Vec3 to = packet.a();
                if (from.distanceToSqr(to) < 0.36) return;
                VisualEffectPlayer.play(FX_TETHER_SURGE, from,
                        VisualEffectPlayer.Params.span(0x5CE08C, 0xE6FFEE, 0.64f,
                                fpSelf ? 0.44f : 0.82f, to, 10, 0.26f));
            }
            case TEMPORARY_ENCHANT -> {
                if (phase == AncientSpellFx.Phase.HIT) {
                    if (!checkThrottle(packet.instance() ^ 0x33, now, 4) || !admit(now)) return;
                    int crowd = nextCrowdRank(now);
                    VisualEffectPlayer.play(FX_IMPACT_BLOOM, packet.b(),
                            crowdOptical(0xFFE8A4, 0xFFFFFF, 0.68f, 0.88f, null, 10, 0.26f, crowd));
                } else if (phase == AncientSpellFx.Phase.BEGIN && freshInstance) {
                    if (!admit(now)) return;
                    var target = resolveVisibleTarget(level, packet.targetId());
                    boolean selfTarget = isFirstPersonSelf(level, packet.targetId());
                    Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.5, 0) : packet.b();
                    VisualEffectPlayer.play(FX_EMPOWER_CORONA, at,
                            VisualEffectPlayer.Params.optical(0xFFE8A4, 0xFFFFFF, 0.66f,
                                    selfTarget ? 0.38f : 0.82f, null, 10, 0.22f)
                                    .withEntity(target != null ? target.getId() : -1,
                                            target != null ? new Vec3(0, target.getBbHeight() * 0.5, 0) : null));
                }
            }

            // ======================== T1 FOUNDATIONAL SPELLS (16) ========================
            case HOMING_MISSILES -> {
                if (phase == AncientSpellFx.Phase.HIT) {
                    if (!checkThrottle(packet.instance(), now, 10) || !admit(now)) return;
                    int crowd = nextCrowdRank(now);
                    VisualEffectPlayer.play(FX_IMPACT_BLOOM, packet.b(),
                            crowdOptical(ink, accent, 0.60f, 0.88f, packet.b().subtract(packet.a()), 10, 0.24f, crowd));
                } else if (phase == AncientSpellFx.Phase.RESIST) {
                    if (!checkThrottle(packet.instance(), now, 10) || !admit(now)) return;
                    VisualEffectPlayer.play(FX_BARRIER_RIPPLE, packet.b(),
                            VisualEffectPlayer.Params.optical(ink, accent, 0.56f, 0.84f,
                                    packet.a().subtract(packet.b()), 8, 0.20f));
                }
            }
            case ICE_ARROW -> {
                if (cue != Cue.BOLT) return;
                if (phase == AncientSpellFx.Phase.HIT) {
                    if (!checkThrottle(packet.instance(), now, 10) || !admit(now)) return;
                    int crowd = nextCrowdRank(now);
                    VisualEffectPlayer.play(FX_IMPACT_BLOOM, packet.a(),
                            crowdOptical(0x7CE4FF, 0xF2FDFF, 0.66f, 0.90f, packet.b().subtract(packet.a()), 10, 0.28f, crowd));
                } else if (phase == AncientSpellFx.Phase.RESIST) {
                    if (!checkThrottle(packet.instance(), now, 10) || !admit(now)) return;
                    VisualEffectPlayer.play(FX_BARRIER_RIPPLE, packet.a(),
                            VisualEffectPlayer.Params.optical(0x7CE4FF, 0xF2FDFF, 0.58f, 0.84f,
                                    packet.b().subtract(packet.a()), 8, 0.20f));
                }
            }
            case KINDLE -> {
                if (cue != Cue.ACTION || !freshInstance) return;
                if (!admit(now)) return;
                VisualEffectPlayer.play(FX_IMPACT_BLOOM, packet.b(),
                        VisualEffectPlayer.Params.optical(0xFF7A28, 0xFFE8A4, 0.64f, 0.88f,
                                packet.b().subtract(packet.a()), 10, 0.28f));
            }
            case REPULSE -> {
                if (signature != AncientStrikeFx.STRIKE || !freshInstance) return;
                if (!admit(now)) return;
                int crowd = nextCrowdRank(now);
                VisualEffectPlayer.play(FX_FORCE_SHOCKWAVE, packet.a(),
                        crowdOptical(0x6FD3E8, 0xEEFCFF, 0.74f, 0.88f, packet.b().subtract(packet.a()), 10, 0.32f, crowd));
            }
            case PULL -> {
                if (signature != AncientStrikeFx.STRIKE || !freshInstance) return;
                if (!admit(now)) return;
                int crowd = nextCrowdRank(now);
                VisualEffectPlayer.play(FX_GRAVITY_CRUSH, packet.a(),
                        crowdOptical(0x6FD3E8, 0xEEFCFF, 0.70f, 0.86f, null, 10, 0.28f, crowd));
            }
            case ARMOR_SPLINTER -> {
                if (signature != AncientStrikeFx.STRIKE || !freshInstance) return;
                if (!admit(now)) return;
                var target = resolveVisibleTarget(level, packet.targetId());
                Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.5, 0) : packet.a();
                VisualEffectPlayer.play(FX_SEVER_EROSION, at,
                        VisualEffectPlayer.Params.optical(0xC89660, 0xFFF0D4, 0.72f, 0.88f, null, 10, 0.28f)
                                .withEntity(target != null ? target.getId() : -1,
                                        target != null ? new Vec3(0, target.getBbHeight() * 0.5, 0) : null));
            }
            case BIND_FEET -> {
                if (signature != AncientStrikeFx.STRIKE || phase == AncientSpellFx.Phase.PULSE || !freshInstance) return;
                if (!admit(now)) return;
                var target = resolveVisibleTarget(level, packet.targetId());
                Vec3 at = target != null ? target.position().add(0, 0.25, 0) : packet.a();
                VisualEffectPlayer.play(FX_BIND_SNARE, at,
                        VisualEffectPlayer.Params.optical(0x5CE08C, 0xE8FFF0, 0.68f, 0.86f, null, 10, 0.24f)
                                .withEntity(target != null ? target.getId() : -1, new Vec3(0, 0.25, 0)));
            }
            case MEND, ANTIDOTE -> {
                if (phase != AncientSpellFx.Phase.HIT || !freshInstance) return;
                if (!admit(now)) return;
                int crowd = nextCrowdRank(now);
                var target = resolveVisibleTarget(level, packet.targetId());
                boolean selfTarget = isFirstPersonSelf(level, packet.targetId());
                Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.5, 0) : packet.b();
                int rgb = spell == AncientSpell.MEND ? 0x62DE82 : 0x7CE6A2;
                VisualEffectPlayer.play(FX_BLESSING_BLOOM, at,
                        crowdOptical(rgb, 0xF4FFE6, 0.66f, selfTarget ? 0.42f : 0.86f, null, 10, 0.22f, crowd)
                                .withEntity(target != null ? target.getId() : -1,
                                        target != null ? new Vec3(0, target.getBbHeight() * 0.5, 0) : null));
            }
            case UNDEAD_BANE, ARTHROPOD_BANE -> {
                int rgb = spell == AncientSpell.UNDEAD_BANE ? 0xFFE694 : 0x7CE068;
                if (phase == AncientSpellFx.Phase.HIT) {
                    if (!checkThrottle(packet.instance() ^ 0x44, now, 4) || !admit(now)) return;
                    int crowd = nextCrowdRank(now);
                    VisualEffectPlayer.play(FX_IMPACT_BLOOM, packet.b(),
                            crowdOptical(rgb, 0xFFFCE4, 0.66f, 0.88f, null, 10, 0.26f, crowd));
                } else if (phase == AncientSpellFx.Phase.BEGIN && freshInstance) {
                    if (!admit(now)) return;
                    var target = resolveVisibleTarget(level, packet.targetId());
                    boolean selfTarget = isFirstPersonSelf(level, packet.targetId());
                    Vec3 at = target != null ? target.position().add(0, target.getBbHeight() * 0.5, 0) : packet.b();
                    VisualEffectPlayer.play(FX_EMPOWER_CORONA, at,
                            VisualEffectPlayer.Params.optical(rgb, 0xFFFCE4, 0.62f,
                                    selfTarget ? 0.38f : 0.78f, null, 8, 0.20f)
                                    .withEntity(target != null ? target.getId() : -1,
                                            target != null ? new Vec3(0, target.getBbHeight() * 0.5, 0) : null));
                }
            }
            case FROST_BRIDGE -> {
                if (phase != AncientSpellFx.Phase.BEGIN || !freshInstance) return;
                if (!admit(now)) return;
                VisualEffectPlayer.play(FX_FIELD_SANCTUM, packet.a().add(0, 0.08, 0),
                        VisualEffectPlayer.Params.optical(0x8CE4FF, 0xF4FDFF, 0.76f, 0.84f, null, 10, 0.26f));
            }
            case FLOATING_LIGHT -> {
                if (phase != AncientSpellFx.Phase.BEGIN || !freshInstance) return;
                if (!admit(now)) return;
                VisualEffectPlayer.play(FX_CAST_BLOOM, packet.a().add(0, 0.45, 0),
                        VisualEffectPlayer.Params.optical(0xFFE8A4, 0xFFFFFF, 0.48f,
                                fpSelf ? 0.36f : 0.78f, null, 8, 0.18f));
            }
            case ECHO_SCOUT -> {
                if (phase != AncientSpellFx.Phase.BEGIN || !freshInstance) return;
                var local = Minecraft.getInstance().player;
                if (local == null || local.getId() != packet.casterId() || !admit(now)) return;
                float scale = Mth.clamp(Math.max(1.5f, packet.p0()) * 0.28f, 0.85f, 1.85f);
                VisualEffectPlayer.play(FX_ASTRAL_SCAN, packet.a().add(0, 0.06, 0),
                        VisualEffectPlayer.Params.optical(ink, accent, scale, 0.74f, null, 0, 0f));
            }
            default -> { }
        }
    }

    private static void schedule(long fireTick, ResourceLocation assetId, Vec3 origin, VisualEffectPlayer.Params params) {
        if (DELAYED.size() >= MAX_DELAYED) DELAYED.removeFirst();
        DELAYED.addLast(new DelayedFx(fireTick, assetId, origin, params));
    }

    private static boolean admit(long now) {
        if (now != lastBurstTick) {
            lastBurstTick = now;
            spawnedThisTick = 0;
            multiHitsThisTick = 0;
        }
        if (spawnedThisTick >= MAX_PER_TICK) return false;
        spawnedThisTick++;
        return true;
    }

    private static int nextCrowdRank(long now) {
        if (now != lastBurstTick) {
            lastBurstTick = now;
            spawnedThisTick = 0;
            multiHitsThisTick = 0;
        }
        return multiHitsThisTick++;
    }

    private static VisualEffectPlayer.Params crowdOptical(int tint, int accent, float scale, float alpha,
                                                          Vec3 axis, int bloomTicks, float opticsStrength, int rank) {
        float cScale = rank <= 0 ? 1.0f : rank == 1 ? 0.88f : 0.74f;
        float cAlpha = rank <= 0 ? 1.0f : rank == 1 ? 0.82f : 0.64f;
        int bloom = rank >= 2 ? 0 : bloomTicks;
        float optics = rank >= 2 ? 0f : (rank == 1 ? opticsStrength * 0.55f : opticsStrength);
        return VisualEffectPlayer.Params.optical(tint, accent, scale * cScale, alpha * cAlpha, axis, bloom, optics);
    }

    private static boolean checkThrottle(int key, long now, long minGap) {
        Long last = INSTANCE_THROTTLE.get(key);
        if (last != null && now - last < minGap) return false;
        if (INSTANCE_THROTTLE.size() >= 128) INSTANCE_THROTTLE.remove(INSTANCE_THROTTLE.keySet().iterator().next());
        INSTANCE_THROTTLE.put(key, now);
        return true;
    }

    private static boolean isFirstPersonSelf(ClientLevel level, int entityId) {
        var mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getId() == entityId
                && mc.getCameraEntity() == mc.player
                && mc.options.getCameraType().isFirstPerson();
    }

    private static LivingEntity resolveVisibleTarget(ClientLevel level, int entityId) {
        if (entityId < 0) return null;
        if (!(level.getEntity(entityId) instanceof LivingEntity target) || !target.isAlive() || target.isRemoved())
            return null;
        var local = Minecraft.getInstance().player;
        if (local != null && target != local && (target.isInvisible() || target.isCrouching())) return null;
        return target;
    }

    private static Vec3 targetCenter(ClientLevel level, int entityId, Vec3 fallback) {
        var target = resolveVisibleTarget(level, entityId);
        return target != null ? target.position().add(0, target.getBbHeight() * 0.5, 0) : fallback;
    }

    private static int spellInk(AncientSpell spell) {
        var entry = MagicInkTable.get(spell.ink());
        return entry != null ? entry.rgb() : spell.source().rgb();
    }
}
