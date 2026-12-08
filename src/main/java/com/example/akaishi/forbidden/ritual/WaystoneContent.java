package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.block.AkaishiBlockRegistrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public final class WaystoneContent {
    public static RegistrySupplier<Block> STONE;
    public static RegistrySupplier<Item> MARK;
    private static RegistrySupplier<BlockEntityType<StoneEntity>> entityType;
    private static RegistrySupplier<RecipeSerializer<?>> copyRecipe;
    private WaystoneContent() {}

    public static void register() {
        var manager = RegistrarManager.get(AkaishiMod.MOD_ID);
        STONE = AkaishiBlockRegistrar.registerMachineBlock(manager.get(Registries.BLOCK), "forbidden_hex_waystone", StoneBlock::new);
        MARK = manager.get(Registries.ITEM).register(id("forbidden_hex_waystone_mark"), MarkItem::new);
        entityType = manager.get(Registries.BLOCK_ENTITY_TYPE).register(id("waystone"),
                () -> BlockEntityType.Builder.of(StoneEntity::new, STONE.get()).build(null));
        copyRecipe = manager.get(Registries.RECIPE_SERIALIZER).register(id("copy_waystone_mark"),
                () -> new SimpleCraftingRecipeSerializer<>(CopyRecipe::new));
    }

    private static ResourceLocation id(String path) { return new ResourceLocation(AkaishiMod.MOD_ID, path); }

    public static class StoneBlock extends Block implements EntityBlock {
        public StoneBlock() { super(Properties.copy(Blocks.LODESTONE).pushReaction(PushReaction.BLOCK)); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new StoneEntity(pos, state); }

        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity owner, ItemStack stack) {
            super.setPlacedBy(level, pos, state, owner, stack);
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof StoneEntity stone) {
                stone.identity = UUID.randomUUID();
                stone.owner = owner == null ? null : owner.getUUID();
                stone.name = stack.hasCustomHoverName() ? stack.getHoverName().getString() : "";
                stone.setChanged();
            }
        }
    }

    public static class StoneEntity extends BlockEntity {
        UUID identity = UUID.randomUUID();
        @Nullable UUID owner;
        String name = "";
        public StoneEntity(BlockPos pos, BlockState state) { super(entityType.get(), pos, state); }

        @Override public void load(CompoundTag tag) {
            super.load(tag);
            if (tag.hasUUID("Identity")) identity = tag.getUUID("Identity");
            owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
            name = tag.getString("Name");
        }
        @Override protected void saveAdditional(CompoundTag tag) {
            super.saveAdditional(tag);
            tag.putUUID("Identity", identity);
            if (owner != null) tag.putUUID("Owner", owner);
            tag.putString("Name", name);
        }
    }

    public static class MarkItem extends Item {
        public MarkItem() { super(new Properties().stacksTo(16)); }
        @Override public InteractionResult useOn(UseOnContext ctx) {
            if (!(ctx.getLevel().getBlockEntity(ctx.getClickedPos()) instanceof StoneEntity stone)) return InteractionResult.PASS;
            if (!(ctx.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
            Player player = ctx.getPlayer();
            if (player == null) return InteractionResult.FAIL;
            ItemStack held = ctx.getItemInHand();
            if (!player.getUUID().equals(stone.owner) || !level.mayInteract(player, stone.getBlockPos())) {
                player.displayClientMessage(RitualRuntime.msg("travel_permission"), true);
                return InteractionResult.FAIL;
            }
            if (held.getTagElement("Waystone") != null) return InteractionResult.PASS;
            ItemStack marked = held.copyWithCount(1);
            var data = new WaystoneTarget(level.dimension(), stone.getBlockPos(), stone.identity, stone.name).save();
            data.putUUID("Owner", player.getUUID());
            marked.addTagElement("Waystone", data);
            if (held.getCount() == 1) player.setItemInHand(ctx.getHand(), marked);
            else {
                held.shrink(1);
                if (!player.addItem(marked)) player.drop(marked, false);
            }
            player.displayClientMessage(Component.translatable("ritual.forbidden_hex.waystone.bound"), true);
            return InteractionResult.CONSUME;
        }
        @Override public boolean isFoil(ItemStack stack) { return stack.getTagElement("Waystone") != null || super.isFoil(stack); }
        @Override public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
            var target = WaystoneTarget.read(stack.getTagElement("Waystone"));
            if (target != null) lines.add(target.description());
        }
    }

    public static class CopyRecipe extends CustomRecipe {
        public CopyRecipe(ResourceLocation id, CraftingBookCategory category) { super(id, category); }
        @Override public boolean matches(CraftingContainer grid, Level level) { return !copy(grid).isEmpty(); }
        @Override public ItemStack assemble(CraftingContainer grid, RegistryAccess reg) { return copy(grid); }
        private ItemStack copy(CraftingContainer grid) {
            int blanks = 0;
            ItemStack original = ItemStack.EMPTY;
            for (int i = 0; i < grid.getContainerSize(); i++) {
                ItemStack stack = grid.getItem(i);
                if (stack.isEmpty()) continue;
                if (!stack.is(MARK.get())) return ItemStack.EMPTY;
                if (stack.getTagElement("Waystone") == null) blanks++;
                else if (original.isEmpty() && WaystoneTarget.read(stack.getTagElement("Waystone")) != null) original = stack;
                else return ItemStack.EMPTY;
            }
            return blanks == 1 && !original.isEmpty() ? original.copyWithCount(2) : ItemStack.EMPTY;
        }
        @Override public boolean canCraftInDimensions(int w, int h) { return w * h >= 2; }
        @Override public RecipeSerializer<?> getSerializer() { return copyRecipe.get(); }
    }
}
