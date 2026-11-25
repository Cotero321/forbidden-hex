package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.config.ModConfig;
import com.example.akaishi.forbidden.api.sanity.SanityRuleRegistry;
import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import com.example.akaishi.forbidden.sanity.SanityEnvironmentSettlement;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.sanity.content.SanityBuiltinRules;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Explicit development fixture only. Never runs on ordinary servers or player worlds. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID)
public final class NetherLifeServerProbe {
    private static MinecraftServer active;
    private static JsonObject result;
    private static int ticks;

    private NetherLifeServerProbe() { }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        String phase = System.getProperty("forbidden_hex.netherLifeProbe", "");
        if (phase.isEmpty()) return;
        boolean legacy = phase.equals("legacy");
        check(legacy || phase.equals("layered"), "Unknown life probe phase");
        var server = event.getServer();
        Path root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        check(root.endsWith(Path.of("build", legacy ? "nether-life-legacy-run" : "nether-life-run", "saves",
                legacy ? "nether_life_legacy" : "nether_life")), "Refusing unrelated world");
        var nether = java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
        check(nether.getSeed() == 20261112L && ModConfig.sanityEnabled, "Unexpected seed or sanity disabled");
        check(nether.getChunkSource().getGenerator() instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator noise
                && noise.stable(legacy ? net.minecraft.world.level.levelgen.NoiseGeneratorSettings.NETHER
                : com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen.P0_SETTINGS), "Wrong saved generator settings");
        check(NetherSurvivalRules.isUpperHabitat(Level.NETHER, nether.getChunkSource().getGenerator(), 150) != legacy,
                "Unexpected generator for life probe");
        result = new JsonObject();
        result.addProperty("phase", phase);
        boolean reloaded = java.nio.file.Files.exists(root.getParent().getParent().resolve("life-server.json"));
        result.addProperty("saved_poi_restart", reloaded);
        sanity(nether, legacy);
        if (!legacy) {
            if (!reloaded) {
                portal(nether, new BlockPos(1, 64, 0));
                portal(nether, new BlockPos(1, 152, 0));
                var auto = nether.getPortalForcer().createPortal(new BlockPos(257, 155, 0), Direction.Axis.X).orElseThrow();
                check(auto.minCorner.getY() + 2 < 128, "Automatic portal escaped logical lower height");
                result.addProperty("automatic_portal_y", auto.minCorner.getY());
            }
            result.addProperty("logical_height", nether.dimensionType().logicalHeight());
        }
        active = server;
        ticks = 0;
    }

    private static void sanity(ServerLevel level, boolean legacy) {
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "nether-life"));
        var state = java.util.Objects.requireNonNull(SanityServiceImpl.state(player), "Missing real sanity capability");
        var api = SanityServices.get();
        var roof = java.util.Objects.requireNonNull(SanityRuleRegistry.get(SanityBuiltinRules.NETHER_ROOF));
        player.setPos(8.5, 150, 8.5);
        int config = ModConfig.sanityNetherRoofY;
        try {
            ModConfig.sanityNetherRoofY = 128;
            api.setCog(player, 0);
            api.setSan(player, 100);
            check(roof.applies(SanityEnvironmentSettlement.debugContext(level, player)), "Original roof rule no longer applies");
            float before = state.san();
            for (int i = 0; i < 5; i++) SanityEnvironmentSettlement.settleRuleNow(player, roof);
            check(state.san() == before - (legacy ? 20 : 0), "Roof debit or exposure cap changed");
            check(state.ruleRuntime(roof.id().toString()).accumulated() == (legacy ? 20 : 0), "Veto consumed exposure allowance");
            result.addProperty("roof_san_before", before);
            result.addProperty("roof_san_after_five_forced_periods", state.san());
            result.addProperty("roof_exposure_raw", state.ruleRuntime(roof.id().toString()).accumulated());
            // A locally harmful effect must remain harmful in the ordinary upper habitat.
            api.setSan(player, 100);
            player.addEffect(new MobEffectInstance(MobEffects.WITHER, 200));
            check(SanityEnvironmentSettlement.settleRuleNow(player, SanityRuleRegistry.get(SanityBuiltinRules.WITHER_AURA)),
                    "Upper habitat incorrectly blocked another sanity rule");
            check(state.san() == 99, "Wither sanity deduction changed");
            player.removeAllEffects();
            if (!legacy) {
                ModConfig.sanityNetherRoofY = 64;
                player.setPos(8.5, 80, 8.5);
                state.ruleRuntime(roof.id().toString()).resetExposure();
                api.setSan(player, 100);
                check(SanityEnvironmentSettlement.settleRuleNow(player, roof) && state.san() == 95,
                        "Configured lower-layer penalty was also exempted");
            }
            result.addProperty("other_sanity_rules_and_lower_config", "pass");
        } finally {
            ModConfig.sanityNetherRoofY = config;
            player.removeAllEffects();
            player.discard();
        }
    }

    private static void portal(ServerLevel level, BlockPos bottom) {
        // Isolated fixture: make a safe chamber and complete the frame before portal interiors.
        for (int x = -2; x <= 5; x++) for (int y = -1; y <= 5; y++) for (int z = -2; z <= 2; z++) {
            level.setBlock(bottom.offset(x, y, z), y == -1 ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        }
        for (int x = -1; x <= 2; x++) for (int y = -1; y <= 3; y++) {
            if (x == -1 || x == 2 || y == -1 || y == 3) level.setBlock(bottom.offset(x, y, 0), Blocks.OBSIDIAN.defaultBlockState(), 3);
        }
        for (int x = 0; x < 2; x++) for (int y = 0; y < 3; y++) {
            level.setBlock(bottom.offset(x, y, 0), Blocks.NETHER_PORTAL.defaultBlockState()
                    .setValue(NetherPortalBlock.AXIS, Direction.Axis.X), 3);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) throws Exception {
        if (active == null || event.phase != TickEvent.Phase.END || ++ticks < 20) return;
        var server = active;
        active = null;
        var level = java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
        if (result.get("phase").getAsString().equals("layered")) {
            for (int y : new int[]{64, 150}) {
                var found = level.getPortalForcer().findPortalAround(new BlockPos(1, y, 0), true, level.getWorldBorder()).orElseThrow();
                int foundY = found.minCorner.getY();
                check(foundY == (y == 64 ? 64 : 152), "Nearest-portal lower/upper baseline changed");
                result.addProperty("nearest_portal_from_y" + y, foundY);
            }
            result.addProperty("upper_manual_portal_can_be_selected", true);
            check(level.getPortalForcer().findPortalAround(new BlockPos(18, 150, 0), true, level.getWorldBorder()).isPresent(),
                    "Portal disappeared at the 16-block horizontal search boundary");
            check(level.getPortalForcer().findPortalAround(new BlockPos(19, 150, 0), true, level.getWorldBorder()).isEmpty(),
                    "Portal escaped the Nether horizontal search radius");
            result.addProperty("horizontal_16_inside_17_outside", "pass");
            result.addProperty("natural_player_transfer", "not_checked_by_server_fixture");
        }
        server.saveEverything(false, true, true);
        var output = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getParent().getParent().resolve("life-server.json");
        Files.writeString(output, new GsonBuilder().setPrettyPrinting().create().toJson(result), StandardCharsets.UTF_8);
        org.slf4j.LoggerFactory.getLogger(NetherLifeServerProbe.class).info("NETHER_LIFE_SERVER_PASS {}", result);
        server.halt(false);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
