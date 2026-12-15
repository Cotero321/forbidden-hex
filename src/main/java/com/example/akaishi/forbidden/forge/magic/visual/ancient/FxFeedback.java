package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.wand.WandItem;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

public final class FxFeedback implements AncientFxDirector.Effect {
    private AncientSpellFx commit;
    private String tip;
    private int ink;
    private int material;

    public static int tipColor(String tipId, int inkRgb) {
        String part = tipId == null ? "" : tipId.replace("forbidden_hex_wand_tip_", "");
        if (part.startsWith("ink_")) {
            var definition = MagicInkTable.get(part.substring(4));
            return definition == null ? inkRgb : definition.rgb();
        }
        if (part.startsWith("source_")) {
            for (var source : MagicSource.values()) if (part.substring(7).equals(source.id())) return source.rgb();
        }
        return switch (part) {
            case "copper" -> 0xE08A5A;
            case "iron" -> 0xD6D6D0;
            case "gold" -> 0xF2CF5A;
            case "diamond" -> 0x6FE3D2;
            case "netherite" -> 0x5E5258;
            case "amethyst" -> 0xA877E0;
            case "echo" -> 0x1E8A8F;
            case "nether_star" -> 0xF6F3DA;
            default -> inkRgb;
        };
    }

    public void onEvent(ClientLevel level, AncientSpellFx event) {
        commit = event;
        ink = MagicInkTable.get(event.spell().ink()).rgb();
        tip = level.getEntity(event.casterId()) instanceof LivingEntity caster ? WandItem.tipId(caster.getItemInHand(event.hand())) : "";
        material = tipColor(tip, ink);
    }

    public boolean tick(ClientLevel level) {
        return level.getGameTime() - commit.worldTick() < 8;
    }

    public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        float age = level.getGameTime() - commit.worldTick() + frame.partialTick();
        if (age < 0 || age >= 8 || !(level.getEntity(commit.casterId()) instanceof LivingEntity caster)) return;
        float detail = ClientVisualBudget.detailScale(level, caster.position());
        if (detail <= 0) return;
        var camera = frame.camera();
        var pose = frame.poseStack();
        var position = FxAnchor.outlet(level, caster, commit.hand(), pose, frame.projection(), camera.getPosition(), frame.partialTick()).subtract(camera.getPosition());
        pose.translate(position.x, position.y, position.z);
        pose.mulPose(camera.rotation());
        var matrix = pose.last().pose();
        float flash = FxEnvelope.pop(age, 1, 3);
        float radius = .10f + .12f * FxEnvelope.smooth(age / 4f);
        if (flash > 0) EnergyGeometry.disc(buffers.getBuffer(EnergyGeometry.energyType()), matrix, radius * .65f, 12,
                flash * .78f, 0, red(ink), green(ink), blue(ink));
        boolean dark = tip.endsWith("_netherite") || tip.endsWith("_echo");
        var surface = buffers.getBuffer(dark ? EnergyRenderTypes.volume(false) : EnergyGeometry.energyType());
        float strength = FxEnvelope.env(age, 2, 2, 4) * (tip.endsWith("_iron") ? .56f : .7f);
        if (detail > .5f) EnergyGeometry.runeRing(surface, matrix, "*+<>^#".substring(0, commit.spell().tier() + 2),
                .22f, .05f, age * 8, strength, red(material), green(material), blue(material));
        EnergyGeometry.ringBand(surface, matrix, .205f, .22f, detail <= .5f ? 12 : detail < 1f ? 20 : 32,
                0, 360, strength, strength * .85f, red(material), green(material), blue(material));
        if (dark) {
            int rim = tip.endsWith("_echo") ? 0x52D6DC : 0xC9B8A6;
            EnergyGeometry.ringBand(buffers.getBuffer(EnergyGeometry.energyType()), matrix, .22f, .226f, 20,
                    0, 360, strength * .8f, strength * .5f, red(rim), green(rim), blue(rim));
        }
    }

    private static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    private static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }
}
