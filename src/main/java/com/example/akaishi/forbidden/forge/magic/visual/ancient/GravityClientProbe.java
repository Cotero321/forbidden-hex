package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellCoreItem;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.wand.AkaishiWandItems;
import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.wand.WandSelectionService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;
import com.ssakuracotero.umbralib.api.client.VisualConfig;

@Mod.EventBusSubscriber(modid = "forbidden_hex", value = Dist.CLIENT)
public final class GravityClientProbe {
    private static final AncientSpell SPELL = AncientSpell.GRAVITY_WELL;
    private static final String[] SCENES = {"baseline-day", "candidate-day", "candidate-night-low"};
    private static int ready, scene, tick = -70;
    private static BlockPos base;
    private static Mob close, outside;
    private static long beginTick;
    private static Vec3 center;
    static boolean baseline() {
        return Boolean.getBoolean("forbidden_hex.gravityProbe") && scene == 0;
    }

    static void packet(AncientSpellFx packet) {
        if (!Boolean.getBoolean("forbidden_hex.gravityProbe") || scene >= SCENES.length) return;
        if (packet.spell() != SPELL || packet.phase() == AncientSpellFx.Phase.UPDATE) return;
        var cue = Cue.from(packet.flags());
        if (cue == Cue.FIELD && packet.phase() == AncientSpellFx.Phase.BEGIN) {
            beginTick = packet.worldTick();
            center = packet.a();
        }
        System.out.printf(Locale.ROOT, "[GRAVITY] event %s tick=%d world=%d %s %s id=%d age=%d radius=%.2f center=%s%n",
                SCENES[scene], tick, packet.worldTick(), cue, packet.phase(), packet.instance(), packet.flags() & 65535, packet.p0(), packet.a());
    }

    @SubscribeEvent public static void clientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !Boolean.getBoolean("forbidden_hex.gravityProbe")) return;
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null || client.gameMode == null || client.screen != null) return;
        if (++ready < 100) return;
        var uuid = client.player.getUUID();
        int n = tick++;
        if (n == -70) {
            client.options.pauseOnLostFocus = false;
            client.options.hideGui = true;
            client.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
            client.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            server.execute(() -> init(server.getPlayerList().getPlayer(uuid)));
        }
        if (n < 0) return;
        if (scene == SCENES.length) {
            System.out.println("[GRAVITY] complete");
            client.stop();
            return;
        }
        int step = scene;
        String label = SCENES[step];
        if (n == 0) {
            client.setCameraEntity(client.player);
            VisualConfig.GRAVITY_SCENE_LENS.set(step != 0);
            client.options.particles().set(step == 2 ? ParticleStatus.MINIMAL : ParticleStatus.ALL);
            beginTick = 0;
            center = null;
            server.execute(() -> setup(server.getPlayerList().getPlayer(uuid), step));
        }
        if (n == 17) {
            double x = client.player.getX() + 10.8;
            double y = client.player.getY() + (step == 2 ? 1.1 : 2.15);
            double z = client.player.getZ() + 8.9;
            float yaw = 106;
            float pitch = step == 2 ? 12 : 17;
            var camera = new ArmorStand(client.level, x, y, z);
            camera.absMoveTo(x, y, z, yaw, pitch);
            camera.setYHeadRot(yaw);
            camera.yHeadRotO = yaw;
            camera.setOldPosAndRot();
            client.setCameraEntity(camera);
        }
        if (n == 25) {
            client.gui.getChat().clearMessages(false);
            if (AncientSpellCoreItem.spell(WandItem.spell(client.player.getMainHandItem())) != SPELL) throw new IllegalStateException("missing gravity core");
            System.out.println("[GRAVITY] input " + label + " " + client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND));
        }
        if (n >= 23 && n <= 165) {
            Screenshot.grab(client.gameDirectory, String.format(Locale.ROOT, "%s-%03d.png", label, n),
                    client.getMainRenderTarget(), message -> {});
        }
        if (n == 40 || n == 65 || n == 90 || n == 120 || n == 140 || n == 155 || n == 166) {
            var at = center;
            long start = beginTick;
            server.execute(() -> observe(server.getPlayerList().getPlayer(uuid), label, n, at, start));
        }
        if (n == 172) { scene++; tick = 0; }
    }

    private static void init(ServerPlayer player) {
        player.setSwimming(false);
        var world = player.serverLevel();
        var spawn = world.getSharedSpawnPos();
        base = new BlockPos((spawn.getX() >> 4) * 16 + 8, 303, (spawn.getZ() >> 4) * 16 + 8);
        world.getServer().setDifficulty(Difficulty.NORMAL, true);
        world.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, world.getServer());
        world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, world.getServer());
        for (var pos : BlockPos.betweenClosed(base.offset(-12, -1, -8), base.offset(16, -1, 17))) {
            world.setBlockAndUpdate(pos, Blocks.POLISHED_DEEPSLATE.defaultBlockState());
        }
        player.setGameMode(GameType.SURVIVAL);
        player.setHealth(player.getMaxHealth());
    }

    private static void setup(ServerPlayer player, int step) {
        var world = player.serverLevel();
        if (close != null) close.discard();
        if (outside != null) outside.discard();
        world.setDayTime(step == 2 ? 18000 : 2000);
        player.getPersistentData().remove("ForbiddenHexAncient");
        player.connection.teleport(base.getX() + .5, base.getY(), base.getZ() + .5, 0, 15);
        close = mob(player, 3.8, 6);
        outside = mob(player, -6.1, 6);
        var wand = AkaishiWandItems.createWand("forbidden_hex_wand_tip_copper", "forbidden_hex_wand_handle_wood", "forbidden_hex_wand_core_rate_rough");
        WandItem.setExtra(wand, SPELL.source(), 2000);
        var core = new ItemStack(AkaishiWandItems.ancientSpellCore.get());
        core.getOrCreateTag().putString(AncientSpellCoreItem.SPELL_TAG, SPELL.id());
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        player.getInventory().setItem(9, core);
        var socket = WandSelectionService.open(player);
        if (socket == null || !WandSelectionService.confirm(player, socket.token(), 9).success()) throw new IllegalStateException("socket failed");
    }

    private static Mob mob(ServerPlayer player, double x, double z) {
        var world = player.serverLevel();
        var mob = EntityType.HUSK.create(world);
        mob.setPersistenceRequired();
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
        mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        mob.setHealth(100);
        mob.moveTo(base.getX() + .5 + x, base.getY(), base.getZ() + .5 + z, 0, 0);
        world.addFreshEntity(mob);
        return mob;
    }

    private static void observe(ServerPlayer player, String scene, int tick, Vec3 at, long start) {
        if (at == null) return;
        Vec3 offset = close.position().subtract(at);
        Vec3 control = outside.position().subtract(at);
        System.out.printf(Locale.ROOT, "[GRAVITY] server %s tick=%d age=%d distance=%.3f hp=%.5f outside=%.3f controlHp=%.5f extra=%.3f%n",
                scene, tick, player.serverLevel().getGameTime() - start, offset.horizontalDistance(), close.getHealth(),
                control.horizontalDistance(), outside.getHealth(), WandItem.extra(player.getMainHandItem(), SPELL.source()));
    }
}
