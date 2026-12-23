package com.example.akaishi.forbidden.sound.composer;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.AncientSpellSoundCatalog;
import com.example.akaishi.forbidden.sound.InkTextureSoundCatalog;
import com.example.akaishi.forbidden.sound.WordSoundCatalog;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 全模组音效统一索引目录：
 * 将词魔法、远古法术、阿盖托洛丝/奇美拉 BOSS、仪式、工坊设备、祭坛/不可名状、UI、以及音乐氛围全部归档，
 * 供试听命令自动补全与 GameTest 资源完整性检查共用。
 */
public final class ModAudioCatalog {
    public enum Group {
        WORD_SPELL("词魔法"),
        ANCIENT_SPELL("远古法术"),
        BOSS_AGAITOLOS("阿盖托洛丝"),
        BOSS_CHIMERA("奇美拉"),
        RITUAL("仪式"),
        EQUIPMENT("工坊设备"),
        ALTAR_VOID("祭坛与不可名状"),
        NETHER_ECOLOGY("余烬生态生物"),
        COMBAT_FAMILIAR("使魔与锻造武器"),
        UI("界面交互"),
        MUSIC_AMBIENT("音乐与群系氛围");

        private final String label;
        Group(String label) { this.label = label; }
        public String label() { return label; }
    }

    private static final Map<Group, List<ResourceLocation>> BY_GROUP = buildCatalog();
    private static final List<ResourceLocation> ALL = flatten(BY_GROUP);

    private ModAudioCatalog() { }

    private static Map<Group, List<ResourceLocation>> buildCatalog() {
        Map<Group, List<ResourceLocation>> map = new EnumMap<>(Group.class);

        List<ResourceLocation> words = new ArrayList<>();
        for (String event : WordSoundCatalog.events()) words.add(fh(event));
        for (String event : InkTextureSoundCatalog.events()) words.add(fh(event));
        map.put(Group.WORD_SPELL, Collections.unmodifiableList(words));

        List<ResourceLocation> ancient = new ArrayList<>();
        for (String cue : AncientSpellSoundCatalog.cues()) ancient.add(fh(AncientSpellSoundCatalog.eventId(cue)));
        map.put(Group.ANCIENT_SPELL, Collections.unmodifiableList(ancient));

        map.put(Group.BOSS_AGAITOLOS, ids(
                AkaishiForbiddenSounds.AGAITOLOS_SFX_CHOP_IMPACT,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_DEFEAT_SCYTHE_DROP,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_ENTRANCE_SCYTHE_SET,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_CINEMATIC_COURT_IGNITE,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_CINEMATIC_SCYTHE_SET,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_ENTRANCE_STEP_A,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_ENTRANCE_STEP_B,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_ENTRANCE_GRIP,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_ENTRANCE_COURT_IGNITE,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_HOOK_RELEASE,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_HOOK_WARN,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_ORB_RELEASE,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_ORB_RICOCHET,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_PHASE_CROWN_CRACK,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_PHASE_SEAL_OPEN,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_SIGN_BREAK,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_SIGN_LOCK,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_SWEEP_RELEASE,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_SWEEP_WARN,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_SHIFT_ARRIVE,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_TRIPLE_THROW,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_BOMBARD_SHOT,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_BOMBARD_IMPACT,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_GRAB_SWEEP,
                AkaishiForbiddenSounds.AGAITOLOS_SFX_GRAB_SMASH
        ));

        map.put(Group.BOSS_CHIMERA, ids(
                AkaishiForbiddenSounds.CHIMERA_SFX_BIRD_PECK,
                AkaishiForbiddenSounds.CHIMERA_SFX_BIRD_SONIC,
                AkaishiForbiddenSounds.CHIMERA_SFX_BIRD_WARN,
                AkaishiForbiddenSounds.CHIMERA_SFX_BODY_LAND,
                AkaishiForbiddenSounds.CHIMERA_SFX_COLLAPSE,
                AkaishiForbiddenSounds.CHIMERA_SFX_DRAGON_BEAM,
                AkaishiForbiddenSounds.CHIMERA_SFX_DRAGON_BREATH,
                AkaishiForbiddenSounds.CHIMERA_SFX_DRAGON_WARN,
                AkaishiForbiddenSounds.CHIMERA_SFX_EMERGE,
                AkaishiForbiddenSounds.CHIMERA_SFX_HEAD_DISABLED,
                AkaishiForbiddenSounds.CHIMERA_SFX_ORB_IMPACT,
                AkaishiForbiddenSounds.CHIMERA_SFX_ORB_REFLECT,
                AkaishiForbiddenSounds.CHIMERA_SFX_TAIL_IMPACT,
                AkaishiForbiddenSounds.CHIMERA_SFX_WING_TAKEOFF,
                AkaishiForbiddenSounds.CHIMERA_SFX_WOLF_BITE,
                AkaishiForbiddenSounds.CHIMERA_SFX_WOLF_CLAW,
                AkaishiForbiddenSounds.CHIMERA_SFX_WOLF_WARN
        ));

        map.put(Group.RITUAL, ids(
                AkaishiForbiddenSounds.RITUAL_STAGE_CHARGE,
                AkaishiForbiddenSounds.RITUAL_STAGE_SURGE,
                AkaishiForbiddenSounds.RITUAL_BACKLASH
        ));

        map.put(Group.EQUIPMENT, ids(
                AkaishiForbiddenSounds.EQUIPMENT_WITCH_OVEN_FINISH,
                AkaishiForbiddenSounds.EQUIPMENT_MANUAL_CRUSHER_WORK,
                AkaishiForbiddenSounds.EQUIPMENT_SOURCE_CRUSHER_WORK,
                AkaishiForbiddenSounds.EQUIPMENT_CRUSHER_FINISH,
                AkaishiForbiddenSounds.EQUIPMENT_DISTILLER_START,
                AkaishiForbiddenSounds.EQUIPMENT_DISTILLER_FINISH,
                AkaishiForbiddenSounds.EQUIPMENT_SOURCE_DISTILLER_START,
                AkaishiForbiddenSounds.EQUIPMENT_SOURCE_DISTILLER_FINISH,
                AkaishiForbiddenSounds.EQUIPMENT_BIOMASS_CONVERTER_START,
                AkaishiForbiddenSounds.EQUIPMENT_BIOMASS_CONVERTER_FINISH,
                AkaishiForbiddenSounds.EQUIPMENT_ACTIVATION_INFUSER_START,
                AkaishiForbiddenSounds.EQUIPMENT_ACTIVATION_INFUSER_FINISH,
                AkaishiForbiddenSounds.EQUIPMENT_SOURCE_FURNACE_START,
                AkaishiForbiddenSounds.EQUIPMENT_SOURCE_FURNACE_FINISH,
                AkaishiForbiddenSounds.EQUIPMENT_CHIMERA_FURNACE_PROCESS,
                AkaishiForbiddenSounds.EQUIPMENT_CHIMERA_FURNACE_FAIL
        ));

        map.put(Group.ALTAR_VOID, ids(
                AkaishiForbiddenSounds.VOID_HEARTBEAT,
                AkaishiForbiddenSounds.VOID_WHISPER,
                AkaishiForbiddenSounds.UNNAMEABLE_WHISPER,
                AkaishiForbiddenSounds.ENTITY_SHADOW_HURT,
                AkaishiForbiddenSounds.ENTITY_SHADOW_ATTACK,
                AkaishiForbiddenSounds.ENTITY_SHADOW_BOLT,
                AkaishiForbiddenSounds.ENTITY_SHADOW_BLINK,
                AkaishiForbiddenSounds.ENTITY_SHADOW_VANISH,
                AkaishiForbiddenSounds.ALTAR_OFFERING_PLACE,
                AkaishiForbiddenSounds.ALTAR_OFFERING_TAKE,
                AkaishiForbiddenSounds.ALTAR_SOURCE_ALTAR_FORM
        ));

        map.put(Group.NETHER_ECOLOGY, ids(
                AkaishiForbiddenSounds.ENTITY_EMBER_INSECT_AMBIENT,
                AkaishiForbiddenSounds.ENTITY_EMBER_INSECT_HURT,
                AkaishiForbiddenSounds.ENTITY_EMBER_INSECT_DEATH,
                AkaishiForbiddenSounds.ENTITY_EMBER_CROW_AMBIENT,
                AkaishiForbiddenSounds.ENTITY_EMBER_CROW_HURT,
                AkaishiForbiddenSounds.ENTITY_EMBER_CROW_DEATH,
                AkaishiForbiddenSounds.ENTITY_EMBER_HERBIVORE_AMBIENT,
                AkaishiForbiddenSounds.ENTITY_EMBER_HERBIVORE_HURT,
                AkaishiForbiddenSounds.ENTITY_EMBER_HERBIVORE_DEATH,
                AkaishiForbiddenSounds.ENTITY_EMBER_CARAPACE_AMBIENT,
                AkaishiForbiddenSounds.ENTITY_EMBER_CARAPACE_HURT,
                AkaishiForbiddenSounds.ENTITY_EMBER_CARAPACE_DEATH,
                AkaishiForbiddenSounds.ENTITY_EMBER_PREDATOR_AMBIENT,
                AkaishiForbiddenSounds.ENTITY_EMBER_PREDATOR_HURT,
                AkaishiForbiddenSounds.ENTITY_EMBER_PREDATOR_DEATH,
                AkaishiForbiddenSounds.ENTITY_EMBER_ABYSSAL_AMBIENT,
                AkaishiForbiddenSounds.ENTITY_EMBER_ABYSSAL_HURT,
                AkaishiForbiddenSounds.ENTITY_EMBER_ABYSSAL_DEATH,
                AkaishiForbiddenSounds.ENTITY_EMBER_HOLLOW_AMBIENT,
                AkaishiForbiddenSounds.ENTITY_EMBER_HOLLOW_HURT,
                AkaishiForbiddenSounds.ENTITY_EMBER_HOLLOW_DEATH
        ));

        map.put(Group.COMBAT_FAMILIAR, ids(
                AkaishiForbiddenSounds.FAMILIAR_SKILL_SPIRIT_BOLT,
                AkaishiForbiddenSounds.FAMILIAR_SKILL_WARD_SHIELD,
                AkaishiForbiddenSounds.FAMILIAR_SKILL_SILENCE_PULSE,
                AkaishiForbiddenSounds.FAMILIAR_SKILL_CRYSTAL_FAN,
                AkaishiForbiddenSounds.FAMILIAR_SKILL_EMBER_BRAND,
                AkaishiForbiddenSounds.WEAPON_FORGED_WARHAMMER_SLAM,
                AkaishiForbiddenSounds.WEAPON_FORGED_SWORD_SLASH,
                AkaishiForbiddenSounds.WEAPON_FORGED_SPEAR_THRUST
        ));

        map.put(Group.UI, ids(
                AkaishiForbiddenSounds.INSCRIPTION_WRITE,
                AkaishiForbiddenSounds.INSCRIPTION_ERASE,
                AkaishiForbiddenSounds.INSCRIPTION_CLEAR,
                AkaishiForbiddenSounds.INSCRIPTION_ENGRAVE,
                AkaishiForbiddenSounds.INSCRIPTION_REOPEN,
                AkaishiForbiddenSounds.WAND_SOCKET,
                AkaishiForbiddenSounds.WAND_SWAP,
                AkaishiForbiddenSounds.WAND_UNSOCKET,
                AkaishiForbiddenSounds.WORD_UI_REJECT
        ));

        map.put(Group.MUSIC_AMBIENT, ids(
                AkaishiForbiddenSounds.AGAITOLOS_THEME,
                AkaishiForbiddenSounds.CHIMERA_MUSIC_BATTLE,
                AkaishiForbiddenSounds.NETHER_MUSIC_ASHEN_MEADOW,
                AkaishiForbiddenSounds.NETHER_MUSIC_UPPER,
                AkaishiForbiddenSounds.NETHER_MUSIC_LOWER,
                AkaishiForbiddenSounds.NETHER_MUSIC_PALACE,
                AkaishiForbiddenSounds.NETHER_AMBIENT_ASHEN_MEADOW_LOOP,
                AkaishiForbiddenSounds.NETHER_AMBIENT_ASHEN_MEADOW_ADDITIONS,
                AkaishiForbiddenSounds.NETHER_AMBIENT_ASHEN_MEADOW_MOOD,
                AkaishiForbiddenSounds.NETHER_AMBIENT_DUSKROOT_WOODLAND_LOOP,
                AkaishiForbiddenSounds.NETHER_AMBIENT_DUSKROOT_WOODLAND_ADDITIONS,
                AkaishiForbiddenSounds.NETHER_AMBIENT_DUSKROOT_WOODLAND_MOOD,
                AkaishiForbiddenSounds.NETHER_AMBIENT_CINDER_HILLS_LOOP,
                AkaishiForbiddenSounds.NETHER_AMBIENT_CINDER_HILLS_ADDITIONS,
                AkaishiForbiddenSounds.NETHER_AMBIENT_CINDER_HILLS_MOOD,
                AkaishiForbiddenSounds.NETHER_AMBIENT_OBSIDIAN_TABLES_LOOP,
                AkaishiForbiddenSounds.NETHER_AMBIENT_OBSIDIAN_TABLES_ADDITIONS,
                AkaishiForbiddenSounds.NETHER_AMBIENT_OBSIDIAN_TABLES_MOOD,
                AkaishiForbiddenSounds.NETHER_AMBIENT_SOULLIGHT_HOLLOWS_LOOP,
                AkaishiForbiddenSounds.NETHER_AMBIENT_SOULLIGHT_HOLLOWS_ADDITIONS,
                AkaishiForbiddenSounds.NETHER_AMBIENT_SOULLIGHT_HOLLOWS_MOOD,
                AkaishiForbiddenSounds.NETHER_AMBIENT_SULFUR_RIFTS_LOOP,
                AkaishiForbiddenSounds.NETHER_AMBIENT_SULFUR_RIFTS_ADDITIONS,
                AkaishiForbiddenSounds.NETHER_AMBIENT_SULFUR_RIFTS_MOOD,
                AkaishiForbiddenSounds.NETHER_AMBIENT_ASH_CAVERNS_LOOP,
                AkaishiForbiddenSounds.NETHER_AMBIENT_ASH_CAVERNS_ADDITIONS,
                AkaishiForbiddenSounds.NETHER_AMBIENT_ASH_CAVERNS_MOOD,
                AkaishiForbiddenSounds.NETHER_AMBIENT_ROOTBOUND_CAVES_LOOP,
                AkaishiForbiddenSounds.NETHER_AMBIENT_ROOTBOUND_CAVES_ADDITIONS,
                AkaishiForbiddenSounds.NETHER_AMBIENT_ROOTBOUND_CAVES_MOOD
        ));

        return Collections.unmodifiableMap(map);
    }

    @SafeVarargs
    private static List<ResourceLocation> ids(RegistrySupplier<SoundEvent>... suppliers) {
        List<ResourceLocation> list = new ArrayList<>(suppliers.length);
        for (RegistrySupplier<SoundEvent> supplier : suppliers) {
            list.add(supplier.getId());
        }
        return Collections.unmodifiableList(list);
    }

    private static List<ResourceLocation> flatten(Map<Group, List<ResourceLocation>> map) {
        Set<ResourceLocation> set = new LinkedHashSet<>();
        for (List<ResourceLocation> group : map.values()) set.addAll(group);
        return List.copyOf(set);
    }

    private static ResourceLocation fh(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }

    public static List<ResourceLocation> ofGroup(Group group) {
        return BY_GROUP.getOrDefault(group, List.of());
    }

    public static List<ResourceLocation> all() {
        return ALL;
    }

    public static Map<Group, List<ResourceLocation>> groups() {
        return BY_GROUP;
    }
}
