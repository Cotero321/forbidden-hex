package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.cinematic.CinematicCueDispatcher;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.arc.AncientFlashActor;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.arc.AncientFlashVisual;
import com.ssakuracotero.umbralib.api.client.ClientVisualBudget;
import com.ssakuracotero.umbralib.api.client.post.GravitySceneLensRenderer;
import com.ssakuracotero.umbralib.api.client.render.PostComposite;
import com.ssakuracotero.umbralib.api.client.render.PostCompositeLayer;
import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.magic.ancient.AncientBladeWave;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.ancient.AncientStatusFx;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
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
    public interface Effect {
        void onEvent(ClientLevel level, AncientSpellFx event);
        boolean tick(ClientLevel level);
        default boolean fadeOnStop() { return false; }
        void render(ClientLevel level, RenderLevelStageEvent frame, MultiBufferSource.BufferSource buffers);
        default GravitySceneLensRenderer.Field gravityLens(ClientLevel level, float partialTick) { return null; }
    }

    private record Active(AncientSpell spell, long lastEventTick, Vec3 anchor, Effect effect) {
        AncientTerrainVisual floatingLight() {
            return spell == AncientSpell.FLOATING_LIGHT && effect instanceof AncientTerrainVisual terrain ? terrain : null;
        }
    }

    private static final int CAPACITY = 128;
    private static final String CHANNEL = "ancient_fx";
    private static final java.util.Map<Integer, Supplier<? extends Effect>> SIGNED_RECIPES = new java.util.HashMap<>();
    private static final EnumMap<AncientSpell, Supplier<? extends Effect>> RECIPES = new EnumMap<>(AncientSpell.class);
    private static final LinkedHashMap<Integer, Active> ACTIVE = new LinkedHashMap<>();
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(4096));
    private static ClientLevel world;
    private static final PoseStack lightView = new PoseStack();
    private static boolean lightViewReady;

    private AncientFxDirector() {}

    public static void register() {
        AncientFieldActionVisuals.register();
        AncientTerrainVisual.register();
        PostComposite.register(new ResourceLocation(AkaishiMod.MOD_ID, "floating_light"), new PostCompositeLayer() {
            @Override public void render(Frame frame) {
                if (world != frame.level() || !lightViewReady) return;
                lightViewReady = false;
                var pose = lightView;
                try {
                    for (Active active : ACTIVE.values()) {
                        AncientTerrainVisual light = active.floatingLight();
                        if (light == null) continue;
                        pose.pushPose();
                        try {
                            light.render(frame.level(), pose, frame.camera(), frame.partialTick(), BUFFERS);
                        } finally {
                            pose.popPose();
                        }
                    }
                } finally {
                    BUFFERS.endBatch();
                }
            }
        });
        AncientStrikeVisual.register();
        registerRecipe(AncientSpell.WIND_SCREEN, AncientWindScreenVisual::new);
        registerRecipe(AncientSpell.MIRROR_WARD, AncientScreenVisual::new);
        AncientStatusVisuals.register();
        registerRecipe(AncientSpell.GREATER_HEAL, AncientVitalVisual::new);
        registerRecipe(AncientSpell.MEND, AncientMendVisual::new);
        registerRecipe(AncientSpell.REBIRTH, AncientRebirthVisual::new);
        registerRecipe(AncientSpell.FRENZY_WAVE, AncientFrenzyWaveVisual::new);
        registerRecipe(AncientSpell.ARCANE_STORM, AncientArcaneStormVisual::new);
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
        MinecraftForge.EVENT_BUS.addListener(AncientFxDirector::render);
        MinecraftForge.EVENT_BUS.addListener(AncientFxDirector::renderGui);
        MinecraftForge.EVENT_BUS.addListener(AncientFxDirector::logout);
        MinecraftForge.EVENT_BUS.addListener(AncientFlashActor::render);
    }

    public static void registerRecipe(AncientSpell spell, Supplier<? extends Effect> factory) {
        if (RECIPES.putIfAbsent(spell, Objects.requireNonNull(factory)) != null)
            throw new IllegalStateException("Duplicate ancient spell visual recipe: " + spell);
    }

    static void registerSignature(int signature, Supplier<? extends Effect> factory) {
        if (SIGNED_RECIPES.putIfAbsent(signature, factory) != null)
            throw new IllegalStateException("Duplicate ancient visual signature: " + signature);
    }

    private static void accept(AncientSpellFx packet) {
        ClientLevel level = Minecraft.getInstance().level;
        sync(level);
        if (level == null) return;
        com.example.akaishi.forbidden.forge.magic.sound.AncientSpellSoundPlayer.accept(packet, level);
        if (packet.phase() == AncientSpellFx.Phase.BEGIN && packet.spell() == AncientSpell.COMBAT_STANCE
                && (packet.flags() & 0xff000000) == AncientBladeWave.SIGNATURE)
            AncientCombatPose.confirmStroke(level, packet.casterId(), packet.flags());
        if (AncientStatusVisuals.reveal(level, packet)) return;
        AncientCastGesture.accept(level, packet);
        if (packet.spell() == AncientSpell.ULTIMATE_FLASH && packet.phase() == AncientSpellFx.Phase.COMMIT
                && packet.flags() == AncientSpellFx.OUTLET_SIGNATURE) return;
        Active active = ACTIVE.get(packet.instance());
        if (active != null && (active.spell() != packet.spell() || active.lastEventTick() > packet.worldTick())) return;
        if (packet.spell() == AncientSpell.ULTIMATE_FLASH) AncientFlashVisual.trackWandPose(level, packet);
        if (packet.phase() == AncientSpellFx.Phase.STOP || packet.phase() == AncientSpellFx.Phase.END) {
            if (active != null) {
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
        Effect effect;
        if (active == null) {
            Supplier<? extends Effect> factory = packet.phase() == AncientSpellFx.Phase.COMMIT
                    && packet.flags() == AncientSpellFx.OUTLET_SIGNATURE ? FxFeedback::new : RECIPES.get(packet.spell());
            int signature = packet.flags() & 0xff000000;
            factory = SIGNED_RECIPES.getOrDefault(signature, factory);
            if (signature == AncientStatusFx.SIGNATURE && packet.spell() == AncientSpell.ORBITING_WARD)
                factory = AncientWardVisual::new;
            if (signature == AncientStatusFx.SIGNATURE && packet.spell() == AncientSpell.GOLDEN_STASIS)
                factory = AncientStasisVisual::new;
            if (signature == AncientStatusFx.SIGNATURE && packet.spell() == AncientSpell.COMBAT_STANCE)
                factory = AncientCombatStanceVisual::new;
            if (signature == AncientBladeWave.SIGNATURE && packet.spell() == AncientSpell.COMBAT_STANCE)
                factory = AncientBladeWaveVisual::new;
            if (signature == com.example.akaishi.forbidden.magic.ancient.AncientStrikeFx.STRIKE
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
        ACTIVE.put(packet.instance(), new Active(packet.spell(), packet.worldTick(), packet.b(), effect));
        ClientVisualBudget.reportActive(CHANNEL, ACTIVE.size());
        effect.onEvent(level, packet);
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
            AncientFlashVisual.pruneWandPoses(level);
            AncientCastGesture.prune(level);
            ACTIVE.values().removeIf(active -> !active.effect().tick(level));
            ClientVisualBudget.reportActive(CHANNEL, ACTIVE.size());
        }
    }

    private static void render(RenderLevelStageEvent frame) {
        if (frame.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            GravitySceneLensRenderer.captureFrameCamera(frame);
        }
        if (frame.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            ClientLevel lensLevel = Minecraft.getInstance().level;
            sync(lensLevel);
            Stream<GravitySceneLensRenderer.Field> fields = Stream.empty();
            if (lensLevel != null) {
                var summon = CinematicCueDispatcher.summonLens(frame.getCamera(), frame.getPartialTick());
                var spells = ACTIVE.values().stream()
                        .filter(active -> active.spell() == AncientSpell.GRAVITY_WELL)
                        .map(active -> active.effect().gravityLens(lensLevel, frame.getPartialTick()));
                fields = Stream.concat(spells, Stream.ofNullable(summon));
            }
            GravitySceneLensRenderer.drawNearest(frame, fields);
            return;
        }
        if (frame.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        ClientLevel level = Minecraft.getInstance().level;
        sync(level);
        if (level == null) return;
        var pose = frame.getPoseStack();
        try {
            // The blade wakes also draw for a swing that sent no spell feedback.
            AncientBladeTrail.renderWorld(level, frame, BUFFERS);
            boolean deferLight = PostComposite.deferred();
            lightViewReady = false;
            for (Active active : ACTIVE.values()) {
                if (deferLight && active.floatingLight() != null) {
                    if (!lightViewReady) {
                        // AFTER_PARTICLES carries the world camera rotation, including Forge camera roll.
                        lightView.last().pose().set(pose.last().pose());
                        lightView.last().normal().set(pose.last().normal());
                        lightViewReady = true;
                    }
                    continue;
                }
                pose.pushPose();
                try {
                    active.effect().render(level, frame, BUFFERS);
                } finally {
                    pose.popPose();
                }
            }
        } finally {
            BUFFERS.endBatch();
        }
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
        world = level;
    }
}
