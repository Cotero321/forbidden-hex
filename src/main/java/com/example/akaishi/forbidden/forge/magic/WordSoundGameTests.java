package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.SpellSoundCatalog;
import com.example.akaishi.forbidden.sound.WordSoundCatalog;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;

/** 词魔法音效（spell.word.*）的注册、声音表、字幕键与 OGG 资源一致性。听感与实机播放另行验收。 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class WordSoundGameTests {
    private WordSoundGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void word_sounds_are_registered_and_playable(GameTestHelper helper) throws Exception {
        helper.assertTrue(WordSoundCatalog.inspect().isEmpty(), WordSoundCatalog.inspect().toString());
        helper.assertTrue(WordSoundCatalog.cues().size() == 67, "Expected 67 word sound cues");
        var legacy = new HashSet<>(SpellSoundCatalog.events());
        var sounds = json("/assets/forbidden_hex/sounds.json");
        var zh = json("/assets/forbidden_hex/lang/zh_cn.json");
        var en = json("/assets/forbidden_hex/lang/en_us.json");
        for (String event : WordSoundCatalog.events()) {
            helper.assertTrue(!legacy.contains(event), "Word sound clashes with legacy event " + event);
            helper.assertTrue(AkaishiForbiddenSounds.spell(event) != null, "Unregistered sound " + event);
            helper.assertTrue(sounds.has(event), "Missing sound definition " + event);
            var definition = sounds.getAsJsonObject(event);
            String subtitle = definition.get("subtitle").getAsString();
            helper.assertTrue(zh.has(subtitle) && en.has(subtitle), "Missing subtitle " + subtitle);
            var entries = definition.getAsJsonArray("sounds");
            helper.assertTrue(entries.size() == 1, "Expected one file for " + event);
            ResourceLocation id = new ResourceLocation(entries.get(0).getAsJsonObject().get("name").getAsString());
            helper.assertTrue(id.getPath().startsWith("spell/word/"), "Unexpected path " + id);
            try (var audio = WordSoundGameTests.class.getResourceAsStream("/assets/" + id.getNamespace() + "/sounds/" + id.getPath() + ".ogg")) {
                helper.assertTrue(audio != null, "Missing OGG " + id);
                helper.assertTrue(audio.read() == 'O' && audio.read() == 'g' && audio.read() == 'g' && audio.read() == 'S',
                        "Invalid OGG container " + id);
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

    private static com.google.gson.JsonObject json(String path) throws Exception {
        var stream = WordSoundGameTests.class.getResourceAsStream(path);
        if (stream == null) throw new IllegalStateException("Missing " + path);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
