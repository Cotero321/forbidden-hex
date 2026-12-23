package com.example.akaishi.forbidden.sound;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.magic.table.MagicIds;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sound.composer.AncientSpellAudioComposer;
import com.example.akaishi.forbidden.sound.composer.BossAudioComposer;
import com.example.akaishi.forbidden.sound.composer.InkAcousticProfile;
import com.example.akaishi.forbidden.sound.composer.SoundBudgetPlanner;
import com.example.akaishi.forbidden.sound.composer.SoundCuePlan;
import com.example.akaishi.forbidden.sound.composer.SoundLayer;
import com.example.akaishi.forbidden.sound.composer.SoundPriority;
import com.example.akaishi.forbidden.sound.composer.WordAudioMixConfig;
import com.example.akaishi.forbidden.sound.composer.WordSpellAudioComposer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure-CPU standalone self-test for Stage-1 audio synthesis engine upgrades:
 * - word_mix.json schema v2 hot-reload (11 inks, 4 MagicSource profiles, 30+ modifiers, dynamics)
 * - SoundBudgetPlanner same-tick multi-target crowd attenuation & overflow compression
 * - SoundBudgetPlanner CRITICAL sidechain ducking window & expiry recovery
 * - WordSpellAudioComposer 4-source acoustic shaping, EROSION tick sound, shape words, self-cast attenuation, per-target AoE coalesce keys
 */
public final class WordAudioEngineSelfTest {
    private WordAudioEngineSelfTest() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected path to audio/word_mix.json");
        try {
            testWordMixJsonV2(Path.of(args[0]));
            testFourSourceShapingAndErosionAndSelfCast();
            testCrowdAttenuationAndCriticalDucking();
            testAncientAudioComposerAndAssets(Path.of(args[0]).getParent().getParent().resolve("sounds"));
            testP0BossAndRitualAssets(Path.of(args[0]).getParent().getParent().resolve("sounds"));
            testP2EmberMobAssets(Path.of(args[0]).getParent().getParent().resolve("sounds"));
            testP1UiShadowAltarEquipmentAssets(Path.of(args[0]).getParent().getParent());
            testP3FamiliarWeaponAndArmorEquip(Path.of(args[0]).getParent().getParent().resolve("sounds"));
            System.out.println("WordAudioEngineSelfTest: word_mix v2, 4-source shaping, EROSION/self-cast, crowd attenuation, CRITICAL ducking, 158 ancient masters, and P0/P1/P2/P3 standalone SFX passed");
        } finally {
            WordAudioMixConfig.resetToDefaults();
        }
    }

    private static void testWordMixJsonV2(Path mixPath) throws Exception {
        String json = Files.readString(mixPath, StandardCharsets.UTF_8);
        var result = WordAudioMixConfig.reloadFromJson(json);
        assertTrue(result.ok() && result.loadedFromJson(), "word_mix.json reload failed: " + result);
        assertTrue(result.inkOverrides() == 11, "Expected 11 ink overrides, got " + result.inkOverrides());
        assertTrue(result.sourceOverrides() == 4, "Expected 4 source overrides, got " + result.sourceOverrides());
        assertTrue(result.modifierOverrides() >= 30, "Expected >=30 modifier overrides, got " + result.modifierOverrides());
        var snap = WordAudioMixConfig.current();
        assertTrue(snap.schema() == 2, "Expected schema 2, got " + snap.schema());
        assertTrue(snap.selfCastVolumeScale() < 1.0f && snap.selfCastVolumeScale() >= 0.7f, "Unexpected selfCastVolumeScale");
        assertTrue(snap.erosionTickVolumeScale() < 0.8f && snap.erosionTickPitchMul() < 1.0f, "Unexpected erosion mix params");
        assertTrue(snap.dynamics().crowdAttenuateEnabled() && snap.dynamics().duckWindowTicks() >= 4, "Unexpected dynamics");
        assertTrue(InkAcousticProfile.inspect().isEmpty(), "InkAcousticProfile.inspect failed");
        assertTrue(InkTextureSoundCatalog.inspect().isEmpty(), "InkTextureSoundCatalog.inspect failed");
        assertTrue(snap.inkTextureSounds().size() == 11, "Expected 11 wired ink texture sounds, got " + snap.inkTextureSounds().size());
        Path soundsRoot = mixPath.getParent().getParent().resolve("sounds");
        for (String inkId : InkTextureSoundCatalog.inks()) {
            String expectedEvent = InkTextureSoundCatalog.event(inkId);
            assertTrue(expectedEvent.equals(snap.inkTextureSound(inkId)), "Missing texture wiring for " + inkId);
            Path ogg = soundsRoot.resolve(InkTextureSoundCatalog.resourcePath(inkId) + ".ogg");
            assertTrue(Files.isRegularFile(ogg), "Missing ink texture OGG: " + ogg);
            byte[] header = Files.readAllBytes(ogg);
            assertTrue(header.length > 64 && header[0] == 'O' && header[1] == 'g' && header[2] == 'g' && header[3] == 'S',
                    "Invalid OggS container: " + ogg);
        }
        // Verify 8 high-frequency combat cues have 3 valid OggS variants each (v1 + v2 + v3)
        for (String cue : List.of("strike", "project", "sweep", "blast", "erode", "heal", "release", "chain_hop")) {
            for (String suffix : List.of("", "_v2", "_v3")) {
                Path ogg = soundsRoot.resolve("spell/word/" + cue + suffix + ".ogg");
                assertTrue(Files.isRegularFile(ogg), "Missing high-freq word variant OGG: " + ogg);
                byte[] header = Files.readAllBytes(ogg);
                assertTrue(header.length > 64 && header[0] == 'O' && header[1] == 'g' && header[2] == 'g' && header[3] == 'S',
                        "Invalid OggS container: " + ogg);
            }
        }
        for (MagicSource src : MagicSource.values()) {
            var rule = snap.source(src.id());
            assertTrue(src.id().equals(rule.sourceId()), "Missing source rule for " + src.id());
        }
    }

    private static void testFourSourceShapingAndErosionAndSelfCast() {
        UUID session = UUID.randomUUID();
        Vec3 pos = Vec3.ZERO;
        var darkDesc = sample(MagicSource.DARK.id(), MagicIds.Ink.CHI, ReworkWordCatalog.WordKey.PROJECT,
                ReworkWordCatalog.WordKey.STRIKE, List.of());
        var sanDesc = sample(MagicSource.SAN.id(), MagicIds.Ink.CHI, ReworkWordCatalog.WordKey.PROJECT,
                ReworkWordCatalog.WordKey.STRIKE, List.of());
        var whiteDesc = sample(MagicSource.WHITE.id(), MagicIds.Ink.CHI, ReworkWordCatalog.WordKey.PROJECT,
                ReworkWordCatalog.WordKey.STRIKE, List.of());

        var darkHit = WordSpellAudioComposer.composeCast(hitEvent(session, 1, 10L, 1, 2), darkDesc);
        var sanHit = WordSpellAudioComposer.composeCast(hitEvent(session, 2, 10L, 1, 2), sanDesc);
        var whiteHit = WordSpellAudioComposer.composeCast(hitEvent(session, 3, 10L, 1, 2), whiteDesc);

        assertTrue(darkHit.plan().layers().get(0).pitch() < whiteHit.plan().layers().get(0).pitch(),
                "DARK source should pitch lower than WHITE source");
        assertTrue(whiteHit.plan().layers().get(0).pitch() < sanHit.plan().layers().get(0).pitch(),
                "SAN source should pitch higher than WHITE source");
        assertTrue(darkHit.plan().layers().get(0).volume() > sanHit.plan().layers().get(0).volume(),
                "DARK source should have fuller volume than SAN source");
        assertTrue(sanHit.plan().layers().get(0).pitchJitter() > whiteHit.plan().layers().get(0).pitchJitter(),
                "SAN source should have wider pitch jitter than WHITE source");

        // Self-cast attenuation on COMMIT
        var commitOther = WordSpellAudioComposer.composeCast(commitEvent(session, 4, 12L, 1), darkDesc, false);
        var commitSelf = WordSpellAudioComposer.composeCast(commitEvent(session, 5, 12L, 1), darkDesc, true);
        assertTrue(commitSelf.plan().layers().get(0).volume() < commitOther.plan().layers().get(0).volume(),
                "Local caster COMMIT should apply self_cast_volume_scale");

        // EROSION tick cue
        var erodeDesc = sample(MagicSource.DARK.id(), MagicIds.Ink.SHI, ReworkWordCatalog.WordKey.PROJECT,
                ReworkWordCatalog.WordKey.ERODE, List.of());
        var erosionFx = new ReworkCastFx(session, 6, ReworkCastFx.Phase.EROSION, 20L, 1,
                InteractionHand.MAIN_HAND, pos, pos, 9, 0, 0.5f, 0, (short) 0);
        var erodeAudio = WordSpellAudioComposer.composeCast(erosionFx, erodeDesc, false);
        assertTrue(erodeAudio.plan().size() == 1
                        && erodeAudio.plan().layers().get(0).eventId().equals("spell.word.erode")
                        && erodeAudio.plan().layers().get(0).priority() == SoundPriority.AMBIENT,
                "EROSION phase must emit restrained AMBIENT spell.word.erode layer");

        // AoE per-target coalesce key distinction
        var aoeDesc = sample(MagicSource.DARK.id(), MagicIds.Ink.CHI, ReworkWordCatalog.WordKey.PLACE,
                ReworkWordCatalog.WordKey.BLAST, List.of(ReworkWordCatalog.WordKey.VOLUME));
        var hitA = WordSpellAudioComposer.composeCast(hitEvent(session, 7, 30L, 1, 101), aoeDesc);
        var hitB = WordSpellAudioComposer.composeCast(hitEvent(session, 8, 30L, 1, 102), aoeDesc);
        assertTrue(!hitA.plan().layers().get(0).coalesceKey().equals(hitB.plan().layers().get(0).coalesceKey()),
                "AoE hits on different targets must use distinct coalesce keys for crowd attenuation");

        // Shape words: LINE pitches higher than DOME on COMMIT
        var lineDesc = sample(MagicSource.WHITE.id(), MagicIds.Ink.XU, ReworkWordCatalog.WordKey.PLACE,
                ReworkWordCatalog.WordKey.STRIKE, List.of(ReworkWordCatalog.WordKey.LINE));
        var domeDesc = sample(MagicSource.WHITE.id(), MagicIds.Ink.XU, ReworkWordCatalog.WordKey.PLACE,
                ReworkWordCatalog.WordKey.STRIKE, List.of(ReworkWordCatalog.WordKey.DOME));
        var lineCommit = WordSpellAudioComposer.composeCast(commitEvent(session, 9, 32L, 1), lineDesc, false);
        var domeCommit = WordSpellAudioComposer.composeCast(commitEvent(session, 10, 32L, 1), domeDesc, false);
        assertTrue(lineCommit.plan().layers().get(0).pitch() > domeCommit.plan().layers().get(0).pitch(),
                "LINE shape should sound tighter/higher than DOME shape");
    }

    private static void testCrowdAttenuationAndCriticalDucking() {
        SoundBudgetPlanner<SoundLayer> planner = new SoundBudgetPlanner<>(10);
        List<SoundLayer> played = new ArrayList<>();
        Vec3 listener = Vec3.ZERO;

        // 1. Same-tick multi-target hits (6 distinct targets, same soundId) -> 5 stepped plays + 1 compressed drop
        SoundCuePlan.Builder crowdPlan = SoundCuePlan.builder();
        for (int i = 0; i < 6; i++) {
            crowdPlan.add(SoundLayer.builder("spell.word.blast", new Vec3(i, 0, 0))
                    .volume(0.60f).pitch(1.00f).priority(SoundPriority.IMPORTANT)
                    .coalesce("aoe_target_" + i, 2).build());
        }
        planner.submit(crowdPlan.build(), 100L, listener, 16, 0,
                (layer, now) -> { played.add(layer); return layer; }, l -> { });
        assertTrue(played.size() == 5, "Expected 5 stepped hits (6th compressed), got " + played.size());
        assertTrue(planner.totalCrowdCompressed() == 1, "Expected 1 crowd-compressed drop");
        assertTrue(planner.totalCrowdAttenuated() >= 4, "Expected >=4 crowd-attenuated hits");
        assertTrue(played.get(0).volume() > played.get(1).volume()
                        && played.get(1).volume() > played.get(2).volume()
                        && played.get(2).volume() > played.get(3).volume(),
                "Multi-target volumes must strictly step down");
        assertTrue(Math.abs(played.get(1).pitch() - played.get(0).pitch()) > 0.01f,
                "Multi-target pitches must slightly spread to avoid phase stacking");

        // 2. CRITICAL triggers sidechain ducking for duckWindowTicks (default 6)
        played.clear();
        SoundLayer crit = SoundLayer.builder("spell.word.ward_break", listener)
                .volume(0.60f).pitch(1.0f).priority(SoundPriority.CRITICAL).build();
        SoundLayer amb = SoundLayer.builder("spell.word.erode", listener)
                .volume(0.50f).pitch(1.0f).priority(SoundPriority.AMBIENT).build();
        SoundLayer norm = SoundLayer.builder("spell.word.windup", listener)
                .volume(0.50f).pitch(1.0f).priority(SoundPriority.NORMAL).build();
        planner.submit(SoundCuePlan.of(crit, amb, norm), 200L, listener, 16, 0,
                (layer, now) -> { played.add(layer); return layer; }, l -> { });
        assertTrue(planner.isDucking(200L) && planner.isDucking(206L) && !planner.isDucking(207L),
                "Ducking window must cover [200..206] and expire at 207");
        assertTrue(played.size() == 3, "Expected all 3 layers launched");
        assertTrue(Math.abs(played.get(0).volume() - 0.60f) < 1e-3f, "CRITICAL layer must remain full volume");
        assertTrue(played.get(1).volume() < 0.25f, "AMBIENT layer must be heavily ducked (~0.45x)");
        assertTrue(played.get(2).volume() < 0.35f && played.get(2).volume() > played.get(1).volume(),
                "NORMAL layer must be moderately ducked (~0.65x)");
        assertTrue(planner.totalDucked() == 2, "Expected 2 ducked layers, got " + planner.totalDucked());

        // 3. After ducking window expires, AMBIENT recovers full volume
        played.clear();
        planner.submit(SoundCuePlan.of(amb), 208L, listener, 16, 0,
                (layer, now) -> { played.add(layer); return layer; }, l -> { });
        assertTrue(Math.abs(played.get(0).volume() - 0.50f) < 1e-3f, "AMBIENT must recover full volume after ducking window");
    }

    private static void testAncientAudioComposerAndAssets(Path soundsRoot) throws Exception {
        assertTrue(AncientSpellSoundCatalog.cues().size() == 158, "Expected 158 ancient cues");
        for (String cue : AncientSpellSoundCatalog.cues()) {
            Path ogg = soundsRoot.resolve("ancient_spell/" + cue + ".ogg");
            assertTrue(Files.isRegularFile(ogg), "Missing ancient spell OGG: " + ogg);
            byte[] header = Files.readAllBytes(ogg);
            assertTrue(header.length > 64 && header[0] == 'O' && header[1] == 'g' && header[2] == 'g' && header[3] == 'S',
                    "Invalid OggS container: " + ogg);
        }
        var meteor = AncientSpellAudioComposer.compose("meteor_impact", Vec3.ZERO);
        var revive = AncientSpellAudioComposer.compose("rebirth_revive", Vec3.ZERO);
        var stealth = AncientSpellAudioComposer.compose("wall_crawl_grip", Vec3.ZERO);
        var release = AncientSpellAudioComposer.compose("sonic_boom_release", Vec3.ZERO);
        assertTrue(meteor.layers().get(0).priority() == SoundPriority.CRITICAL, "meteor_impact must be CRITICAL");
        assertTrue(revive.layers().get(0).priority() == SoundPriority.CRITICAL, "rebirth_revive must be CRITICAL");
        assertTrue(meteor.layers().get(0).volume() > release.layers().get(0).volume(), "CRITICAL should outweigh normal release");
        assertTrue(stealth.layers().get(0).volume() < release.layers().get(0).volume(), "Stealth cue must be attenuated");
        assertTrue(stealth.layers().get(0).maxDistance() <= AncientSpellAudioComposer.STEALTH_MAX_DISTANCE + 0.01f,
                "Stealth cue must tighten maxDistance");
    }

    private static void testP0BossAndRitualAssets(Path soundsRoot) throws Exception {
        for (String rel : List.of(
                "agaitolos/sfx/triple_throw.ogg",
                "agaitolos/sfx/bombard_shot.ogg",
                "agaitolos/sfx/bombard_impact.ogg",
                "agaitolos/sfx/grab_sweep.ogg",
                "agaitolos/sfx/grab_smash.ogg",
                "agaitolos/sfx/shift_arrive.ogg",
                "agaitolos/sfx/entrance_grip.ogg",
                "chimera/sfx/orb_impact.ogg",
                "ritual/stage_charge.ogg",
                "ritual/stage_surge.ogg",
                "ritual/backlash.ogg")) {
            Path ogg = soundsRoot.resolve(rel);
            assertTrue(Files.isRegularFile(ogg), "Missing P0 OGG: " + ogg);
            byte[] header = Files.readAllBytes(ogg);
            assertTrue(header.length > 64 && header[0] == 'O' && header[1] == 'g' && header[2] == 'g' && header[3] == 'S',
                    "Invalid OggS container: " + ogg);
        }
        assertTrue(BossAudioComposer.priorityFor("agaitolos.sfx.bombard_impact") == SoundPriority.CRITICAL,
                "bombard_impact must be CRITICAL");
        assertTrue(BossAudioComposer.priorityFor("agaitolos.sfx.grab_smash") == SoundPriority.CRITICAL,
                "grab_smash must be CRITICAL");
        assertTrue(BossAudioComposer.priorityFor("chimera.sfx.orb_impact") == SoundPriority.CRITICAL,
                "orb_impact must be CRITICAL");
        var triple = BossAudioComposer.compose(
                new net.minecraft.resources.ResourceLocation("forbidden_hex", "agaitolos.sfx.triple_throw"),
                Vec3.ZERO, 1.5f, 1.15f);
        assertTrue(triple.layers().get(0).pitchJitter() <= 0.015f,
                "triple_throw must keep tight pitch jitter for 3-beat cadence");
    }

    private static void testP2EmberMobAssets(Path soundsRoot) throws Exception {
        for (String family : List.of("insect", "crow", "herbivore", "carapace", "predator", "abyssal", "hollow")) {
            for (String role : List.of("ambient", "hurt", "death")) {
                Path ogg = soundsRoot.resolve("entity/ember/" + family + "/" + role + ".ogg");
                assertTrue(Files.isRegularFile(ogg), "Missing P2 mob OGG: " + ogg);
                byte[] header = Files.readAllBytes(ogg);
                assertTrue(header.length > 64 && header[0] == 'O' && header[1] == 'g' && header[2] == 'g' && header[3] == 'S',
                        "Invalid OggS container: " + ogg);
            }
        }
    }

    private static void testP1UiShadowAltarEquipmentAssets(Path assetsRoot) throws Exception {
        Path soundsRoot = assetsRoot.resolve("sounds");
        for (String rel : List.of(
                "ui/inscription_write.ogg",
                "ui/inscription_erase.ogg",
                "ui/inscription_clear.ogg",
                "ui/inscription_engrave.ogg",
                "ui/inscription_reopen.ogg",
                "ui/wand_socket.ogg",
                "ui/wand_swap.ogg",
                "ui/wand_unsocket.ogg",
                "ui/word_reject.ogg",
                "entity/shadow/hurt.ogg",
                "entity/shadow/attack.ogg",
                "entity/shadow/bolt.ogg",
                "entity/shadow/blink.ogg",
                "entity/shadow/vanish.ogg",
                "altar/offering_place.ogg",
                "altar/offering_take.ogg",
                "altar/source_altar_form.ogg",
                "equipment/chimera_furnace_process.ogg",
                "equipment/chimera_furnace_fail.ogg",
                "equipment/witch_oven_finish.ogg")) {
            Path ogg = soundsRoot.resolve(rel);
            assertTrue(Files.isRegularFile(ogg), "Missing P1 OGG: " + ogg);
            byte[] header = Files.readAllBytes(ogg);
            assertTrue(header.length > 64 && header[0] == 'O' && header[1] == 'g' && header[2] == 'g' && header[3] == 'S',
                    "Invalid OggS container: " + ogg);
        }
        String soundsJson = Files.readString(assetsRoot.resolve("sounds.json"), StandardCharsets.UTF_8);
        assertTrue(!soundsJson.contains("\"type\": \"event\""),
                "sounds.json must not retain legacy event-redirect aliases after P1");
    }

    private static void testP3FamiliarWeaponAndArmorEquip(Path soundsRoot) throws Exception {
        for (String rel : List.of(
                "familiar/skill/spirit_bolt.ogg",
                "familiar/skill/ward_shield.ogg",
                "familiar/skill/silence_pulse.ogg",
                "familiar/skill/crystal_fan.ogg",
                "familiar/skill/ember_brand.ogg",
                "weapon/forged/warhammer_slam.ogg",
                "weapon/forged/sword_slash.ogg",
                "weapon/forged/spear_thrust.ogg")) {
            Path ogg = soundsRoot.resolve(rel);
            assertTrue(Files.isRegularFile(ogg), "Missing P3 OGG: " + ogg);
            byte[] header = Files.readAllBytes(ogg);
            assertTrue(header.length > 64 && header[0] == 'O' && header[1] == 'g' && header[2] == 'g' && header[3] == 'S',
                    "Invalid OggS container: " + ogg);
        }
        // Verify ForgedArmorItem.equipSoundFor method exists with expected signature (without triggering MC Bootstrap)
        var equipMethod = Class.forName("com.example.akaishi.forbidden.armor.ForgedArmorItem", false,
                        WordAudioEngineSelfTest.class.getClassLoader())
                .getDeclaredMethod("equipSoundFor", Class.forName("com.example.akaishi.forbidden.armor.ArmorStyle",
                        false, WordAudioEngineSelfTest.class.getClassLoader()));
        assertTrue(java.lang.reflect.Modifier.isStatic(equipMethod.getModifiers()),
                "ForgedArmorItem.equipSoundFor must be public static");
    }

    private static ReworkCastFx commitEvent(UUID session, int rev, long tick, int casterId) {
        return new ReworkCastFx(session, rev, ReworkCastFx.Phase.COMMIT, tick, casterId,
                InteractionHand.MAIN_HAND, Vec3.ZERO, Vec3.ZERO, -1, 0, 1f, 0, (short) 0);
    }

    private static ReworkCastFx hitEvent(UUID session, int rev, long tick, int casterId, int targetId) {
        return new ReworkCastFx(session, rev, ReworkCastFx.Phase.HIT, tick, casterId,
                InteractionHand.MAIN_HAND, Vec3.ZERO, Vec3.ZERO, targetId, 0, 1f, 0, (short) 0);
    }

    private static ReworkFxDescriptor sample(String source, String ink, ReworkWordCatalog.WordKey delivery,
                                             ReworkWordCatalog.WordKey effect, List<ReworkWordCatalog.WordKey> extras) {
        List<ReworkFxDescriptor.WordCue> words = new ArrayList<>();
        words.add(ReworkFxDescriptor.wordCue(delivery.word()));
        words.add(ReworkFxDescriptor.wordCue(effect.word()));
        for (var extra : extras) words.add(ReworkFxDescriptor.wordCue(extra.word()));
        var eff = new ReworkFxDescriptor.Effect(effect.word().id(), effect.word().traits().layer(), ink,
                ReworkFxDescriptor.texture(ink), ReworkFxDescriptor.darkBody(ink), 0, null, null, 0);
        return new ReworkFxDescriptor(source, "tip", "handle", "core", delivery.label(),
                List.of(), List.of(), List.of(), List.of(eff), 6, words, Map.of(effect.word().id(), ink), false);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
