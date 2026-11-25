package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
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

/** Opt-in review stays interactive after eight captures; ordinary runClient has no automation. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID, value = Dist.CLIENT)
public final class NetherEcologyClientReview {
    private static JsonArray sites;
    private static int scene, ticks;
    private static boolean positioned, finished;
    private static volatile boolean ready;

    private NetherEcologyClientReview() { }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) throws Exception {
        if (!Boolean.getBoolean("forbidden_hex.netherEcologyReview") || event.phase != TickEvent.Phase.END || finished) return;
        var mc = Minecraft.getInstance();
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
        mc.options.pauseOnLostFocus = false;
        if (sites == null) {
            var root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            var nether = java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
            if (!root.endsWith(Path.of("build", "nether-g06-run", "saves", "nether_g06"))
                    || !(nether.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator gen)
                    || !gen.stable(NetherWorldgen.G06_SETTINGS)) throw new IllegalStateException("Unrelated G06 review world");
            sites = new JsonArray();
            for (var entry : JsonParser.parseString(Files.readString(root.getParent().getParent().resolve("ecology-first.json")))
                    .getAsJsonObject().getAsJsonArray("sites")) {
                if (entry.getAsJsonObject().get("biome").getAsString().startsWith("forbidden_hex:")) sites.add(entry);
            }
            if (sites.size() != 8) throw new IllegalStateException("Missing G06 custom biome scenes");
        }
        var site = sites.get(scene).getAsJsonObject();
        int x = site.get("x").getAsInt(), z = site.get("z").getAsInt();
        boolean upper = site.get("upper").getAsBoolean();
        double y = site.get("y").getAsDouble() + (upper ? 2 : 0);
        if (!positioned) {
            positioned = true; ready = false; ticks = 0;
            var uuid = mc.player.getUUID();
            server.execute(() -> {
                var nether = java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
                var player = java.util.Objects.requireNonNull(server.getPlayerList().getPlayer(uuid));
                nether.getChunk(x >> 4, z >> 4);
                player.setGameMode(GameType.CREATIVE);
                player.teleportTo(nether, x + .5, y + .05, z + .5, 0,
                        upper ? 25 : site.get("role").getAsString().equals("rootbound_caves") ? 60 : 12);
                player.getAbilities().flying = true; player.onUpdateAbilities();
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 24000, 0, false, false));
                int slot = 0;
                for (var block : NetherTerrainBlocks.all()) player.getInventory().setItem(slot++, new ItemStack(block.get()));
                player.inventoryMenu.broadcastChanges(); ready = true;
            });
            return;
        }
        if (!ready || !mc.level.dimension().equals(Level.NETHER)
                || Math.abs(mc.player.getX() - x - .5) > 1 || Math.abs(mc.player.getZ() - z - .5) > 1
                || Math.abs(mc.player.getY() - y - .05) > 1) return;
        if (++ticks < 180) return;
        String role = site.get("role").getAsString();
        Screenshot.grab(mc.gameDirectory, "g06-" + role + "-" + System.currentTimeMillis() + ".png", mc.getMainRenderTarget(), message ->
                org.slf4j.LoggerFactory.getLogger(NetherEcologyClientReview.class).info("NETHER_G06_CAPTURE {} {}", role, message.getString()));
        scene++; positioned = false;
        if (scene == sites.size()) {
            finished = true;
            org.slf4j.LoggerFactory.getLogger(NetherEcologyClientReview.class).info("NETHER_G06_CLIENT_SCENES_COMPLETE captures={}", scene);
        }
    }
}
