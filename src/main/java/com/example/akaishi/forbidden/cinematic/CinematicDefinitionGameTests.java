package com.example.akaishi.forbidden.cinematic;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class CinematicDefinitionGameTests {
    private static final ResourceLocation ID = new ResourceLocation("forbidden_hex", "agaitolos/execution_scythe");
    private static final String DEFINITION = """
            {
              "type":"execution","animation":"forbidden_hex:agaitolos","clip":"animation.agaitolos.cg.execution_scythe",
              "duration_ticks":120,"lead_in_ticks":2,
              "roles":{
                "boss":{"required":true},
                "victim":{"required":true,"decoy":true,"lock":"stage","invulnerable":"session_only"}
              },
              "eligibility":{
                "victim_game_modes":["survival","adventure"],
                "forbid":["passenger","fall_flying","sleeping"],
                "clearance":{"radius":3.0,"height":4.0}
              },
              "viewers":["victim"],"skip":{"policy":"after_first_view","hold_ticks":15},
              "events":[
                {"tick":120,"type":"release","mandatory":true},
                {"tick":38,"type":"damage","mandatory":false,"amount_ratio":0.4,"min_remaining":1.0},
                {"tick":38,"type":"sound","sound":"forbidden_hex:agaitolos.cg.scythe_rend","audience":"nearby"},
                {"tick":112,"type":"kill","mandatory":true,"damage_type":"forbidden_hex:execution"}
              ],
              "branches":{
                "totem":{
                  "from_event":"kill","clip":"animation.agaitolos.cg.execution_survive","duration_ticks":30,
                  "events":[{"tick":30,"type":"release","mandatory":true}]
                }
              },
              "end":{"victim_offset":[0.0,0.0,-2.5],"boss_offset":[0.0,0.0,0.0]}
            }
            """;
    private static final String PRESENTATION = """
            {
              "geo":"forbidden_hex:geo/cinematic/agaitolos_stage.geo.json",
              "camera_bone":"cg_camera","lens_bone":"cg_lens","base_fov":70.0,"collision":"none",
              "letterbox":{"in_ticks":8,"out_ticks":10,"ratio":2.39},"hide":["hud","hand","nameplates"],
              "music":{"sound":"forbidden_hex:agaitolos.cg.execution_theme","fade_out_ticks":20},
              "subtitles":[{"tick":20,"until":50,"key":"cinematic.forbidden_hex.agaitolos.execution.line1"}],
              "blend_out_ticks":10,"fallback":"vanilla_death"
            }
            """;

    private CinematicDefinitionGameTests() {
    }

    @GameTest(template = "brewing_empty")
    public static void cinematic_definition_loads_both_audiences_and_client_presentation(GameTestHelper helper) {
        var definition = CinematicDefinitionLoader.parseDefinition(ID, json(DEFINITION));
        var presentation = CinematicDefinitionLoader.parsePresentation(ID, json(PRESENTATION));
        helper.assertTrue(definition.id().equals(presentation.id()), "Server and client definitions should pair by ID");
        helper.assertTrue(definition.viewers().equals(List.of(new CinematicDefinition.Viewer.Actor("victim"))), "Single viewer");
        helper.assertTrue(definition.eligibility().victimGameModes().equals(Set.of(GameType.SURVIVAL, GameType.ADVENTURE)), "Modes");
        helper.assertTrue(definition.end().get("victim").z == -2.5, "Victim end offset");
        helper.assertTrue(definition.events().stream().map(CinematicEvent::type).toList().equals(List.of(
                CinematicEvent.Type.DAMAGE, CinematicEvent.Type.SOUND, CinematicEvent.Type.KILL, CinematicEvent.Type.RELEASE)),
                "Sort by tick and preserve the authored order for the same tick");
        helper.assertTrue(definition.branches().get("totem").events().get(0).tick() == 30, "Branch uses its own duration");
        definition.events().get(0).parameters().addProperty("min_remaining", 0);
        helper.assertTrue(definition.events().get(0).parameters().get("min_remaining").getAsDouble() == 1,
                "Mutation escaped an immutable event snapshot");
        var configuredPolicy = CinematicDefinition.SkipPolicyOverride.ALWAYS.resolve(definition.skip().policy());
        helper.assertTrue(configuredPolicy == CinematicDefinition.SkipPolicy.ALWAYS, "Server can override a first-view policy");
        helper.assertTrue(CinematicDefinition.SkipPolicyOverride.DEFINITION.resolve(definition.skip().policy())
                == CinematicDefinition.SkipPolicy.AFTER_FIRST_VIEW, "Default keeps the definition's first-view policy");
        var defeat = CinematicDefinitionLoader.parseDefinition(new ResourceLocation("forbidden_hex", "agaitolos/defeat"),
                json("""
                    {
                      "type":"defeat","animation":"forbidden_hex:agaitolos","clip":"animation.agaitolos.cg.defeat",
                      "duration_ticks":80,"roles":{"boss":{"required":true}},"viewers":["prison_all"],
                      "events":[{"tick":80,"type":"commit_death","mandatory":true}]
                    }
                    """));
        helper.assertTrue(defeat.viewers().equals(List.of(CinematicDefinition.Viewer.Group.PRISON_ALL)),
                "Defeat audience does not require a victim or a killer role");
        helper.assertTrue(presentation.lensBone().orElseThrow().equals("cg_lens") && presentation.baseFov() == 70
                && presentation.subtitles().get(0).until() == 50
                && presentation.fallback() == CinematicDefinition.Fallback.VANILLA_DEATH, "Presentation fields");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void cinematic_definition_rejects_malformed_fields(GameTestHelper helper) {
        checkRejected(helper, () -> CinematicDefinitionLoader.parseDefinition(ID,
                json(DEFINITION.replace("\"duration_ticks\":120", "\"duration_ticks\":120.25"))), "duration_ticks");
        checkRejected(helper, () -> CinematicDefinitionLoader.parseDefinition(ID,
                json(DEFINITION.replace("\"type\":\"execution\"", "\"type\":\"unknown\""))), ID + ".type");
        checkRejected(helper, () -> CinematicDefinitionLoader.parseDefinition(ID,
                json(DEFINITION.replace("\"from_event\":\"kill\"", "\"from_event\":\"missing\""))),
                ID + ".branches.totem.from_event");
        checkRejected(helper, () -> CinematicDefinitionLoader.parseDefinition(ID,
                json(DEFINITION.replace("\"viewers\":[\"victim\"]", "\"viewers\":[\"killer\"]"))), "viewers");
        checkRejected(helper, () -> CinematicDefinitionLoader.parseDefinition(ID,
                json(DEFINITION.replace("\"tick\":30", "\"tick\":31"))), "branches.totem.events[0].tick");
        checkRejected(helper, () -> CinematicDefinitionLoader.parseDefinition(ID,
                json(DEFINITION.replace("\"type\":\"kill\",\"mandatory\":true", "\"type\":\"kill\",\"mandatory\":false"))),
                "events[3].mandatory");
        checkRejected(helper, () -> CinematicDefinitionLoader.parseDefinition(ID,
                json(DEFINITION.replace("\"min_remaining\":1.0", "\"min_remaining\":0"))), "events[1].min_remaining");
        checkRejected(helper, () -> CinematicDefinitionLoader.parsePresentation(ID,
                json(PRESENTATION.replace("\"base_fov\":70.0", "\"base_fov\":1e999"))), "base_fov");
        checkRejected(helper, () -> CinematicDefinitionLoader.parsePresentation(ID,
                json(PRESENTATION.replace("\"until\":50", "\"until\":19"))), "subtitles[0].until");
        helper.succeed();
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    private static void checkRejected(GameTestHelper helper, Runnable parse, String path) {
        try {
            parse.run();
            helper.fail("Invalid cinematic JSON was accepted at " + path);
        } catch (JsonParseException expected) {
            helper.assertTrue(expected.getMessage().contains(path), "Expected field path " + path + ": " + expected.getMessage());
        }
    }
}
