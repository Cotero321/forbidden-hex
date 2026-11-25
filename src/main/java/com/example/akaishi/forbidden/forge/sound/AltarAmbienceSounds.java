package com.example.akaishi.forbidden.forge.sound;

import com.example.akaishi.forbidden.block.AkaishiMotherAltarBlock;
import com.example.akaishi.forbidden.block.entity.AkaishiMotherAltarBlockEntity;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraftforge.client.event.sound.SoundEngineLoadEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;

/** Client-only ownership: one stoppable positional loop per loaded primary altar. */
public final class AltarAmbienceSounds {
    public static final AltarAmbienceSounds INSTANCE = new AltarAmbienceSounds();
    private final Map<BlockPos, AltarLoop> active = new HashMap<>();
    private ClientLevel world;

    private AltarAmbienceSounds() { }

    public void refresh(AkaishiMotherAltarBlockEntity altar) {
        Minecraft minecraft = Minecraft.getInstance();
        if (world != minecraft.level) clear();
        world = minecraft.level;
        int mode = desiredMode(altar);
        BlockPos pos = altar.getBlockPos();
        AltarLoop existing = active.get(pos);
        if (existing != null && (existing.altar != altar || existing.mode != mode || existing.isStopped())) {
            existing.halt();
            minecraft.getSoundManager().stop(existing);
            active.remove(pos);
            existing = null;
        }
        if (mode != 0 && existing == null) {
            AltarLoop sound = new AltarLoop(altar, mode);
            active.put(pos.immutable(), sound);
            minecraft.getSoundManager().play(sound);
        }
    }

    private static int desiredMode(AkaishiMotherAltarBlockEntity altar) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || !minecraft.player.isAlive()
                || altar.isRemoved() || altar.getLevel() != minecraft.level
                || !minecraft.level.hasChunkAt(altar.getBlockPos())
                || minecraft.level.getBlockEntity(altar.getBlockPos()) != altar
                || minecraft.options.getSoundSourceVolume(SoundSource.MASTER) <= 0f
                || minecraft.options.getSoundSourceVolume(SoundSource.BLOCKS) <= 0f
                || minecraft.player.distanceToSqr(altar.getBlockPos().getX() + .5d,
                    altar.getBlockPos().getY() + .5d, altar.getBlockPos().getZ() + .5d) > 24d * 24d) return 0;
        var state = altar.getBlockState();
        if (!(state.getBlock() instanceof AkaishiMotherAltarBlock)
                || !state.getValue(AkaishiMotherAltarBlock.FORMED)
                || state.getValue(AkaishiMotherAltarBlock.CORNER) != 0) return 0;
        return altar.clientAmbienceMode();
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (Minecraft.getInstance().level != world) { clear(); return; }
        active.values().removeIf(sound -> {
            if (desiredMode(sound.altar) == sound.mode && !sound.isStopped()) return false;
            sound.halt();
            Minecraft.getInstance().getSoundManager().stop(sound);
            return true;
        });
    }

    /** Sound reload is a MOD-bus event; runtime tick stays on the Forge bus. */
    @net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = "forbidden_hex",
            value = net.minecraftforge.api.distmarker.Dist.CLIENT,
            bus = net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.MOD)
    public static final class ReloadListener {
        private ReloadListener() { }

        @SubscribeEvent
        public static void soundEngineReloaded(SoundEngineLoadEvent event) {
            Minecraft.getInstance().execute(INSTANCE::clear);
        }
    }

    private void clear() {
        for (AltarLoop sound : active.values()) {
            sound.halt();
            Minecraft.getInstance().getSoundManager().stop(sound);
        }
        active.clear();
        world = null;
    }

    private static final class AltarLoop extends AbstractTickableSoundInstance {
        private final AkaishiMotherAltarBlockEntity altar;
        private final int mode;
        private int age;

        private AltarLoop(AkaishiMotherAltarBlockEntity altar, int mode) {
            super((mode == 2 ? AkaishiForbiddenSounds.VOID_WHISPER : AkaishiForbiddenSounds.VOID_HEARTBEAT).get(),
                    SoundSource.BLOCKS, RandomSource.create(altar.getBlockPos().asLong()));
            this.altar = altar;
            this.mode = mode;
            looping = true;
            attenuation = Attenuation.LINEAR;
            volume = .01f;
            pitch = 1f;
            x = altar.getBlockPos().getX() + .5d;
            y = altar.getBlockPos().getY() + .5d;
            z = altar.getBlockPos().getZ() + .5d;
        }

        @Override
        public boolean canStartSilent() { return true; }

        @Override
        public void tick() {
            if (desiredMode(altar) != mode) { halt(); return; }
            volume = .4f * Math.min(1f, ++age / 6f);
        }

        private void halt() { volume = 0f; stop(); }
    }
}
