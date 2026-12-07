package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.AncientSpellSoundCatalog;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class AncientSpellSoundGameTests {
    private AncientSpellSoundGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void adopted_ancient_spell_cues_have_registered_resources(GameTestHelper helper) throws Exception {
        var stream = AncientSpellSoundGameTests.class.getResourceAsStream("/assets/forbidden_hex/sounds.json");
        helper.assertTrue(stream != null, "Missing sounds.json");
        com.google.gson.JsonObject json;
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            json = JsonParser.parseReader(reader).getAsJsonObject();
        }
        helper.assertTrue(AncientSpellSoundCatalog.cues().size() == 158, "Unexpected ancient cue count");

        for (String cue : AncientSpellSoundCatalog.cues()) {
            String eventId = AncientSpellSoundCatalog.eventId(cue);
            helper.assertTrue(AkaishiForbiddenSounds.spell(eventId) != null, "Unregistered sound " + eventId);
            helper.assertTrue(json.has(eventId), "Missing sound definition " + eventId);
            var sound = json.getAsJsonObject(eventId).getAsJsonArray("sounds").get(0);
            ResourceLocation file = new ResourceLocation(sound.isJsonPrimitive()
                    ? sound.getAsString() : sound.getAsJsonObject().get("name").getAsString());
            try (var audio = AncientSpellSoundGameTests.class.getResourceAsStream("/assets/" + file.getNamespace()
                    + "/sounds/" + file.getPath() + ".ogg")) {
                helper.assertTrue(audio != null, "Missing OGG " + file);
                helper.assertTrue(audio.read() == 'O' && audio.read() == 'g' && audio.read() == 'g'
                        && audio.read() == 'S', "Invalid OGG container " + file);
            }
        }
        helper.succeed();
    }
}
