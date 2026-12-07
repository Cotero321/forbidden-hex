package com.example.akaishi.forbidden.altar.workbench;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.block.AkaishiBlockRegistrar;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class SourceWorkbenchContent {
    public static final ResourceLocation ID = new ResourceLocation(AkaishiMod.MOD_ID, "source_workbench");
    private static final ResourceLocation RECIPE_ID = new ResourceLocation(AkaishiMod.MOD_ID, "source_crafting");
    public static RegistrySupplier<Block> BLOCK;
    public static RegistrySupplier<RecipeType<SourceCrafting>> RECIPES;
    public static RegistrySupplier<RecipeSerializer<SourceCraftingRecipe>> SERIALIZER;
    public static RegistrySupplier<MenuType<SourceWorkbenchMenu>> MENU;

    private SourceWorkbenchContent() { }

    @SuppressWarnings("unchecked")
    public static void register() {
        var manager = RegistrarManager.get(AkaishiMod.MOD_ID);
        BLOCK = AkaishiBlockRegistrar.registerMachineBlock(manager.get(Registries.BLOCK), ID.getPath(), Workbench::new);
        RECIPES = manager.get(Registries.RECIPE_TYPE).register(RECIPE_ID, () -> new RecipeType<SourceCrafting>() {
            @Override public String toString() { return RECIPE_ID.toString(); }
        });
        SERIALIZER = manager.get(Registries.RECIPE_SERIALIZER).register(RECIPE_ID, SourceCraftingRecipe.Serializer::new);
        var menu = MenuRegistry.<SourceWorkbenchMenu>ofExtended((id, inv, buf) ->
                new SourceWorkbenchMenu(id, inv, ContainerLevelAccess.NULL));
        MENU = (RegistrySupplier<MenuType<SourceWorkbenchMenu>>) (Object) manager.get(Registries.MENU)
                .register(ID, () -> menu);
    }

    private static final class Workbench extends Block {
        private Workbench() { super(Properties.of().strength(3.0f).sound(SoundType.STONE)); }

        @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                               InteractionHand hand, BlockHitResult hit) {
            if (!level.isClientSide) {
                player.openMenu(new SimpleMenuProvider((id, inventory, operator) ->
                        new SourceWorkbenchMenu(id, inventory, ContainerLevelAccess.create(level, pos)),
                        Component.translatable(getDescriptionId())));
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
