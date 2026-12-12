package com.example.akaishi.forbidden.nether.scrub;

import com.example.akaishi.block.AkaishiBlockRegistrar;
import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

public final class NetherScrub {
    public static RegistrySupplier<Block> ASH_THORN_SHRUB, CINDER_SCRUB, WEATHERED_ROOT_REMAINS, ASH_STAR_FLOWER;
    private static final List<RegistrySupplier<Block>> ALL = new ArrayList<>();
    private NetherScrub() { }
    private static BlockBehaviour.Properties properties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_BROWN).strength(0F)
                .sound(SoundType.GRASS).noCollission().noOcclusion();
    }
    public static void register() {
        Registrar<Block> blocks = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.BLOCK);
        ASH_THORN_SHRUB = add(blocks, "ash_thorn_shrub", () -> new DecorativeScrubBlock(properties(), Block.box(1,0,1,15,12,15)));
        CINDER_SCRUB = add(blocks, "cinder_scrub", () -> new DecorativeScrubBlock(properties(), Block.box(2,0,2,14,10,14)));
        WEATHERED_ROOT_REMAINS = add(blocks, "weathered_root_remains", () -> new WeatheredRootBlock(properties().sound(SoundType.WOOD)));
        ASH_STAR_FLOWER = add(blocks, "ash_star_flower", () ->
                new DecorativeScrubBlock(properties(), Block.box(3,0,3,13,8,13)) {
                    @Override public void appendHoverText(ItemStack stack, BlockGetter level,
                                                          List<Component> lines, TooltipFlag flag) {
                        lines.add(Component.translatable("tooltip.forbidden_hex.ash_star_flower.rest")
                                .withStyle(ChatFormatting.GRAY));
                        lines.add(Component.translatable("tooltip.forbidden_hex.ash_star_flower.limit")
                                .withStyle(ChatFormatting.GRAY));
                    }
                });
    }
    private static RegistrySupplier<Block> add(Registrar<Block> blocks, String name, java.util.function.Supplier<Block> factory) {
        var block = AkaishiBlockRegistrar.registerMachineBlock(blocks, "forbidden_hex_"+name, factory);
        ALL.add(block); return block;
    }
    public static List<RegistrySupplier<Block>> all() { return List.copyOf(ALL); }
    public static void addCreativeItems(CreativeModeTab.Output output) { ALL.forEach(b -> output.accept(b.get())); }
}
