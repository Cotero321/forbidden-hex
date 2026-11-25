package com.example.akaishi.forbidden.forge.sound;

import com.example.akaishi.forbidden.block.AkaishiMotherAltarBlocks;
import com.example.akaishi.forbidden.block.entity.AkaishiMotherAltarBlockEntity;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class AltarSoundGameTests {
    private AltarSoundGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void altar_audio_resources_and_subtitles(GameTestHelper helper) throws Exception {
        var sounds = readJson("sounds.json");
        var chinese = readJson("lang/zh_cn.json");
        var english = readJson("lang/en_us.json");
        for (String event : List.of("void_heartbeat", "void_whisper", "unnameable_whisper", "life_fusion_anvil_hum")) {
            helper.assertTrue(BuiltInRegistries.SOUND_EVENT.containsKey(new ResourceLocation("forbidden_hex", event)),
                    "Unregistered altar sound: " + event);
            var row = sounds.getAsJsonObject(event);
            helper.assertTrue(row != null, "Missing sound mapping: " + event);
            String subtitle = row.get("subtitle").getAsString();
            helper.assertTrue(chinese.has(subtitle) && english.has(subtitle), "Missing subtitle: " + subtitle);
            for (var sound : row.getAsJsonArray("sounds")) {
                var id = new ResourceLocation(sound.getAsJsonObject().get("name").getAsString());
                try (var stream = AltarSoundGameTests.class.getResourceAsStream(
                        "/assets/" + id.getNamespace() + "/sounds/" + id.getPath() + ".ogg")) {
                    helper.assertTrue(stream != null, "Missing audio: " + id);
                    helper.assertTrue(stream.read() == 'O' && stream.read() == 'g' && stream.read() == 'g'
                            && stream.read() == 'S', "Invalid OGG: " + id);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ambience_is_transient_and_drain_sound_is_bounded(GameTestHelper helper) {
        var altar = new AkaishiMotherAltarBlockEntity(BlockPos.ZERO,
                AkaishiMotherAltarBlocks.CHISHI_MOTHER_ALTAR.get().defaultBlockState());
        helper.assertTrue(altar.allowDrainSound(100), "First drain sound rejected");
        helper.assertTrue(!altar.allowDrainSound(100) && !altar.allowDrainSound(129), "Drain sounds overlap");
        helper.assertTrue(altar.allowDrainSound(130), "Drain sound failed to resume at 30 ticks");
        helper.assertTrue(altar.allowDrainSound(10), "Clock rollback silenced altar indefinitely");
        var tag = new CompoundTag();
        for (int input : new int[]{-1, 0, 1, 2, 3}) {
            tag.putInt("AltarAmbience", input);
            altar.load(tag);
            helper.assertTrue(altar.clientAmbienceMode() == Math.max(0, Math.min(2, input)), "Unbounded client mode");
            helper.assertTrue(!altar.saveWithoutMetadata().contains("AltarAmbience"), "Presentation leaked into save");
        }
        altar.load(new CompoundTag());
        helper.assertTrue(altar.clientAmbienceMode() == 0, "Missing mode must be silent");
        helper.assertTrue(altar.getUpdateTag().contains("AltarAmbience"), "Chunk update lacks presentation mode");
        helper.succeed();
    }

    private static com.google.gson.JsonObject readJson(String path) throws Exception {
        var stream = AltarSoundGameTests.class.getResourceAsStream("/assets/forbidden_hex/" + path);
        if (stream == null) throw new IllegalStateException("Missing " + path);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
