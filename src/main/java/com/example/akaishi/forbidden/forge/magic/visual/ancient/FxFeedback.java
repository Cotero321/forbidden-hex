package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.forge.magic.visual.WandTipEffects;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellCoreItem;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.wand.WandItem;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

public final class FxFeedback implements AncientFxDirector.GraphEffect {
    private AncientSpellFx commit;
    private LivingEntity caster;
    private ItemStack held;
    private Assembly assembly;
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

    /** Inventory sync may replace the stack, but a different socket or wand part breaks a cast. */
    record Assembly(String tip, String handle, String core) {
        static Assembly capture(ClientLevel level, AncientSpellFx event) {
            return level.getEntity(event.casterId()) instanceof LivingEntity owner && owner.isAlive()
                    ? capture(owner.getItemInHand(event.hand()), event) : null;
        }

        Vec3 sample(ClientLevel level, AncientSpellFx event, VisualPipelineFrame frame) {
            if (!(level.getEntity(event.casterId()) instanceof LivingEntity owner) || !owner.isAlive()
                    || !matches(owner.getItemInHand(event.hand()), event)) return null;
            return outlet(level, owner, event, frame);
        }

        static Assembly capture(ItemStack wand, AncientSpellFx event) {
            if (!(wand.getItem() instanceof WandItem) || WandItem.parts(wand).size() != 3
                    || AncientSpellCoreItem.spell(WandItem.spell(wand)) != event.spell()) return null;
            return new Assembly(WandItem.tipId(wand), WandItem.handleId(wand), WandItem.coreId(wand));
        }

        boolean matches(ItemStack wand, AncientSpellFx event) {
            return wand.getItem() instanceof WandItem && tip.equals(WandItem.tipId(wand))
                    && handle.equals(WandItem.handleId(wand)) && core.equals(WandItem.coreId(wand))
                    && AncientSpellCoreItem.spell(WandItem.spell(wand)) == event.spell();
        }
    }

    /** A projectile can outlive its owner or wand. Only take off from a matching hand. */
    public static Vec3 launchOutlet(ClientLevel level, AncientSpellFx event, VisualPipelineFrame frame) {
        if (!(level.getEntity(event.casterId()) instanceof LivingEntity owner) || !owner.isAlive()
                || Assembly.capture(owner.getItemInHand(event.hand()), event) == null) return null;
        return outlet(level, owner, event, frame);
    }

    private static Vec3 outlet(ClientLevel level, LivingEntity caster, AncientSpellFx commit,
                               VisualPipelineFrame frame) {
        return WandTipEffects.worldCrystalTip(level, caster.getUUID(), commit.hand(), frame.poseStack(),
                frame.projection(), frame.camera().getPosition(), frame.partialTick());
    }

    @Override public void onEvent(ClientLevel level, AncientSpellFx event) {
        commit = event;
        caster = null;
        if (!(level.getEntity(event.casterId()) instanceof LivingEntity owner) || !owner.isAlive()) return;
        held = owner.getItemInHand(event.hand());
        assembly = Assembly.capture(held, event);
        if (assembly == null) return;
        caster = owner;
        ink = MagicInkTable.get(event.spell().ink()).rgb();
        material = tipColor(assembly.tip(), ink);
    }

    @Override public boolean tick(ClientLevel level) {
        if (caster == null || !caster.isAlive() || level.getEntity(commit.casterId()) != caster
                || level.getGameTime() - commit.worldTick() >= 8) return false;
        held = caster.getItemInHand(commit.hand());
        return assembly.matches(held, commit);
    }

    @Override public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        float age = level.getGameTime() - commit.worldTick() + frame.partialTick();
        if (age < 0 || age >= 7.5f || caster == null || !caster.isAlive()) return;
        ItemStack current = caster.getItemInHand(commit.hand());
        if (current != held && !assembly.matches(current, commit)) return;
        float detail = ClientVisualBudget.detailScale(level, caster.position());
        if (detail <= 0) return;
        var eye = frame.camera().getPosition();
        Vec3 anchor = outlet(level, caster, commit, frame);
        if (anchor == null) return;
        var relative = anchor.subtract(eye);
        float distance = (float) relative.length();
        if (distance < .08f) return;
        var look = caster.getViewVector(frame.partialTick());
        var up = caster.getUpVector(frame.partialTick());
        Matrix4f pose = new Matrix4f(frame.poseStack().last().pose())
                .translate((float) relative.x, (float) relative.y, (float) relative.z)
                .rotate(new Quaternionf().lookAlong((float) look.x, (float) look.y, (float) look.z,
                        (float) up.x, (float) up.y, (float) up.z).conjugate());
        AncientOutlet outlet = AncientOutlet.of(commit.spell());
        if (outlet == AncientOutlet.FORK) {
            float radius = Math.min(.45f, .161f * distance);
            Matrix4f forkPose = new Matrix4f(pose).scale(radius, radius, radius);
            pass.glass(out -> AncientOutlet.release(out, forkPose, age, detail, material));
            return;
        }
        float scale = Math.min(.255f + commit.spell().tier() * .032f,
                (.122f + .009f * commit.spell().tier()) * distance);
        Matrix4f paintPose = new Matrix4f(pose).scale(scale, scale, scale);
        pass.glass(out -> outlet.paint(out, paintPose, commit.spell(), age, detail, ink, material));
    }
}
