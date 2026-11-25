package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosAnimations;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosRoyalSign;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class AgaitolosQueenGameTests {
    private AgaitolosQueenGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void queenAssets(GameTestHelper helper) throws Exception {
        JsonObject geometry = json("geo/entity/agaitolos_regnant.geo.json")
                .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        Set<String> bones = new HashSet<>();
        for (var element : geometry.getAsJsonArray("bones")) {
            JsonObject bone = element.getAsJsonObject();
            helper.assertTrue(bones.add(bone.get("name").getAsString()), "Duplicate bone");
            if (bone.has("cubes")) for (var cube : bone.getAsJsonArray("cubes")) {
                for (var size : cube.getAsJsonObject().getAsJsonArray("size")) {
                    helper.assertTrue(size.getAsDouble() >= 0 && Double.isFinite(size.getAsDouble()), "Invalid cube size");
                }
            }
        }
        helper.assertTrue(bones.contains("RoyalGrip") && bones.contains("Head") && !bones.contains("FH_RoyalBlade"), "Queen must use the independent weapon mount");
        for (var element : geometry.getAsJsonArray("bones")) {
            JsonObject bone = element.getAsJsonObject();
            helper.assertTrue(!bone.has("parent") || bones.contains(bone.get("parent").getAsString()), "Missing parent");
        }
        var lengths = AgaitolosAnimations.royalClips();
        JsonObject clips = json("animations/entity/agaitolos_regnant.animation.json").getAsJsonObject("animations");
        helper.assertTrue(clips.keySet().equals(lengths.keySet()), "Missing or unregistered queen clip");
        for (var entry : clips.entrySet()) {
            JsonObject clip = entry.getValue().getAsJsonObject();
            double length = clip.get("animation_length").getAsDouble();
            helper.assertTrue(Math.abs(length - lengths.get(entry.getKey()) / 20d) < 1.0e-9, "Wrong clip duration: " + entry.getKey());
            boolean loop = AgaitolosAnimations.isLocomotion(entry.getKey());
            helper.assertTrue((clip.has("loop") && clip.get("loop").getAsBoolean()) == loop, "Wrong loop mode");
            for (var bone : clip.getAsJsonObject("bones").entrySet()) {
                helper.assertTrue(bones.contains(bone.getKey()), "Animated bone missing: " + bone.getKey());
                for (var channel : bone.getValue().getAsJsonObject().entrySet()) {
                    double previousTime = -1;
                    for (var key : channel.getValue().getAsJsonObject().entrySet()) {
                        double time = Double.parseDouble(key.getKey());
                        helper.assertTrue(Double.isFinite(time) && time >= 0 && time <= length + 1.0e-9, "Key outside clip");
                        helper.assertTrue(time > previousTime, "Unsorted GeckoLib keyframes: " + entry.getKey()
                                + "/" + bone.getKey() + "/" + channel.getKey() + ": " + previousTime + " -> " + time);
                        previousTime = time;
                        for (var value : key.getValue().getAsJsonArray()) {
                            helper.assertTrue(Double.isFinite(value.getAsDouble()), "Non-finite key value");
                        }
                    }
                }
            }
        }
        assertAtlas(helper, geometry, "agaitolos_regnant");
        JsonObject weapon = json("geo/entity/agaitolos_regalia.geo.json")
                .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        Set<String> weaponBones = new HashSet<>();
        for (var element : weapon.getAsJsonArray("bones")) weaponBones.add(element.getAsJsonObject().get("name").getAsString());
        helper.assertTrue(weaponBones.containsAll(Set.of("Weapon", "Grip_Anchor", "Crescent_Plate_01", "Talon_Plate_01"))
                && !weaponBones.contains("RoyalGrip"), "Independent scythe mount or edges missing");
        assertAtlas(helper, weapon, "agaitolos_regalia");
        helper.succeed();
    }

    private static void assertAtlas(GameTestHelper helper, JsonObject geometry, String name) throws Exception {
        JsonObject description = geometry.getAsJsonObject("description");
        try (InputStream texture = resource("textures/entity/" + name + ".png")) {
            var image = javax.imageio.ImageIO.read(texture);
            helper.assertTrue(image != null && image.getWidth() == description.get("texture_width").getAsInt()
                    && image.getHeight() == description.get("texture_height").getAsInt(), "Atlas dimensions: " + name);
        }
    }

    @GameTest(template = "brewing_empty")
    public static void royalSignRegistration(GameTestHelper helper) {
        var level = helper.getLevel();
        AgaitolosRoyalSign sign = AkaishiForbiddenEntities.AGAITOLOS_SIGN.get().create(level);
        helper.assertTrue(sign != null && sign.getType() != AkaishiForbiddenEntities.AGAITOLOS_WITHER_SKULL.get(),
                "Royal signs must be registered independently of legacy projectiles");
        helper.succeed();
    }

    private static JsonObject json(String path) throws Exception {
        try (var reader = new InputStreamReader(resource(path), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static InputStream resource(String path) {
        InputStream stream = AgaitolosQueenGameTests.class.getResourceAsStream("/assets/forbidden_hex/" + path);
        if (stream == null) throw new IllegalStateException("Missing queen resource " + path);
        return stream;
    }
}
