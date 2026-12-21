package com.example.akaishi.forbidden.forge.client.cinematic;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.cinematic.CinematicDefinition;
import com.example.akaishi.forbidden.cinematic.CinematicDefinitionLoader;
import com.example.akaishi.forbidden.cinematic.CinematicResult;
import com.example.akaishi.forbidden.cinematic.camera.CameraFrame;
import com.example.akaishi.forbidden.cinematic.net.CinematicActorsS2C;
import com.example.akaishi.forbidden.cinematic.net.CinematicEndS2C;
import com.example.akaishi.forbidden.cinematic.net.CinematicNetwork;
import com.example.akaishi.forbidden.cinematic.net.CinematicPreviewClockS2C;
import com.example.akaishi.forbidden.cinematic.net.CinematicSkipC2S;
import com.example.akaishi.forbidden.cinematic.net.CinematicStartS2C;
import com.example.akaishi.forbidden.cinematic.net.CinematicSyncS2C;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.mixin.CinematicLevelRendererAccess;
import com.example.akaishi.forbidden.mixin.CinematicViewAreaAccess;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import com.example.akaishi.forbidden.cinematic.AgaitolosIntroStage;
import com.example.akaishi.forbidden.cinematic.net.CinematicSoundS2C;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.material.FogType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Client-thread owner of the current viewer session and its presentation hooks. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID, value = Dist.CLIENT)
public final class CinematicClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long DIAGNOSTIC_INTERVAL_MS = 30_000;
    private static final int INTRO_READY_DEADLINE = 8;
    private static final int[] INTRO_CHUNK_SAMPLE_TICKS = {0, 79, 104, 150, 160, 187, 214, 239, 240, 289, 290, 334, 370};
    private static final Map<UUID, Map<Integer, Integer>> DECOYS = new HashMap<>();
    private static PresentationCallbacks presentation = new PresentationCallbacks() {};
    private static Playback current;
    private static final java.util.LinkedHashSet<UUID> endedSessions = new java.util.LinkedHashSet<>();
    private static long nextDiagnostic;
    private static volatile boolean reloadPending;

    private CinematicClient() {}

    public static void registerNetwork() {
        CinematicNetwork.registerClient(CinematicClient::receive, CinematicClient::receive,
                CinematicClient::receive, CinematicClient::receive,
                CinematicClient::receivePreviewStart, CinematicClient::receive, CinematicClient::receiveSound);
    }

    public static void registerReloadListener(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> reloadPending = true);
    }

    public static void setPresentationCallbacks(PresentationCallbacks callbacks) {
        presentation = Objects.requireNonNull(callbacks);
    }

    public static Optional<Frame> frame(float partialTick) {
        Playback playback = active();
        return playback == null ? Optional.empty() : Optional.of(playback.frame(partialTick));
    }

    static Vec3 marker(Frame frame, CinematicStageCamera.Marker marker) {
        Playback playback = active();
        return playback != null && playback.start.sessionId().equals(frame.start().sessionId())
                ? playback.camera.marker(frame, marker) : null;
    }

    public static Vec3 actorOrigin(Frame frame) {
        Vec3 position = marker(frame, CinematicStageCamera.Marker.ACTOR_ORIGIN);
        return position == null ? frame.start().anchor().position() : position;
    }

    static CinematicStageCamera stage(Frame frame) {
        Playback playback = active();
        return playback != null && playback.start.sessionId().equals(frame.start().sessionId()) ? playback.camera : null;
    }

    public static boolean offsetProjection(float partialTick) {
        return frame(partialTick).filter(frame -> ownsCamera(frame)
                && CinematicCueDispatcher.isIntro(frame) && frame.clipTick() < 80).isPresent();
    }

    public static void receive(CinematicStartS2C packet) {
        begin(packet, false);
    }

    private static void receivePreviewStart(CinematicStartS2C packet) {
        begin(packet, true);
    }

    private static void begin(CinematicStartS2C packet, boolean preview) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        Playback playback = active();
        if ((preview && playback != null && !playback.preview) || endedSessions.contains(packet.sessionId())) return;
        if (playback != null && playback.start.sessionId().equals(packet.sessionId())) {
            receive(new CinematicSyncS2C(packet.sessionId(), packet.clipTick()));
            return;
        }
        clear();
        try {
            var definition = CinematicDefinitionLoader.loadPresentation(minecraft.getResourceManager(),
                    packet.definitionId()).orElseThrow(() -> new IllegalArgumentException("Missing client presentation"));
            var camera = CinematicStageCamera.load(packet, definition);
            current = new Playback(packet, definition, camera, minecraft.level, preview);
        } catch (RuntimeException exception) {
            long now = System.currentTimeMillis();
            if (now >= nextDiagnostic) {
                nextDiagnostic = now + DIAGNOSTIC_INTERVAL_MS;
                LOGGER.warn("Cinematic {} could not load its presentation: {}", packet.definitionId(), exception.getMessage());
            }
            if (!preview && packet.definitionId().equals(com.example.akaishi.forbidden.boss.agaitolos.AgaitolosIntroMachine.CINEMATIC_ID)) {
                CinematicNetwork.reportViewerFallback(packet.sessionId());
            }
            clear();
            return;
        }
        presentation.onStart(current.frame(0));
    }

    public static void receive(CinematicSyncS2C packet) {
        Playback playback = active();
        if (playback != null && !playback.ending && playback.start.sessionId().equals(packet.sessionId())) {
            playback.clock.synchronize(packet.clipTick());
        }
    }

    private static void receive(CinematicPreviewClockS2C packet) {
        Playback playback = active();
        if (playback == null || !playback.preview || playback.ending
                || !playback.start.sessionId().equals(packet.sessionId())) return;
        playback.clock.start(packet.clipTick());
        playback.paused = packet.paused();
        if (packet.seek()) {
            presentation.onStart(playback.frame(0));
        }
    }

    public static void receive(CinematicActorsS2C packet) {
        if (packet.decoys().isEmpty()) {
            DECOYS.remove(packet.sessionId());
        } else if (Minecraft.getInstance().level != null) {
            DECOYS.put(packet.sessionId(), packet.decoys());
        }
    }

    public static Map<Integer, Integer> decoys(UUID sessionId) {
        return DECOYS.getOrDefault(sessionId, Map.of());
    }

    public static void receive(CinematicEndS2C packet) {
        Playback playback = active();
        if (playback == null || playback.ending || !playback.start.sessionId().equals(packet.sessionId())) return;
        double clipTick = playback.lastCameraTick;
        playback.ending = true;
        endedSessions.add(packet.sessionId());
        if (endedSessions.size() > 32) endedSessions.remove(endedSessions.iterator().next());
        playback.endClipTick = clipTick;
        presentation.onEnd(packet);
        if (!playback.preview && CinematicCueDispatcher.isIntro(playback.frame(0))) {
            clear();
            return;
        }
        if (clipTick < 0 || !ForbiddenVisualConfig.CINEMATICS_ENABLED.get() || playback.definition.blendOutTicks() == 0
                || (playback.preview && packet.result() == CinematicResult.ABORTED)) {
            clear();
        }
    }

    private static void receiveSound(CinematicSoundS2C packet) {
        Playback playback = active();
        if (playback == null || playback.ending || playback.preview || playback.fellBack
                || !playback.start.sessionId().equals(packet.sessionId())
                || packet.tick() < playback.start.clipTick()
                || !playback.heard.add(new SoundKey(packet.tick(), packet.sound()))) return;
        playback.pendingSounds.add(packet);
    }

    private static void playDueSounds(Playback playback, float partialTick) {
        if (!playback.ready) return;
        double tick = playback.frame(partialTick).clipTick();
        var pending = playback.pendingSounds.iterator();
        while (pending.hasNext()) {
            var cue = pending.next();
            if (cue.tick() > tick) continue;
            pending.remove();
            if (cue.tick() == AgaitolosIntroStage.CONTACT_TICK || tick - cue.tick() <= 5) playSound(playback, cue);
        }
    }

    private static void playSound(Playback playback, CinematicSoundS2C packet) {
        var sound = BuiltInRegistries.SOUND_EVENT.getOptional(packet.sound()).orElse(null);
        if (sound == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 listener = minecraft.gameRenderer.getMainCamera().getPosition();
        Vec3 at = packet.origin();
        double range = sound.getRange(packet.volume());
        boolean relative = listener.distanceToSqr(at) > range * range * .36;
        var instance = new SimpleSoundInstance(packet.sound(), SoundSource.HOSTILE, packet.volume(), 1,
                SoundInstance.createUnseededRandom(), false, 0,
                relative ? SoundInstance.Attenuation.NONE : SoundInstance.Attenuation.LINEAR,
                relative ? 0 : at.x, relative ? 0 : at.y, relative ? 0 : at.z, relative);
        playback.voices.add(instance);
        minecraft.getSoundManager().play(instance);
    }

    public static void requestSkip() {
        Playback playback = active();
        if (playback != null && !playback.ending && playback.start.canSkip()) {
            CinematicNetwork.send(new CinematicSkipC2S(playback.start.sessionId()));
        }
    }

    static CameraFrame sampleCamera(Camera vanilla, float partialTick) {
        Playback playback = active();
        if (playback == null) return null;
        Frame frame = playback.frame(partialTick);
        if (!ownsCamera(frame)) return null;
        playback.lastCameraTick = frame.clipTick();
        CameraFrame sample = playback.lensSample(frame).camera();
        Vec3 position = sample.position();
        if (frame.definition().collision() == CinematicDefinition.Collision.PULL_IN && vanilla.getEntity() != null) {
            Vec3 anchor = frame.start().anchor().position();
            Vec3 offset = position.subtract(anchor);
            var hit = playback.level.clip(new ClipContext(anchor, position, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, vanilla.getEntity()));
            if (hit.getType() != HitResult.Type.MISS) {
                position = anchor.add(offset.normalize().scale(Math.max(0, anchor.distanceTo(hit.getLocation()) - 0.2)));
            }
        }
        float blend = (float) frame.blendOutProgress();
        return new CameraFrame(position.lerp(vanilla.getPosition(), blend),
                Mth.rotLerp(blend, sample.yaw(), vanilla.getYRot()), Mth.lerp(blend, sample.pitch(), vanilla.getXRot()));
    }

    private static boolean ownsCamera(Frame frame) {
        return ForbiddenVisualConfig.CINEMATICS_ENABLED.get()
                && frame.clipTick() >= 0 && frame.blendOutProgress() < 1
                && (!CinematicCueDispatcher.isIntro(frame) || frame.ready()
                    && frame.clipTick() < AgaitolosIntroStage.RETURN_CUT_TICK);
    }

    static boolean returningToVanilla(float partialTick) {
        return frame(partialTick).filter(frame -> CinematicCueDispatcher.isIntro(frame) && frame.ready()
                && ForbiddenVisualConfig.CINEMATICS_ENABLED.get()
                && frame.clipTick() >= AgaitolosIntroStage.RETURN_CUT_TICK).isPresent();
    }

    public static boolean ownsPlayerInput(float partialTick) {
        return frame(partialTick).filter(frame -> !frame.preview() && ownsCamera(frame)).isPresent();
    }

    @SubscribeEvent
    public static void freezeMovement(MovementInputUpdateEvent event) {
        if (event.getEntity() != Minecraft.getInstance().player
                || !ownsPlayerInput(0)) return;
        var input = event.getInput();
        input.leftImpulse = 0;
        input.forwardImpulse = 0;
        input.up = input.down = input.left = input.right = false;
        input.jumping = input.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void blockInteractions(InputEvent.InteractionKeyMappingTriggered event) {
        if (!ownsPlayerInput(0)) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void introduceCourtFog(ViewportEvent.RenderFog event) {
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN || event.getType() != FogType.NONE
                || event.getCamera() != Minecraft.getInstance().gameRenderer.getMainCamera()) return;
        var frame = frame((float) event.getPartialTick()).orElse(null);
        if (frame == null || !ownsCamera(frame) || !frame.start().anchor().throneHall()
                || frame.clipTick() >= 80 || frame.closeCourt()) return;
        double weight = 1 - AgaitolosIntroStage.ease((frame.clipTick() - 72) / 8);
        float far = event.getFarPlaneDistance();
        float near = event.getNearPlaneDistance();
        event.setFarPlaneDistance((float) Mth.lerp(weight, far, Math.max(far, 88)));
        event.setNearPlaneDistance((float) Mth.lerp(weight, near, Math.max(near, 64)));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (reloadPending) {
            reloadPending = false;
            AgaitolosPrelude.clear();
            var playback = active();
            if (playback != null) {
                try {
                    var definition = CinematicDefinitionLoader.loadPresentation(Minecraft.getInstance().getResourceManager(),
                            playback.start.definitionId()).orElseThrow(() -> new IllegalArgumentException("Missing client presentation"));
                    playback.camera = CinematicStageCamera.load(playback.start, definition);
                    playback.sampledClipTick = Double.NaN;
                    playback.definition = definition;
                } catch (RuntimeException exception) {
                    LOGGER.warn("Cinematic {} presentation could not reload: {}", playback.start.definitionId(), exception.getMessage());
                    if (!playback.preview && CinematicCueDispatcher.isIntro(playback.frame(0))) {
                        CinematicNetwork.reportViewerFallback(playback.start.sessionId());
                    }
                    clear();
                }
            }
        }
        AgaitolosPrelude.tick();
        if (current != null && active() == null) clearWorld();
        Playback playback = active();
        if (playback == null || Minecraft.getInstance().isPaused()) return;
        if (playback.ending) {
            if (++playback.endTicks >= playback.definition.blendOutTicks()) clear();
        } else if (!playback.paused) {
            playback.updateReadiness();
            playback.clock.advance();
            if (playback.clock.sample(0) > playback.start.durationTicks() + 20) clear();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void roll(ViewportEvent.ComputeCameraAngles event) {
        Playback playback = active();
        if (playback == null || event.getCamera() != Minecraft.getInstance().gameRenderer.getMainCamera()) return;
        Frame frame = playback.frame((float) event.getPartialTick());
        if (!ownsCamera(frame)) return;
        float roll = playback.lensSample(frame).roll() + presentation.rollOffset(frame);
        event.setRoll(Mth.rotLerp((float) frame.blendOutProgress(), roll, event.getRoll()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov event) {
        Playback playback = active();
        Minecraft minecraft = Minecraft.getInstance();
        if (playback == null || !event.usedConfiguredFov() || event.getCamera() != minecraft.gameRenderer.getMainCamera()) return;
        Frame frame = playback.frame((float) event.getPartialTick());
        if (!ownsCamera(frame)) return;
        if (CinematicCueDispatcher.isIntro(frame)) {
            event.setFOV(playback.lensSample(frame).fov());
            return;
        }
        double base = frame.definition().baseFov();
        double lens = playback.lensSample(frame).fov();
        double zoom = Mth.lerp(minecraft.options.fovEffectScale().get(), base, lens);
        event.setFOV(Mth.lerp(frame.blendOutProgress(), Mth.clamp(zoom, 1, 179), event.getFOV()));
    }

    @SubscribeEvent
    public static void beginWorldView(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            CinematicScreenSpace.clear();
            AgaitolosIntroLayers.clearHeldScythe();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void captureWorldView(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            Playback playback = active();
            if (playback == null) CinematicScreenSpace.clear();
            else CinematicScreenSpace.capture(event);
            if (playback != null && !playback.ending && !Minecraft.getInstance().isPaused()) {
                playDueSounds(playback, event.getPartialTick());
            }
        }
    }

    /** Forge's GUI post event is after world composition, including the shader-pack world pass. */
    @SubscribeEvent
    public static void overlay(RenderGuiEvent.Post event) {
        frame(event.getPartialTick()).ifPresent(frame -> presentation.renderOverlay(event.getGuiGraphics(), frame));
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        AgaitolosPrelude.clear();
        clearWorld();
    }

    static boolean hasPlayback() {
        return active() != null;
    }

    private static Playback active() {
        Minecraft client = Minecraft.getInstance();
        return current != null && current.level == client.level && client.player != null && client.player.isAlive()
                ? current : null;
    }

    private static void clear() {
        CinematicScreenSpace.clear();
        AgaitolosIntroLayers.clearHeldScythe();
        if (current == null) return;
        current.voices.forEach(Minecraft.getInstance().getSoundManager()::stop);
        current.warmupRegions = null;
        DECOYS.remove(current.start.sessionId());
        current = null;
        presentation.onClear();
    }

    private static void clearWorld() {
        clear();
        DECOYS.clear();
        endedSessions.clear();
    }

    private record SoundKey(int tick, ResourceLocation sound) {}

    private static final class Playback {
        final CinematicStartS2C start;
        CinematicDefinition.Presentation definition;
        CinematicStageCamera camera;
        final ClientLevel level;
        final boolean preview;
        final CinematicClock clock = new CinematicClock();
        final Set<SoundKey> heard = new HashSet<>();
        final List<CinematicSoundS2C> pendingSounds = new ArrayList<>();
        final List<SoundInstance> voices = new ArrayList<>();
        final Set<BlockPos> warmingSections = new HashSet<>();
        RenderRegionCache warmupRegions = new RenderRegionCache();
        boolean ready;
        boolean closeCourt;
        boolean fellBack;
        boolean ending;
        boolean paused;
        double endClipTick;
        double lastCameraTick = -1;
        int endTicks;
        double sampledClipTick = Double.NaN;
        CinematicStageCamera.Sample sample;

        Playback(CinematicStartS2C start, CinematicDefinition.Presentation definition,
                 CinematicStageCamera camera, ClientLevel level, boolean preview) {
            this.start = start;
            this.definition = definition;
            this.camera = camera;
            this.level = level;
            this.preview = preview;
            clock.start(start.clipTick());
            updateReadiness();
        }

        void updateReadiness() {
            if (!CinematicCueDispatcher.isIntro(frame(0)) || preview) {
                ready = true;
                return;
            }
            if (fellBack) return;
            Integer bossId = start.actorIds().get("boss");
            boolean actorPresent = bossId != null && level.getEntity(bossId) instanceof net.minecraft.world.entity.LivingEntity actor
                    && actor.isAlive();
            if (ready && actorPresent && ForbiddenVisualConfig.CINEMATICS_ENABLED.get()) return;
            boolean enabled = ForbiddenVisualConfig.CINEMATICS_ENABLED.get();
            boolean full = enabled && stageLoaded(false);
            boolean compact = enabled && !full && start.anchor().throneHall() && stageLoaded(true);
            if (actorPresent && (full || compact && clock.sample(0) >= 0)) {
                ready = true;
                closeCourt = compact;
                warmingSections.clear();
                warmupRegions = null;
                LOGGER.info("Agaitolos intro {} ready on {} track at clip tick {}", start.sessionId(),
                        closeCourt ? "compact court" : start.anchor().throneHall() ? "court" : "short", clock.sample(0));
            } else if (ready || !enabled || clock.sample(0) >= INTRO_READY_DEADLINE) {
                ready = false;
                fellBack = true;
                pendingSounds.clear();
                voices.forEach(Minecraft.getInstance().getSoundManager()::stop);
                voices.clear();
                warmingSections.clear();
                warmupRegions = null;
                CinematicNetwork.reportViewerFallback(start.sessionId());
                LOGGER.info("Agaitolos intro {} using player view: {}", start.sessionId(),
                        !enabled ? "cinematics disabled" : actorPresent ? "stage not drawable" : "actor unavailable");
            }
        }

        private boolean stageLoaded(boolean compact) {
            var anchor = start.anchor();
            Vec3 grip = camera.stageMarker(CinematicStageCamera.Marker.FLIGHT_GRIP,
                    AgaitolosIntroStage.CATCH_TICK, AgaitolosIntroStage.GRIP);
            Vec3 eyes = camera.stageMarker(CinematicStageCamera.Marker.EYES, 370, new Vec3(0, 7.5, 0));
            for (int tick : INTRO_CHUNK_SAMPLE_TICKS) {
                var shot = AgaitolosIntroStage.camera(anchor, tick, compact, grip, eyes);
                Vec3 cameraAt = shot.view().position();
                for (int i = 0; i <= 4; i++) {
                    Vec3 at = cameraAt.lerp(anchor.position().add(0, 2, 0), i / 4.0);
                    if (!level.hasChunkAt(BlockPos.containing(at))) return false;
                }
            }
            Vec3 rift = anchor.stagePoint(AgaitolosIntroStage.rift(grip, compact));
            Vec3 hand = anchor.stagePoint(grip);
            double radius = 12 * anchor.spacing();
            for (double dx : new double[] {-radius, radius}) {
                for (double dz : new double[] {-radius, radius}) {
                    if (!level.hasChunkAt(BlockPos.containing(rift.add(dx, 0, dz)))
                            || !level.hasChunkAt(BlockPos.containing(hand.add(dx, 0, dz)))) return false;
                }
            }
            Set<BlockPos> terrain = new LinkedHashSet<>();
            // The seat, visible stair faces, and rift background must have meshes even when behind the player's view.
            for (Vec3 point : List.of(new Vec3(0, 4, -19), new Vec3(0, 10, -21), new Vec3(0, 1, -12),
                    new Vec3(-10, -1, 3), new Vec3(10, -1, 3), new Vec3(0, -2, compact ? 20 : 31))) {
                terrain.add(sectionOrigin(anchor.stagePoint(point)));
            }
            terrain.add(sectionOrigin(rift.add(0, -2, -4)));
            terrain.add(sectionOrigin(anchor.stagePoint(eyes)));
            return terrainCompiled(terrain);
        }

        private BlockPos sectionOrigin(Vec3 point) {
            BlockPos block = BlockPos.containing(point);
            return new BlockPos(block.getX() & ~15, block.getY() & ~15, block.getZ() & ~15);
        }

        private boolean terrainCompiled(Set<BlockPos> terrain) {
            var renderer = Minecraft.getInstance().levelRenderer;
            var area = ((CinematicLevelRendererAccess) renderer).forbiddenHex$viewArea();
            var dispatcher = renderer.getChunkRenderDispatcher();
            boolean compiled = true;
            for (BlockPos origin : terrain) {
                if (!level.hasChunkAt(origin)) {
                    compiled = false;
                    continue;
                }
                boolean compiledSection = false;
                try {
                    compiledSection = renderer.isChunkCompiled(origin);
                } catch (NullPointerException ignored) {
                    // Vanilla LevelRenderer.isChunkCompiled dereferences viewArea without a null check.
                }
                if (compiledSection) continue;
                compiled = false;
                if (area == null || dispatcher == null || warmupRegions == null) {
                    if (warmingSections.add(origin)) {
                        renderer.setSectionDirty(origin.getX() >> 4, origin.getY() >> 4, origin.getZ() >> 4);
                    }
                    continue;
                }
                var section = ((CinematicViewAreaAccess) area).forbiddenHex$renderChunkAt(origin);
                if (section == null || !origin.equals(section.getOrigin())) continue;
                if (section.hasAllNeighbors() && warmingSections.add(origin)) {
                    section.rebuildChunkAsync(dispatcher, warmupRegions);
                }
            }
            return compiled;
        }

        Frame frame(float partialTick) {
            double tick = ending ? endClipTick : Math.min(start.durationTicks(), clock.sample(paused ? 0 : partialTick));
            double blend = ending ? Math.min(1, (endTicks + partialTick) / Math.max(1, definition.blendOutTicks())) : 0;
            return new Frame(start, definition, tick, ending, blend, preview, ready, closeCourt);
        }

        CinematicStageCamera.Sample lensSample(Frame frame) {
            if (frame.clipTick() != sampledClipTick) {
                sample = camera.sample(frame);
                sampledClipTick = frame.clipTick();
            }
            return sample;
        }
    }

    /** A resource snapshot and its clip time. Negative ticks are reserved for lead-in. */
    public record Frame(CinematicStartS2C start, CinematicDefinition.Presentation definition,
                        double clipTick, boolean ending, double blendOutProgress, boolean preview, boolean ready, boolean closeCourt) {}

    public interface PresentationCallbacks {
        default void onStart(Frame frame) {}
        default void renderOverlay(GuiGraphics graphics, Frame frame) {}
        default void onEnd(CinematicEndS2C packet) {}
        default void onClear() {}
        default float rollOffset(Frame frame) { return 0; }
    }
}
