package com.example.akaishi.forbidden.forge.armor.client;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.armor.ArmorStyle;
import com.example.akaishi.forbidden.armor.ForgedArmorItem;
import com.example.akaishi.forbidden.armor.ForgedGeoArmorItem;
import com.example.akaishi.forbidden.forge.client.visual.SageItemSurfaces;
import com.ssakuracotero.umbralib.api.client.render.SurfaceLayers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.client.model.pipeline.VertexConsumerWrapper;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;

public final class ForgedArmorRenderer extends GeoArmorRenderer<ForgedGeoArmorItem> {
    private static final int HEAVY_TILES_PER_AXIS = 16;
    private static final int CLOTH_TILES_PER_AXIS = 18;
    private static final int HEAVY_FIRST_FLOW_TILE = 47;
    private static final int CLOTH_FIRST_FLOW_TILE = 61;
    private static final int FLOW_FRAMES = 4;
    private static final int TICKS_PER_FRAME = 4;

    // This ordering is shared by the Blockbench texture source. Tile 0 is the complete default skin.
    private static final Map<String, Integer> METAL = tiles(1,
            "starfallen_iron", "molten_steel", "shadow_iron", "flawless_silver", "void_obsidian",
            "polar_silver", "moonshadow_silver", "storm_copper", "corroded_copper", "aurum",
            "sinking_lead", "fool_gold_block", "blood_iron", "star_mithril", "conductive_alloy",
            "source_superconducting_gold", "sage_alloy");
    private static final Map<String, Integer> LEATHER = tiles(18,
            "hardened_leather", "carbonized_flesh", "active_protoplasm", "abyssal_slime",
            "ice_frost_hide", "abyssal_soft_hide", "shriveled_eyeball", "shadow_beast_hide",
            "glow_hide", "bone_leather", "thunder_beast_hide", "pure_dragon_hide", "dream_skin",
            "strong_acid_soft_hide", "star_dragon_hide", "chimera_stitched_hide", "sage_hide");
    private static final Map<String, Integer> THREAD = tiles(35,
            "windwhisper_thread", "shadow_spider_silk", "thorn_fiber", "active_vine_silk",
            "phantom_fluff", "holy_light_thread", "extreme_cold_fiber", "thunder_thread",
            "corrupted_thread", "abyssal_soft_thread", "molten_fiber", "source_energy_fiber");
    private static final Map<String, Integer> SILK = tiles(HEAVY_FIRST_FLOW_TILE,
            "moonlight_brocade", "scorching_sun_brocade", "flourishing_brocade", "sage_brocade",
            "underworld_soul_silk", "antimagic_silk", "thunderlight_luo_silk", "soul_binding_band",
            "void_fine_silk", "dream_gauze", "frost_spun_silk", "source_silk",
            "source_superconducting_fabric", "source_weave");

    private final boolean heavy;
    private final int tilesPerAxis;
    private int metalTile;
    private int backPlateTile;
    private int secondaryMetalTile;
    private int leatherTile;
    private int threadTile;
    private int silkTile;
    private final Map<Integer, List<SurfaceVertex>> surfaceVertices = new HashMap<>();
    private final ResourceLocation surfaceTexture;
    private boolean collectingSurface;

    private record SurfaceVertex(float x, float y, float z, float r, float g, float b, float a,
                                  float u, float v, int overlay, int light, float nx, float ny, float nz) {
        void emit(VertexConsumer out) { out.vertex(x,y,z,r,g,b,a,u,v,overlay,light,nx,ny,nz); }
    }

    private ForgedArmorRenderer(ArmorStyle style) {
        super(new ArmorModel(style));
        heavy = style == ArmorStyle.HEAVY;
        tilesPerAxis = heavy ? HEAVY_TILES_PER_AXIS : CLOTH_TILES_PER_AXIS;
        surfaceTexture = asset("textures/models/armor/forged_" + style.id() + "_materials.png");
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer out, int light, int overlay,
                                float red, float green, float blue, float alpha) {
        surfaceVertices.clear();
        collectingSurface = true;
        try {
            super.renderToBuffer(pose, out, light, overlay, red, green, blue, alpha);
            var buffers = net.minecraft.client.Minecraft.getInstance().renderBuffers().bufferSource();
            // Inventory portraits use the GUI's orthographic projection, independently of world composition.
            boolean gui = Math.abs(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix().m33()) > .5f;
            for (var entry : surfaceVertices.entrySet()) {
                SurfaceLayers.draw(SageItemSurfaces.material(entry.getKey(), true, tilesPerAxis), surfaceTexture,
                        buffers, gui, true, vertices -> entry.getValue().forEach(vertex -> vertex.emit(vertices)));
            }
        } finally {
            collectingSurface = false;
            surfaceVertices.clear();
        }
    }

    private static final class ArmorModel extends GeoModel<ForgedGeoArmorItem> {
        private final ResourceLocation model;
        private final ResourceLocation texture;

        private ArmorModel(ArmorStyle style) {
            String name = "forged_" + style.id();
            model = asset("geo/armor/" + name + ".geo.json");
            texture = asset("textures/models/armor/" + name + "_materials.png");
        }

        @Override
        public ResourceLocation getModelResource(ForgedGeoArmorItem item) {
            return model;
        }

        @Override
        public ResourceLocation getTextureResource(ForgedGeoArmorItem item) {
            return texture;
        }

        @Override
        public ResourceLocation getAnimationResource(ForgedGeoArmorItem item) {
            return null;
        }
    }

    public static IClientItemExtensions createItemExtension() {
        return new IClientItemExtensions() {
            private ForgedArmorRenderer renderer;

            @Override
            public HumanoidModel<?> getHumanoidArmorModel(LivingEntity wearer, ItemStack stack,
                                                           EquipmentSlot slot, HumanoidModel<?> baseModel) {
                if (renderer == null) {
                    // Forge initializes item extensions in the Item constructor, before style is assigned.
                    renderer = new ForgedArmorRenderer(((ForgedGeoArmorItem) stack.getItem()).style());
                }
                renderer.selectMaterials(stack.getTag(), wearer.level().getGameTime());
                renderer.prepForRender(wearer, stack, slot, baseModel);
                return renderer;
            }
        };
    }

    private void selectMaterials(CompoundTag tag, long gameTime) {
        MaterialTiles tiles = materialTiles(tag, gameTime, heavy);
        metalTile = tiles.metal();
        backPlateTile = tiles.back();
        secondaryMetalTile = tiles.trim();
        leatherTile = tiles.leather();
        threadTile = tiles.thread();
        silkTile = tiles.silk();
    }

    static MaterialTiles materialTiles(CompoundTag tag, long gameTime, boolean heavy) {
        if (tag == null) {
            return MaterialTiles.DEFAULT;
        }
        int firstFlowTile = heavy ? HEAVY_FIRST_FLOW_TILE : CLOTH_FIRST_FLOW_TILE;
        int frame = Math.floorMod(gameTime / TICKS_PER_FRAME, FLOW_FRAMES);
        int metal = METAL.getOrDefault(tag.getString(ForgedArmorItem.METAL), 0);
        int secondary = METAL.getOrDefault(tag.getString(ForgedArmorItem.SECONDARY_METAL), 0);
        int lining = LEATHER.getOrDefault(tag.getString(ForgedArmorItem.LEATHER), 0);
        int stitching = THREAD.getOrDefault(tag.getString(ForgedArmorItem.THREAD), 0);
        int silk = heavy ? 0 : SILK.getOrDefault(tag.getString(ForgedArmorItem.SILK), 0);
        int metalTile = flowTile(metal, tag.getBoolean(ForgedArmorItem.METAL_ACTIVATED), frame, firstFlowTile);
        int backPlate = heavy && ForgedArmorItem.hasBackPlate(tag)
                ? METAL.getOrDefault(tag.getString(ForgedArmorItem.BACK_PLATE_METAL), 0) : 0;
        int backPlateTile = backPlate == 0 ? metalTile
                : flowTile(backPlate, tag.getBoolean(ForgedArmorItem.BACK_PLATE_ACTIVATED), frame, firstFlowTile);
        int trimTile = secondary == 0 ? metalTile
                : flowTile(secondary, ForgedArmorItem.isSecondaryMetalActivated(tag), frame, firstFlowTile);
        return new MaterialTiles(metalTile, backPlateTile, trimTile,
                flowTile(lining, tag.getBoolean(ForgedArmorItem.LEATHER_ACTIVATED), frame, firstFlowTile),
                flowTile(stitching, tag.getBoolean(ForgedArmorItem.THREAD_ACTIVATED), frame, firstFlowTile),
                flowTile(silk, tag.getBoolean(ForgedArmorItem.SILK_ACTIVATED), frame, firstFlowTile));
    }

    private static int flowTile(int material, boolean activated, int frame, int firstFlowTile) {
        return activated && material != 0 ? firstFlowTile + (material - 1) * FLOW_FRAMES + frame : material;
    }

    record MaterialTiles(int metal, int back, int trim, int leather, int thread, int silk) {
        private static final MaterialTiles DEFAULT = new MaterialTiles(0, 0, 0, 0, 0, 0);
    }

    /** Maps a worn-atlas tile to its material and phase in the 16px inventory atlas. */
    static int iconVariant(int tile, int firstMaterial, boolean heavy) {
        int firstFlowTile = heavy ? HEAVY_FIRST_FLOW_TILE : CLOTH_FIRST_FLOW_TILE;
        if (tile < firstFlowTile) return (tile - firstMaterial) * (FLOW_FRAMES + 1);
        int flow = tile - firstFlowTile;
        int material = 1 + flow / FLOW_FRAMES;
        return (material - firstMaterial) * (FLOW_FRAMES + 1) + 1 + flow % FLOW_FRAMES;
    }

    @Override
    public void renderCubesOfBone(PoseStack poseStack, GeoBone bone, VertexConsumer consumer,
                                 int light, int overlay, float red, float green, float blue, float alpha) {
        if (bone.getCubes().isEmpty()) {
            return;
        }
        String boneName = bone.getName();
        int tile = 0;
        if (boneName.endsWith("_secondary")) {
            tile = secondaryMetalTile;
        } else if (boneName.endsWith("_metal")) {
            tile = metalTile;
        } else if (boneName.endsWith("_leather")) {
            tile = leatherTile;
        } else if (boneName.endsWith("_thread")) {
            tile = threadTile;
        } else if (boneName.endsWith("_silk")) {
            tile = silkTile;
        }
        AtlasConsumer backPlate = boneName.equals("armorBody_metal") && backPlateTile != metalTile
                ? new AtlasConsumer(consumer, backPlateTile, tilesPerAxis, null, this) : null;
        super.renderCubesOfBone(poseStack, bone, new AtlasConsumer(consumer, tile, tilesPerAxis, backPlate, this),
                light, overlay, red, green, blue, alpha);
    }

    @Override
    public void createVerticesOfQuad(GeoQuad quad, Matrix4f pose, Vector3f normal, VertexConsumer consumer,
                                     int light, int overlay, float red, float green, float blue, float alpha) {
        // The armor model faces north in bone space. Only the torso's south faces use the back plate.
        if (quad.direction() == Direction.SOUTH && consumer instanceof AtlasConsumer atlas && atlas.backPlate != null) {
            consumer = atlas.backPlate;
        }
        super.createVerticesOfQuad(quad, pose, normal, consumer, light, overlay, red, green, blue, alpha);
    }

    private static Map<String, Integer> tiles(int start, String... names) {
        Map<String, Integer> tiles = new HashMap<>();
        for (int i = 0; i < names.length; i++) {
            tiles.put(AkaishiMod.MOD_ID + ":" + names[i], start + i);
            // Ember iron uses the existing rust-red metal swatch and its activated frames.
            if (names[i].equals("blood_iron")) tiles.put(AkaishiMod.MOD_ID + ":ember_iron_ingot", start + i);
        }
        return Map.copyOf(tiles);
    }

    private static ResourceLocation asset(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }

    private static final class AtlasConsumer extends VertexConsumerWrapper {
        private final int column;
        private final int row;
        private final int tilesPerAxis;
        private final AtlasConsumer backPlate;
        private final ForgedArmorRenderer owner;
        private final int tile;

        private AtlasConsumer(VertexConsumer parent, int tile, int tilesPerAxis, AtlasConsumer backPlate, ForgedArmorRenderer owner) {
            super(parent);
            this.owner = owner;
            this.tile = tile;
            this.backPlate = backPlate;
            this.tilesPerAxis = tilesPerAxis;
            column = tile % tilesPerAxis;
            row = tile / tilesPerAxis;
        }

        @Override
        public void vertex(float x, float y, float z, float red, float green, float blue, float alpha,
                           float u, float v, int overlay, int light, float nx, float ny, float nz) {
            parent.vertex(x, y, z, red, green, blue, alpha, (u + column) / tilesPerAxis,
                    (v + row) / tilesPerAxis, overlay, light, nx, ny, nz);
            int profile = tile == 17 ? 1 : tile == 34 ? 3 : tile == 50 && !owner.heavy ? 2 : -1;
            if (owner.collectingSurface && profile >= 0) {
                owner.surfaceVertices.computeIfAbsent(profile, ignored -> new ArrayList<>()).add(new SurfaceVertex(
                        x,y,z,red,green,blue,alpha,(u + column) / tilesPerAxis,(v + row) / tilesPerAxis,
                        overlay,light,nx,ny,nz));
            }
        }
    }
}
