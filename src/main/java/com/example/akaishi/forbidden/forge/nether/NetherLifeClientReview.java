package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.sanity.content.SanityBuiltinRules;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Explicit isolated survival/real-portal review; never part of ordinary client startup. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID, value = Dist.CLIENT)
public final class NetherLifeClientReview {
    private static boolean requested;
    private static MinecraftServer active;
    private static UUID playerId;
    private static int stage, ticks;
    private static float sanBefore;
    private static BlockPos overworldGate;
    private static final JsonObject RESULT = new JsonObject();
    private static final String PERSISTENCE_MARKER = "forbidden_hex:nether_life_persistence_probe";
    private static volatile boolean complete;
    private static int captureTicks;

    private NetherLifeClientReview() { }

    @SubscribeEvent
    public static void client(TickEvent.ClientTickEvent event) {
        if (!Boolean.getBoolean("forbidden_hex.netherLifeReview") || event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        // This isolated run must keep the real server ticking when the review window loses focus.
        mc.options.pauseOnLostFocus = false;
        if (!requested && mc.player != null && mc.getSingleplayerServer() != null && mc.getOverlay() == null) {
            requested = true;
            var server = mc.getSingleplayerServer();
            var root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            check(root.endsWith(Path.of("build", "nether-life-run", "saves", "nether_life")), "Unrelated life review world");
            playerId = mc.player.getUUID();
            server.execute(() -> prepare(server));
        }
        if (complete && ++captureTicks == 100) {
            Screenshot.grab(mc.gameDirectory, "nether-life-" + System.currentTimeMillis() + ".png", mc.getMainRenderTarget(),
                    message -> org.slf4j.LoggerFactory.getLogger(NetherLifeClientReview.class).info("NETHER_LIFE_CAPTURE {}", message.getString()));
        }
    }

    private static void prepare(MinecraftServer server) {
        var player = java.util.Objects.requireNonNull(server.getPlayerList().getPlayer(playerId));
        var level = java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
        check(level.getSeed() == 20261112L && NetherSurvivalRules.isUpperHabitat(Level.NETHER,
                level.getChunkSource().getGenerator(), 150), "Unexpected life review generator/seed");
        server.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        player.setGameMode(GameType.SURVIVAL);
        player.removeAllEffects();
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(20);
        level.getChunk(0, 0);
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 8, 8);
        check(ground >= 140 && ground <= 177, "Unsafe survival ground");
        player.teleportTo(level, 8.5, ground + 0.01, 8.5, -50, 25);
        if (Files.exists(server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                .getParent().getParent().resolve("life-client.json"))) {
            var state = java.util.Objects.requireNonNull(SanityServiceImpl.state(player));
            check(state.hasFirstSeen(PERSISTENCE_MARKER), "Real saved player state lost its persistence marker");
            org.slf4j.LoggerFactory.getLogger(NetherLifeClientReview.class).info("NETHER_LIFE_STATE_RESTART_PASS");
            complete = true;
            return;
        }
        RESULT.addProperty("observation", "real survival, no flight/effects; first encounter allowed to settle before sampling");
        RESULT.addProperty("ground_y", ground);
        stage = 0;
        ticks = 0;
        active = server;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) throws Exception {
        if (active == null || event.phase != TickEvent.Phase.END) return;
        var server = active;
        var player = java.util.Objects.requireNonNull(server.getPlayerList().getPlayer(playerId));
        var state = java.util.Objects.requireNonNull(SanityServiceImpl.state(player));
        ++ticks;
        if (stage == 0 && ticks >= 100) {
            check(state.hasFirstSeen(com.example.akaishi.forbidden.sanity.content.SanityBuiltinFirstEncounters.THE_NETHER.toString()),
                    "Nether first encounter was suppressed");
            sanBefore = state.san();
            RESULT.addProperty("nether_first_encounter_recorded", true);
            RESULT.addProperty("san_before", sanBefore);
            RESULT.addProperty("sanc_after_first_entry", state.sanc());
            next(1);
        } else if (stage == 1 && ticks >= 1300) {
            check(player.isAlive() && player.onGround() && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                    "Real upper survival observation failed");
            check(state.san() >= sanBefore && state.ruleRuntime(SanityBuiltinRules.NETHER_ROOF.toString()).accumulated() == 0,
                    "Upper roof rule still reduced sanity during a real natural period");
            RESULT.addProperty("san_after_1300_real_ticks", state.san());
            RESULT.addProperty("upper_observation_ticks", 1300);
            enter(player, false);
            next(2);
        } else if ((stage == 2 || stage == 6 || stage == 10) && player.level().dimension().equals(Level.OVERWORLD)) {
            // This dimension change must be caused by standing inside a portal, not a cross-world /tp.
            overworldGate = player.blockPosition();
            RESULT.addProperty("outbound_stage_" + stage + "_y", overworldGate.getY());
            standOutside(player);
            next(stage + 1);
        } else if ((stage == 3 || stage == 7 || stage == 11) && ticks >= 330) {
            player.teleportTo(player.serverLevel(), overworldGate.getX() + 0.5, overworldGate.getY(), overworldGate.getZ() + 0.5, 0, 0);
            next(stage + 1);
        } else if ((stage == 4 || stage == 8 || stage == 12) && player.level().dimension().equals(Level.NETHER)) {
            int y = player.blockPosition().getY();
            RESULT.addProperty("return_stage_" + stage + "_y", y);
            if (stage == 4 || stage == 8) check(y < 128, "Competing lower portal no longer wins this return baseline");
            if (stage == 12) {
                check(y >= 128, "Upper-only manual portal could not receive the real returning player");
                finish(server, player);
                return;
            }
            if (stage == 8) {
                // Remove only the lower test gate, then repeat the upper route with no competing POI.
                for (int x = 1; x <= 2; x++) for (int yy = 64; yy <= 66; yy++) {
                    player.serverLevel().setBlock(new BlockPos(x, yy, 0), Blocks.AIR.defaultBlockState(), 3);
                }
            }
            upperWaitingPad(player);
            next(stage + 1);
        } else if ((stage == 5 || stage == 9) && ticks >= 330) {
            enter(player, true);
            next(stage + 1);
        }
        check(ticks <= 1800, "Life review stalled at stage " + stage + " in " + player.level().dimension().location());
    }

    private static void next(int nextStage) {
        stage = nextStage;
        ticks = 0;
        org.slf4j.LoggerFactory.getLogger(NetherLifeClientReview.class).info("NETHER_LIFE_STAGE {}", stage);
    }

    private static void enter(ServerPlayer player, boolean upper) {
        player.teleportTo(java.util.Objects.requireNonNull(active.getLevel(Level.NETHER)), 1.5, upper ? 152 : 64, 0.5, 0, 0);
    }

    private static void standOutside(ServerPlayer player) {
        BlockPos pos = overworldGate.offset(4, 0, 4);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            player.serverLevel().setBlock(pos.offset(x, -1, z), Blocks.OBSIDIAN.defaultBlockState(), 3);
            for (int y = 0; y <= 2; y++) player.serverLevel().setBlock(pos.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
        }
        player.teleportTo(player.serverLevel(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
    }

    private static void upperWaitingPad(ServerPlayer player) {
        var level = player.serverLevel();
        BlockPos pos = new BlockPos(1, 152, 4);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            level.setBlock(pos.offset(x, -1, z), Blocks.OBSIDIAN.defaultBlockState(), 3);
        }
        player.teleportTo(level, 1.5, 152, 4.5, 0, 0);
    }

    private static void finish(MinecraftServer server, ServerPlayer player) throws Exception {
        var state = java.util.Objects.requireNonNull(SanityServiceImpl.state(player));
        state.markFirstSeen(PERSISTENCE_MARKER);
        state.markDirty();
        RESULT.addProperty("player_state_persistence_marker", true);
        RESULT.addProperty("real_portal_transfers", 6);
        RESULT.addProperty("upper_with_lower_gate_returns_lower", true);
        RESULT.addProperty("upper_without_lower_gate_returns_upper", true);
        RESULT.addProperty("complete_30_minute_survival", "not_checked");
        var root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        Files.writeString(root.getParent().getParent().resolve("life-client.json"),
                new GsonBuilder().setPrettyPrinting().create().toJson(RESULT), StandardCharsets.UTF_8);
        var level = player.serverLevel();
        level.getChunk(0, 0);
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 8, 8);
        player.teleportTo(level, 8.5, ground + 0.01, 8.5, -50, 25);
        org.slf4j.LoggerFactory.getLogger(NetherLifeClientReview.class).info("NETHER_LIFE_CLIENT_PASS {}", RESULT);
        active = null;
        complete = true;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
