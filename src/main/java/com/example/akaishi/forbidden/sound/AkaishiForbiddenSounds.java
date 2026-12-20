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

    public static final RegistrySupplier<SoundEvent> NETHER_MUSIC_ASHEN_MEADOW = reg("nether.music.ashen_meadow");
    /** 上层四群系家族共用轮播（用户 2026-12-01 提供并授权的曲目）。 */
    public static final RegistrySupplier<SoundEvent> NETHER_MUSIC_UPPER = reg("nether.music.upper");
    /** 下层三群系家族共用轮播（用户 2026-12-01 提供并授权的曲目）。 */
    public static final RegistrySupplier<SoundEvent> NETHER_MUSIC_LOWER = reg("nether.music.lower");
    /** 宫城专用曲（用户 2026-12-01 指定《高岭之花v1》）。 */
    public static final RegistrySupplier<SoundEvent> NETHER_MUSIC_PALACE = reg("nether.music.palace");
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

    public static final RegistrySupplier<SoundEvent> RITUAL_STAGE_CHARGE = reg("ritual.stage_charge");
    public static final RegistrySupplier<SoundEvent> RITUAL_STAGE_SURGE = reg("ritual.stage_surge");
    public static final RegistrySupplier<SoundEvent> RITUAL_BACKLASH = reg("ritual.backlash");
    public static final RegistrySupplier<SoundEvent> EQUIPMENT_WITCH_OVEN_FINISH = reg("equipment.witch_oven_finish");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_ORB_IMPACT = reg("chimera.sfx.orb_impact");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_SHIFT_ARRIVE = reg("agaitolos.sfx.shift_arrive");

    public static final RegistrySupplier<SoundEvent> EQUIPMENT_MANUAL_CRUSHER_WORK = reg("equipment.manual_crusher_work");
    public static final RegistrySupplier<SoundEvent> EQUIPMENT_SOURCE_CRUSHER_WORK = reg("equipment.source_crusher_work");
    public static final RegistrySupplier<SoundEvent> EQUIPMENT_CRUSHER_FINISH = reg("equipment.crusher_finish");
    public static final RegistrySupplier<SoundEvent> EQUIPMENT_DISTILLER_START = reg("equipment.distiller_start");
    public static final RegistrySupplier<SoundEvent> EQUIPMENT_DISTILLER_FINISH = reg("equipment.distiller_finish");
    public static final RegistrySupplier<SoundEvent> EQUIPMENT_SOURCE_DISTILLER_START = reg("equipment.source_distiller_start");
    public static final RegistrySupplier<SoundEvent> EQUIPMENT_SOURCE_DISTILLER_FINISH = reg("equipment.source_distiller_finish");
    public static final RegistrySupplier<SoundEvent> EQUIPMENT_BIOMASS_CONVERTER_START = reg("equipment.biomass_converter_start");
    public static final RegistrySupplier<SoundEvent> EQUIPMENT_BIOMASS_CONVERTER_FINISH = reg("equipment.biomass_converter_finish");
    public static final RegistrySupplier<SoundEvent> EQUIPMENT_ACTIVATION_INFUSER_START = reg("equipment.activation_infuser_start");
    public static final RegistrySupplier<SoundEvent> EQUIPMENT_ACTIVATION_INFUSER_FINISH = reg("equipment.activation_infuser_finish");
    public static final RegistrySupplier<SoundEvent> EQUIPMENT_SOURCE_FURNACE_START = reg("equipment.source_furnace_start");
    public static final RegistrySupplier<SoundEvent> EQUIPMENT_SOURCE_FURNACE_FINISH = reg("equipment.source_furnace_finish");

    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_BIRD_PECK = reg("chimera.sfx.bird_peck");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_BIRD_SONIC = reg("chimera.sfx.bird_sonic");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_BIRD_WARN = reg("chimera.sfx.bird_warn");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_BODY_LAND = reg("chimera.sfx.body_land");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_COLLAPSE = reg("chimera.sfx.collapse");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_DRAGON_BEAM = reg("chimera.sfx.dragon_beam");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_DRAGON_BREATH = reg("chimera.sfx.dragon_breath");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_DRAGON_WARN = reg("chimera.sfx.dragon_warn");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_EMERGE = reg("chimera.sfx.emerge");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_HEAD_DISABLED = reg("chimera.sfx.head_disabled");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_ORB_REFLECT = reg("chimera.sfx.orb_reflect");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_TAIL_IMPACT = reg("chimera.sfx.tail_impact");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_WING_TAKEOFF = reg("chimera.sfx.wing_takeoff");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_WOLF_BITE = reg("chimera.sfx.wolf_bite");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_WOLF_CLAW = reg("chimera.sfx.wolf_claw");
    public static final RegistrySupplier<SoundEvent> CHIMERA_SFX_WOLF_WARN = reg("chimera.sfx.wolf_warn");

    public static final RegistrySupplier<SoundEvent> CHIMERA_MUSIC_BATTLE = reg("chimera.music.battle");

    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_CHOP_IMPACT = reg("agaitolos.sfx.chop_impact");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_DEFEAT_SCYTHE_DROP = reg("agaitolos.sfx.defeat_scythe_drop");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_ENTRANCE_SCYTHE_SET = reg("agaitolos.sfx.entrance_scythe_set");
    /** 出场二期「王庭先醒」引燃（CC0 火焰实录 + CC0 金属门实录，2026-12-01） */
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_CINEMATIC_COURT_IGNITE = reg("agaitolos.sfx.cinematic_court_ignite");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_CINEMATIC_SCYTHE_SET = reg("agaitolos.sfx.cinematic_scythe_set");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_ENTRANCE_STEP_A = reg("agaitolos.sfx.entrance_step_a");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_ENTRANCE_STEP_B = reg("agaitolos.sfx.entrance_step_b");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_ENTRANCE_GRIP = reg("agaitolos.sfx.entrance_grip");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_ENTRANCE_COURT_IGNITE = reg("agaitolos.sfx.entrance_court_ignite");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_HOOK_RELEASE = reg("agaitolos.sfx.hook_release");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_HOOK_WARN = reg("agaitolos.sfx.hook_warn");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_ORB_RELEASE = reg("agaitolos.sfx.orb_release");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_ORB_RICOCHET = reg("agaitolos.sfx.orb_ricochet");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_PHASE_CROWN_CRACK = reg("agaitolos.sfx.phase_crown_crack");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_PHASE_SEAL_OPEN = reg("agaitolos.sfx.phase_seal_open");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_SIGN_BREAK = reg("agaitolos.sfx.sign_break");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_SIGN_LOCK = reg("agaitolos.sfx.sign_lock");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_SWEEP_RELEASE = reg("agaitolos.sfx.sweep_release");
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_SFX_SWEEP_WARN = reg("agaitolos.sfx.sweep_warn");

    /** 阿盖托洛丝完整战斗主题，由客户端按遭遇播放，死亡或离场淡出。 */
    public static final RegistrySupplier<SoundEvent> AGAITOLOS_THEME = reg("agaitolos_theme");

    /**
     * 母神祭坛成型后未工作的氛围音：虚空的心跳声（5s 无缝循环，P3d 随祭坛自本体 {@code ModSounds} 迁入）。
     * <p>客户端按祭坛独立持有循环句柄，切档或离场时停止，服务端仅同步表现档位。
     */
    public static final RegistrySupplier<SoundEvent> VOID_HEARTBEAT = reg("void_heartbeat");

    /** 母神祭坛仪式进行中的氛围音：虚空呓语声（8s 无缝循环） */
    public static final RegistrySupplier<SoundEvent> VOID_WHISPER = reg("void_whisper");

    /** 「不可名状」的一次性低语，约0.68秒、三个随机变体；与8秒循环氛围素材分开。 */
    public static final RegistrySupplier<SoundEvent> UNNAMEABLE_WHISPER = reg("unnameable_whisper");

    public static final RegistrySupplier<SoundEvent> INSCRIPTION_WRITE = reg("ui.inscription.write");
    public static final RegistrySupplier<SoundEvent> INSCRIPTION_ERASE = reg("ui.inscription.erase");
    public static final RegistrySupplier<SoundEvent> INSCRIPTION_CLEAR = reg("ui.inscription.clear");
    public static final RegistrySupplier<SoundEvent> INSCRIPTION_ENGRAVE = reg("ui.inscription.engrave");
    public static final RegistrySupplier<SoundEvent> INSCRIPTION_REOPEN = reg("ui.inscription.reopen");
    public static final RegistrySupplier<SoundEvent> WAND_SOCKET = reg("ui.wand.socket");
    public static final RegistrySupplier<SoundEvent> WAND_SWAP = reg("ui.wand.swap");
    public static final RegistrySupplier<SoundEvent> WAND_UNSOCKET = reg("ui.wand.unsocket");
    public static final RegistrySupplier<SoundEvent> WORD_UI_REJECT = reg("ui.word.reject");

    private static final java.util.Map<String, RegistrySupplier<SoundEvent>> SPELL_SOUNDS = registerSpellSounds();

    private static java.util.Map<String, RegistrySupplier<SoundEvent>> registerSpellSounds() {
        var sounds = new java.util.LinkedHashMap<String, RegistrySupplier<SoundEvent>>();
        // 已采用的词魔法与远古法术拟音共用客户端播放预算。
        for (String id : WordSoundCatalog.events()) {
            if (sounds.putIfAbsent(id, reg(id)) != null) throw new IllegalStateException("Duplicate spell sound " + id);
        }
        for (String cue : AncientSpellSoundCatalog.cues()) {
            String id = AncientSpellSoundCatalog.eventId(cue);
            if (sounds.putIfAbsent(id, reg(id)) != null) throw new IllegalStateException("Duplicate ancient spell sound " + id);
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
