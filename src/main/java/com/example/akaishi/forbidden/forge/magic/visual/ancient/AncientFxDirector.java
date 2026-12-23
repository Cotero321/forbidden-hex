package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.cinematic.CinematicCueDispatcher;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.arc.AncientFlashActor;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.arc.AncientFlashVisual;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.effect.VisualEffectPlayer;
import com.example.akaishi.forbidden.visual.api.client.post.GravitySceneLensRenderer;
import com.example.akaishi.forbidden.visual.api.client.post.SceneOptics;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.magic.ancient.AncientBladeWave;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.ancient.AncientStatusFx;
import com.example.akaishi.forbidden.magic.ancient.AncientStrikeFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Stream;

public final class AncientFxDirector {
    public sealed interface Instance permits GraphEffect, AncientSavingSigilVisual {
        void onEvent(ClientLevel level, AncientSpellFx event);
        boolean tick(ClientLevel level);
        default boolean fadeOnStop() { return false; }
        default GravitySceneLensRenderer.Field gravityLens(ClientLevel level, float partialTick) { return null; }
    }

    public non-sealed interface GraphEffect extends Instance {
        void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass);
    }

    private record Active(AncientSpell spell, long lastEventTick, Vec3 anchor, AncientSpellFx lastPacket, Instance effect) {
    }

    private static final int CAPACITY = 128;
    private static final String CHANNEL = "ancient_fx";
    private static final java.util.Map<Integer, Supplier<? extends Instance>> SIGNED_RECIPES = new java.util.HashMap<>();
    private static final EnumMap<AncientSpell, Supplier<? extends Instance>> RECIPES = new EnumMap<>(AncientSpell.class);
    private static final LinkedHashMap<Integer, Active> ACTIVE = new LinkedHashMap<>();
    private static final AncientBatches BATCHES = new AncientBatches();
    private static ClientLevel world;

    private AncientFxDirector() {}

    public static void register() {
        AncientFieldActionVisuals.register();
        AncientTerrainVisual.register();
        VisualEffectPlayer.registerBloomContributor(new ResourceLocation(AkaishiMod.MOD_ID, CHANNEL),
                () -> world == Minecraft.getInstance().level && (!ACTIVE.isEmpty() || AncientBladeTrail.hasTraces()),
                pass -> drawWorld(pass.frame(), pass));
        AncientStrikeVisual.register();
        registerRecipe(AncientSpell.WIND_SCREEN, AncientWindScreenVisual::new);
        registerRecipe(AncientSpell.MIRROR_WARD, AncientScreenVisual::new);
        AncientStatusVisuals.register();
        registerRecipe(AncientSpell.GREATER_HEAL, AncientVitalVisual::new);
        registerRecipe(AncientSpell.MEND, AncientMendVisual::new);
        registerRecipe(AncientSpell.REBIRTH, AncientRebirthVisual::new);
        registerRecipe(AncientSpell.FRENZY_WAVE, AncientFrenzyWaveVisual::new);
        registerRecipe(AncientSpell.ARCANE_STORM, AncientArcaneStormVisual::new);
        registerRecipe(AncientSpell.METEOR, AncientMeteorVisual::new);
        registerRecipe(AncientSpell.TORMENT, AncientTormentVisual::new);
        registerRecipe(AncientSpell.SELF_BURST, AncientSelfBurstVisual::new);
        registerRecipe(AncientSpell.BLINK, AncientBlinkVisual::new);
        registerRecipe(AncientSpell.SHIELD_SPLINTER, AncientShieldSplinterVisual::new);
        registerRecipe(AncientSpell.CHAIN_LIGHTNING, AncientChainLightningVisual::new);
        registerRecipe(AncientSpell.SONIC_BOOM, AncientSonicBoomVisual::new);
        registerRecipe(AncientSpell.STUPEFY, AncientStupefyVisual::new);
        registerRecipe(AncientSpell.FROST_TRAP, AncientFrostTrapVisual::new);
        registerRecipe(AncientSpell.PURGE_FIELD, AncientPurgeFieldVisual::new);
        registerRecipe(AncientSpell.SWAP, AncientSwapVisual::new);
        registerRecipe(AncientSpell.RESCUE_HAND, AncientRescueHandVisual::new);
        registerRecipe(AncientSpell.ANTIDOTE, AncientAntidoteVisual::new);
        registerRecipe(AncientSpell.FLAME_BREATH, AncientFlameBreathVisual::new);
        registerRecipe(AncientSpell.DISINTEGRATION_RAY, AncientDisintegrationVisual::new);
        registerRecipe(AncientSpell.LIFE_SIPHON, AncientSiphonVisual::new);
        registerRecipe(AncientSpell.SAVING_SIGIL, AncientSavingSigilVisual::new);
        registerRecipe(AncientSpell.HEALING_FIELD, AncientHealingFieldVisual::new);
        AncientSpellFx.listen(AncientFxDirector::accept);
        MinecraftForge.EVENT_BUS.addListener(AncientFxDirector::tick);
        // Refraction consumes the finished world, including the post-composite world layers.
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST, AncientFxDirector::renderLens);
        MinecraftForge.EVENT_BUS.addListener(AncientFxDirector::renderGui);
        MinecraftForge.EVENT_BUS.addListener(AncientFxDirector::logout);
        MinecraftForge.EVENT_BUS.addListener(AncientFlashActor::render);
    }

    public static void registerRecipe(AncientSpell spell, Supplier<? extends Instance> factory) {
        if (RECIPES.putIfAbsent(spell, Objects.requireNonNull(factory)) != null)
            throw new IllegalStateException("Duplicate ancient spell visual recipe: " + spell);
    }

    static void registerSignature(int signature, Supplier<? extends Instance> factory) {
        if (SIGNED_RECIPES.putIfAbsent(signature, factory) != null)
            throw new IllegalStateException("Duplicate ancient visual signature: " + signature);
    }

    private static void accept(AncientSpellFx packet) {
        ClientLevel level = Minecraft.getInstance().level;
        sync(level);
        if (level == null) return;
        // Prison delivery packets only replace the old flight picture. COMMIT owns the launch
        // sound and the server already plays the lock, darts and execution at the field.
        if (packet.spell() != AncientSpell.SOUL_PRISON || packet.flags() != 0)
            com.example.akaishi.forbidden.forge.magic.sound.AncientSpellSoundPlayer.accept(packet, level);
        // Only a confirmed resistance has a world contact. Payment and targeting failures stay local.
        int signature = packet.flags() & 0xff000000;
        if (signature == AncientStrikeFx.FEEDBACK && (packet.phase() != AncientSpellFx.Phase.RESIST
                || packet.flags() != (AncientStrikeFx.FEEDBACK | AncientStrikeFx.RESIST))) return;
        if (packet.phase() == AncientSpellFx.Phase.BEGIN && packet.spell() == AncientSpell.COMBAT_STANCE
                && (packet.flags() & 0xff000000) == AncientBladeWave.SIGNATURE)
            AncientCombatPose.confirmStroke(level, packet.casterId(), packet.flags());
        if (AncientStatusVisuals.reveal(level, packet)) return;
        AncientCastGesture.accept(level, packet);
        boolean outlet = packet.phase() == AncientSpellFx.Phase.COMMIT && packet.flags() == AncientSpellFx.OUTLET_SIGNATURE;
        if (outlet && AncientOutlet.of(packet.spell()) == AncientOutlet.DEDICATED) return;
        Active active = ACTIVE.get(packet.instance());
        if (active != null && (active.spell() != packet.spell() || active.lastEventTick() > packet.worldTick())) return;
        if (packet.spell() == AncientSpell.ULTIMATE_FLASH) AncientFlashVisual.trackWandPose(level, packet);
        if (packet.phase() == AncientSpellFx.Phase.STOP || packet.phase() == AncientSpellFx.Phase.END) {
            if (active != null) {
                if (packet.phase() == AncientSpellFx.Phase.END) {
                    AncientDeclarativeFx.onSpellFx(level, packet, false);
                }
                active.effect().onEvent(level, packet);
                if (!active.effect().fadeOnStop()) ACTIVE.remove(packet.instance());
            }
            return;
        }
        if (active == null && packet.phase() == AncientSpellFx.Phase.HIT
                && (packet.spell() == AncientSpell.BULWARK || packet.spell() == AncientSpell.GOLDEN_STASIS)) return;
        boolean paneContact = false;
        if (active == null && packet.spell() == AncientSpell.MIRROR_WARD && packet.phase() == AncientSpellFx.Phase.HIT) {
            // Only mirror HIT uses targetId for the owning visual instance, never for an entity.
            Active pane = ACTIVE.get(packet.targetId());
            if (pane != null && pane.effect() instanceof AncientScreenVisual screen)
                paneContact = screen.noteMirrorContact(packet);
        }
        Instance effect;
        if (active == null) {
            Supplier<? extends Instance> factory = outlet ? FxFeedback::new : RECIPES.get(packet.spell());
            factory = SIGNED_RECIPES.getOrDefault(signature, factory);
            if (signature == AncientStatusFx.SIGNATURE && packet.spell() == AncientSpell.ORBITING_WARD)
                factory = AncientWardVisual::new;
            if (signature == AncientStatusFx.SIGNATURE && packet.spell() == AncientSpell.GOLDEN_STASIS)
                factory = AncientStasisVisual::new;
            if (signature == AncientStatusFx.SIGNATURE && packet.spell() == AncientSpell.COMBAT_STANCE)
                factory = AncientCombatStanceVisual::new;
            if (signature == AncientBladeWave.SIGNATURE && packet.spell() == AncientSpell.COMBAT_STANCE)
                factory = AncientBladeWaveVisual::new;
            if (signature == AncientStrikeFx.STRIKE
                    && packet.spell() == AncientSpell.GREATER_HEAL)
                factory = AncientGreaterHealVisual::new;
            if (factory == null) return;
            // STOP/END removals since the last tick are not yet reported; refresh before admission.
            ClientVisualBudget.reportActive(CHANNEL, ACTIVE.size());
            if (!ClientVisualBudget.admitEffect(CHANNEL)) return;
            effect = factory.get();
            if (ACTIVE.size() >= CAPACITY) {
                Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
                int victim = packet.instance();
                double distance = packet.nearest(camera).distanceToSqr(camera);
                for (var entry : ACTIVE.entrySet()) {
                    double existing = entry.getValue().anchor().distanceToSqr(camera);
                    if (existing > distance || existing == distance && victim == packet.instance()) {
                        distance = existing;
                        victim = entry.getKey();
                    }
                }
                if (victim == packet.instance()) return;
                ACTIVE.remove(victim);
            }
        } else {
            effect = active.effect();
        }
        if (active == null && effect instanceof AncientWardVisual ward && AncientWardVisual.isContact(packet)) {
            for (Active candidate : ACTIVE.values()) {
                if (candidate.effect() instanceof AncientWardVisual orbit && ward.captureContact(orbit, packet)) break;
            }
        }
        if (active == null && effect instanceof AncientCombatStanceVisual stance) {
            stance.capturePoseStart(level, packet);
            if (packet.phase() == AncientSpellFx.Phase.COMMIT) AncientExecutionCamera.begin(level, packet);
            if (packet.phase() == AncientSpellFx.Phase.RESIST) {
                ACTIVE.values().removeIf(candidate -> candidate.effect() instanceof AncientCombatStanceVisual held
                        && held.isSupersededGuard(packet));
            }
        }
        ACTIVE.put(packet.instance(), new Active(packet.spell(), packet.worldTick(), packet.b(), packet, effect));
        ClientVisualBudget.reportActive(CHANNEL, ACTIVE.size());
        effect.onEvent(level, packet);
        AncientDeclarativeFx.onSpellFx(level, packet, active == null);
        if (paneContact && ACTIVE.containsKey(packet.targetId()) && effect instanceof AncientScreenVisual hit)
            hit.usePaneContact();
    }

    private static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        sync(level);
        if (level == null) GravitySceneLensRenderer.requestRelease();
        if (level != null && !client.isPaused()) {
            AncientDeclarativeFx.tick(level);
            AncientFlashVisual.pruneWandPoses(level);
            AncientCastGesture.prune(level);
            ACTIVE.values().removeIf(active -> !active.effect().tick(level));
            ClientVisualBudget.reportActive(CHANNEL, ACTIVE.size());
        }
    }

    private static void renderLens(RenderLevelStageEvent frame) {
        if (frame.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                && frame.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (PostComposite.deferred() && com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility.shadowPass()) return;
        if (frame.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            sync(Minecraft.getInstance().level);
            if (!ACTIVE.isEmpty() || CinematicCueDispatcher.hasPlayback() || SceneOptics.pending()) {
                GravitySceneLensRenderer.captureFrameCamera(frame);
            }
        }
        if (frame.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            ClientLevel lensLevel = Minecraft.getInstance().level;
            sync(lensLevel);
            if (ACTIVE.isEmpty() && !CinematicCueDispatcher.hasPlayback() && !SceneOptics.pending()) {
                GravitySceneLensRenderer.requestRelease();
                return;
            }
            Stream<GravitySceneLensRenderer.Field> fields = Stream.empty();
            if (lensLevel != null) {
                var summon = CinematicCueDispatcher.summonLens(frame.getCamera(), frame.getPartialTick());
                var spells = ACTIVE.values().stream()
                        .filter(active -> active.spell() == AncientSpell.GRAVITY_WELL)
                        .map(active -> active.effect().gravityLens(lensLevel, frame.getPartialTick()));
                fields = Stream.concat(spells, Stream.ofNullable(summon));
            }
            GravitySceneLensRenderer.drawFields(frame, fields);
        }
    }

    private static void drawWorld(VisualPipelineFrame frame,
                                  VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        var level = frame.level();
        submitAncientOptics(level, frame);
        BATCHES.reset();
        AncientPass materials = new AncientPass(pass, BATCHES);
        try {
            AncientBladeTrail.renderWorld(level, frame, materials);
            for (Active active : ACTIVE.values()) {
                if (active.effect() instanceof GraphEffect effect) effect.render(level, frame, materials);
            }
            BATCHES.flush(pass);
        } finally {
            BATCHES.reset();
        }
    }

    /** Submits tier- and phase-scaled dynamic local lights and spatial refraction (budgeted to 4/frame, highest tier first). */
    private static void submitAncientOptics(ClientLevel level, VisualPipelineFrame frame) {
        if (ACTIVE.isEmpty()) return;
        int opticsBudget = 4;
        long gameTime = level.getGameTime();
        float partial = frame.partialTick();
        var localPlayer = Minecraft.getInstance().player;
        for (int tier = 4; tier >= 1 && opticsBudget > 0; tier--) {
            for (Active active : ACTIVE.values()) {
                if (opticsBudget <= 0) break;
                AncientSpell spell = active.spell();
                if (spell.tier() != tier) continue;
                if (isQuietUtility(spell)) continue;
                AncientSpellFx packet = active.lastPacket();
                if (packet == null) continue;
                var phase = packet.phase();
                if (phase == AncientSpellFx.Phase.FAIL || phase == AncientSpellFx.Phase.STOP || phase == AncientSpellFx.Phase.END) continue;
                float age = gameTime - packet.worldTick() + partial;
                if (age < -1f) continue;
                age = Math.max(0f, age);
                boolean burstPhase = phase == AncientSpellFx.Phase.COMMIT
                        || phase == AncientSpellFx.Phase.PULSE
                        || phase == AncientSpellFx.Phase.HIT;
                float envelope;
                if (burstPhase) {
                    float window = tier >= 4 ? 20f : tier == 3 ? 16f : 12f;
                    if (age >= window) continue;
                    envelope = FxEnvelope.smooth(age / 1.8f) * (1f - FxEnvelope.smooth((age - 2f) / (window - 2f)));
                } else {
                    float window = phase == AncientSpellFx.Phase.CHARGE ? 32f : 26f;
                    if (age >= window) continue;
                    envelope = FxEnvelope.smooth(age / 2.2f) * (1f - FxEnvelope.smooth((age - 4f) / (window - 4f)));
                }
                if (envelope <= 0.03f) continue;

                Vec3 pos = resolveOpticsOrigin(level, packet, partial, localPlayer);
                float detail = ClientVisualBudget.detailScale(level, pos);
                if (detail <= 0f) continue;

                float baseStrength = switch (tier) {
                    case 4 -> burstPhase ? 0.86f : 0.62f;
                    case 3 -> burstPhase ? 0.62f : 0.44f;
                    case 2 -> burstPhase ? 0.42f : 0.30f;
                    default -> burstPhase ? 0.28f : 0.20f;
                };
                float radius = switch (tier) {
                    case 4 -> 5.0f;
                    case 3 -> 3.8f;
                    case 2 -> 2.8f;
                    default -> 2.0f;
                };
                float strength = baseStrength * envelope * Math.min(1f, 0.55f + 0.45f * detail);
                float bend = computeRefractionBend(spell, tier, burstPhase, strength);
                float blur = tier >= 4 && burstPhase && bend > 0f ? strength * 0.16f : 0f;
                float dispersion = bend > 0f ? bend * (tier >= 4 ? 0.78f : 0.55f) : strength * 0.14f;
                int rgb = ancientOpticsRgb(spell);
                SceneOptics.submit(frame, new SceneOptics.Field(
                        pos, radius, age, rgb,
                        strength * 0.90f, strength * 0.58f, strength * 0.24f,
                        bend, blur, dispersion));
                opticsBudget--;
            }
        }
    }

    private static boolean isQuietUtility(AncientSpell spell) {
        return switch (spell) {
            case TRACKING_MARK, ECHO_SCOUT, TREASURE_SIGHT, WALL_CRAWL, SAVING_SIGIL -> true;
            default -> false;
        };
    }

    private static Vec3 resolveOpticsOrigin(ClientLevel level, AncientSpellFx packet, float partial, Player localPlayer) {
        if (packet.targetId() >= 0 && level.getEntity(packet.targetId()) instanceof LivingEntity target
                && target.isAlive() && !target.isRemoved()
                && (target == localPlayer || (!target.isInvisible() && !target.isCrouching()))) {
            return target.getPosition(partial).add(0, target.getBbHeight() * 0.5, 0);
        }
        return switch (packet.spell()) {
            case DISINTEGRATION_RAY, ULTIMATE_FLASH, CHAIN_LIGHTNING, FLAME_BREATH, SONIC_BOOM,
                    LIFE_SIPHON, KILLING_CURSE -> packet.a().lerp(packet.b(), 0.5);
            case METEOR, GRAVITY_WELL, THUNDERCLOUD, MAGMA_RIFT, ARCANE_STORM, CORE_ERUPTION,
                    SANCTUARY, HEALING_FIELD, PURGE_FIELD, FROST_TRAP -> packet.a().add(0, 0.45, 0);
            default -> packet.b().add(0, 0.35, 0);
        };
    }

    private static float computeRefractionBend(AncientSpell spell, int tier, boolean burstPhase, float strength) {
        // Gravity Well already owns a dedicated GravitySceneLensRenderer distortion pass; add lighting without double-warping.
        if (spell == AncientSpell.GRAVITY_WELL) return 0f;
        if (tier >= 4) return burstPhase ? strength * 0.62f : strength * 0.34f;
        if (tier == 3) return burstPhase ? strength * 0.44f : strength * 0.22f;
        if (tier == 2) {
            return switch (spell) {
                case SONIC_BOOM, BLINK, SWAP, SHIELD_SPLINTER, FLAME_BREATH, CHAIN_LIGHTNING, WIND_SCREEN ->
                        strength * (burstPhase ? 0.30f : 0.16f);
                default -> strength * 0.12f;
            };
        }
        return (spell == AncientSpell.REPULSE || spell == AncientSpell.PULL) ? strength * 0.22f : 0f;
    }

    private static int ancientOpticsRgb(AncientSpell spell) {
        return switch (spell) {
            case ULTIMATE_FLASH -> 0xFFDF7A;
            case METEOR, MAGMA_RIFT, FLAME_BREATH, KINDLE, SELF_BURST -> 0xFF8A42;
            case REBIRTH, SANCTUARY -> 0xFFE8A4;
            case GOLDEN_STASIS -> 0xF4C864;
            case DISINTEGRATION_RAY -> 0x9B88FF;
            case GRAVITY_WELL, SOUL_PRISON, DRAGON_BOMB -> 0xA662E8;
            case ICE_ARROW, FROST_TRAP, FROST_BRIDGE -> 0x8CE4FF;
            case GREATER_HEAL, HEALING_FIELD, MEND, ANTIDOTE -> 0x7CEBA8;
            default -> {
                var ink = MagicInkTable.get(spell.ink());
                yield ink != null ? ink.rgb() : spell.source().rgb();
            }
        };
    }

    public static void paintSavingSigil(Player player, InteractionHand hand, PoseStack pose,
                                       MultiBufferSource buffers, float tipY, float partial, boolean firstPerson) {
        if (world != player.level()) return;
        AncientSavingSigilVisual newest = null;
        for (Active active : ACTIVE.values()) {
            if (active.effect() instanceof AncientSavingSigilVisual sigil && sigil.owner() == player.getId()
                    && (newest == null || sigil.newerThan(newest))) newest = sigil;
        }
        if (newest != null) newest.paint(world, player, hand, pose, buffers, tipY, partial, firstPerson);
    }

    static AncientCombatPose.Cue stanceCue(net.minecraft.world.entity.LivingEntity holder, float partial) {
        if (world == null || world != holder.level()) return null;
        AncientCombatPose.Cue best = null;
        for (Active active : ACTIVE.values()) {
            if (!(active.effect() instanceof AncientCombatStanceVisual stance)) continue;
            var cue = stance.poseCue(holder, world.getGameTime() + (double)partial);
            if (cue != null && (best == null || cue.priority() > best.priority())) best = cue;
        }
        return best;
    }

    static void paintStanceBlade(net.minecraft.world.entity.LivingEntity holder, PoseStack pose,
                                 MultiBufferSource buffers, boolean firstPerson) {
        if (world != holder.level()) return;
        for (Active active : ACTIVE.values()) {
            if (active.effect() instanceof AncientCombatStanceVisual stance && stance.belongsTo(holder))
                stance.paintHeld(world, pose, buffers, firstPerson);
        }
    }

    private static void renderGui(RenderGuiEvent.Post frame) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || world != client.level || client.options.hideGui
                || !client.options.getCameraType().isFirstPerson() || client.getCameraEntity() != client.player) return;
        for (Active active : ACTIVE.values()) {
            if (active.effect() instanceof AncientStasisVisual stasis)
                stasis.renderGui(client.player, frame.getGuiGraphics(), frame.getPartialTick());
        }
    }

    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        sync(null);
    }

    private static void sync(ClientLevel level) {
        if (world == level) return;
        ACTIVE.clear();
        ClientVisualBudget.reportActive(CHANNEL, 0);
        GravitySceneLensRenderer.requestRelease();
        AncientFlashVisual.clearWandPose();
        AncientCastGesture.clear();
        AncientBladeTrail.clear();
        AncientCombatPose.clear();
        AncientExecutionCamera.clear();
        AncientDeclarativeFx.clear();
        BATCHES.clear();
        world = level;
    }
}
