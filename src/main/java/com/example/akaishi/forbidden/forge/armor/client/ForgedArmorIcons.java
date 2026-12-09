package com.example.akaishi.forbidden.forge.armor.client;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.armor.ArmorPart;
import com.example.akaishi.forbidden.armor.ArmorStyle;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ForgedArmorIcons {
    private static final int COLUMNS = 24;
    private static final int ROWS = 23;
    // Each material has one ordinary tile and four activated tiles, after its group's default tile.
    private static final int METAL = 1;
    private static final int BACK = 87;
    private static final int TRIM = 173;
    private static final int LEATHER = 259;
    private static final int THREAD = 345;
    private static final int SILK = 406;
    private static final int LINING = 477;
    private static final int[] LAYER_STARTS = {0, METAL, BACK, TRIM, LEATHER, THREAD, SILK, LINING};

    private static final List<ArmorPart> PARTS = List.of(ArmorPart.HELMET, ArmorPart.CHEST,
            ArmorPart.LEGS, ArmorPart.BOOTS);

    private ForgedArmorIcons() {}

    @SubscribeEvent
    public static void registerModels(ModelEvent.RegisterAdditional event) {
        for (ArmorStyle style : ArmorStyle.values()) {
            for (ArmorPart part : PARTS) event.register(iconModel(style, part));
        }
    }

    @SubscribeEvent
    public static void wrapModels(ModelEvent.ModifyBakingResult event) {
        var models = event.getModels();
        for (ArmorStyle style : ArmorStyle.values()) {
            for (ArmorPart part : PARTS) {
                var id = new ModelResourceLocation(asset(itemPath(style, part)), "inventory");
                BakedModel item = models.get(id);
                BakedModel icon = models.get(iconModel(style, part));
                if (item == null || icon == null) continue;
                TextureAtlasSprite sprite = icon.getParticleIcon();
                if (sprite.contents().width() != COLUMNS * 16 || sprite.contents().height() != ROWS * 16) continue;
                models.put(id, new InventoryModel(item, new IconQuads(sprite, id), style == ArmorStyle.HEAVY));
            }
        }
    }

    private static ResourceLocation iconModel(ArmorStyle style, ArmorPart part) {
        return asset("armor_icons/" + itemPath(style, part));
    }

    private static String itemPath(ArmorStyle style, ArmorPart part) {
        String slot = style == ArmorStyle.ROBE && part == ArmorPart.LEGS ? ArmorPart.ROBE_BOTTOM.id() : part.id();
        return "forged_" + style.id() + "_" + slot;
    }

    private static ResourceLocation asset(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }

    private static final class InventoryModel extends BakedModelWrapper<BakedModel> {
        private final ItemOverrides overrides;

        InventoryModel(BakedModel item, IconQuads icons, boolean heavy) {
            super(item);
            overrides = new ItemOverrides() {
                @Override
                public BakedModel resolve(BakedModel model, ItemStack stack, ClientLevel level,
                                          LivingEntity entity, int seed) {
                    BakedModel mesh = item.getOverrides().resolve(item, stack, level, entity, seed);
                    return new ItemView(mesh == null ? item : mesh, icons, stack, level, heavy);
                }
            };
        }

        @Override
        public ItemOverrides getOverrides() {
            return overrides;
        }
    }

    private static final class ItemView extends BakedModelWrapper<BakedModel> {
        private final IconQuads icons;
        private final ItemStack stack;
        private final ClientLevel level;
        private final boolean heavy;

        ItemView(BakedModel item, IconQuads icons, ItemStack stack, ClientLevel level, boolean heavy) {
            super(item);
            this.icons = icons;
            this.stack = stack;
            this.level = level;
            this.heavy = heavy;
        }

        @Override
        public boolean usesBlockLight() {
            // GuiGraphics chooses lighting before it asks the item model for its GUI transform.
            return false;
        }

        @Override
        public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean leftHand) {
            if (context != ItemDisplayContext.GUI) return originalModel.applyTransform(context, pose, leftHand);
            long tick = level == null ? Minecraft.getInstance().gui.getGuiTicks() : level.getGameTime();
            var tiles = ForgedArmorRenderer.materialTiles(stack.getTag(), tick, heavy);
            return icons.model(tiles, heavy);
        }
    }

    private static final class IconQuads {
        private final BakedQuad[] quads = new BakedQuad[ROWS * COLUMNS];
        private final TextureAtlasSprite sprite;

        IconQuads(TextureAtlasSprite sprite, ResourceLocation modelId) {
            this.sprite = sprite;
            var bakery = new FaceBakery();
            var from = new Vector3f(0, 0, 8);
            var to = new Vector3f(16, 16, 8);
            int layer = 0;
            for (int i = 0; i < quads.length; i++) {
                if (layer + 1 < LAYER_STARTS.length && i == LAYER_STARTS[layer + 1]) layer++;
                // A separate depth for each disjoint mask keeps enchantment glint from stacking.
                from.z = to.z = 8 + layer / 128f;
                float left = (i % COLUMNS) * 16f / COLUMNS;
                float top = (i / COLUMNS) * 16f / ROWS;
                var uv = new BlockFaceUV(new float[]{left, top, left + 16f / COLUMNS, top + 16f / ROWS}, 0);
                var face = new BlockElementFace(null, 100 + layer, "", uv);
                quads[i] = bakery.bakeQuad(from, to, face, sprite, Direction.SOUTH,
                        BlockModelRotation.X0_Y0, null, false, modelId);
            }
        }

        BakedModel model(ForgedArmorRenderer.MaterialTiles tiles, boolean heavy) {
            var faces = List.of(quads[0], quad(METAL, 1, tiles.metal(), heavy),
                    quad(BACK, 1, tiles.back(), heavy), quad(TRIM, 1, tiles.trim(), heavy),
                    quad(LEATHER, 18, tiles.leather(), heavy), quad(THREAD, 35, tiles.thread(), heavy),
                    quad(SILK, 47, tiles.silk(), heavy), quad(LINING, 47, tiles.silk(), heavy));
            return new SimpleBakedModel(faces, Map.of(), false, false, false, sprite,
                    ItemTransforms.NO_TRANSFORMS, ItemOverrides.EMPTY) {
                @Override
                public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random) {
                    return side == null ? faces : List.of();
                }

                @Override
                public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) {
                    return List.of(RenderType.entityCutout(sprite.atlasLocation()));
                }
            };
        }

        private BakedQuad quad(int base, int firstMaterial, int tile, boolean heavy) {
            return quads[base + (tile == 0 ? 0 : 1 + ForgedArmorRenderer.iconVariant(tile, firstMaterial, heavy))];
        }
    }
}
