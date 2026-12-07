package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.block.AkaishiBlockRegistrar;
import com.example.akaishi.forbidden.ritual.pact.LifePactItem;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import java.util.EnumMap;
import java.util.Map;

/**
 * 仪式内容的注册入口：核心、基座、15 种稳固物、三色粉笔线（仅方块）与三支粉笔。
 * 由 {@code AkaishiForbiddenMod.init()} 显式调用，须先于 {@code AkaishiForbiddenBlockEntities.register()}。
 */
public final class RitualContent {
    public static RegistrySupplier<Block> CORE;
    public static RegistrySupplier<Block> PEDESTAL;
    public static RegistrySupplier<Item> LIFE_PACT;
    private static final Map<RitualStabilizerKind, RegistrySupplier<Block>> STABILIZERS = new EnumMap<>(RitualStabilizerKind.class);
    private static final Map<RitualCategory, RegistrySupplier<Block>> CHALK_BLOCKS = new EnumMap<>(RitualCategory.class);
    private static final Map<RitualCategory, RegistrySupplier<Item>> CHALK_ITEMS = new EnumMap<>(RitualCategory.class);

    private RitualContent() {
    }

    public static void register() {
        var blocks = RegistrarManager.get(AkaishiMod.MOD_ID).get(Registries.BLOCK);
        var items = RegistrarManager.get(AkaishiMod.MOD_ID).get(Registries.ITEM);
        WaystoneContent.register();
        LIFE_PACT = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "forbidden_hex_life_pact"), LifePactItem::new);
        CORE = AkaishiBlockRegistrar.registerMachineBlock(blocks, "forbidden_hex_ritual_core", RitualCoreBlock::new);
        PEDESTAL = AkaishiBlockRegistrar.registerMachineBlock(blocks, "forbidden_hex_ritual_pedestal", RitualPedestalBlock::new);
        for (RitualStabilizerKind kind : RitualStabilizerKind.values()) {
            STABILIZERS.put(kind, AkaishiBlockRegistrar.registerMachineBlock(blocks, kind.blockName(),
                    () -> new RitualStabilizerBlock(kind)));
        }
        // 粉笔线只注册方块，不注册 BlockItem：玩家只能用粉笔放置，避免创造栏里出现无法校验槽位的物品。
        // 三种颜色共用同一个方块，颜色由 CATEGORY 状态决定，所以只注册一个，三个大类都指向它。
        RegistrySupplier<Block> chalk = AkaishiBlockRegistrar.registerBlockOnly(blocks, "forbidden_hex_ritual_chalk_line",
                RitualChalkBlock::new);
        for (RitualCategory category : RitualCategory.values()) {
            CHALK_BLOCKS.put(category, chalk);
            CHALK_ITEMS.put(category, items.register(new ResourceLocation(AkaishiMod.MOD_ID, chalkItemName(category)),
                    () -> new RitualChalkItem(category, new Item.Properties().stacksTo(64))));
        }
    }

    public static String chalkItemName(RitualCategory category) {
        return "forbidden_hex_ritual_chalk_" + category.id();
    }

    public static Block stabilizer(RitualStabilizerKind kind) {
        return STABILIZERS.get(kind).get();
    }

    public static Block chalkBlock(RitualCategory category) {
        return CHALK_BLOCKS.get(category).get();
    }

    public static Item chalkItem(RitualCategory category) {
        return CHALK_ITEMS.get(category).get();
    }

    public static void addCreativeItems(CreativeModeTab.Output output) {
        output.accept(CORE.get());
        output.accept(PEDESTAL.get());
        output.accept(LIFE_PACT.get());
        output.accept(WaystoneContent.STONE.get());
        output.accept(WaystoneContent.MARK.get());
        for (RitualCategory category : RitualCategory.values()) output.accept(chalkItem(category));
        for (RitualStabilizerKind kind : RitualStabilizerKind.values()) output.accept(stabilizer(kind));
    }
}
