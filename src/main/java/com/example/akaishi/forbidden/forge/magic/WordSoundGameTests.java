package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.magic.table.MagicIds;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.InkTextureSoundCatalog;
import com.example.akaishi.forbidden.sound.WordSoundCatalog;
import com.example.akaishi.forbidden.sound.composer.AncientSpellAudioComposer;
import com.example.akaishi.forbidden.sound.composer.BossAudioComposer;
import com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer;
import com.example.akaishi.forbidden.sound.composer.InkAcousticProfile;
import com.example.akaishi.forbidden.sound.composer.ModAudioCatalog;
import com.example.akaishi.forbidden.sound.composer.ModSoundRouter;
import com.example.akaishi.forbidden.sound.composer.SoundBudgetPlanner;
import com.example.akaishi.forbidden.sound.composer.SoundCuePlan;
import com.example.akaishi.forbidden.sound.composer.SoundLayer;
import com.example.akaishi.forbidden.sound.composer.SoundPriority;
import com.example.akaishi.forbidden.sound.composer.WordAudioMixConfig;
import com.example.akaishi.forbidden.sound.composer.WordSpellAudioComposer;
import com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer;
import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 词魔法音效（spell.word.*）的注册、声音表、字幕键与 OGG 资源一致性。听感与实机播放另行验收。 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class WordSoundGameTests {
    private WordSoundGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void word_sounds_are_registered_and_playable(GameTestHelper helper) throws Exception {
        helper.assertTrue(WordSoundCatalog.inspect().isEmpty(), WordSoundCatalog.inspect().toString());
        helper.assertTrue(WordSoundCatalog.cues().size() == WordSoundCatalog.TOTAL, "Unexpected word sound cue count");
        var sounds = json("/assets/forbidden_hex/sounds.json");
        var zh = json("/assets/forbidden_hex/lang/zh_cn.json");
        var en = json("/assets/forbidden_hex/lang/en_us.json");
        for (String event : WordSoundCatalog.events()) {
            helper.assertTrue(AkaishiForbiddenSounds.spell(event) != null, "Unregistered sound " + event);
            helper.assertTrue(sounds.has(event), "Missing sound definition " + event);
            var definition = sounds.getAsJsonObject(event);
            String subtitle = definition.get("subtitle").getAsString();
            helper.assertTrue(zh.has(subtitle) && en.has(subtitle), "Missing subtitle " + subtitle);
            var entries = definition.getAsJsonArray("sounds");
            helper.assertTrue(entries.size() >= 1, "Expected at least one file for " + event);
            for (int i = 0; i < entries.size(); i++) {
                ResourceLocation id = new ResourceLocation(entries.get(i).getAsJsonObject().get("name").getAsString());
                helper.assertTrue(id.getPath().startsWith("spell/word/"), "Unexpected path " + id);
                try (var audio = WordSoundGameTests.class.getResourceAsStream("/assets/" + id.getNamespace() + "/sounds/" + id.getPath() + ".ogg")) {
                    helper.assertTrue(audio != null, "Missing OGG " + id);
                    helper.assertTrue(audio.read() == 'O' && audio.read() == 'g' && audio.read() == 'g' && audio.read() == 'S',
                            "Invalid OGG container " + id);
                }
            }
        }
        helper.assertTrue("guard_link".equals(WordSoundCatalog.forWordId("forbidden_hex:word_guard_link")), "guard_link mapping");
        helper.assertTrue("project".equals(WordSoundCatalog.forLabel("投")), "project delivery mapping");
        helper.assertTrue(WordSoundCatalog.forLabel("自身") == null, "Delivery family must not map to a word sound");
        helper.assertTrue(WordSoundCatalog.forWordId("forbidden_hex:word_restrain") == null, "Modifier must not map to a word sound");
        var stop = com.example.akaishi.forbidden.magic.rework.ReworkCastSessions.Stop.class;
        helper.assertTrue("no_resources".equals(WordSoundCatalog.forFailure(Enum.valueOf(stop, "NO_RESOURCES").ordinal())), "no_resources failure mapping");
        helper.assertTrue("cooldown_denied".equals(WordSoundCatalog.forFailure(Enum.valueOf(stop, "COOLDOWN_CHANGED").ordinal())), "cooldown failure mapping");
        helper.assertTrue("obstructed".equals(WordSoundCatalog.forFailure(Enum.valueOf(stop, "BINDING_INVALID").ordinal())), "binding failure mapping");
        helper.assertTrue("cancel".equals(WordSoundCatalog.forFailure(Enum.valueOf(stop, "RELEASED").ordinal())), "released failure mapping");
        helper.assertTrue("cancel".equals(WordSoundCatalog.forFailure(-1)), "unknown failure mapping");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void word_audio_composer_shapes_ink_stagger_and_modifiers(GameTestHelper helper) {
        helper.assertTrue(InkAcousticProfile.inspect().isEmpty(), InkAcousticProfile.inspect().toString());
        helper.assertTrue(InkAcousticProfile.of(MagicIds.Ink.YUAN).pitchBase() < InkAcousticProfile.of(MagicIds.Ink.XING).pitchBase(),
                "Abyss ink should pitch lower than Astral ink");
        helper.assertTrue(InkAcousticProfile.of(MagicIds.Ink.HUN).pitchJitter() > InkAcousticProfile.of(MagicIds.Ink.XU).pitchJitter(),
                "Chaos ink should have wider jitter than Order ink");

        ReworkFxDescriptor abyssHeavy = sampleDescriptor(MagicIds.Ink.YUAN, ReworkWordCatalog.WordKey.PROJECT,
                ReworkWordCatalog.WordKey.STRIKE, List.of(ReworkWordCatalog.WordKey.WEIGHT));
        ReworkFxDescriptor astralRestrained = sampleDescriptor(MagicIds.Ink.XING, ReworkWordCatalog.WordKey.PROJECT,
                ReworkWordCatalog.WordKey.STRIKE, List.of(ReworkWordCatalog.WordKey.RESTRAIN, ReworkWordCatalog.WordKey.ECHO));

        UUID session = UUID.randomUUID();
        Vec3 pos = Vec3.ZERO;
        var commitHeavy = WordSpellAudioComposer.composeCast(new ReworkCastFx(session, 1, ReworkCastFx.Phase.COMMIT,
                10L, 1, InteractionHand.MAIN_HAND, pos, pos, -1, 0, 1f, 0, (short) 0), abyssHeavy);
        helper.assertTrue(commitHeavy.plan().size() == 3, "COMMIT should emit release + delivery + L2 ink texture layers");
        helper.assertTrue(commitHeavy.plan().layers().get(0).delayTicks() == 0, "release layer starts immediately");
        helper.assertTrue(commitHeavy.plan().layers().get(1).delayTicks() >= 2, "heavy + abyss delivery should stagger >= 2 ticks");
        helper.assertTrue(commitHeavy.plan().layers().get(2).eventId().equals("spell.ink.yuan"), "L2 texture should match yuan ink");

        var hitHeavy = WordSpellAudioComposer.composeCast(new ReworkCastFx(session, 2, ReworkCastFx.Phase.HIT,
                12L, 1, InteractionHand.MAIN_HAND, pos, pos, 2, 0, 1f, 0, (short) 0), abyssHeavy);
        var hitRestrainedEcho = WordSpellAudioComposer.composeCast(new ReworkCastFx(session, 3, ReworkCastFx.Phase.HIT,
                12L, 1, InteractionHand.MAIN_HAND, pos, pos, 2, 0, 1f, 0, (short) 0), astralRestrained);
        helper.assertTrue(hitRestrainedEcho.plan().size() == 2, "ECHO should append a delayed resonance tail");
        helper.assertTrue(hitRestrainedEcho.plan().layers().get(0).volume() < hitHeavy.plan().layers().get(0).volume(),
                "RESTRAIN modifier must attenuate volume");
        helper.assertTrue(hitRestrainedEcho.plan().layers().get(0).maxDistance() <= 16.01f,
                "RESTRAIN modifier must tighten maxDistance to <= 16 blocks");
        helper.assertTrue(hitHeavy.plan().layers().get(0).pitch() < hitRestrainedEcho.plan().layers().get(0).pitch(),
                "Abyss+Weight pitch must be lower than Astral pitch");

        // REACH distance, STEADY jitter clamp, BREACH crisp accent, VORTEX pulse, HOLD_CHARGE pitch ramp
        ReworkFxDescriptor reachBreachSteady = sampleDescriptor(MagicIds.Ink.HUN, ReworkWordCatalog.WordKey.PROJECT,
                ReworkWordCatalog.WordKey.STRIKE, List.of(ReworkWordCatalog.WordKey.REACH, ReworkWordCatalog.WordKey.BREACH,
                        ReworkWordCatalog.WordKey.STEADY));
        var hitReachBreach = WordSpellAudioComposer.composeCast(new ReworkCastFx(session, 4, ReworkCastFx.Phase.HIT,
                14L, 1, InteractionHand.MAIN_HAND, pos, pos, 2, 0, 1f, 0, (short) 0), reachBreachSteady);
        helper.assertTrue(hitReachBreach.plan().size() == 3, "BREACH should emit strike + L2 ink texture + crisp accent layer");
        helper.assertTrue(InkTextureSoundCatalog.inspect().isEmpty(), InkTextureSoundCatalog.inspect().toString());
        helper.assertTrue(hitReachBreach.plan().layers().get(0).maxDistance() >= 39.99f,
                "REACH modifier must expand maxDistance to >= 40 blocks");
        helper.assertTrue(hitReachBreach.plan().layers().get(0).pitchJitter() < InkAcousticProfile.of(MagicIds.Ink.HUN).pitchJitter() * 0.6f,
                "STEADY modifier must dampen Chaos ink pitch jitter");

        ReworkFxDescriptor vortexDesc = sampleDescriptor(MagicIds.Ink.JU, ReworkWordCatalog.WordKey.PLACE,
                ReworkWordCatalog.WordKey.STRIKE, List.of(ReworkWordCatalog.WordKey.VORTEX));
        var vortexPulse = WordSpellAudioComposer.composeCast(new ReworkCastFx(session, 5, ReworkCastFx.Phase.PULSE,
                16L, 1, InteractionHand.MAIN_HAND, pos, pos, -1, 0, 0.5f, 0, (short) 0), vortexDesc);
        helper.assertTrue(!vortexPulse.plan().isEmpty(), "VORTEX pulse must emit an acoustic layer");

        var holdCharge = WordSpellAudioComposer.composeCast(new ReworkCastFx(session, 6, ReworkCastFx.Phase.SOUND,
                18L, 1, InteractionHand.MAIN_HAND, pos, pos, -1, 0, 0f, 0,
                (short) ReworkCastFx.Sound.HOLD_CHARGE.ordinal()), abyssHeavy);
        helper.assertTrue(holdCharge.loop() instanceof WordSpellAudioComposer.LoopStart ls
                && ls.targetPitch() > ls.pitch() && ls.rampTicks() > 0,
                "HOLD_CHARGE loop must configure an upward pitch ramp");

        // Hot-reloadable word_mix.json verification (packaged asset + L2 texture override + clean reset)
        try (var mixStream = WordSoundGameTests.class.getResourceAsStream("/assets/forbidden_hex/audio/word_mix.json")) {
            helper.assertTrue(mixStream != null, "Missing packaged audio/word_mix.json");
            String packagedJson = new String(mixStream.readAllBytes(), StandardCharsets.UTF_8);
            var loadRes = WordAudioMixConfig.reloadFromJson(packagedJson);
            helper.assertTrue(loadRes.ok() && loadRes.inkOverrides() == 11 && loadRes.sourceOverrides() == 4 && loadRes.modifierOverrides() >= 30,
                    "Packaged word_mix.json must load cleanly: " + loadRes);
            // Test L2 texture override: active on normal cast, suppressed on RESTRAIN
            String overrideJson = "{\"schema\":1,\"inks\":{\"yuan\":{\"texture_sound\":\"spell.word.press\"}}}";
            var ovRes = WordAudioMixConfig.reloadFromJson(overrideJson);
            helper.assertTrue(ovRes.ok(), "Override word_mix.json must parse cleanly");
            var hitWithTex = WordSpellAudioComposer.composeCast(new ReworkCastFx(session, 7, ReworkCastFx.Phase.HIT,
                    20L, 1, InteractionHand.MAIN_HAND, pos, pos, 2, 0, 1f, 0, (short) 0), abyssHeavy);
            helper.assertTrue(hitWithTex.plan().size() == 2, "Configured ink texture_sound should append L2 layer");
            ReworkFxDescriptor abyssRestrained = sampleDescriptor(MagicIds.Ink.YUAN, ReworkWordCatalog.WordKey.PROJECT,
                    ReworkWordCatalog.WordKey.STRIKE, List.of(ReworkWordCatalog.WordKey.RESTRAIN));
            var hitRestrainedNoTex = WordSpellAudioComposer.composeCast(new ReworkCastFx(session, 8, ReworkCastFx.Phase.HIT,
                    22L, 1, InteractionHand.MAIN_HAND, pos, pos, 2, 0, 1f, 0, (short) 0), abyssRestrained);
            helper.assertTrue(hitRestrainedNoTex.plan().size() == 1, "RESTRAIN must suppress L2 ink texture layer");
        } catch (Exception ex) {
            throw new RuntimeException("word_mix.json test failed", ex);
        } finally {
            WordAudioMixConfig.resetToDefaults();
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void sound_budget_planner_delays_coalesces_and_preempts(GameTestHelper helper) {
        SoundBudgetPlanner<String> planner = new SoundBudgetPlanner<>(10);
        List<String> launched = new ArrayList<>();
        List<String> stopped = new ArrayList<>();
        Vec3 listener = Vec3.ZERO;

        // 1. Coalescing: 3 hits with the same key in same tick should emit only 1
        SoundLayer hit = SoundLayer.builder("spell.word.strike", listener)
                .priority(SoundPriority.NORMAL).coalesce("same_hit", 2).build();
        planner.submit(SoundCuePlan.of(hit, hit, hit), 100L, listener, 2, 0,
                (layer, now) -> { String id = layer.eventId() + "@" + now; launched.add(id); return id; },
                stopped::add);
        helper.assertTrue(launched.size() == 1, "Expected 1 coalesced hit, got " + launched.size());
        helper.assertTrue(planner.totalCoalesced() == 2, "Expected 2 coalesced hits");

        // 2. Priority preemption: fill voice cap (2), then submit CRITICAL -> should evict NORMAL
        SoundLayer normal2 = SoundLayer.builder("spell.word.project", new Vec3(5, 0, 0))
                .priority(SoundPriority.NORMAL).build();
        SoundLayer critical = SoundLayer.builder("spell.word.ward_break", listener)
                .priority(SoundPriority.CRITICAL).build();
        planner.submit(SoundCuePlan.of(normal2, critical), 100L, listener, 2, 0,
                (layer, now) -> { String id = layer.eventId() + "@" + now; launched.add(id); return id; },
                stopped::add);
        helper.assertTrue(planner.totalPreempted() == 1, "CRITICAL should preempt a lower-priority voice");
        helper.assertTrue(stopped.size() == 1 && stopped.get(0).startsWith("spell.word.project"),
                "Farthest lower-priority voice should be evicted first");

        // 3. Delayed layer fires on due tick
        SoundLayer delayed = SoundLayer.builder("spell.word.blast", listener)
                .delay(3).priority(SoundPriority.IMPORTANT).build();
        planner.submit(SoundCuePlan.of(delayed), 100L, listener, 4, 0,
                (layer, now) -> { String id = layer.eventId() + "@" + now; launched.add(id); return id; },
                stopped::add);
        helper.assertTrue(planner.pendingLayerCount() == 1, "Delayed layer should be queued");
        planner.tick(102L, listener, 4, 0,
                (layer, now) -> { String id = layer.eventId() + "@" + now; launched.add(id); return id; },
                stopped::add);
        helper.assertTrue(planner.pendingLayerCount() == 1, "Delayed layer should not fire early");
        planner.tick(103L, listener, 4, 0,
                (layer, now) -> { String id = layer.eventId() + "@" + now; launched.add(id); return id; },
                stopped::add);
        helper.assertTrue(planner.pendingLayerCount() == 0 && launched.stream().anyMatch(s -> s.equals("spell.word.blast@103")),
                "Delayed layer must fire on tick 103");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void mod_audio_composers_and_catalog_cover_all_subsystems(GameTestHelper helper) throws Exception {
        helper.assertTrue(ModAudioCatalog.all().size() >= 250, "Catalog should index all mod sound events");
        var soundsJson = json("/assets/forbidden_hex/sounds.json");
        var catalogSet = new java.util.HashSet<>(ModAudioCatalog.all());
        for (ResourceLocation id : ModAudioCatalog.all()) {
            helper.assertTrue(BuiltInRegistries.SOUND_EVENT.containsKey(id), "Catalog sound not registered: " + id);
            helper.assertTrue(soundsJson.has(id.getPath()), "Catalog sound missing from sounds.json: " + id);
        }
        // Verify every public RegistrySupplier<SoundEvent> declared in AkaishiForbiddenSounds is indexed in ModAudioCatalog
        for (var field : AkaishiForbiddenSounds.class.getFields()) {
            if (dev.architectury.registry.registries.RegistrySupplier.class.isAssignableFrom(field.getType())) {
                var supplier = (dev.architectury.registry.registries.RegistrySupplier<?>) field.get(null);
                helper.assertTrue(catalogSet.contains(supplier.getId()),
                        "AkaishiForbiddenSounds." + field.getName() + " missing from ModAudioCatalog");
            }
        }

        // Ancient spell priority (with and without explicit phase)
        var ancientCrit = AncientSpellAudioComposer.compose("death_mark_detonate", Vec3.ZERO, AncientSpellFx.Phase.HIT);
        helper.assertTrue(ancientCrit.size() == 1 && ancientCrit.layers().get(0).priority() == SoundPriority.CRITICAL,
                "Ancient detonate cue should be CRITICAL");
        var ancientInferred = AncientSpellAudioComposer.compose("meteor_warning", Vec3.ZERO);
        helper.assertTrue(ancientInferred.size() == 1 && ancientInferred.layers().get(0).priority() == SoundPriority.CRITICAL,
                "Ancient warning cue without explicit phase should infer CRITICAL");

        // Boss priority & range (including vanilla roar/growl)
        var bossWarn = BossAudioComposer.compose(AkaishiForbiddenSounds.AGAITOLOS_SFX_SWEEP_WARN.get(), Vec3.ZERO, 1.35f, 1f);
        helper.assertTrue(bossWarn.layers().get(0).priority() == SoundPriority.CRITICAL
                && bossWarn.layers().get(0).source() == SoundSource.HOSTILE
                && !bossWarn.layers().get(0).respectSpellVolume(),
                "Boss warn should be CRITICAL HOSTILE and independent of spell volume toggle");
        var bossRoar = BossAudioComposer.compose(SoundEvents.ENDER_DRAGON_GROWL, Vec3.ZERO, 1.35f, 1f);
        helper.assertTrue(bossRoar.layers().get(0).priority() == SoundPriority.CRITICAL,
                "Boss growl/roar should be CRITICAL");

        // Ritual, Equipment, Block interaction, Ambient/Weather local, UI
        var ritualBacklash = WorldAndUiAudioComposer.ritual(AkaishiForbiddenSounds.RITUAL_BACKLASH.get(), BlockPos.ZERO, true);
        helper.assertTrue(ritualBacklash.layers().get(0).priority() == SoundPriority.CRITICAL, "Ritual backlash should be CRITICAL");
        var ritualMeteor = WorldAndUiAudioComposer.ritualCue(SoundEvents.BASALT_BREAK, BlockPos.ZERO, 1.5f, 0.8f, true);
        helper.assertTrue(ritualMeteor.layers().get(0).priority() == SoundPriority.CRITICAL, "Ritual cue critical should be CRITICAL");
        var blockSplash = WorldAndUiAudioComposer.blockInteraction(SoundEvents.BUCKET_EMPTY, BlockPos.ZERO, 1.0f, 1.0f);
        helper.assertTrue(blockSplash.layers().get(0).priority() == SoundPriority.NORMAL && blockSplash.layers().get(0).coalesceKey() != null,
                "Block interaction should be NORMAL with coalescing");
        var equipWork = WorldAndUiAudioComposer.equipment(AkaishiForbiddenSounds.EQUIPMENT_MANUAL_CRUSHER_WORK.get(), BlockPos.ZERO, 0.8f, false);
        helper.assertTrue(equipWork.layers().get(0).priority() == SoundPriority.AMBIENT && equipWork.layers().get(0).coalesceKey() != null,
                "Equipment work sound should be AMBIENT with coalescing");
        var ambientLocal = WorldAndUiAudioComposer.ambientLocal(SoundEvents.AMETHYST_BLOCK_CHIME, Vec3.ZERO, 0.1f, 0.9f, "test");
        helper.assertTrue(ambientLocal.layers().get(0).source() == SoundSource.AMBIENT
                && ambientLocal.layers().get(0).priority() == SoundPriority.AMBIENT,
                "Ambient local sound should use AMBIENT source and priority");
        var weatherLocal = WorldAndUiAudioComposer.weatherLocal(SoundEvents.WEATHER_RAIN, Vec3.ZERO, 0.3f, 0.72f);
        helper.assertTrue(weatherLocal.layers().get(0).source() == SoundSource.WEATHER,
                "Weather local sound should use WEATHER source");
        var uiReject = WorldAndUiAudioComposer.ui(AkaishiForbiddenSounds.WORD_UI_REJECT.get(), true);
        helper.assertTrue(uiReject.layers().get(0).isRelativeUi() && uiReject.layers().get(0).priority() == SoundPriority.CRITICAL,
                "UI reject should be relative UI + CRITICAL");

        // Entity combat, familiar & weapon impact
        var shadowSkill = EntityCombatAudioComposer.hostileSkill(SoundEvents.ENDERMAN_TELEPORT, Vec3.ZERO, 0.6f, 1.2f, true);
        helper.assertTrue(shadowSkill.layers().get(0).source() == SoundSource.HOSTILE
                && shadowSkill.layers().get(0).priority() == SoundPriority.IMPORTANT,
                "High-priority hostile skill should be IMPORTANT HOSTILE");
        var mobHit = EntityCombatAudioComposer.mobAttack(SoundEvents.ZOGLIN_ATTACK, SoundSource.HOSTILE, Vec3.ZERO, 1.0f, 0.8f);
        helper.assertTrue(mobHit.layers().get(0).source() == SoundSource.HOSTILE
                && mobHit.layers().get(0).priority() == SoundPriority.NORMAL,
                "Mob attack should be NORMAL HOSTILE");
        var familiarSkill = EntityCombatAudioComposer.familiarAction(SoundEvents.BAT_AMBIENT, Vec3.ZERO, 0.7f, 1.0f);
        helper.assertTrue(familiarSkill.layers().get(0).source() == SoundSource.NEUTRAL
                && familiarSkill.layers().get(0).priority() == SoundPriority.NORMAL,
                "Familiar action should be NORMAL NEUTRAL");
        var weaponHit = EntityCombatAudioComposer.weaponImpact(SoundEvents.IRON_GOLEM_ATTACK, Vec3.ZERO, 0.7f, 0.85f);
        helper.assertTrue(weaponHit.layers().get(0).source() == SoundSource.PLAYERS
                && weaponHit.layers().get(0).priority() == SoundPriority.IMPORTANT
                && !weaponHit.layers().get(0).respectSpellVolume(),
                "Weapon impact should be IMPORTANT PLAYERS independent of spell volume");

        // S2C packet round-trip
        SoundCuePlan combined = SoundCuePlan.builder().addAll(bossWarn).addAll(ritualBacklash)
                .addAll(equipWork).addAll(shadowSkill).build();
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ModSoundRouter.encode(buf, combined);
            SoundCuePlan decoded = ModSoundRouter.decode(buf);
            helper.assertTrue(decoded.size() == combined.size(), "Round-trip layer count mismatch");
            helper.assertTrue(decoded.layers().get(0).soundId().equals(bossWarn.layers().get(0).soundId()),
                    "Round-trip soundId mismatch");
            helper.assertTrue(decoded.layers().get(0).priority() == SoundPriority.CRITICAL,
                    "Round-trip priority mismatch");
        } finally {
            buf.release();
        }
        helper.succeed();
    }

    private static ReworkFxDescriptor sampleDescriptor(String ink, ReworkWordCatalog.WordKey delivery,
                                                       ReworkWordCatalog.WordKey effect, List<ReworkWordCatalog.WordKey> extras) {
        List<ReworkFxDescriptor.WordCue> words = new ArrayList<>();
        words.add(ReworkFxDescriptor.wordCue(delivery.word()));
        words.add(ReworkFxDescriptor.wordCue(effect.word()));
        for (var extra : extras) words.add(ReworkFxDescriptor.wordCue(extra.word()));
        var eff = new ReworkFxDescriptor.Effect(effect.word().id(), effect.word().traits().layer(), ink,
                ReworkFxDescriptor.texture(ink), ReworkFxDescriptor.darkBody(ink), 0, null, null, 0);
        return new ReworkFxDescriptor("test", "tip", "handle", "core", delivery.label(),
                List.of(), List.of(), List.of(), List.of(eff), 6, words, Map.of(effect.word().id(), ink), false);
    }

    private static com.google.gson.JsonObject json(String path) throws Exception {
        var stream = WordSoundGameTests.class.getResourceAsStream(path);
        if (stream == null) throw new IllegalStateException("Missing " + path);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
