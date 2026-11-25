package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Explicit isolated review: place a creative test player above the new ground, keep the client interactive. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID, value = Dist.CLIENT)
public final class NetherPrototypeClientReview {
    private static boolean positioned;
    private static int frames;

    private NetherPrototypeClientReview() { }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        boolean defaultReview = Boolean.getBoolean("forbidden_hex.netherDefaultReview");
        if ((!Boolean.getBoolean("forbidden_hex.netherP0Review") && !defaultReview) || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
        if (!positioned) {
            var root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            var nether = server.getLevel(Level.NETHER);
            var expectedPath = defaultReview ? java.nio.file.Path.of("build", "nether-default-new-run", "saves", "nether_default_new")
                    : java.nio.file.Path.of("build", "nether-p0-run", "saves", "dual_layer_nether_p0");
            if (!root.endsWith(expectedPath)
                    || nether == null || !(nether.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator noise)
                    || !(defaultReview ? NetherWorldgen.isLayered(noise) : noise.stable(NetherWorldgen.P0_SETTINGS))) {
                throw new IllegalStateException("P0 review refused an unrelated world");
            }
            positioned = true;
            var uuid = mc.player.getUUID();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                if (player == null) return;
                // Level.getHeight can return the minimum height for an unloaded chunk.
                // Load this test destination on the server thread before choosing a safe landing.
                nether.getChunk(0, 0);
                int ground = nether.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 8, 8);
                if (ground < (defaultReview ? 135 : 140) || ground > (defaultReview ? 185 : 177)) throw new IllegalStateException("Unsafe review landing: " + ground);
                player.setGameMode(GameType.CREATIVE);
                player.teleportTo(nether, 8.5, ground + 8, 8.5, -50, 25);
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 12000, 0, false, false));
            });
            return;
        }
        if (!mc.level.dimension().equals(Level.NETHER)) return;
        if (++frames == 160) {
            Screenshot.grab(mc.gameDirectory, "nether-p0-upper-" + System.currentTimeMillis() + ".png", mc.getMainRenderTarget(),
                    message -> org.slf4j.LoggerFactory.getLogger(NetherPrototypeClientReview.class)
                            .info("NETHER_P0_CLIENT_CAPTURE {}", message.getString()));
        }
    }
}
