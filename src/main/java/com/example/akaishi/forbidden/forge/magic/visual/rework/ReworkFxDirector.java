package com.example.akaishi.forbidden.forge.magic.visual.rework;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.rework.ReworkFxCore;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.wand.WandItem;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.multiplayer.ClientLevel;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.effect.VisualEffectAssets;
import com.example.akaishi.forbidden.visual.api.client.effect.VisualEffectPlayer;
import com.example.akaishi.forbidden.magic.rework.ReworkWorldAmounts;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import net.minecraft.world.phys.Vec3;

public final class ReworkFxDirector {
    private record Cached(CompoundTag key, ReworkFxDescriptor value) {}
    private record Session(int revision, int digest, long seen, boolean closed, Style style, long orbitStop) {}
    record Style(ReworkFxDescriptor descriptor, int ink, String tip, String delivery, String source, String inkId,
                 List<String> tokens) {
        Style(ReworkFxDescriptor descriptor,int ink,String tip,String delivery) {
            this(descriptor, ink, tip, delivery, "", "", List.of());
        }

        boolean sustained() {
            if (descriptor != null) {
                for (var layer : descriptor.timing())
                    if (layer.primitive().equals("double_rim")) return true;
            }
            return false;
        }
    }
    private record PendingSound(ReworkCastFx event, ReworkFxDescriptor descriptor, int delay) {}
    private record FlightKey(UUID session, int pulse, int branch) {}
    record Cue(ReworkCastFx event, Style style, int ticks, int delay, InkFlight.LaunchTrace launchTrace, InkSweep.Span sweep, InkBlast blast) {
        Cue(ReworkCastFx event, Style style, int ticks, int delay) {
            this(event, style, ticks, delay,
                    event.traceFromOutlet() ? new InkFlight.LaunchTrace() : null,
                    event.phase()==ReworkCastFx.Phase.TRACE && event.reason()==ReworkCastFx.SWEEP_CLEAR
                            && style.delivery().equals(WordKey.SWEEP.label()) ? previousSweep(event) : null,
                    InkBlast.center(style, event) ? new InkBlast(style, event) : null);
        }
    }

    static final int LINK_TRAVEL = 2;

    private static int visualDelay(ReworkCastFx event) {
        return switch (event.phase()) {
            case LINK -> Math.min(4, Math.max(0, event.reason()-1)*LINK_TRAVEL);
            case HIT, APPLIED, RESISTED -> {
                for (var cue : CUES) {
                    var link = cue.event();
                    if (link.phase()==ReworkCastFx.Phase.LINK && link.session().equals(event.session())
                            && link.targetId()==event.targetId() && link.worldTick()==event.worldTick()
                            && link.effectIndex()==event.effectIndex())
                        yield cue.delay()+LINK_TRAVEL;
                }
                yield 0;
            }
            case SOUND -> {
                if (ReworkCastFx.Sound.fromReason(event.reason()) != ReworkCastFx.Sound.CHAIN_HOP)
                    yield 0;
                for (var cue : CUES) {
                    var link = cue.event();
                    if (link.phase()==ReworkCastFx.Phase.LINK && link.session().equals(event.session())
                            && link.worldTick()==event.worldTick() && link.b().distanceToSqr(event.b())<1e-8)
                        yield cue.delay()+LINK_TRAVEL;
                }
                yield 0;
            }
            default -> 0;
        };
    }

    private static final LinkedHashMap<Integer,Cached> CACHE = new LinkedHashMap<>(32,.75f,true);
    private static final LinkedHashMap<UUID,Session> SESSIONS = new LinkedHashMap<>(64,.75f,true);
    private static final LinkedHashMap<UUID,ReworkCastFx.Seed> SEEDS = new LinkedHashMap<>();
    private static final ArrayDeque<Cue> CUES = new ArrayDeque<>();
    private static final ArrayDeque<Cue> PENDING_FX = new ArrayDeque<>();
    private static final LinkedHashMap<FlightKey,InkProjectile> FLIGHTS = new LinkedHashMap<>();
    private static final ArrayDeque<PendingSound> PENDING_SOUNDS = new ArrayDeque<>();
    private static final String CHANNEL = "rework_cue";
    private static final String FLIGHT_CHANNEL = "rework_projectile";
    static final ResourceLocation FX_CAST_BLOOM = ResourceLocation.tryBuild("forbidden_hex", "word_cast_bloom");
    static final ResourceLocation FX_IMPACT_BLOOM = ResourceLocation.tryBuild("forbidden_hex", "word_impact_bloom");
    static final ResourceLocation FX_BLAST_CATACLYSM = ResourceLocation.tryBuild("forbidden_hex", "word_blast_cataclysm");
    static final ResourceLocation FX_FIELD_SANCTUM = ResourceLocation.tryBuild("forbidden_hex", "word_field_sanctum");
    static final ResourceLocation FX_BIND_SNARE = ResourceLocation.tryBuild("forbidden_hex", "word_bind_snare");
    static final ResourceLocation FX_BLESSING_BLOOM = ResourceLocation.tryBuild("forbidden_hex", "word_blessing_bloom");
    static final ResourceLocation FX_VORTEX_TEMPEST = ResourceLocation.tryBuild("forbidden_hex", "word_vortex_tempest");
    static final ResourceLocation FX_BARRIER_RIPPLE = ResourceLocation.tryBuild("forbidden_hex", "word_barrier_ripple");
    static final ResourceLocation FX_TETHER_SURGE = ResourceLocation.tryBuild("forbidden_hex", "word_tether_surge");
    static final ResourceLocation FX_SEVER_EROSION = ResourceLocation.tryBuild("forbidden_hex", "word_sever_erosion");
    static final ResourceLocation FX_FORCE_SHOCKWAVE = ResourceLocation.tryBuild("forbidden_hex", "word_force_shockwave");
    static final ResourceLocation FX_GRAVITY_CRUSH = ResourceLocation.tryBuild("forbidden_hex", "word_gravity_crush");
    static final ResourceLocation FX_SKYFALL_PLUNGE = ResourceLocation.tryBuild("forbidden_hex", "word_skyfall_plunge");
    static final ResourceLocation FX_ASTRAL_SCAN = ResourceLocation.tryBuild("forbidden_hex", "word_astral_scan");
    static final ResourceLocation FX_EMPOWER_CORONA = ResourceLocation.tryBuild("forbidden_hex", "word_empower_corona");
    static final ResourceLocation FX_SWEEP_CRESCENT = ResourceLocation.tryBuild("forbidden_hex", "word_sweep_crescent");
    static final ResourceLocation FX_CHARGE_GATHER = ResourceLocation.tryBuild("forbidden_hex", "word_charge_gather");
    static final ResourceLocation FX_ARM_SIGIL = ResourceLocation.tryBuild("forbidden_hex", "word_arm_sigil");
    static final ResourceLocation FX_CAST_FIZZLE = ResourceLocation.tryBuild("forbidden_hex", "word_cast_fizzle");
    private static final InkBatches BATCHES = new InkBatches();
    private static long lastEffectBurstTick = Long.MIN_VALUE;
    private static int effectsSpawnedThisTick;
    private static int multiTargetHitsThisTick;
    private static ClientLevel world;

    public static boolean hasAsset(ResourceLocation id) {
        return id != null && VisualEffectAssets.get(id).isPresent();
    }

    private ReworkFxDirector() {}

    private static InkSweep.Span previousSweep(ReworkCastFx event) {
        var iterator = CUES.descendingIterator();
        while (iterator.hasNext()) {
            var cue = iterator.next();
            var prior = cue.event();
            if (!prior.session().equals(event.session())) continue;
            if (prior.phase()!=ReworkCastFx.Phase.TRACE || prior.revision()+1!=event.revision()
                    || event.worldTick()<prior.worldTick() || event.worldTick()-prior.worldTick()>1
                    || prior.a().distanceToSqr(event.a())>.25) return null;
            var from = prior.b().subtract(prior.a());
            var to = event.b().subtract(event.a());
            // A previous ray shortened by a wall must not be bridged to the next free ray.
            if (Math.abs(from.lengthSqr()-to.lengthSqr())>1e-5 || from.dot(to)<.86*to.lengthSqr()) return null;
            return new InkSweep.Span(prior, cue.sweep());
        }
        return null;
    }

    public static void register() {
        VisualEffectPlayer.registerBloomContributor(
                new ResourceLocation("forbidden_hex", "word_magic"),
                () -> sync() != null && (!CUES.isEmpty() || !FLIGHTS.isEmpty()),
                pass -> draw(pass.frame(), pass));
        ReworkCastFx.listen(ReworkFxDirector::accept, ReworkFxDirector::seed);
        MinecraftForge.EVENT_BUS.addListener(ReworkFxDirector::tick);
        MinecraftForge.EVENT_BUS.addListener(ReworkFxDirector::logout);
    }

    private static void seed(ReworkCastFx.Seed seed) {
        if (sync() == null || SESSIONS.containsKey(seed.session())) return;
        SEEDS.put(seed.session(),seed);
        trim(SEEDS,128);
    }

    private static Style resolve(ClientLevel level, ReworkCastFx event) {
        var seed = SEEDS.remove(event.session());
        CompoundTag input = seed == null || seed.digest()!=event.planDigest() ? null : seed.core();
        int fallback = 0xacadb4;
        if (level.getEntity(event.casterId()) instanceof LivingEntity caster) {
            var wand = caster.getItemInHand(event.hand());
            var core = WandItem.spell(wand);
            if (!core.isEmpty()) {
                fallback = WandItem.mainInkRgb(core);
                if (input == null && core.getTag()!=null && core.getTag().contains(ReworkFxCore.CORE_TAG,Tag.TAG_COMPOUND))
                    input = core.getTag().getCompound(ReworkFxCore.CORE_TAG);
            }
        }
        String delivery = "";
        if (input!=null) {
            var cached = CACHE.get(event.planDigest());
            if (cached!=null && cached.key().equals(input)) return style(cached.value(),fallback,input);
            try {
                var descriptor = ReworkFxCore.compile(input);
                var generic = style(descriptor,fallback,input);
                fallback=generic.ink();
                delivery=generic.delivery();
                if (ReworkFxCore.digest(input)==event.planDigest()) {
                    CACHE.put(event.planDigest(),new Cached(input.copy(),descriptor));
                    trim(CACHE,128);
                    return generic;
                }
            } catch (IllegalArgumentException | ArithmeticException invalidCore) {
                return new Style(null,fallback,"",delivery);
            }
        }
        return new Style(null,fallback,"",delivery);
    }

    private static Style style(ReworkFxDescriptor descriptor, int fallback, CompoundTag input) {
        var ink=com.example.akaishi.forbidden.magic.table.MagicInkTable.get(descriptor.effects().get(0).ink());
        // Preserve the actual socket order and target word. Normalization merges some explicit defaults.
        var tokens = input.getList("words", Tag.TAG_STRING).stream().map(Tag::getAsString).toList();
        return new Style(descriptor, ink == null ? fallback : ink.rgb(), descriptor.tip(), descriptor.delivery(),
                descriptor.source(), descriptor.effects().get(0).ink(), tokens);
    }

    private static void accept(ReworkCastFx event) {
        var level=sync();
        if (level==null || event.worldTick()<level.getGameTime()-600 || event.worldTick()>level.getGameTime()+40) return;
        var old=SESSIONS.get(event.session());
        if (old!=null && (old.closed() || old.revision()>=event.revision() || old.digest()!=event.planDigest())) return;
        boolean stop=event.phase()==ReworkCastFx.Phase.STOP;
        if (stop) {
            SEEDS.remove(event.session());
            if (!event.retainsAfterStop(ReworkCastFx.Phase.LINK))
                PENDING_SOUNDS.removeIf(sound -> sound.event().session().equals(event.session()));
            CUES.removeIf(cue -> cue.event().session().equals(event.session())
                    && (InkFields.warning(cue) || InkFieldShapes.vortex(cue.style().descriptor(), cue.event())
                        || !event.retainsAfterStop(cue.event().phase())));
            PENDING_FX.removeIf(cue -> cue.event().session().equals(event.session())
                    && !event.retainsAfterStop(cue.event().phase()));
            if (!event.retainsAfterStop(ReworkCastFx.Phase.TRACE))
                FLIGHTS.keySet().removeIf(key -> key.session().equals(event.session()));
            ClientVisualBudget.reportActive(CHANNEL, CUES.size());
            ClientVisualBudget.reportActive(FLIGHT_CHANNEL, FLIGHTS.size());
            SESSIONS.put(event.session(),new Session(event.revision(),event.planDigest(),level.getGameTime(),true,null,0));
            trim(SESSIONS,256);
            com.example.akaishi.forbidden.forge.magic.sound.WordSoundPlayer.cast(event,
                    old==null || old.style()==null?null:old.style().descriptor(),level.getGameTime());
            return;
        }
        var style=event.phase()==ReworkCastFx.Phase.EROSION
                ? erosionStyle(event.planDigest()) : old!=null?old.style():(event.phase()==ReworkCastFx.Phase.RESISTED || event.phase()==ReworkCastFx.Phase.SOUND)
                && event.planDigest()==0 && event.revision()==1?new Style(null,0x9E9E9E,"",""):resolve(level,event);
        long orbitStop = old == null ? 0 : old.orbitStop();
        if (event.phase() == ReworkCastFx.Phase.COMMIT && style.descriptor() != null
                && style.delivery().equals(WordKey.ORBIT.label())) {
            // The launch is tick zero. ReworkProjectiles retires the last carriers before
            // advertising a mask on tick window-1. A later mask must never restart this clock.
            orbitStop = event.worldTick() + style.descriptor().effects().get(0).clock().windowTicks() - 1;
        }
        SESSIONS.put(event.session(),new Session(event.revision(),event.planDigest(),level.getGameTime(),false,style,orbitStop));
        trim(SESSIONS,256);
        int delay = visualDelay(event);
        if (!event.phase().visualOnly() || event.phase() == ReworkCastFx.Phase.EROSION) {
            if (delay == 0)
                com.example.akaishi.forbidden.forge.magic.sound.WordSoundPlayer.cast(event,style.descriptor(),level.getGameTime());
            else {
                if (PENDING_SOUNDS.size()>=128) PENDING_SOUNDS.removeFirst();
                PENDING_SOUNDS.addLast(new PendingSound(event,style.descriptor(),delay));
            }
        }
        if (event.phase()==ReworkCastFx.Phase.SOUND) return;
        if (event.traceCarrier() >= 0 && style.descriptor() != null && style.delivery().equals(WordKey.PROJECT.label())) {
            var effect = style.descriptor().effects().get(0);
            if (event.effectIndex() != 0 || event.traceCarrier() >= effect.space().branches()
                    || (InkFlight.burst(style.descriptor()) ? event.reason() >= effect.clock().pulses().size()
                                                          : event.reason() != 0)) return;
            updateFlight(event,style);
            return;
        }
        if (event.phase()==ReworkCastFx.Phase.HOLD || event.phase()==ReworkCastFx.Phase.ORBIT || event.phase()==ReworkCastFx.Phase.ARM
                || event.phase()==ReworkCastFx.Phase.PULSE && InkFlight.burst(style.descriptor()))
            CUES.removeIf(cue -> cue.event().session().equals(event.session()) && cue.event().phase()==event.phase());
        if (event.phase()==ReworkCastFx.Phase.COMMIT || event.phase()==ReworkCastFx.Phase.FAIL)
            CUES.removeIf(cue -> cue.event().session().equals(event.session()) && cue.event().phase()==ReworkCastFx.Phase.CHARGE);
        if (event.phase()==ReworkCastFx.Phase.BEGIN) return;
        var descriptor=style.descriptor();
        if ((event.phase() == ReworkCastFx.Phase.SCREEN || event.phase() == ReworkCastFx.Phase.SCREEN_RIPPLE)
                && (descriptor == null || descriptor.effects().size() != 1
                || !descriptor.effects().get(0).motif().primitive().equals("barrier_plane")
                    && !InkFieldShapes.ward(descriptor)
                    && !(event.phase()==ReworkCastFx.Phase.SCREEN && InkScreens.bindCage(descriptor)))) return;
        if (descriptor!=null && (event.effectIndex()>=descriptor.effects().size()
                || event.phase()==ReworkCastFx.Phase.APPLIED && descriptor.effects().get(event.effectIndex()).motif().primitive().equals("existing_ward"))) return;
        // The last paid attached slice may still be visible when its owner enters concealment.
        if (event.phase()==ReworkCastFx.Phase.APPLIED && event.amountRatio()>0 && descriptor!=null
                && descriptor.effects().get(event.effectIndex()).word().equals(WordKey.CONCEAL.word().id()))
            CUES.removeIf(cue -> cue.event().targetId()==event.casterId()
                    && InkFieldShapes.vortex(cue.style().descriptor(),cue.event()));
        if (InkFlight.rain(descriptor) && (event.phase()==ReworkCastFx.Phase.PULSE
                || event.phase()==ReworkCastFx.Phase.RESISTED)) {
            if (event.reason() < 0 || event.reason() >= descriptor.effects().get(0).clock().pulses().size()) return;
            CUES.removeIf(cue -> cue.event().session().equals(event.session())
                    && cue.event().reason()==event.reason() && InkFields.warning(cue));
        }
        int ticks=switch(event.phase()) {
            case CHARGE -> descriptor==null?4:descriptor.windupTicks();
            case HOLD -> 6;
            case COMMIT -> descriptor!=null && descriptor.timing().stream().anyMatch(layer -> layer.primitive().equals("quick_flash"))?2:4;
            case ORBIT -> InkStates.orbitTicks(orbitStop, event.worldTick());
            case ARM -> Math.max(1,Math.min(100,event.reason()));
            case SCREEN -> event.reason();
            case SCREEN_RIPPLE -> event.reason() == 1 ? 11 : 8;
            case ECHO -> Math.max(1,Math.min(60,event.reason()));
            case EROSION -> 10;
            case LINK -> LINK_TRAVEL + 3;
            case TRACE -> InkFieldShapes.wave(descriptor) ? 3 : 4;
            case PULSE -> InkBlast.center(style,event) ? InkContact.ticks(style,event) : InkFields.pulseTicks(style,event);
            case APPLIED, HIT -> InkContact.ticks(style, event);
            case RESISTED -> 8;
            case FAIL -> ReworkDirectVisuals.failureTicks(event.reason());
            default -> 4;
        };
        if (InkFlight.burst(descriptor) && (event.phase()==ReworkCastFx.Phase.COMMIT || event.phase()==ReworkCastFx.Phase.PULSE)) {
            var pulses = descriptor.effects().get(0).clock().pulses();
            int index = event.reason();
            if (index < 0 || index >= pulses.size()) return;
            ticks = index + 1 < pulses.size() ? pulses.get(index + 1).tickOffset() - pulses.get(index).tickOffset() : 4;
        }
        if (ticks <= 0) return;
        var cue = new Cue(event,style,ticks,delay);
        if (!InkFields.warning(cue) || !InkFields.supportLost(level,event)) {
            add(cue);
            if (cue.delay() > 0) {
                if (PENDING_FX.size() >= 128) PENDING_FX.removeFirst();
                PENDING_FX.addLast(cue);
            } else {
                triggerDeclarativeFx(level, cue);
            }
        }
    }

    private static int effectInk(Style style, ReworkCastFx event) {
        var d = style.descriptor();
        if (d != null && event.effectIndex() >= 0 && event.effectIndex() < d.effects().size()) {
            var entry = com.example.akaishi.forbidden.magic.table.MagicInkTable.get(
                    d.effects().get(event.effectIndex()).ink());
            if (entry != null) return entry.rgb();
        }
        return style.ink();
    }

    private static VisualEffectPlayer.Params wordOptical(int tint, int accent, float scale, float alpha,
                                                         Vec3 axis, int bloomTicks, float opticsStrength, boolean quiet, int crowdRank) {
        float crowdScale = crowdRank <= 0 ? 1.0f : crowdRank == 1 ? 0.90f : crowdRank == 2 ? 0.80f : 0.72f;
        float crowdAlpha = crowdRank <= 0 ? 1.0f : crowdRank == 1 ? 0.84f : crowdRank == 2 ? 0.70f : 0.58f;
        int bloom = quiet || crowdRank >= 2 ? 0 : bloomTicks;
        float optics = quiet || crowdRank >= 2 ? 0f : (crowdRank == 1 ? opticsStrength * 0.55f : opticsStrength);
        return VisualEffectPlayer.Params.optical(tint, accent,
                (quiet ? scale * 0.82f : scale) * crowdScale,
                (quiet ? alpha * 0.48f : alpha) * crowdAlpha,
                axis, bloom, optics);
    }

    private static VisualEffectPlayer.Params wordOptical(int tint, int accent, float scale, float alpha,
                                                         Vec3 axis, int bloomTicks, float opticsStrength, boolean quiet) {
        return wordOptical(tint, accent, scale, alpha, axis, bloomTicks, opticsStrength, quiet, 0);
    }

    private static VisualEffectPlayer.Params wordSpan(int tint, int accent, float scale, float alpha,
                                                      Vec3 target, int bloomTicks, float opticsStrength, boolean quiet, int crowdRank) {
        float crowdScale = crowdRank <= 0 ? 1.0f : crowdRank == 1 ? 0.90f : 0.78f;
        float crowdAlpha = crowdRank <= 0 ? 1.0f : crowdRank == 1 ? 0.84f : 0.68f;
        int bloom = quiet || crowdRank >= 2 ? 0 : bloomTicks;
        float optics = quiet || crowdRank >= 2 ? 0f : (crowdRank == 1 ? opticsStrength * 0.55f : opticsStrength);
        return VisualEffectPlayer.Params.span(tint, accent,
                (quiet ? scale * 0.82f : scale) * crowdScale,
                (quiet ? alpha * 0.48f : alpha) * crowdAlpha,
                target, bloom, optics);
    }

    private static VisualEffectPlayer.Params wordSpan(int tint, int accent, float scale, float alpha,
                                                      Vec3 target, int bloomTicks, float opticsStrength, boolean quiet) {
        return wordSpan(tint, accent, scale, alpha, target, bloomTicks, opticsStrength, quiet, 0);
    }

    private static void triggerDeclarativeFx(ClientLevel level, Cue cue) {
        var event = cue.event();
        var style = cue.style();
        var d = style.descriptor();
        if (d == null && event.phase() != ReworkCastFx.Phase.EROSION) return;
        long now = level.getGameTime();
        if (now != lastEffectBurstTick) {
            lastEffectBurstTick = now;
            effectsSpawnedThisTick = 0;
            multiTargetHitsThisTick = 0;
        }
        if (effectsSpawnedThisTick >= 6) return;
        boolean quiet = d != null && (d.inks().containsKey(WordKey.RESTRAIN.word().id())
                || d.inks().containsKey(WordKey.CONCEAL.word().id()));
        int ink = effectInk(style, event);
        int sourceRgb = style.source().isEmpty() ? VisualMath.mixRgb(ink, 0xFFF2D0, 0.55f)
                : MagicSource.byIdOrDefault(style.source()).rgb();
        int accent = VisualMath.mixRgb(sourceRgb, 0xFFF4D6, 0.42f);
        boolean multiTargetPhase = event.phase() == ReworkCastFx.Phase.HIT
                || event.phase() == ReworkCastFx.Phase.APPLIED
                || event.phase() == ReworkCastFx.Phase.EROSION;
        int crowdRank = multiTargetPhase ? multiTargetHitsThisTick : 0;

        if (d != null && cue.blast() != null) {
            boolean single = d.singleTarget();
            float r = single ? 0.65f
                    : Math.max(0.78f, Math.min(2.2f, ReworkWorldAmounts.hp(d.effects().get(event.effectIndex()).space().radius()) * 0.44f));
            Vec3 origin = event.phase() == ReworkCastFx.Phase.PULSE && !single ? event.b().add(0, 0.08, 0) : event.b();
            Vec3 axis = event.b().subtract(event.a());
            VisualEffectPlayer.play(FX_BLAST_CATACLYSM, origin,
                    wordOptical(ink, accent, r, 1.0f, axis, single ? 14 : 22, single ? 0.42f : 0.78f, quiet));
            effectsSpawnedThisTick++;
            return;
        }
        switch (event.phase()) {
            case CHARGE -> {
                Vec3 dir = event.b().subtract(event.a());
                Vec3 origin = event.a();
                int attachId = -1;
                Vec3 attachOff = null;
                if (level.getEntity(event.casterId()) instanceof LivingEntity caster) {
                    Vec3 look = caster.getLookAngle();
                    origin = caster.getEyePosition().add(look.scale(1.12)).add(0, -0.24, 0);
                    if (dir.lengthSqr() < 1e-4) dir = look;
                    attachId = caster.getId();
                    attachOff = origin.subtract(caster.position());
                }
                int chargeTint = d.inks().containsKey(WordKey.CHARGE.word().id())
                        ? InkFlight.accent(d, WordKey.CHARGE, ink) : ink;
                VisualEffectPlayer.play(FX_CHARGE_GATHER, origin,
                        wordOptical(chargeTint, accent, 0.54f, 0.84f, dir, 12, 0.22f, quiet)
                                .withEntity(attachId, attachOff));
                effectsSpawnedThisTick++;
            }
            case HOLD -> {
                if (event.reason() != 30) return;
                Vec3 origin = event.a();
                int attachId = -1;
                Vec3 attachOff = null;
                if (level.getEntity(event.casterId()) instanceof LivingEntity caster) {
                    Vec3 look = caster.getLookAngle();
                    origin = caster.getEyePosition().add(look.scale(1.10)).add(0, -0.22, 0);
                    attachId = caster.getId();
                    attachOff = origin.subtract(caster.position());
                }
                int chargeTint = InkFlight.accent(d, WordKey.CHARGE, ink);
                VisualEffectPlayer.play(FX_EMPOWER_CORONA, origin,
                        wordOptical(chargeTint, accent, 0.56f, 0.88f, null, 12, 0.30f, quiet)
                                .withEntity(attachId, attachOff));
                effectsSpawnedThisTick++;
            }
            case ARM, ECHO -> {
                if (d.singleTarget()) return;
                var effect = d.effects().get(event.effectIndex());
                float r = Math.max(0.58f, Math.min(1.85f,
                        ReworkWorldAmounts.hp(effect.space().radius()) * 0.42f));
                WordKey timing = event.phase() == ReworkCastFx.Phase.ECHO ? WordKey.ECHO : WordKey.TRIGGER;
                int timingTint = InkFlight.accent(d, timing, ink);
                VisualEffectPlayer.play(FX_ARM_SIGIL, event.b().add(0, 0.05, 0),
                        wordOptical(timingTint, accent, r, 0.84f, null, 12, 0.24f, quiet));
                effectsSpawnedThisTick++;
            }
            case FAIL -> {
                Vec3 origin = event.a();
                int attachId = -1;
                Vec3 attachOff = null;
                if (level.getEntity(event.casterId()) instanceof LivingEntity caster) {
                    Vec3 look = caster.getLookAngle();
                    origin = caster.getEyePosition().add(look.scale(1.05)).add(0, -0.22, 0);
                    attachId = caster.getId();
                    attachOff = origin.subtract(caster.position());
                }
                VisualEffectPlayer.play(FX_CAST_FIZZLE, origin,
                        VisualEffectPlayer.Params.optical(0xC87880, 0xE8C6B4, 0.56f, quiet ? 0.48f : 0.82f, null, 0, quiet ? 0f : 0.14f)
                                .withEntity(attachId, attachOff));
                effectsSpawnedThisTick++;
            }
            case TRACE -> {
                if (!style.delivery().equals(WordKey.SWEEP.label()) || !event.traceFromOutlet()) return;
                Vec3 dir = event.b().subtract(event.a());
                float reach = Math.max(0.65f, Math.min(1.65f, (float) dir.length() * 0.44f));
                VisualEffectPlayer.play(FX_SWEEP_CRESCENT, event.a(),
                        wordOptical(ink, accent, reach, 0.94f, dir, 12, 0.42f, quiet));
                effectsSpawnedThisTick++;
            }
            case COMMIT -> {
                Vec3 dir = event.b().subtract(event.a());
                Vec3 origin = event.a();
                if (level.getEntity(event.casterId()) instanceof LivingEntity caster) {
                    Vec3 look = caster.getLookAngle();
                    // Push forward and slightly lower so the seal never crowds the first-person crosshair.
                    origin = caster.getEyePosition().add(look.scale(1.15)).add(0, -0.24, 0);
                    if (dir.lengthSqr() < 1e-4) dir = look;
                }
                VisualEffectPlayer.play(FX_CAST_BLOOM, origin,
                        wordOptical(ink, accent, 0.56f, 0.88f, dir, 10, 0.25f, quiet));
                effectsSpawnedThisTick++;
            }
            case HIT -> {
                if (event.amountRatio() <= 0) return;
                var effect = d.effects().get(event.effectIndex());
                String prim = effect.motif().primitive();
                if ("return_motes".equals(prim) && event.reason() == ReworkCastFx.SIPHON_RESTORED
                        && event.a().distanceToSqr(event.b()) > 0.25) {
                    VisualEffectPlayer.play(FX_TETHER_SURGE, event.b(),
                            wordSpan(ink, accent, 0.75f, 0.92f, event.a(), 12, 0.35f, quiet, crowdRank));
                } else {
                    Vec3 axis = event.b().subtract(event.a());
                    float scale = 0.58f + 0.30f * Math.min(1f, event.amountRatio());
                    VisualEffectPlayer.play(FX_IMPACT_BLOOM, event.b(),
                            wordOptical(ink, accent, scale, 0.92f, axis, 12, 0.36f, quiet, crowdRank));
                }
                multiTargetHitsThisTick++;
                effectsSpawnedThisTick++;
            }
            case APPLIED -> {
                if (event.amountRatio() <= 0) return;
                var effect = d.effects().get(event.effectIndex());
                String prim = effect.motif().primitive();
                if ("conceal_ripple".equals(prim)) {
                    Vec3 origin = event.b();
                    if (event.targetId() >= 0 && level.getEntity(event.targetId()) instanceof LivingEntity target) {
                        origin = target.position().add(0, target.getBbHeight() * 0.45, 0);
                    }
                    VisualEffectPlayer.play(FX_ASTRAL_SCAN, origin,
                            VisualEffectPlayer.Params.optical(ink, accent, 0.68f, 0.36f, null, 0, 0.16f));
                    effectsSpawnedThisTick++;
                    return;
                }
                Vec3 origin = event.b();
                int attachId = -1;
                Vec3 attachOff = null;
                if (event.targetId() >= 0 && level.getEntity(event.targetId()) instanceof LivingEntity target
                        && !target.isInvisible() && !target.isCrouching()
                        && target.position().distanceToSqr(event.b()) <= 100) {
                    attachId = target.getId();
                    attachOff = new Vec3(0, target.getBbHeight() * 0.5, 0);
                    origin = target.position().add(attachOff);
                }
                switch (prim) {
                    case "leg_helix", "closing_cage" -> {
                        VisualEffectPlayer.play(FX_BIND_SNARE, origin,
                                wordOptical(ink, accent, 0.88f, 0.94f, null, 14, 0.35f, quiet, crowdRank)
                                        .withEntity(attachId, attachOff));
                        multiTargetHitsThisTick++;
                        effectsSpawnedThisTick++;
                    }
                    case "descending_chevrons", "inward_arrows" -> {
                        VisualEffectPlayer.play(FX_GRAVITY_CRUSH, origin,
                                wordOptical(ink, accent, 0.88f, 0.95f, null, 14, 0.56f, quiet, crowdRank)
                                        .withEntity(attachId, attachOff));
                        multiTargetHitsThisTick++;
                        effectsSpawnedThisTick++;
                    }
                    case "outward_half_wave" -> {
                        Vec3 pushAxis = origin.subtract(event.a());
                        VisualEffectPlayer.play(FX_FORCE_SHOCKWAVE, origin,
                                wordOptical(ink, accent, 0.92f, 0.95f, pushAxis, 14, 0.60f, quiet, crowdRank));
                        multiTargetHitsThisTick++;
                        effectsSpawnedThisTick++;
                    }
                    case "inward_motes", "cleansing_ring", "counter_arc" -> {
                        VisualEffectPlayer.play(FX_BLESSING_BLOOM, origin,
                                wordOptical(ink, accent, 0.85f, 0.92f, null, 14, 0.32f, quiet, crowdRank)
                                        .withEntity(attachId, attachOff));
                        multiTargetHitsThisTick++;
                        effectsSpawnedThisTick++;
                    }
                    case "safe_blink_path" -> {
                        if (event.a().distanceToSqr(origin) > 0.36) {
                            VisualEffectPlayer.play(FX_TETHER_SURGE, event.a(),
                                    wordSpan(ink, accent, 0.72f, 0.90f, origin, 12, 0.38f, quiet, crowdRank));
                            effectsSpawnedThisTick++;
                        }
                        VisualEffectPlayer.play(FX_BLESSING_BLOOM, origin,
                                wordOptical(ink, accent, 0.76f, 0.88f, null, 10, 0.28f, quiet, crowdRank)
                                        .withEntity(attachId, attachOff));
                        multiTargetHitsThisTick++;
                        effectsSpawnedThisTick++;
                    }
                    case "outlet_satellites" -> {
                        Vec3 at = origin;
                        int cAttach = -1;
                        Vec3 cOff = null;
                        if (level.getEntity(event.casterId()) instanceof LivingEntity caster) {
                            Vec3 look = caster.getLookAngle();
                            at = caster.getEyePosition().add(look.scale(1.05)).add(0, -0.22, 0);
                            cAttach = caster.getId();
                            cOff = at.subtract(caster.position());
                        }
                        VisualEffectPlayer.play(FX_EMPOWER_CORONA, at,
                                wordOptical(ink, accent, 0.64f, 0.92f, null, 14, 0.32f, quiet, crowdRank)
                                        .withEntity(cAttach, cOff));
                        multiTargetHitsThisTick++;
                        effectsSpawnedThisTick++;
                    }
                    case "decoy_outline" -> {
                        int decoyTint = InkFlight.accent(d, WordKey.DECOY, ink);
                        VisualEffectPlayer.play(FX_ASTRAL_SCAN, origin,
                                wordOptical(decoyTint, accent, 0.84f, 0.90f, null, 12, 0.30f, quiet, crowdRank));
                        multiTargetHitsThisTick++;
                        effectsSpawnedThisTick++;
                    }
                    case "private_mark" -> {
                        var player = Minecraft.getInstance().player;
                        if (player != null && event.casterId() == player.getId()) {
                            int markTint = InkFlight.accent(d, WordKey.MARK, ink);
                            VisualEffectPlayer.play(FX_ASTRAL_SCAN, origin.add(0, 0.45, 0),
                                    wordOptical(markTint, accent, 0.56f, 0.92f, null, 10, 0.22f, quiet, crowdRank)
                                            .withEntity(attachId, attachOff != null ? attachOff.add(0, 0.45, 0) : null));
                            multiTargetHitsThisTick++;
                            effectsSpawnedThisTick++;
                        }
                    }
                    case "visible_scan" -> {
                        var player = Minecraft.getInstance().player;
                        if (player != null && event.casterId() == player.getId()) {
                            VisualEffectPlayer.play(FX_ASTRAL_SCAN, origin,
                                    wordOptical(ink, accent, 1.65f, 0.88f, null, 14, 0.35f, quiet, crowdRank));
                            multiTargetHitsThisTick++;
                            effectsSpawnedThisTick++;
                        }
                    }
                    case "guard_link" -> {
                        if (event.a().distanceToSqr(origin) > 0.25) {
                            VisualEffectPlayer.play(FX_TETHER_SURGE, event.a(),
                                    wordSpan(ink, accent, 0.82f, 0.92f, origin, 14, 0.35f, quiet, crowdRank));
                            multiTargetHitsThisTick++;
                            effectsSpawnedThisTick++;
                        }
                    }
                    case "sever_cross", "armor_shards", "peel_down" -> {
                        Vec3 axis = origin.subtract(event.a());
                        VisualEffectPlayer.play(FX_SEVER_EROSION, origin,
                                wordOptical(ink, accent, 0.84f, 0.94f, axis, 12, 0.45f, quiet, crowdRank)
                                        .withEntity(attachId, attachOff));
                        multiTargetHitsThisTick++;
                        effectsSpawnedThisTick++;
                    }
                    default -> { }
                }
            }
            case EROSION -> {
                Vec3 origin = event.b();
                int attachId = -1;
                Vec3 attachOff = null;
                if (event.targetId() >= 0 && level.getEntity(event.targetId()) instanceof LivingEntity target
                        && !target.isInvisible() && !target.isCrouching()
                        && target.position().distanceToSqr(event.b()) <= 100) {
                    attachId = target.getId();
                    attachOff = new Vec3(0, target.getBbHeight() * 0.5, 0);
                    origin = target.position().add(attachOff);
                }
                VisualEffectPlayer.play(FX_SEVER_EROSION, origin,
                        wordOptical(ink, accent, 0.62f, 0.86f, null, 10, 0.28f, quiet, crowdRank)
                                .withEntity(attachId, attachOff));
                multiTargetHitsThisTick++;
                effectsSpawnedThisTick++;
            }
            case LINK -> {
                if (event.a().distanceToSqr(event.b()) < 0.09) return;
                int linkTint = InkFlight.accent(d, WordKey.CHAIN, ink);
                VisualEffectPlayer.play(FX_TETHER_SURGE, event.a(),
                        wordSpan(linkTint, accent, 0.78f, 0.95f, event.b(), 12, 0.40f, quiet));
                effectsSpawnedThisTick++;
            }
            case SCREEN_RIPPLE, RESISTED -> {
                Vec3 normal = event.a().subtract(event.b());
                float scale = event.phase() == ReworkCastFx.Phase.SCREEN_RIPPLE ? 0.86f : 0.62f;
                VisualEffectPlayer.play(FX_BARRIER_RIPPLE, event.b(),
                        wordOptical(ink, accent, scale, 0.92f, normal, 12, 0.48f, quiet));
                effectsSpawnedThisTick++;
            }
            case PULSE -> {
                if (InkFlight.burst(d)) return;
                var effect = d.effects().get(event.effectIndex());
                var footprint = effect.space().footprint();
                if (InkFlight.rain(d)) {
                    if (event.amountRatio() <= 0) return;
                    int rainTint = InkFlight.accent(d, WordKey.RAIN, ink);
                    float weight = InkFlight.rainWeight(d, event.reason());
                    float r = Math.max(0.55f, Math.min(1.25f, 0.62f + 0.22f * weight));
                    VisualEffectPlayer.play(FX_SKYFALL_PLUNGE, event.b().add(0, 0.04, 0),
                            wordOptical(rainTint, accent, r, 0.92f, null, 14, 0.42f, quiet));
                    effectsSpawnedThisTick++;
                    return;
                }
                if (footprint == com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint.FALL) {
                    if (event.amountRatio() <= 0) return;
                    int fallTint = InkFlight.accent(d, WordKey.FALL, ink);
                    VisualEffectPlayer.play(FX_SKYFALL_PLUNGE, event.b().add(0, 0.04, 0),
                            wordOptical(fallTint, accent, 0.92f, 0.94f, null, 14, 0.46f, quiet));
                    effectsSpawnedThisTick++;
                    return;
                }
                if (footprint == com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint.VORTEX
                        || footprint == com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint.WAVE
                        || footprint == com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint.RISE) {
                    float r = Math.max(0.72f, Math.min(2.0f,
                            ReworkWorldAmounts.hp(effect.space().radius()) * 0.42f));
                    VisualEffectPlayer.play(FX_VORTEX_TEMPEST, event.b().add(0, 0.05, 0),
                            wordOptical(ink, accent, r, 0.90f, null, 16, 0.56f, quiet));
                    effectsSpawnedThisTick++;
                    return;
                }
                boolean echoOrTrigger = effect.clock().topology() == com.example.akaishi.forbidden.magic.rework.ReworkSchedule.Topology.ECHO
                        || effect.clock().anchor() == com.example.akaishi.forbidden.magic.rework.ReworkSchedule.Anchor.TRIGGER;
                if (echoOrTrigger && event.amountRatio() > 0) {
                    int timingTint = InkFlight.accent(d,
                            effect.clock().topology() == com.example.akaishi.forbidden.magic.rework.ReworkSchedule.Topology.ECHO
                                    ? WordKey.ECHO : WordKey.TRIGGER, ink);
                    VisualEffectPlayer.play(FX_FIELD_SANCTUM, event.b().add(0, 0.06, 0),
                            wordOptical(timingTint, accent, 0.82f, 0.90f, null, 14, 0.38f, quiet));
                    effectsSpawnedThisTick++;
                    return;
                }
                if (footprint != com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint.VOLUME
                        && footprint != com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint.RING
                        && footprint != com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint.DOME
                        && footprint != com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint.LINE
                        && footprint != com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint.CURTAIN) return;
                float r = Math.max(0.68f, Math.min(2.1f,
                        ReworkWorldAmounts.hp(effect.space().radius()) * 0.40f));
                VisualEffectPlayer.play(FX_FIELD_SANCTUM, event.b().add(0, 0.06, 0),
                        wordOptical(ink, accent, r, 0.88f, null, 14, 0.36f, quiet));
                effectsSpawnedThisTick++;
            }
            default -> { }
        }
    }

    private static Style erosionStyle(int index) {
        String id = com.example.akaishi.forbidden.magic.table.MagicInkTable.order().get(index);
        var ink = com.example.akaishi.forbidden.magic.table.MagicInkTable.get(id);
        return new Style(null,ink.rgb(),"","","",id,List.of());
    }

    private static void add(Cue cue) {
        // Callers may have just removed superseded cues of the same session; report the live count first.
        ClientVisualBudget.reportActive(CHANNEL, CUES.size());
        if (!ClientVisualBudget.admitEffect(CHANNEL)) return;
        if (CUES.size()>=128) CUES.removeFirst();
        if (cue.sweep()!=null) cue.sweep().admit();
        CUES.addLast(cue);
        ClientVisualBudget.reportActive(CHANNEL, CUES.size());
    }

    private static <K,V> void trim(LinkedHashMap<K,V> map, int limit) {
        if (map.size()>limit) map.remove(map.keySet().iterator().next());
    }

    private static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || sync()==null) return;
        long now=world.getGameTime();
        PENDING_SOUNDS.removeIf(sound -> {
            if (now-sound.event().worldTick()<sound.delay()) return false;
            // Measure lateness from the scheduled arrival, excluding intentional travel.
            com.example.akaishi.forbidden.forge.magic.sound.WordSoundPlayer.cast(sound.event(),sound.descriptor(),now-sound.delay());
            return true;
        });
        PENDING_FX.removeIf(cue -> {
            if (now - cue.event().worldTick() < cue.delay()) return false;
            triggerDeclarativeFx(world, cue);
            return true;
        });
        CUES.removeIf(cue -> now-cue.event().worldTick()>=cue.ticks()+cue.delay()
                || InkFields.warning(cue) && InkFields.supportLost(world,cue.event()));
        FLIGHTS.values().removeIf(track -> track.expired(now));
        ClientVisualBudget.reportActive(CHANNEL, CUES.size());
        ClientVisualBudget.reportActive(FLIGHT_CHANNEL, FLIGHTS.size());
        SESSIONS.values().removeIf(session -> now-session.seen()>600);
    }

    private static void draw(VisualPipelineFrame frame,
                             VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        if (sync()!=frame.level() || CUES.isEmpty() && FLIGHTS.isEmpty()) return;
        BATCHES.reset();
        double gameTime=world.getGameTime()+(double)frame.partialTick();
        int opticsBudget = 4;
        for (var track:FLIGHTS.values()) {
            if (opticsBudget > 0 && track.submitOptics(frame, gameTime)) opticsBudget--;
            track.paint(frame,BATCHES,gameTime);
        }
        for (var cue:CUES) {
            float age=world.getGameTime()-cue.event().worldTick()-cue.delay()+frame.partialTick();
            // A confirmed clip replaces an already armed line immediately. A one-tick client
            // clock lag must not blank the entire span between the two receipts.
            if (age < 0 && cue.event().phase() == ReworkCastFx.Phase.ARM
                    && cue.event().targetId() == ReworkCastFx.FIELD_GEOMETRY && cue.event().amountRatio() > 0)
                age = 0;
            if (age>=0 && age<cue.ticks()) {
                if (opticsBudget > 0 && submitContinuousOptics(frame, cue, age)) opticsBudget--;
                ReworkDirectVisuals.paint(world,frame,BATCHES,cue,age);
            }
        }
        BATCHES.flush(pass);
    }

    private static boolean submitContinuousOptics(VisualPipelineFrame frame, Cue cue, float age) {
        var d = cue.style().descriptor();
        if (d == null || d.inks().containsKey(WordKey.RESTRAIN.word().id())
                || d.inks().containsKey(WordKey.CONCEAL.word().id())) return false;
        var event = cue.event();
        var phase = event.phase();
        boolean eligible = phase == ReworkCastFx.Phase.SCREEN || phase == ReworkCastFx.Phase.ORBIT
                || phase == ReworkCastFx.Phase.CHARGE || phase == ReworkCastFx.Phase.HOLD
                || phase == ReworkCastFx.Phase.ARM
                || (phase == ReworkCastFx.Phase.PULSE && cue.style().delivery().equals(WordKey.CHANNEL.label()));
        if (!eligible) return false;
        Vec3 pos = phase == ReworkCastFx.Phase.CHARGE || phase == ReworkCastFx.Phase.HOLD
                ? event.a()
                : (phase == ReworkCastFx.Phase.PULSE ? event.a().lerp(event.b(), 0.5) : event.b());
        if (phase == ReworkCastFx.Phase.ORBIT && world.getEntity(event.casterId()) instanceof LivingEntity owner) {
            pos = owner.getPosition(frame.partialTick()).add(0, owner.getBbHeight() * 0.55, 0);
        }
        if (ClientVisualBudget.detailScale(frame.level(), pos) <= 0) return false;
        float fade = Math.min(1f, Math.max(0f, (cue.ticks() - age) / 4f));
        if (fade <= 0.05f) return false;
        float strength = (phase == ReworkCastFx.Phase.SCREEN ? 0.42f : 0.34f) * fade;
        com.example.akaishi.forbidden.visual.api.client.post.SceneOptics.submit(frame,
                new com.example.akaishi.forbidden.visual.api.client.post.SceneOptics.Field(
                        pos, phase == ReworkCastFx.Phase.SCREEN ? 2.6f : 1.9f, age, effectInk(cue.style(), event),
                        strength * 0.82f, strength * 0.52f, strength * 0.18f,
                        phase == ReworkCastFx.Phase.SCREEN ? strength * 0.34f : strength * 0.16f,
                        0f, strength * 0.22f));
        return true;
    }

    private static ClientLevel sync() {
        var level=Minecraft.getInstance().level;
        if (world!=level) clear(level);
        return level;
    }

    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(null); }

    private static void clear(ClientLevel level) {
        CACHE.clear();
        SESSIONS.clear();
        SEEDS.clear();
        CUES.clear();
        PENDING_FX.clear();
        FLIGHTS.clear();
        PENDING_SOUNDS.clear();
        ClientVisualBudget.reportActive(CHANNEL, 0);
        ClientVisualBudget.reportActive(FLIGHT_CHANNEL, 0);
        world=level;
    }

    private static void updateFlight(ReworkCastFx event, Style style) {
        if (world.getGameTime() - event.worldTick() >= InkProjectile.MAX_LIFETIME) return;
        var key=new FlightKey(event.session(),event.reason(),event.traceCarrier());
        var track=FLIGHTS.get(key);
        if (track==null) {
            if (!ClientVisualBudget.admitEffect(FLIGHT_CHANNEL)) return;
            if (FLIGHTS.size()>=128) FLIGHTS.remove(FLIGHTS.keySet().iterator().next());
            track=new InkProjectile(style,event);
            FLIGHTS.put(key,track);
        } else track.update(event);
        ClientVisualBudget.reportActive(FLIGHT_CHANNEL,FLIGHTS.size());
        triggerFlightJunctionFx(event, style);
    }

    private static void triggerFlightJunctionFx(ReworkCastFx event, Style style) {
        var d = style.descriptor();
        if (d == null) return;
        var kind = event.traceEnd();
        if (kind == ReworkCastFx.TraceEnd.FLIGHT || kind == ReworkCastFx.TraceEnd.CONTACT) return;
        boolean quiet = d.inks().containsKey(WordKey.RESTRAIN.word().id())
                || d.inks().containsKey(WordKey.CONCEAL.word().id());
        long now = world.getGameTime();
        if (now != lastEffectBurstTick) {
            lastEffectBurstTick = now;
            effectsSpawnedThisTick = 0;
            multiTargetHitsThisTick = 0;
        }
        if (effectsSpawnedThisTick >= 6) return;
        int ink = effectInk(style, event);
        int sourceRgb = style.source().isEmpty() ? VisualMath.mixRgb(ink, 0xFFF2D0, 0.55f)
                : MagicSource.byIdOrDefault(style.source()).rgb();
        int accent = VisualMath.mixRgb(sourceRgb, 0xFFF4D6, 0.42f);
        if (kind.reflection() != null) {
            int tint = InkFlight.accent(d, WordKey.BOUNCE, ink);
            Vec3 normal = Vec3.atLowerCornerOf(kind.reflection().getNormal());
            VisualEffectPlayer.play(FX_BARRIER_RIPPLE, event.b(),
                    wordOptical(tint, accent, 0.54f, 0.90f, normal, 10, 0.32f, quiet));
            effectsSpawnedThisTick++;
        } else if (kind == ReworkCastFx.TraceEnd.TURN) {
            int tint = InkFlight.accent(d, WordKey.RETURN, ink);
            Vec3 axis = event.a().subtract(event.b());
            VisualEffectPlayer.play(FX_CAST_BLOOM, event.b(),
                    wordOptical(tint, accent, 0.54f, 0.90f, axis, 10, 0.30f, quiet));
            effectsSpawnedThisTick++;
        } else if (kind == ReworkCastFx.TraceEnd.PIERCE) {
            int tint = InkFlight.accent(d, WordKey.PIERCE, ink);
            Vec3 axis = event.b().subtract(event.a());
            VisualEffectPlayer.play(FX_BARRIER_RIPPLE, event.b(),
                    wordOptical(tint, accent, 0.50f, 0.86f, axis, 8, 0.26f, quiet));
            effectsSpawnedThisTick++;
        }
    }
}
