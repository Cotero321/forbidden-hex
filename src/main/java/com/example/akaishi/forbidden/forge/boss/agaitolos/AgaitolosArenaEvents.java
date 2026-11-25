package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.example.akaishi.forbidden.boss.agaitolos.arena.NetherPrisonArena;
import com.example.akaishi.forbidden.nether.worldgen.PalaceProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.event.entity.living.LivingDestroyBlockEvent;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 王庭与女王场地的<b>平台生效层</b>（Forge）：方块不可破坏、不可放置。
 * <p>
 * 判据在 common 层：{@link PalaceProtection}（v2 方案 §2/§8-1：整座已生成的烬源王庭禁止破坏与放置，
 * 爆炸也不破坏方块）与 {@link NetherPrisonArena#isProtected}（旧临时牢狱，仅服务 {@code /summon} 与测试，
 * 殿堂战场接入后随旧系统一并退役）。本类只做接线与拦截。
 * <p>
 * 覆盖的入口：玩家/工具破坏、实体放置（含多方块放置）、液体相遇生成方块、桶装/倒液体、
 * 工具改方块（剥皮、锄地、铲径）、生物破坏方块（凋零、末影人、奇美拉俯冲等，经
 * {@code ForgeEventFactory.onEntityDestroyBlock}）、爆炸波及表。
 * <p>创造模式玩家与管理员（权限等级 ≥ 2）亲手的挖掘、放置、用桶与工具改方块豁免（见 {@link #exempt}）；爆炸、生物与流体不豁免。
 * <p>未覆盖：已存在的流体自然流动进入王庭（不是放置事件），以及模组代码直接调用 {@code setBlock}。
 * <p>注册见 {@code AkaishiForbiddenModForge} 的 forge 事件总线。
 */
public final class AgaitolosArenaEvents {

    public static final AgaitolosArenaEvents INSTANCE = new AgaitolosArenaEvents();

    private AgaitolosArenaEvents() {
    }

    private static boolean guarded(LevelAccessor level, BlockPos pos) {
        return level instanceof ServerLevel server
                && (PalaceProtection.isProtected(server, pos) || NetherPrisonArena.isProtected(server, pos));
    }

    /**
     * 创造模式与管理员豁免（2026-11-25 用户确认）：只放行创造模式玩家或管理员（权限等级 ≥ 2，即可用
     * {@code /gamemode} 等指令的 OP）<b>亲手</b>的挖掘、放置、用桶与工具改方块，供建造调试。
     * 爆炸、生物破坏与流体生成不看来源玩家，一律照拦。
     */
    static final int ADMIN_PERMISSION_LEVEL = 2;

    static boolean exempt(Entity actor) {
        return actor instanceof Player player
                && (player.isCreative() || player.hasPermissions(ADMIN_PERMISSION_LEVEL));
    }

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!exempt(event.getPlayer()) && guarded(event.getLevel(), event.getPos())) {
            event.setCanceled(true);
        }
    }

    /** 实体放置；{@link BlockEvent.EntityMultiPlaceEvent} 是其子类，同一处理器收到后逐格检查。 */
    @SubscribeEvent
    public void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (exempt(event.getEntity())) {
            return;
        }
        boolean hit = guarded(event.getLevel(), event.getPos());
        if (!hit && event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            hit = multi.getReplacedBlockSnapshots().stream().anyMatch(s -> guarded(event.getLevel(), s.getPos()));
        }
        if (hit) {
            event.setCanceled(true);
        }
    }

    /** 岩浆与水相遇生成圆石/黑曜石/玄武岩等。 */
    @SubscribeEvent
    public void onFluidPlace(BlockEvent.FluidPlaceBlockEvent event) {
        if (guarded(event.getLevel(), event.getPos())) {
            event.setCanceled(true);
        }
    }

    /** 桶装取与倒出：目标格与其相邻放置格任一在保护范围内即取消。 */
    @SubscribeEvent
    public void onFillBucket(FillBucketEvent event) {
        if (!exempt(event.getEntity()) && event.getTarget() instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && (guarded(event.getLevel(), hit.getBlockPos())
                || guarded(event.getLevel(), hit.getBlockPos().relative(hit.getDirection())))) {
            event.setCanceled(true);
        }
    }

    /** 剥树皮、锄地、铲出土径等不经破坏/放置事件的方块改动。 */
    @SubscribeEvent
    public void onToolModification(BlockEvent.BlockToolModificationEvent event) {
        if (!exempt(event.getPlayer()) && guarded(event.getLevel(), event.getPos())) {
            event.setCanceled(true);
        }
    }

    /** 生物破坏方块：凋零、末影人搬方块、奇美拉俯冲等。 */
    @SubscribeEvent
    public void onLivingDestroyBlock(LivingDestroyBlockEvent event) {
        if (guarded(event.getEntity().level(), event.getPos())) {
            event.setCanceled(true);
        }
    }

    /**
     * 把保护范围内的方块从爆炸波及表里剔除。{@code BreakEvent} 只管玩家挖掘；TNT、凋零头、苦力怕与其他模组的爆炸
     * 都经 {@code Explosion#finalizeExplosion} 的同一张表，只有在这一层剔除才能做到炸不穿。
     */
    @SubscribeEvent
    public void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        event.getAffectedBlocks().removeIf((BlockPos pos) -> guarded(level, pos));
    }
}
