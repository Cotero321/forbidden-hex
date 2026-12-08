package com.example.akaishi.forbidden.forge.magic.sound;

import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellAudio;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.AncientSpellSoundCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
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

/** Shared client-thread playback and budget for the adopted word and ancient Foley cues. */
public final class SpellSoundHandler {
    public static final SpellSoundHandler INSTANCE = new SpellSoundHandler();
    private record Voice(SoundInstance sound, long expires) { }
    private record RetiringWord(WordSpellLoopSound sound, long expires) { }
    private final List<Voice> voices = new ArrayList<>();
    private final Map<Integer, AncientSpellLoopSound> ancientLoops = new HashMap<>();
    private final Map<Integer, Long> ancientDeadlines = new HashMap<>();
    private final Map<UUID, WordSpellLoopSound> wordLoops = new HashMap<>();
    private final Map<UUID, Long> wordDeadlines = new HashMap<>();
    private final List<RetiringWord> retiringWords = new ArrayList<>();
    private ClientLevel world;
    private long budgetTick = Long.MIN_VALUE;
    private int perTick;

    private SpellSoundHandler() { }

    public void register() {
        AncientSpellAudio.registerClient(event -> {
            syncWorld(Minecraft.getInstance().level);
            if (world != null && world.dimension().location().equals(event.dimension()))
                playAncientCue(event.cue(), event.position());
        });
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
        for (Voice voice : voices) manager.stop(voice.sound());
        ancientLoops.clear();
        ancientDeadlines.clear();
        wordLoops.clear();
        wordDeadlines.clear();
        retiringWords.clear();
        voices.clear();
        budgetTick = Long.MIN_VALUE;
        perTick = 0;
    }

    void playWord(String name, Vec3 position, float volume) {
        syncWorld(Minecraft.getInstance().level);
        if (!valid(position) || world == null || !enabled() || !near(position)) return;
        long now = world.getGameTime();
        if (budgetTick != now) { budgetTick = now; perTick = 0; }
        if (perTick >= 10 || totalVoices() >= ForbiddenVisualConfig.SPELL_SOUND_VOICES.get()) return;
        perTick++;
        var sound = new SimpleSoundInstance(AkaishiForbiddenSounds.spell(name), SoundSource.PLAYERS,
                volume * ForbiddenVisualConfig.SPELL_SOUND_VOLUME.get().floatValue(), 1f,
                RandomSource.create(world.random.nextLong()), position.x, position.y, position.z);
        voices.add(new Voice(sound, now + 35L));
        Minecraft.getInstance().getSoundManager().play(sound);
    }

    void playAncientCue(String cue, Vec3 position) {
        playWord(AncientSpellSoundCatalog.eventId(cue), position, 0.34f);
    }

    void startWordLoop(UUID session, String cue, Vec3 position) {
        syncWorld(Minecraft.getInstance().level);
        if (world == null || !valid(position) || !enabled() || !near(position)) return;
        WordSpellLoopSound loop = wordLoops.get(session);
        if (loop != null && (loop.isStopped() || !loop.cue().equals(cue))) {
            stopWordLoop(session);
            loop = null;
        }
        if (loop == null) {
            if (totalVoices() >= ForbiddenVisualConfig.SPELL_SOUND_VOICES.get()) return;
            loop = new WordSpellLoopSound(world, cue, session, position);
            wordLoops.put(session, loop);
            Minecraft.getInstance().getSoundManager().play(loop);
        } else {
            loop.refresh(position);
            resumeAfterReload(loop);
        }
        wordDeadlines.put(session, world.getGameTime() + WordSpellLoopSound.REFRESH_TIMEOUT + WordSpellLoopSound.FADE_TICKS + 2L);
    }

    void stopWordLoop(UUID session) {
        WordSpellLoopSound loop = wordLoops.remove(session);
        wordDeadlines.remove(session);
        if (loop == null) return;
        if (loop.isStopped()) Minecraft.getInstance().getSoundManager().stop(loop);
        else {
            loop.fade();
            retiringWords.add(new RetiringWord(loop, world.getGameTime() + WordSpellLoopSound.FADE_TICKS + 2L));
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
        Entity listener = Minecraft.getInstance().getCameraEntity();
        return listener != null && listener.position().distanceToSqr(position) <= 28d * 28d;
    }

    private static boolean enabled() {
        return ForbiddenVisualConfig.SPELL_SOUNDS.get() && ForbiddenVisualConfig.SPELL_SOUND_VOLUME.get() > 0d;
    }

    @SubscribeEvent
    public void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); world = null; }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        syncWorld(Minecraft.getInstance().level);
        if (world == null || Minecraft.getInstance().isPaused()) return;
        if (!enabled()) { clear(); return; }
        long now = world.getGameTime();
        voices.removeIf(voice -> {
            if (now < voice.expires()) return false;
            Minecraft.getInstance().getSoundManager().stop(voice.sound());
            return true;
        });
        ancientLoops.entrySet().removeIf(entry -> {
            var loop = entry.getValue();
            if (!loop.isStopped() && now < ancientDeadlines.getOrDefault(entry.getKey(), now)) return false;
            loop.halt();
            Minecraft.getInstance().getSoundManager().stop(loop);
            ancientDeadlines.remove(entry.getKey());
            return true;
        });
        wordLoops.entrySet().removeIf(entry -> {
            var loop = entry.getValue();
            if (!loop.isStopped() && now < wordDeadlines.getOrDefault(entry.getKey(), now)) return false;
            loop.halt();
            Minecraft.getInstance().getSoundManager().stop(loop);
            wordDeadlines.remove(entry.getKey());
            return true;
        });
        retiringWords.removeIf(tail -> {
            if (!tail.sound().isStopped() && now < tail.expires()) return false;
            tail.sound().halt();
            Minecraft.getInstance().getSoundManager().stop(tail.sound());
            return true;
        });
    }

    public int totalVoices() {
        return voices.size() + ancientLoops.size() + wordLoops.size() + retiringWords.size();
    }
}
