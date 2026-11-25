package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.WitheredRemnantEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.armortrim.ArmorTrim;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.ItemArmorGeoLayer;

import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.EnumSet;

/** Vanilla-textured armor fitted to v11's articulated limbs; no armor baked into the entity. */
final class RemnantArmorLayer extends ItemArmorGeoLayer<WitheredRemnantEntity> {
    private final Map<String, List<Piece>> pieces = buildPieces();

    RemnantArmorLayer(GeoRenderer<WitheredRemnantEntity> renderer) {
        super(renderer);
    }

    private record Piece(EquipmentSlot slot, ModelPart model, ModelPart trimModel, float x, float y, float z,
                         float scaleX, float scaleY, float scaleZ) {}

    private static Piece piece(EquipmentSlot slot, int u, int v, float width, float height, float depth,
                               float centerX, float centerY, float centerZ,
                               float targetWidth, float targetHeight, float targetDepth,
                               float inflate, boolean mirror) {
        // v advances by the source segment's height, so the sleeve/leg sides keep
        // the original 64x32 atlas rows rather than repeating a full limb texture.
        float marginY = Math.min(inflate, .25F);
        int originalV = slot == EquipmentSlot.HEAD ? 0 : 16;
        ModelPart.Cube sides = new ModelPart.Cube(u, v, -width/2, -height/2, -depth/2,
                width, height, depth, inflate, marginY, inflate, mirror, 64, 32,
                EnumSet.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST));
        // Caps always use the original uncut limb's atlas row. Moving a whole UV
        // net down to the lower segment would otherwise sample side pixels here.
        ModelPart.Cube top = new ModelPart.Cube(u, originalV, -width/2, -height/2, -depth/2,
                width, 0, depth, inflate, marginY, inflate, mirror, 64, 32, EnumSet.of(Direction.DOWN));
        ModelPart.Cube bottom = new ModelPart.Cube(u, originalV, -width/2, height/2, -depth/2,
                width, 0, depth, inflate, marginY, inflate, mirror, 64, 32, EnumSet.of(Direction.UP));
        ModelPart model = new ModelPart(List.of(sides, top, bottom), Map.of());
        List<ModelPart.Cube> trimCubes = new ArrayList<>();
        trimCubes.add(sides);
        if (v == originalV) trimCubes.add(top);
        if (slot == EquipmentSlot.HEAD || v + height == originalV + 12) trimCubes.add(bottom);
        ModelPart trimModel = new ModelPart(List.copyOf(trimCubes), Map.of());
        return new Piece(slot, model, trimModel, centerX, centerY, centerZ,
                targetWidth / width, targetHeight / height, targetDepth / depth);
    }

    private static Map<String, List<Piece>> buildPieces() {
        var head = EquipmentSlot.HEAD;
        var chest = EquipmentSlot.CHEST;
        var legs = EquipmentSlot.LEGS;
        var feet = EquipmentSlot.FEET;
        Map<String, List<Piece>> result = new java.util.HashMap<>();
        result.put("head", List.of(piece(head, 0, 0, 8, 8, 8,
                0, 28.8F, -0.4F, 8.5F, 10.0F, 8.5F, 1, false)));
        result.put("body", List.of(
                piece(legs, 16, 16, 8, 12, 4, 0, 18, 0, 9, 12, 5, .5F, false),
                piece(chest, 16, 16, 8, 12, 4, 0, 18, 0, 9, 12, 5, 1, false)));
        for (boolean left : new boolean[]{false, true}) {
            String side = left ? "left" : "right";
            float sign = left ? -1 : 1;
            result.put("arm_" + side, List.of(piece(chest, 40, 16, 4, 6, 4,
                    sign * 6.5F, 19.475F, 0, 4, 7.05F, 4, 1, left)));
            result.put("forearm_" + side, List.of(piece(chest, 40, 22, 4, 6, 4,
                    sign * 6.5F, 13.55F, 0, 3.76F, 7.1F, 3.76F, 1, left)));
            result.put("leg_" + side, List.of(piece(legs, 0, 16, 4, 6, 4,
                    sign * 2.15F, 8.9F, 0, 4, 6.2F, 4, .5F, left)));
            result.put("shin_" + side, List.of(
                    piece(legs, 0, 22, 4, 3, 4, sign * 2.15F, 4.6F, 0,
                            3.82F, 3.9F, 3.82F, .5F, left),
                    piece(feet, 0, 22, 4, 3, 4, sign * 2.15F, 4.6F, 0,
                            3.82F, 3.9F, 3.82F, 1, left)));
            result.put("foot_" + side, List.of(
                    piece(legs, 0, 25, 4, 3, 4, sign * 2.15F, 1.575F, -.615F,
                            4.16F, 3.15F, 5.47F, .5F, left),
                    piece(feet, 0, 25, 4, 3, 4, sign * 2.15F, 1.575F, -.615F,
                            4.16F, 3.15F, 5.47F, 1, left)));
        }
        return Map.copyOf(result);
    }

    @Override
    public void renderForBone(PoseStack pose, WitheredRemnantEntity resident, GeoBone bone,
                              RenderType renderType, MultiBufferSource buffers, VertexConsumer buffer,
                              float partialTick, int light, int overlay) {
        List<Piece> fitted = pieces.get(bone.getName());
        if (fitted == null) return;
        for (Piece piece : fitted) {
            ItemStack stack = resident.getItemBySlot(piece.slot());
            if (!(stack.getItem() instanceof ArmorItem armor) || armor.getEquipmentSlot() != piece.slot()) continue;
            pose.pushPose();
            try {
                // Inherit the current bone exactly once. ModelPart uses downwards Y;
                // GeckoLib uses upwards Y and inverted Bedrock X at this point.
                pose.translate(-piece.x() / 16.0, piece.y() / 16.0, piece.z() / 16.0);
                pose.scale(-piece.scaleX(), -piece.scaleY(), piece.scaleZ());
                renderVanillaArmorPiece(pose, resident, bone, piece.slot(), stack, piece.model(),
                        buffers, partialTick, light, overlay);
                // GeckoLib 4.4.9's helper predates this vanilla pass. Resolve the
                // current atlas on every render so F3+T cannot leave stale sprites.
                ArmorTrim.getTrim(resident.level().registryAccess(), stack).ifPresent(trim -> {
                    var texture = piece.slot() == EquipmentSlot.LEGS
                            ? trim.innerTexture(armor.getMaterial()) : trim.outerTexture(armor.getMaterial());
                    var sprite = Minecraft.getInstance().getModelManager().getAtlas(Sheets.ARMOR_TRIMS_SHEET)
                            .getSprite(texture);
                    piece.trimModel().render(pose, sprite.wrap(buffers.getBuffer(Sheets.armorTrimsSheet())),
                            light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
                });
            } finally {
                pose.popPose();
                // Match ItemArmorGeoLayer 4.4.9's buffer restoration, including
                // the trim pass: the following body bones reuse this builder.
                buffers.getBuffer(renderType);
            }
        }
    }
}
