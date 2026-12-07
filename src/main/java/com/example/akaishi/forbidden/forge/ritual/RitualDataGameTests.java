package com.example.akaishi.forbidden.forge.ritual;

import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.ritual.data.RitualDefinitionParser;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** 仪式数据包：内置仪式必须能被解析器接受，常见的坏数据必须被拒绝。 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class RitualDataGameTests {
    private RitualDataGameTests() { }

    private static ResourceLocation id(String path) {
        return new ResourceLocation("forbidden_hex", path);
    }

    private static JsonElement load(String path) throws Exception {
        String resource = "/data/forbidden_hex/rituals/" + path + ".json";
        try (InputStream in = RitualDataGameTests.class.getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException("Missing resource " + resource);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    private static RitualDefinition parseBuiltIn(String path) throws Exception {
        return RitualDefinitionParser.parse(id(path), load(path), RitualDefinitionParser.BUILT_IN);
    }

    private static boolean rejects(String json) {
        try {
            RitualDefinitionParser.parse(id("bad"), JsonParser.parseString(json), RitualDefinitionParser.BUILT_IN);
            return false;
        } catch (RitualDefinitionParser.RitualDataException expected) {
            return true;
        }
    }

    private static final String VALID_STAGE =
            "{\"duration_s\":10,\"energy_per_s\":2,\"offerings\":[{\"type\":\"item\",\"id\":\"minecraft:bone_meal\",\"count\":1}]}";
    private static final String VALID_OUTCOME = "{\"type\":\"set_time\",\"time\":1000}";

    private static String ritual(String extraTop, String stage, String outcome) {
        return "{\"category\":\"overworld\",\"center_item\":\"minecraft:bell\",\"success\":{\"base\":0.5}," + extraTop
                + "\"stages\":[" + stage + "],\"outcomes\":[" + outcome + "]}";
    }

    @GameTest(template = "source_altar_empty")
    public static void builtInRitualsParse(GameTestHelper helper) throws Exception {
        RitualDefinition white = parseBuiltIn("white_skip_night");
        RitualDefinition red = parseBuiltIn("red_summon_lightning");
        RitualDefinition ender = parseBuiltIn("ender_return_to_respawn");
        RitualDefinition chimera = parseBuiltIn("summon_chimera");
        helper.assertTrue(white.category() == RitualCategory.OVERWORLD, "white category " + white.category());
        helper.assertTrue(red.category() == RitualCategory.NETHER, "red category " + red.category());
        helper.assertTrue(ender.category() == RitualCategory.END, "ender category " + ender.category());
        helper.assertTrue(white.stages().size() == 2, "white stages " + white.stages().size());
        helper.assertTrue(red.stages().size() == 2, "red stages " + red.stages().size());
        helper.assertTrue(ender.stages().size() == 2, "ender stages " + ender.stages().size());
        helper.assertTrue(white.centerItem().toString().equals("minecraft:bell"), "white center " + white.centerItem());
        helper.assertTrue(red.centerItem().toString().equals("minecraft:lightning_rod"), "red center " + red.centerItem());
        helper.assertTrue(ender.centerItem().toString().equals("minecraft:ender_eye"), "ender center " + ender.centerItem());
        helper.assertTrue(chimera.category() == RitualCategory.OVERWORLD
                        && chimera.centerItem().toString().equals("minecraft:nether_star")
                        && chimera.unlockKey().equals(id("codex/chimera"))
                        && chimera.outcomes().equals(List.of(new RitualDefinition.Outcome.SummonChimera())),
                "Chimera rite needs the intended offering, knowledge and outcome");
        helper.assertTrue(RitualDefinitionParser.identityConflicts(List.of(white, red, ender, chimera)).isEmpty(),
                "Built-in rituals conflict");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void sanityCheckHelperAcceptsValid(GameTestHelper helper) {
        helper.assertTrue(!rejects(ritual("", VALID_STAGE, VALID_OUTCOME)), "baseline ritual must be accepted");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void badDataIsRejected(GameTestHelper helper) {
        helper.assertTrue(rejects(ritual("\"typo_field\":1,", VALID_STAGE, VALID_OUTCOME)), "unknown top-level field");
        helper.assertTrue(rejects(ritual("", VALID_STAGE.replace("minecraft:bone_meal", "minecraft:no_such_item"), VALID_OUTCOME)),
                "unknown item");
        helper.assertTrue(rejects(ritual("", VALID_STAGE.replace("\"duration_s\":10", "\"duration_s\":0"), VALID_OUTCOME)),
                "duration out of range");
        helper.assertTrue(rejects(ritual("", VALID_STAGE, "{\"type\":\"explode\"}")), "unknown outcome type");
        String summon = "{\"type\":\"summon_chimera\"}";
        helper.assertTrue(rejects(ritual("", VALID_STAGE, summon + "," + summon)), "duplicate Chimera outcome accepted");
        helper.assertTrue(rejects(ritual("", VALID_STAGE, VALID_OUTCOME + "," + summon)), "mixed Chimera outcome accepted");
        helper.assertTrue(rejects(ritual("", VALID_STAGE, "{\"type\":\"set_time\",\"time\":99999}")), "time out of range");
        helper.assertTrue(rejects(ritual("", "", VALID_OUTCOME)), "no stages");
        helper.assertTrue(rejects(ritual("", VALID_STAGE.replace("\"count\":1", "\"count\":9"), VALID_OUTCOME)),
                "more item offerings than pedestals");
        helper.assertTrue(rejects(ritual("\"conditions\":{\"time\":\"dusk\"},", VALID_STAGE, VALID_OUTCOME)), "bad time condition");
        helper.assertTrue(rejects(ritual("\"conditions\":{\"start_only\":[\"time\"]},", VALID_STAGE, VALID_OUTCOME)),
                "start_only names an unset condition");
        helper.assertTrue(rejects(ritual("", VALID_STAGE, VALID_OUTCOME).replace("\"center_item\":\"minecraft:bell\",", "")),
                "missing center_item");
        helper.assertTrue(rejects(ritual("", VALID_STAGE, VALID_OUTCOME).replace("minecraft:bell", "minecraft:no_such_item")),
                "unknown center_item");
        helper.assertTrue(rejects("{\"category\":\"purple\",\"center_item\":\"minecraft:bell\",\"success\":{\"base\":0.5},\"stages\":[" + VALID_STAGE
                + "],\"outcomes\":[" + VALID_OUTCOME + "]}"), "unknown category");
        helper.assertTrue(rejects("{\"id\":\"forbidden_hex:other\",\"category\":\"overworld\",\"center_item\":\"minecraft:bell\",\"success\":{\"base\":0.5},\"stages\":["
                + VALID_STAGE + "],\"outcomes\":[" + VALID_OUTCOME + "]}"), "declared id differs from file id");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void identicalIdentitiesConflict(GameTestHelper helper) {
        RitualDefinition a = RitualDefinitionParser.parse(id("conflict_a"),
                JsonParser.parseString(ritual("", VALID_STAGE, VALID_OUTCOME)), RitualDefinitionParser.BUILT_IN);
        // 阶段时长、源能、产出不同，但识别组合相同
        RitualDefinition b = RitualDefinitionParser.parse(id("conflict_b"), JsonParser.parseString(ritual("\"san_loss\":9,",
                VALID_STAGE.replace("\"duration_s\":10", "\"duration_s\":3"), VALID_OUTCOME)), RitualDefinitionParser.BUILT_IN);
        RitualDefinition otherCenter = RitualDefinitionParser.parse(id("conflict_clock"),
                JsonParser.parseString(ritual("", VALID_STAGE, VALID_OUTCOME).replace("minecraft:bell", "minecraft:clock")),
                RitualDefinitionParser.BUILT_IN);
        RitualDefinition otherItems = RitualDefinitionParser.parse(id("conflict_two"),
                JsonParser.parseString(ritual("", VALID_STAGE.replace("\"count\":1", "\"count\":2"), VALID_OUTCOME)),
                RitualDefinitionParser.BUILT_IN);
        Map<ResourceLocation, List<ResourceLocation>> conflicts =
                RitualDefinitionParser.identityConflicts(List.of(a, b, otherCenter, otherItems));
        helper.assertTrue(conflicts.keySet().equals(java.util.Set.of(a.id(), b.id())), "Conflicts " + conflicts.keySet());
        helper.assertTrue(conflicts.get(a.id()).equals(List.of(b.id())), "Conflict partner of a " + conflicts.get(a.id()));
        helper.succeed();
    }
}
