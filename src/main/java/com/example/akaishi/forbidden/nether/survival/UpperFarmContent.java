package com.example.akaishi.forbidden.nether.survival;

import com.example.akaishi.AkaishiMod;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowlFoodItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemNameBlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public final class UpperFarmContent {
    public static RegistrySupplier<HeartcapBlock> HEARTCAP;
    public static RegistrySupplier<Block> FARMLAND, EMBER_WOOL;
    public static RegistrySupplier<Item> ASH_WHEAT, COPPERHEART_POTATO, VELVET_BEAN, LANTERN_FRUIT, RUST_PEPPER;
    public static RegistrySupplier<Item> FLATBREAD, BAKED_POTATO, BEAN_STEW, LANTERN_PIE, PEPPER_ROAST;
    public static RegistrySupplier<Item> WITHERED_BEEF, WITHERED_MUTTON, WITHERED_PORKCHOP, WITHERED_HOGLIN_RIB;
    public static RegistrySupplier<Item> COOKED_WITHERED_BEEF, COOKED_WITHERED_MUTTON, COOKED_WITHERED_PORKCHOP, COOKED_WITHERED_HOGLIN_RIB;
    private static final List<RegistrySupplier<Item>> CREATIVE_ITEMS = new ArrayList<>();

    private UpperFarmContent() {}

    public enum CropKind {
        WHEAT("ash_wheat", "ashen_meadow", false),
        POTATO("copperheart_potato", "cinder_hills", true),
        BEAN("velvet_bean", "duskroot_woodland", true),
        FRUIT("lantern_fruit", "soullight_hollows", false),
        PEPPER("rust_pepper", "obsidian_tables", false);

        private final String name;
        private final String habitat;
        private final boolean plantsHarvest;
        private RegistrySupplier<UpperCropBlock> block;
        private RegistrySupplier<Block> wild;
        private RegistrySupplier<Item> seed, harvest;

        CropKind(String name, String habitat, boolean plantsHarvest) {
            this.name = name;
            this.habitat = habitat;
            this.plantsHarvest = plantsHarvest;
        }

        public CropBlock crop() { return block.get(); }
        public Block wild() { return wild.get(); }
        public Item seed() { return seed.get(); }
        public Item harvest() { return harvest.get(); }
        public static CropKind forHabitat(String name) {
            for (CropKind kind : values()) if (kind.habitat.equals(name)) return kind;
            return null;
        }

        private void register(Registrar<Block> blocks, Registrar<Item> items) {
            block = blocks.register(id(name + "_crop"), () -> this == WHEAT ? new AshWheatBlock() : new UpperCropBlock(this));
            wild = blocks.register(id("wild_" + name), () -> this == WHEAT ? new AshWheatBlock.Wild() : new WildUpperCropBlock(this));
            String seedName = plantsHarvest ? name : name + "_seeds";
            seed = item(items, seedName, () -> new ItemNameBlockItem(block.get(), this == POTATO ? food(1, .3F) : new Item.Properties()));
            harvest = plantsHarvest ? seed : item(items, name, () -> new Item(this == FRUIT ? food(3, .4F) : new Item.Properties()));
        }
    }

    public static void register() {
        var manager = RegistrarManager.get(AkaishiMod.MOD_ID);
        var blocks = manager.get(Registries.BLOCK);
        var items = manager.get(Registries.ITEM);
        FARMLAND = blocks.register(id("ash_farmland"), AshFarmlandBlock::new);
        HEARTCAP = blocks.register(id("heartcap"), HeartcapBlock::new);
        item(items, "heartcap", () -> new BlockItem(HEARTCAP.get(), food(3, .4F)));
        EMBER_WOOL = blocks.register(id("ember_wool"), () -> new Block(BlockBehaviour.Properties.copy(Blocks.BROWN_WOOL)));
        item(items, "ash_farmland", () -> new BlockItem(FARMLAND.get(), new Item.Properties()));
        item(items, "ember_wool", () -> new BlockItem(EMBER_WOOL.get(), new Item.Properties()));
        for (CropKind kind : CropKind.values()) kind.register(blocks, items);
        ASH_WHEAT = CropKind.WHEAT.harvest;
        COPPERHEART_POTATO = CropKind.POTATO.harvest;
        VELVET_BEAN = CropKind.BEAN.harvest;
        LANTERN_FRUIT = CropKind.FRUIT.harvest;
        RUST_PEPPER = CropKind.PEPPER.harvest;
        FLATBREAD = meal(items, "ash_flatbread", 5, .6F);
        BAKED_POTATO = meal(items, "baked_copperheart_potato", 5, .6F);
        BEAN_STEW = item(items, "velvet_bean_stew", () -> new BowlFoodItem(food(8, .7F).stacksTo(1)));
        LANTERN_PIE = meal(items, "lantern_fruit_pie", 7, .5F);
        PEPPER_ROAST = meal(items, "rust_pepper_roast", 10, .8F);
        WITHERED_BEEF = meat(items, "withered_beef", 3, .3F);
        WITHERED_MUTTON = meat(items, "withered_mutton", 2, .3F);
        WITHERED_PORKCHOP = meat(items, "withered_porkchop", 3, .3F);
        WITHERED_HOGLIN_RIB = meat(items, "withered_hoglin_rib", 3, .3F);
        COOKED_WITHERED_BEEF = meat(items, "cooked_withered_beef", 8, .8F);
        COOKED_WITHERED_MUTTON = meat(items, "cooked_withered_mutton", 6, .8F);
        COOKED_WITHERED_PORKCHOP = meat(items, "cooked_withered_porkchop", 8, .8F);
        COOKED_WITHERED_HOGLIN_RIB = meat(items, "cooked_withered_hoglin_rib", 8, .8F);
    }

    private static ResourceLocation id(String path) { return new ResourceLocation(AkaishiMod.MOD_ID, path); }

    private static RegistrySupplier<Item> item(Registrar<Item> items, String name, Supplier<Item> factory) {
        var value = items.register(id(name), factory);
        CREATIVE_ITEMS.add(value);
        return value;
    }

    private static Item.Properties food(int nutrition, float saturation) {
        return new Item.Properties().food(new FoodProperties.Builder().nutrition(nutrition).saturationMod(saturation).build());
    }

    private static RegistrySupplier<Item> meal(Registrar<Item> items, String name, int nutrition, float saturation) {
        return item(items, name, () -> new Item(food(nutrition, saturation)));
    }

    private static RegistrySupplier<Item> meat(Registrar<Item> items, String name, int nutrition, float saturation) {
        return item(items, name, () -> new Item(new Item.Properties().food(new FoodProperties.Builder()
                .nutrition(nutrition).saturationMod(saturation).meat().build())));
    }

    public static void addCreativeItems(CreativeModeTab.Output output) {
        CREATIVE_ITEMS.forEach(entry -> output.accept(entry.get()));
    }
}
