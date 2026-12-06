package com.example.akaishi.forbidden.cinematic.validate;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class CinematicContractGameTests {
    private static final ResourceLocation ID = new ResourceLocation("forbidden_hex", "test/contract");
    private static final String DEFINITION = """
            {
              "type":"execution", "animation":"forbidden_hex:fixture", "clip":"main",
              "duration_ticks":20, "roles":{"boss":{},"victim":{}},
              "viewers":["prison_all","victim"],
              "events":[{"tick":10,"type":"custom","name":"land"},{"tick":10,"type":"release"}],
              "branches":{"short":{"from_event":"land","clip":"short","duration_ticks":5,
                                   "events":[{"tick":5,"type":"release"}]}},
              "end":{"victim_offset":[1,0,0]}
            }
            """;
    private static final String PRESENTATION = """
            {"geo":"forbidden_hex:geo/cinematic/fixture.geo.json","camera_bone":"cg_camera","lens_bone":"cg_lens"}
            """;
    private static final String STAGE = """
            {"format_version":"1.12.0","minecraft:geometry":[
              {"description":{"identifier":"geometry.fixture","texture_width":16,"texture_height":16},
               "bones":[
                {"name":"cg_root","pivot":[0,0,0]},
                {"name":"cg_camera","parent":"cg_root","pivot":[0,0,0]},
                {"name":"cg_lens","parent":"cg_root","pivot":[0,0,0]},
                {"name":"victim_root","parent":"cg_root","pivot":[-16,0,0]}
               ]}
            ]}
            """;
    private static final String ANIMATION = """
            {"animations":{
              "main":{"animation_length":1,
                      "timeline":{"0.5":"cam_cut; event:land; event:release;"},
                      "bones":{
                        "cg_camera":{"position":{"0":[0,0,0],"0.5":[-16,0,0]}},
                        "cg_lens":{"position":[-70,0,0]},
                        "victim_root":{"position":{"0.5":[0,0,0]}},
                        "head":{"rotation":[5,0,0]}
                      }},
              "short":{"animation_length":0.25,"timeline":{"0.25":"event:release;"}}
            }}
            """;

    private CinematicContractGameTests() {
    }

    @GameTest(template = "brewing_empty")
    public static void cinematic_contract_accepts_paired_clips_and_model(GameTestHelper helper) throws IOException {
        List<String> errors = check(DEFINITION, STAGE, ANIMATION, "head");
        helper.assertTrue(errors.isEmpty(), errors.toString());
        CinematicContractCheck.checkBossModel(CinematicContractGameTests.class.getClassLoader(),
                "com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosModel");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void cinematic_contract_rejects_stage_bones_and_model_override(GameTestHelper helper) throws IOException {
        for (String forbidden : List.of("cg_camera", "cg_lens", "cg_root", "victim_head", "mount_target")) {
            assertError(helper, check(DEFINITION, STAGE, ANIMATION, forbidden),
                    "BOSS render geo contains stage bone " + forbidden);
        }

        ClassLoader classes = CinematicContractGameTests.class.getClassLoader();
        CinematicContractCheck.inspectModelClass(classes, Overload.class.getName().replace('.', '/'));
        try {
            CinematicContractCheck.inspectModelClass(classes, DisallowedOverride.class.getName().replace('.', '/'));
            helper.fail("An override returning false must also be rejected");
        } catch (IllegalArgumentException ex) {
            helper.assertTrue(ex.getMessage().contains("overrides crashIfBoneMissing()"), ex.getMessage());
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void cinematic_contract_rejects_invalid_timeline(GameTestHelper helper) {
        var wrongTick = check(DEFINITION, STAGE, ANIMATION.replace(
                "cam_cut; event:land; event:release;", "cam_cut; event:release;")
                .replace("\"0.5\":\"cam_cut", "\"0.45\":\"event:land;\",\"0.5\":\"cam_cut"), "head");
        assertError(helper, wrongTick, "missing event:land; at tick 10");
        assertError(helper, wrongTick, "unexpected event:land; at tick 9");
        assertError(helper, check(DEFINITION, STAGE,
                ANIMATION.replace("event:land;", "event:land; event:land;"), "head"), "duplicate event:land;");
        assertError(helper, check(DEFINITION, STAGE,
                ANIMATION.replace("\"0.25\":\"event:release;\"", "\"0.2\":\"event:release;\""), "head"),
                "short: missing event:release; at tick 5");
        assertError(helper, check(DEFINITION, STAGE,
                ANIMATION.replace("\"animation_length\":1", "\"animation_length\":1.05"), "head"),
                "must equal duration_ticks 20");
        assertError(helper, check(DEFINITION, STAGE, ANIMATION.replace(
                "\"0.5\":[-16,0,0]", "\"0.55\":[-16,0,0]"), "head"), "needs a camera or lens keyframe");
        assertError(helper, check(DEFINITION, STAGE,
                ANIMATION.replace("\"victim_root\":{\"position\"", "\"victim_root\":{\"timeline\":{\"0.5\":\"cam_cut;\"},\"position\""), "head"),
                "victim_root: put instructions in the clip timeline");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void cinematic_contract_rejects_invalid_viewers_and_stage_tracks(GameTestHelper helper) {
        assertError(helper, check(DEFINITION.replace("\"prison_all\",\"victim\"", "\"killer\""), STAGE, ANIMATION, "head"),
                "viewers: unknown selector killer");
        assertError(helper, check(DEFINITION, STAGE,
                ANIMATION.replace("[-16,0,0]", "[\"query.anim_time\",0,0]"), "head"),
                "cg_camera.position.x: expected a finite baked numeric keyframe");
        assertError(helper, check(DEFINITION, STAGE,
                ANIMATION.replace("[5,0,0]", "[\"query.anim_time\",0,0]"), "head"),
                "head.rotation.x: expected a finite baked numeric keyframe");
        assertError(helper, check(DEFINITION, STAGE.replace("\"cg_lens\",\"parent\":\"cg_root\"",
                "\"cg_lens\",\"parent\":\"cg_camera\""), ANIMATION, "head"), "cg_lens must be a direct child");
        assertError(helper, check(DEFINITION, STAGE, ANIMATION.replace("[-16,0,0]", "[-528,0,0]"), "head"),
                "camera exceeds 32 blocks");
        assertError(helper, check(DEFINITION.replace("[1,0,0]", "[2,0,0]"), STAGE, ANIMATION, "head"),
                "differs from final victim_root");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void intro_contract_pairs_the_contact_bone_and_nearby_sound(GameTestHelper helper) {
        var definition = json("""
                {"type":"intro","animation":"forbidden_hex:fixture","clip":"intro","duration_ticks":440,
                 "roles":{"boss":{"required":true}},"viewers":["prison_all"],
                 "events":[
                   {"tick":0,"type":"custom","name":"respawn_begin","mandatory":true},
                   {"tick":0,"type":"sound","name":"court_ignite_sfx","sound":"forbidden_hex:fixture","audience":"nearby"},
                   {"tick":118,"type":"sound","name":"right_step_1","sound":"forbidden_hex:fixture","audience":"nearby"},
                   {"tick":150,"type":"sound","name":"left_step_1","sound":"forbidden_hex:fixture","audience":"nearby"},
                   {"tick":160,"type":"custom","name":"rift_open"},
                   {"tick":182,"type":"sound","name":"right_step_2","sound":"forbidden_hex:fixture","audience":"nearby"},
                   {"tick":188,"type":"custom","name":"scythe_flight"},
                   {"tick":214,"type":"sound","name":"left_step_2","sound":"forbidden_hex:fixture","audience":"nearby"},
                   {"tick":238,"type":"sound","name":"right_step_3","sound":"forbidden_hex:fixture","audience":"nearby"},
                   {"tick":240,"type":"sound","name":"scythe_catch","sound":"forbidden_hex:fixture","audience":"nearby"},
                   {"tick":290,"type":"custom","name":"scythe_contact"},
                   {"tick":290,"type":"sound","name":"scythe_set_sfx","sound":"forbidden_hex:fixture","audience":"nearby"},
                   {"tick":292,"type":"custom","name":"court_wave"},
                   {"tick":370,"type":"custom","name":"banner_cue"},
                   {"tick":440,"type":"release","mandatory":true}
                 ]}
                """);
        ResourceLocation id = new ResourceLocation("forbidden_hex", "agaitolos/intro");
        var presentation = json("""
                {"geo":"forbidden_hex:geo/cinematic/agaitolos_stage.geo.json","camera_bone":"cg_camera",
                 "blend_out_ticks":10,"subtitles":[
                   {"tick":16,"until":78,"key":"cinematic.forbidden_hex.agaitolos.intro.line1"},
                   {"tick":86,"until":158,"key":"cinematic.forbidden_hex.agaitolos.intro.line2"},
                   {"tick":312,"until":364,"key":"cinematic.forbidden_hex.agaitolos.intro.line3"}
                 ]}
                """);
        var geo = json(STAGE.replace("""
                {"name":"victim_root","parent":"cg_root","pivot":[-16,0,0]}
                """.strip(), """
                {"name":"cg_scythe_contact","parent":"cg_root","pivot":[0,0,0]},
                {"name":"cg_actor_origin","parent":"cg_root","pivot":[0,0,0]},
                {"name":"cg_flight_grip","parent":"cg_root","pivot":[0,0,0]},
                {"name":"cg_crown_top","parent":"cg_root","pivot":[0,0,0]},
                {"name":"cg_eye_center","parent":"cg_root","pivot":[0,0,0]},
                {"name":"cg_grip_anchor","parent":"cg_root","pivot":[0,0,0]},
                {"name":"cg_blade_envelope","parent":"cg_root","pivot":[0,0,0]}
                """));
        var clips = json("""
                {"animations":{"intro":{"animation_length":22,
                  "timeline":{"0":"event:respawn_begin; event:court_ignite_sfx;",
                              "5.9":"event:right_step_1;","7.5":"event:left_step_1;",
                              "8":"event:rift_open;","9.1":"event:right_step_2;","9.4":"event:scythe_flight;",
                              "10.7":"event:left_step_2;","11.9":"event:right_step_3;","12":"event:scythe_catch;",
                              "14.5":"event:scythe_contact; event:scythe_set_sfx;","14.6":"event:court_wave;",
                              "18.5":"event:banner_cue;","22":"event:release;"}
                }}}
                """);
        var valid = CinematicContractCheck.check(id, definition, presentation, geo, clips, Map.of());
        helper.assertTrue(valid.isEmpty(), valid.toString());

        var wrong = definition.deepCopy();
        wrong.getAsJsonObject("roles").remove("boss");
        wrong.getAsJsonArray("events").asList().stream().map(event -> event.getAsJsonObject())
                .filter(event -> event.has("name") && event.get("name").getAsString().equals("scythe_set_sfx"))
                .findFirst().orElseThrow().addProperty("audience", "viewers");
        var invalid = CinematicContractCheck.check(id, wrong, presentation, json(STAGE), clips, Map.of());
        for (String field : List.of("roles.boss.required", "scythe_set_sfx must retain nearby audience", "cg_scythe_contact")) {
            helper.assertTrue(invalid.stream().anyMatch(error -> error.startsWith(id.toString()) && error.contains(field)),
                    "Missing " + field + " in " + invalid);
        }
        helper.succeed();
    }

    private static List<String> check(String definition, String geo, String clips, String renderBone) {
        JsonObject renderGeo = json("""
                {"minecraft:geometry":[{"bones":[{"name":"%s"}]}]}
                """.formatted(renderBone));
        return CinematicContractCheck.check(ID, json(definition), json(PRESENTATION), json(geo), json(clips),
                Map.of("boss.geo.json", renderGeo));
    }

    private static JsonObject json(String source) {
        return JsonParser.parseString(source).getAsJsonObject();
    }

    private static void assertError(GameTestHelper helper, List<String> errors, String expected) {
        helper.assertTrue(errors.stream().anyMatch(error -> error.contains(expected)),
                "Expected " + expected + " in " + errors);
    }

    private static class ModelDefault {
        public boolean crashIfBoneMissing() {
            return false;
        }
    }

    private static final class Overload extends ModelDefault {
        public boolean crashIfBoneMissing(int ignored) {
            return true;
        }
    }

    private static final class DisallowedOverride extends ModelDefault {
        @Override
        public boolean crashIfBoneMissing() {
            return false;
        }
    }
}
