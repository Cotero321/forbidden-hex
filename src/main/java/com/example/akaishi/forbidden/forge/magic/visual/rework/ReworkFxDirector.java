package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.rework.ReworkFxCore;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.sound.SpellSoundEvent;
import com.example.akaishi.forbidden.sound.SpellSoundEvents;
import net.minecraft.world.InteractionHand;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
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
    private record LegacyCast(InteractionHand hand, Style style, long seen) {}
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
    private static final LinkedHashMap<FlightKey,InkProjectile> FLIGHTS = new LinkedHashMap<>();
    private static final ArrayDeque<PendingSound> PENDING_SOUNDS = new ArrayDeque<>();
    private static final String CHANNEL = "rework_cue";
    private static final String FLIGHT_CHANNEL = "rework_projectile";
    private static final LinkedHashMap<UUID,LegacyCast> LEGACY = new LinkedHashMap<>();
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(4096));
    private static ClientLevel world;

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

    public static void registerLegacyPhases() {
        // The retained legacy phase transport supplies visuals only; synthesized audio is retired.
        SpellSoundEvents.registerClient(ReworkFxDirector::legacyPhase);
    }

    private static void legacyPhase(SpellSoundEvent packet) {
        var level=sync();
        if (level==null || !level.dimension().location().equals(packet.dimension())) return;
        var id=packet.instance();
        var cast=LEGACY.get(id);
        long now=level.getGameTime();
        if (packet.phase()==SpellSoundEvent.Phase.END || packet.phase()==SpellSoundEvent.Phase.INTERRUPT) {
            LEGACY.remove(id);
            boolean interrupted=packet.phase()==SpellSoundEvent.Phase.INTERRUPT;
            CUES.removeIf(cue -> cue.event().session().equals(id) && (interrupted || cue.event().phase()==ReworkCastFx.Phase.CHARGE));
            if (interrupted && cast!=null && level.getEntity(packet.anchor()) instanceof LivingEntity caster)
                legacyCue(packet,cast,caster,ReworkCastFx.Phase.FAIL,now,6);
            return;
        }
        if (!(level.getEntity(packet.anchor()) instanceof LivingEntity caster)) return;
        boolean charging=packet.phase()==SpellSoundEvent.Phase.CHARGE && packet.phaseEnd()>now;
        boolean paid=packet.phase()==SpellSoundEvent.Phase.RELEASE || packet.phase()==SpellSoundEvent.Phase.SEGMENT;
        if (cast==null && (charging || paid) && caster.isUsingItem() && caster.getUseItem().getItem() instanceof WandItem) {
            var visual=packet.visual();
            var style=new Style(null,visual.inkRgb(),WandItem.tipId(caster.getUseItem()),visual.deliveryId(),visual.sourceId(),visual.inkId(),List.of());
            cast=new LegacyCast(caster.getUsedItemHand(),style,now);
            LEGACY.put(id,cast);
            trim(LEGACY,128);
            if (charging) legacyCue(packet,cast,caster,ReworkCastFx.Phase.CHARGE,now,(int)Math.min(600,packet.phaseEnd()-now));
        }
        if (cast!=null && paid) {
            CUES.removeIf(cue -> cue.event().session().equals(id) && cue.event().phase()==ReworkCastFx.Phase.CHARGE);
            legacyCue(packet,cast,caster,ReworkCastFx.Phase.COMMIT,now,4);
        }
    }

    private static void legacyCue(SpellSoundEvent packet,LegacyCast cast,LivingEntity caster,ReworkCastFx.Phase phase,long now,int ticks) {
        var wand=caster.getItemInHand(cast.hand());
        if (!(wand.getItem() instanceof WandItem) || !cast.style().tip().equals(WandItem.tipId(wand))) return;
        var event=new ReworkCastFx(packet.instance(),1,phase,now,packet.anchor(),cast.hand(),packet.position(),packet.position(),
                -1,0,0,0,(short)com.example.akaishi.forbidden.magic.rework.ReworkCastSessions.Stop.RELEASED.ordinal());
        add(new Cue(event,cast.style(),ticks,0));
    }

    public static void register() {
        PostComposite.registerWorld(new ResourceLocation("forbidden_hex", "word_magic"),
                () -> sync() != null && (!CUES.isEmpty() || !FLIGHTS.isEmpty()), ReworkFxDirector::draw);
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
        if (!event.phase().visualOnly()) {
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
        if (!InkFields.warning(cue) || !InkFields.supportLost(level,event)) add(cue);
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
        CUES.removeIf(cue -> now-cue.event().worldTick()>=cue.ticks()+cue.delay()
                || InkFields.warning(cue) && InkFields.supportLost(world,cue.event()));
        FLIGHTS.values().removeIf(track -> track.expired(now));
        ClientVisualBudget.reportActive(CHANNEL, CUES.size());
        ClientVisualBudget.reportActive(FLIGHT_CHANNEL, FLIGHTS.size());
        SESSIONS.values().removeIf(session -> now-session.seen()>600);
        LEGACY.values().removeIf(cast -> now-cast.seen()>600);
    }

    private static void draw(PostCompositeLayer.Frame frame) {
        if (sync()!=frame.level() || CUES.isEmpty() && FLIGHTS.isEmpty()) return;
        try {
            double gameTime=world.getGameTime()+(double)frame.partialTick();
            for (var track:FLIGHTS.values()) track.paint(frame,BUFFERS,gameTime);
            for (var cue:CUES) {
                float age=world.getGameTime()-cue.event().worldTick()-cue.delay()+frame.partialTick();
                // A confirmed clip replaces an already armed line immediately. A one-tick client
                // clock lag must not blank the entire span between the two receipts.
                if (age < 0 && cue.event().phase() == ReworkCastFx.Phase.ARM
                        && cue.event().targetId() == ReworkCastFx.FIELD_GEOMETRY && cue.event().amountRatio() > 0)
                    age = 0;
                if (age>=0 && age<cue.ticks()) ReworkDirectVisuals.paint(world,frame,BUFFERS,cue,age);
            }
        } finally {
            BUFFERS.endBatch();
        }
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
        FLIGHTS.clear();
        PENDING_SOUNDS.clear();
        LEGACY.clear();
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
    }
}
