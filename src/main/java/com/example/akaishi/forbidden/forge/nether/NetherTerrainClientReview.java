package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Files;
import java.nio.file.Path;

/** Explicit six-scene preview. Remains interactive after capture; no ordinary startup automation. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID, value = Dist.CLIENT)
public final class NetherTerrainClientReview {
    private static JsonArray sites;
    private static int scene, ticks;
    private static boolean requested, positioned, finished;
    private static volatile boolean ready;

    private NetherTerrainClientReview() { }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) throws Exception {
        if (!Boolean.getBoolean("forbidden_hex.netherTerrainReview") || event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null || finished) return;
        if (!requested) {
            var root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            var nether = java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
            if (!root.endsWith(Path.of("build", "nether-g05-run", "saves", "nether_g05"))
                    || !(nether.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator gen)
                    || !gen.stable(NetherWorldgen.G05_SETTINGS)) throw new IllegalStateException("Unrelated G05 review world");
            sites = JsonParser.parseString(Files.readString(root.getParent().getParent().resolve("terrain-first.json")))
                    .getAsJsonObject().getAsJsonArray("sites");
            if (sites.size() != 6) throw new IllegalStateException("Missing G05 scenes");
            requested = true;
        }
        var site = sites.get(scene).getAsJsonObject();
        String role = site.get("role").getAsString();
        int x = site.get("x").getAsInt(), z = site.get("z").getAsInt();
        int y = role.equals("cave") ? site.get("fixture_y").getAsInt() : site.get("ground_y").getAsInt() + 10;
        float yaw = site.has("yaw") ? site.get("yaw").getAsFloat() : -50;
        if (!positioned) {
            positioned = true; ready = false; ticks = 0;
            var id = mc.player.getUUID();
            server.execute(() -> {
                var nether = java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
                var player = java.util.Objects.requireNonNull(server.getPlayerList().getPlayer(id));
                nether.getChunk(x >> 4, z >> 4);
                player.setGameMode(GameType.CREATIVE);
                player.teleportTo(nether, x + .5, y + .05, z + .5, yaw, role.equals("cave") ? 0 : 25);
                player.getAbilities().flying = true; player.onUpdateAbilities();
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 24000, 0, false, false));
                ready = true;
            });
            return;
        }
        if (!ready || !mc.level.dimension().equals(Level.NETHER)
                || Math.abs(mc.player.getX() - x - .5) > 1 || Math.abs(mc.player.getZ() - z - .5) > 1) return;
        if (++ticks < 180) return;
        String filename = "g05-" + role + "-" + System.currentTimeMillis() + ".png";
        Screenshot.grab(mc.gameDirectory, filename, mc.getMainRenderTarget(), message ->
                org.slf4j.LoggerFactory.getLogger(NetherTerrainClientReview.class).info("NETHER_G05_CAPTURE {} {}", role, message.getString()));
        scene++; positioned = false;
        if (scene == sites.size()) {
            finished = true;
            org.slf4j.LoggerFactory.getLogger(NetherTerrainClientReview.class).info("NETHER_G05_CLIENT_SCENES_COMPLETE captures={}", scene);
        }
    }
}
