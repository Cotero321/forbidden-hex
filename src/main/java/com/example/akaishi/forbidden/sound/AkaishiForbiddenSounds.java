package com.example.akaishi.forbidden.sound;

import com.example.akaishi.AkaishiMod;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/**
 * 禁忌模块·音效注册（P3c 随 BOSS 阿盖托洛丝、P3d 随生命融合 / 母神祭坛 / 不可名状从本体 {@code ModSounds} 迁入）。
 *
 * <p>事件使用现有 {@code forbidden_hex:} 命名空间，资源映射位于
 * {@code assets/forbidden_hex/sounds.json}；注册、映射与本地音频需要分别核验。
 */
public final class AkaishiForbiddenSounds {

    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_ASHEN_MEADOW_LOOP = reg("nether.ambient.ashen_meadow.loop");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_ASHEN_MEADOW_ADDITIONS = reg("nether.ambient.ashen_meadow.additions");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_ASHEN_MEADOW_MOOD = reg("nether.ambient.ashen_meadow.mood");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_DUSKROOT_WOODLAND_LOOP = reg("nether.ambient.duskroot_woodland.loop");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_DUSKROOT_WOODLAND_ADDITIONS = reg("nether.ambient.duskroot_woodland.additions");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_DUSKROOT_WOODLAND_MOOD = reg("nether.ambient.duskroot_woodland.mood");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_CINDER_HILLS_LOOP = reg("nether.ambient.cinder_hills.loop");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_CINDER_HILLS_ADDITIONS = reg("nether.ambient.cinder_hills.additions");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_CINDER_HILLS_MOOD = reg("nether.ambient.cinder_hills.mood");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_OBSIDIAN_TABLES_LOOP = reg("nether.ambient.obsidian_tables.loop");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_OBSIDIAN_TABLES_ADDITIONS = reg("nether.ambient.obsidian_tables.additions");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_OBSIDIAN_TABLES_MOOD = reg("nether.ambient.obsidian_tables.mood");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_SOULLIGHT_HOLLOWS_LOOP = reg("nether.ambient.soullight_hollows.loop");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_SOULLIGHT_HOLLOWS_ADDITIONS = reg("nether.ambient.soullight_hollows.additions");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_SOULLIGHT_HOLLOWS_MOOD = reg("nether.ambient.soullight_hollows.mood");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_SULFUR_RIFTS_LOOP = reg("nether.ambient.sulfur_rifts.loop");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_SULFUR_RIFTS_ADDITIONS = reg("nether.ambient.sulfur_rifts.additions");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_SULFUR_RIFTS_MOOD = reg("nether.ambient.sulfur_rifts.mood");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_ASH_CAVERNS_LOOP = reg("nether.ambient.ash_caverns.loop");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_ASH_CAVERNS_ADDITIONS = reg("nether.ambient.ash_caverns.additions");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_ASH_CAVERNS_MOOD = reg("nether.ambient.ash_caverns.mood");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_ROOTBOUND_CAVES_LOOP = reg("nether.ambient.rootbound_caves.loop");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_ROOTBOUND_CAVES_ADDITIONS = reg("nether.ambient.rootbound_caves.additions");
    public static final RegistrySupplier<SoundEvent> NETHER_AMBIENT_ROOTBOUND_CAVES_MOOD = reg("nether.ambient.rootbound_caves.mood");

    /**
     * 阿盖托洛丝战斗音乐（53s 无缝循环素材）。
     * <p>与机器 {@code *_hum} 不同，本条不由服务端播放：位置音效且需"BOSS 一死立刻停"，
     * 只有客户端循环 SoundInstance 能做到，实际消费方是 forge 客户端
     * {@code AgaitolosMusicHandler} / {@code AgaitolosThemeSound}。
     * <p>音效资源（{@code sounds/agaitolos_theme.ogg} 与 {@code sounds.json} 条目）随本类迁入本模块资源目录，
     * 但命名空间目录仍为 {@code assets/forbidden_hex/}（见类注释）。
     */
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_THEME = reg("agaitolos_theme");

    /*
     * 阿盖托洛丝「幽冥王冠」七曲战斗套曲（2026-11-23 用户采用，48 kHz 立体声 Vorbis）。
     * 由客户端 AgaitolosMusicHandler 按出场 / 阶段 / 阵亡切换；三个阶段曲为首尾无缝循环，
     * 出场、两次转阶段与胜利收束为一次性乐句。旧 AGAITOLOS_THEME 保留注册，不再由音乐管理器播放。
     */
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_MUSIC_ENTRANCE = reg("agaitolos.music.entrance");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_MUSIC_PHASE_ONE = reg("agaitolos.music.phase_one");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_MUSIC_TRANSITION_ONE = reg("agaitolos.music.transition_one");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_MUSIC_PHASE_TWO = reg("agaitolos.music.phase_two");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_MUSIC_TRANSITION_TWO = reg("agaitolos.music.transition_two");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_MUSIC_PHASE_THREE = reg("agaitolos.music.phase_three");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_MUSIC_VICTORY = reg("agaitolos.music.victory");

    /**
     * 生命融合砧运转音（P3d 随生命融合自本体 {@code ModSounds} 迁入）。
     * <p>保留注册与短音素材；当前无播放调用，不因此恢复旧机器玩法。
     */
    public static final RegistrySupplier<SoundEvent> LIFE_FUSION_ANVIL_HUM = reg("life_fusion_anvil_hum");

    /**
     * 母神祭坛成型后未工作的氛围音：虚空的心跳声（5s 无缝循环，P3d 随祭坛自本体 {@code ModSounds} 迁入）。
     * <p>客户端按祭坛独立持有循环句柄，切档或离场时停止，服务端仅同步表现档位。
     */
    public static final RegistrySupplier<SoundEvent> VOID_HEARTBEAT = reg("void_heartbeat");

    /** 母神祭坛仪式进行中的氛围音：虚空呓语声（8s 无缝循环） */
    public static final RegistrySupplier<SoundEvent> VOID_WHISPER = reg("void_whisper");

    /** 「不可名状」的一次性低语，约0.68秒、三个随机变体；与8秒循环氛围素材分开。 */
    public static final RegistrySupplier<SoundEvent> UNNAMEABLE_WHISPER = reg("unnameable_whisper");

    private static final java.util.Map<String, RegistrySupplier<SoundEvent>> SPELL_SOUNDS = registerSpellSounds();

    private static java.util.Map<String, RegistrySupplier<SoundEvent>> registerSpellSounds() {
        var sounds = new java.util.LinkedHashMap<String, RegistrySupplier<SoundEvent>>();
        for (String id : SpellSoundCatalog.events()) sounds.put(id, reg(id));
        // 词魔法音效（spell.word.*，2026-11-25 用户试听通过）与旧合成目录同表，便于共用客户端播放预算。
        for (String id : WordSoundCatalog.events()) {
            if (sounds.putIfAbsent(id, reg(id)) != null) throw new IllegalStateException("Duplicate spell sound " + id);
        }
        return java.util.Collections.unmodifiableMap(sounds);
    }

    public static SoundEvent spell(String id) {
        var supplier = SPELL_SOUNDS.get(id);
        if (supplier == null) throw new IllegalArgumentException("Unknown spell sound: " + id);
        return supplier.get();
    }

    private AkaishiForbiddenSounds() {
    }

    /** 强制类加载：确保 SoundEvent 在注册事件前完成注册（由 {@code AkaishiForbiddenMod.init} 调用） */
    public static void touch() {
    }

    private static RegistrySupplier<SoundEvent> reg(String name) {
        Registrar<SoundEvent> registrar = RegistrarManager.get(AkaishiMod.MOD_ID).get(Registries.SOUND_EVENT);
        ResourceLocation id = new ResourceLocation(AkaishiMod.MOD_ID, name);
        return registrar.register(id, () -> SoundEvent.createVariableRangeEvent(id));
    }
}
