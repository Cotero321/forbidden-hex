package com.example.akaishi.forbidden.forge.magic.sound;

import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellAudio;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.composer.AncientSpellAudioComposer;
import com.example.akaishi.forbidden.sound.composer.ModSoundRouter;
import com.example.akaishi.forbidden.sound.composer.SoundBudgetPlanner;
import com.example.akaishi.forbidden.sound.composer.SoundCuePlan;
import com.example.akaishi.forbidden.sound.composer.SoundLayer;
import com.example.akaishi.forbidden.sound.composer.SoundPriority;
import com.example.akaishi.forbidden.sound.composer.SpatialAcoustics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Shared client-thread playback, layered scheduling, coalescing and priority voice budget for spell Foley cues. */
public final class SpellSoundHandler {
    public static final SpellSoundHandler INSTANCE = new SpellSoundHandler();
    private record RetiringWord(WordSpellLoopSound sound, long expires) { }
    private final SoundBudgetPlanner<SoundInstance> planner = new SoundBudgetPlanner<>();
    private final Map<Integer, AncientSpellLoopSound> ancientLoops = new HashMap<>();
    private final Map<Integer, Long> ancientDeadlines = new HashMap<>();
    private final Map<UUID, WordSpellLoopSound> wordLoops = new HashMap<>();
    private final Map<UUID, Long> wordDeadlines = new HashMap<>();
    private final List<RetiringWord> retiringWords = new ArrayList<>();
    private ClientLevel world;
    private SpatialAcoustics.Profile acoustics = SpatialAcoustics.Profile.OPEN_DEFAULT;
    private long lastAcousticProbeTick = Long.MIN_VALUE;

    private SpellSoundHandler() { }

    public void register() {
        AncientSpellAudio.registerClient(event -> {
            syncWorld(Minecraft.getInstance().level);
            if (world != null && world.dimension().location().equals(event.dimension()))
                playAncientCue(event.cue(), event.position());
        });
        ModSoundRouter.registerClient(this::playPlan);
    }

    private void syncWorld(ClientLevel level) {
        if (world == level) return;
        clear();
        world = level;
    }

    public void clear() {
        var manager = Minecraft.getInstance().getSoundManager();
        for (AncientSpellLoopSound loop : ancientLoops.values()) { loop.halt(); manager.stop(loop); }
        for (WordSpellLoopSound loop : wordLoops.values()) { loop.halt(); manager.stop(loop); }
        for (RetiringWord tail : retiringWords) { tail.sound().halt(); manager.stop(tail.sound()); }
        planner.clear(manager::stop);
        ancientLoops.clear();
        ancientDeadlines.clear();
        wordLoops.clear();
        wordDeadlines.clear();
        retiringWords.clear();
        acoustics = SpatialAcoustics.Profile.OPEN_DEFAULT;
        lastAcousticProbeTick = Long.MIN_VALUE;
    }

    /** 提交一份多层音效编排计划（支持任意已注册 SoundEvent、错峰延迟、同源防抖与优先级声部抢占）。 */
    public void playPlan(SoundCuePlan plan) {
        if (plan == null || plan.isEmpty()) return;
        syncWorld(Minecraft.getInstance().level);
        if (world == null) return;
        var manager = Minecraft.getInstance().getSoundManager();
        planner.submit(plan, world.getGameTime(), listenerPosition(),
                ForbiddenVisualConfig.SPELL_SOUND_VOICES.get(), loopVoiceCount(),
                this::launchLayer, manager::stop);
    }

    private SoundInstance launchLayer(SoundLayer layer, long now) {
        if (world == null) return null;
        if (layer.respectSpellVolume() && !enabled()) return null;
        if (!layer.isRelativeUi() && (!valid(layer.position()) || !within(layer.position(), layer.maxDistance()))) {
            return null;
        }
        SoundEvent soundEvent = BuiltInRegistries.SOUND_EVENT.get(layer.soundId());
        if (soundEvent == null) return null;
        float pitchRand = (world.random.nextFloat() * 2f) - 1f;
        float volRand = (world.random.nextFloat() * 2f) - 1f;
        float volume = layer.resolveVolume(volRand);
        if (layer.respectSpellVolume()) {
            volume *= ForbiddenVisualConfig.SPELL_SOUND_VOLUME.get().floatValue();
        }
        if (volume <= 0.001f) return null;
        float pitch = layer.resolvePitch(pitchRand);
        SoundInstance sound = layer.isRelativeUi()
                ? SimpleSoundInstance.forUI(soundEvent, pitch, volume)
                : new SimpleSoundInstance(soundEvent, layer.source(), volume, pitch,
                        RandomSource.create(world.random.nextLong()),
                        layer.position().x, layer.position().y, layer.position().z);
        Minecraft.getInstance().getSoundManager().play(sound);
        return sound;
    }

    void playWord(String name, Vec3 position, float volume) {
        if (!valid(position)) return;
        playPlan(SoundCuePlan.of(SoundLayer.simple(name, position, volume, 1f, SoundPriority.NORMAL)));
    }

    void playAncientCue(String cue, Vec3 position) {
        if (!valid(position)) return;
        playPlan(AncientSpellAudioComposer.compose(cue, position));
    }

    void startWordLoop(UUID session, String cue, Vec3 position) {
        startWordLoop(session, cue, position, 1f, 1f, 0, 1f, SoundLayer.DEFAULT_MAX_DISTANCE);
    }

    void startWordLoop(UUID session, String cue, Vec3 position, float pitch, float volumeScale) {
        startWordLoop(session, cue, position, pitch, pitch, 0, volumeScale, SoundLayer.DEFAULT_MAX_DISTANCE);
    }

    void startWordLoop(UUID session, String cue, Vec3 position, float pitch, float targetPitch, int rampTicks,
                       float volumeScale, float maxDistance) {
        syncWorld(Minecraft.getInstance().level);
        if (world == null || !valid(position) || !enabled() || !within(position, maxDistance)) return;
        WordSpellLoopSound loop = wordLoops.get(session);
        if (loop != null && (loop.isStopped() || !loop.cue().equals(cue))) {
            stopWordLoop(session);
            loop = null;
        }
        if (loop == null) {
            if (totalVoices() >= ForbiddenVisualConfig.SPELL_SOUND_VOICES.get()) return;
            loop = new WordSpellLoopSound(world, cue, session, position, pitch, targetPitch, rampTicks, volumeScale, maxDistance);
            wordLoops.put(session, loop);
            Minecraft.getInstance().getSoundManager().play(loop);
        } else {
            loop.refresh(position, pitch, targetPitch, rampTicks, volumeScale, maxDistance);
            resumeAfterReload(loop);
        }
        wordDeadlines.put(session, world.getGameTime() + loop.refreshTimeoutTicks() + loop.fadeOutTicks() + 2L);
    }

    void stopWordLoop(UUID session) {
        WordSpellLoopSound loop = wordLoops.remove(session);
        wordDeadlines.remove(session);
        if (loop == null) return;
        if (loop.isStopped()) Minecraft.getInstance().getSoundManager().stop(loop);
        else {
            loop.fade();
            retiringWords.add(new RetiringWord(loop, world.getGameTime() + loop.fadeOutTicks() + 2L));
        }
    }

    void startAncientLoop(int instance, String cue, Vec3 position) {
        syncWorld(Minecraft.getInstance().level);
        if (world == null || !valid(position) || !enabled() || !near(position)) return;
        AncientSpellLoopSound loop = ancientLoops.get(instance);
        if (loop != null && loop.isStopped()) {
            ancientLoops.remove(instance);
            ancientDeadlines.remove(instance);
            loop = null;
        }
        if (loop == null) {
            if (totalVoices() >= ForbiddenVisualConfig.SPELL_SOUND_VOICES.get()) return;
            loop = new AncientSpellLoopSound(world, cue, instance, position);
            ancientLoops.put(instance, loop);
            Minecraft.getInstance().getSoundManager().play(loop);
        } else {
            loop.refresh(position);
            resumeAfterReload(loop);
        }
        ancientDeadlines.put(instance, world.getGameTime() + AncientSpellLoopSound.REFRESH_TIMEOUT + AncientSpellLoopSound.FADE_TICKS + 2L);
    }

    void stopAncientLoop(int instance) {
        AncientSpellLoopSound loop = ancientLoops.get(instance);
        if (loop != null) {
            loop.fade();
            ancientDeadlines.put(instance, world.getGameTime() + AncientSpellLoopSound.FADE_TICKS + 2L);
        }
    }

    boolean hasAncientLoop(int instance) {
        AncientSpellLoopSound loop = ancientLoops.get(instance);
        return loop != null && !loop.isStopped();
    }

    private static void resumeAfterReload(SoundInstance loop) {
        var manager = Minecraft.getInstance().getSoundManager();
        if (!manager.isActive(loop)) { manager.stop(loop); manager.play(loop); }
    }

    private static boolean valid(Vec3 position) {
        return position != null && Double.isFinite(position.x) && Double.isFinite(position.y) && Double.isFinite(position.z);
    }

    private boolean near(Vec3 position) {
        return within(position, 28d);
    }

    private boolean within(Vec3 position, double maxDistance) {
        Vec3 listener = listenerPosition();
        return listener != null && listener.distanceToSqr(position) <= maxDistance * maxDistance;
    }

    private static Vec3 listenerPosition() {
        Entity listener = Minecraft.getInstance().getCameraEntity();
        return listener == null ? null : listener.position();
    }

    private static boolean enabled() {
        return ForbiddenVisualConfig.SPELL_SOUNDS.get() && ForbiddenVisualConfig.SPELL_SOUND_VOLUME.get() > 0d;
    }

    public static void clearClientState() { INSTANCE.clear(); INSTANCE.world = null; }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        syncWorld(Minecraft.getInstance().level);
        if (world == null || Minecraft.getInstance().isPaused()) return;
        long now = world.getGameTime();
        var manager = Minecraft.getInstance().getSoundManager();
        if (!enabled()) {
            for (AncientSpellLoopSound loop : ancientLoops.values()) { loop.halt(); manager.stop(loop); }
            for (WordSpellLoopSound loop : wordLoops.values()) { loop.halt(); manager.stop(loop); }
            for (RetiringWord tail : retiringWords) { tail.sound().halt(); manager.stop(tail.sound()); }
            ancientLoops.clear();
            ancientDeadlines.clear();
            wordLoops.clear();
            wordDeadlines.clear();
            retiringWords.clear();
        }
        ancientLoops.entrySet().removeIf(entry -> {
            var loop = entry.getValue();
            if (!loop.isStopped() && now < ancientDeadlines.getOrDefault(entry.getKey(), now)) return false;
            loop.halt();
            manager.stop(loop);
            ancientDeadlines.remove(entry.getKey());
            return true;
        });
        wordLoops.entrySet().removeIf(entry -> {
            var loop = entry.getValue();
            if (!loop.isStopped() && now < wordDeadlines.getOrDefault(entry.getKey(), now)) return false;
            loop.halt();
            manager.stop(loop);
            wordDeadlines.remove(entry.getKey());
            return true;
        });
        retiringWords.removeIf(tail -> {
            if (!tail.sound().isStopped() && now < tail.expires()) return false;
            tail.sound().halt();
            manager.stop(tail.sound());
            return true;
        });
        if (lastAcousticProbeTick == Long.MIN_VALUE || now < lastAcousticProbeTick || now - lastAcousticProbeTick >= 10L) {
            lastAcousticProbeTick = now;
            Entity listener = Minecraft.getInstance().getCameraEntity();
            acoustics = listener == null
                    ? SpatialAcoustics.Profile.OPEN_DEFAULT
                    : SpatialAcoustics.probe(world, listener.getEyePosition());
            planner.setAcousticProfile(acoustics);
        }
        planner.tick(now, listenerPosition(), ForbiddenVisualConfig.SPELL_SOUND_VOICES.get(),
                loopVoiceCount(), this::launchLayer, manager::stop);
    }

    private int loopVoiceCount() {
        return ancientLoops.size() + wordLoops.size() + retiringWords.size();
    }

    public int totalVoices() {
        return planner.activeVoiceCount() + loopVoiceCount();
    }

    public float ambientDuckGain() {
        return world == null ? 1.0f : planner.ambientDuckGain(world.getGameTime());
    }

    public SpatialAcoustics.Profile acousticProfile() {
        return acoustics;
    }

    public String diagnostics() {
        return "voices=" + totalVoices() + "/" + ForbiddenVisualConfig.SPELL_SOUND_VOICES.get()
                + " (active=" + planner.activeVoiceCount() + ", loops=" + loopVoiceCount()
                + ", pending=" + planner.pendingLayerCount() + ")"
                + " played=" + planner.totalPlayed()
                + " coalesced=" + planner.totalCoalesced()
                + " crowdAtten=" + planner.totalCrowdAttenuated()
                + " ducked=" + planner.totalDucked()
                + " tails=" + planner.totalAcousticTails()
                + " preempted=" + planner.totalPreempted()
                + " dropped=" + planner.totalDropped()
                + " acoustics=" + acoustics.summary();
    }
}
