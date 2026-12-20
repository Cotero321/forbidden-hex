package com.example.akaishi.forbidden.menu;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.block.entity.AkaishiInscriptionTableBlockEntity;
import com.example.akaishi.forbidden.block.entity.AkaishiMotherAltarBlockEntity;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import dev.architectury.utils.Env;
import dev.architectury.utils.EnvExecutor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.event.EventNetworkChannel;

/**
 * 菜单注册 · 禁忌模块（P3d 随生命融合 / 母神祭坛从本体 {@code BasicMenuRegs} / {@code MachineMenuRegs} 迁入）。
 *
 * <p>菜单类型字段原在本体门面 {@code ModMenus.CHISHI_LIFE_FUSION_ANVIL} / {@code CHISHI_MOTHER_ALTAR}，
 * 因禁忌模块不可反向依赖本体，故随注册一并迁到本类；注册 id 与 screen factory 与迁前逐字一致
 * （{@code forbidden_hex:forbidden_hex_life_fusion_anvil} / {@code forbidden_hex:forbidden_hex_mother_altar}，
 * 命名空间仍为三模块共用的 {@code forbidden_hex:}）。
 */
public final class AkaishiForbiddenMenuRegs {

    /** 合并母神祭坛菜单类型（结构等级展示 + 单物品供奉槽） */
    public static RegistrySupplier<MenuType<AkaishiMotherAltarMenu>> CHISHI_MOTHER_ALTAR;
    public static RegistrySupplier<MenuType<AkaishiInscriptionTableMenu>> INSCRIPTION_TABLE;
    public static RegistrySupplier<MenuType<SourceAltarMenu>> SOURCE_ALTAR;
    private static final String INSCRIPTION_FEEDBACK_VERSION = "1";
    private static EventNetworkChannel inscriptionFeedback;

    private AkaishiForbiddenMenuRegs() {
    }

    /** 注册菜单类型 + 客户端 screen factory（由 {@code AkaishiForbiddenMod.init()} 调用） */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void register() {
        // Negotiate the optional trailing DataSlot before either end opens the menu.
        inscriptionFeedback = NetworkRegistry.ChannelBuilder
                .named(new ResourceLocation(AkaishiMod.MOD_ID, "inscription_feedback"))
                .networkProtocolVersion(() -> INSCRIPTION_FEEDBACK_VERSION)
                .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(INSCRIPTION_FEEDBACK_VERSION))
                .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(INSCRIPTION_FEEDBACK_VERSION))
                .eventNetworkChannel();
        MenuType<AkaishiInscriptionTableMenu> inscriptionType = MenuRegistry.ofExtended((syncId, inv, buf) -> {
            BlockPos pos = buf.readBlockPos();
            Level level = inv.player.level();
            return level.getBlockEntity(pos) instanceof AkaishiInscriptionTableBlockEntity table
                    ? new AkaishiInscriptionTableMenu(syncId, inv, table)
                    : new AkaishiInscriptionTableMenu(syncId, inv, null);
        });
        INSCRIPTION_TABLE = (RegistrySupplier<MenuType<AkaishiInscriptionTableMenu>>) (Object) RegistrarManager
                .get(AkaishiMod.MOD_ID).get(Registries.MENU)
                .register(new ResourceLocation(AkaishiMod.MOD_ID, "forbidden_hex_inscription_table"), () -> inscriptionType);
        EnvExecutor.runInEnv(Env.CLIENT, () -> () ->
                MenuRegistry.registerScreenFactory(inscriptionType, AkaishiInscriptionTableScreen::new));

        // 合并母神祭坛：同步结构等级（1 槽）+ 单物品供奉槽
        MenuType<AkaishiMotherAltarMenu> motherAltarType = MenuRegistry.ofExtended((syncId, inv, buf) -> {
            BlockPos pos = buf.readBlockPos();
            Level level = inv.player.level();
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof AkaishiMotherAltarBlockEntity altar) {
                return new AkaishiMotherAltarMenu(syncId, inv, altar.altarSlot(), altar.data());
            }
            return AkaishiMotherAltarMenu.emptyMenu(syncId, inv);
        });
        CHISHI_MOTHER_ALTAR = (RegistrySupplier<MenuType<AkaishiMotherAltarMenu>>) (Object) RegistrarManager
                .get(AkaishiMod.MOD_ID).get(Registries.MENU)
                .register(new ResourceLocation(AkaishiMod.MOD_ID, "forbidden_hex_mother_altar"), () -> motherAltarType);
        EnvExecutor.runInEnv(Env.CLIENT, () -> () ->
                MenuRegistry.registerScreenFactory(motherAltarType, AkaishiMotherAltarScreen::new));
        MenuType<SourceAltarMenu> sourceType = MenuRegistry.ofExtended((syncId, inv, buf) -> {
            BlockPos pos = buf.readBlockPos();
            var entity = inv.player.level().getBlockEntity(pos);
            return new SourceAltarMenu(syncId, inv, pos,
                    entity instanceof com.example.akaishi.forbidden.altar.SourceAltarBlockEntity altar ? altar : null);
        });
        SOURCE_ALTAR = RegistrarManager.get(AkaishiMod.MOD_ID).get(Registries.MENU)
                .register(new ResourceLocation(AkaishiMod.MOD_ID, "forbidden_hex_source_altar"), () -> sourceType);
        EnvExecutor.runInEnv(Env.CLIENT, () -> () ->
                MenuRegistry.registerScreenFactory(sourceType, SourceAltarScreen::new));
    }

    static boolean supportsInscriptionFeedback(ServerPlayer player) {
        if (player.connection == null) return false;
        var connection = player.connection.connection;
        return connection.isConnected() && (connection.isMemoryConnection() || inscriptionFeedback.isRemotePresent(connection));
    }
}
