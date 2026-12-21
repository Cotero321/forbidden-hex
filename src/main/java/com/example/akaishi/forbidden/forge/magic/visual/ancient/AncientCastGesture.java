package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 瞬发古代法术的短施法动作（IV11 起，目前只接魂魄出窍）：前刺抬杖 → 手腕回勾 → 回拉复位，共 12 tick。
 * 由施法出口事件（COMMIT + OUTLET_SIGNATURE）触发，所有观察者可见第三人称动作。
 * 仅服务端结算后的出口事件驱动动作。拒绝、抵抗和取消不作成功施法。
 */
public final class AncientCastGesture {
    private static final int TICKS = 12;
    private static final int MAX_CASTS = 128;
    private static final Map<Integer, Cast> CASTS = new LinkedHashMap<>();

    private record Cast(Player player, AncientSpellFx commit, FxFeedback.Assembly assembly) { }

    private record Motion(float amount, float hook) { }

    private AncientCastGesture() { }

    static void accept(ClientLevel level, AncientSpellFx packet) {
        if (packet.spell() != AncientSpell.IMPERIUS || packet.phase() != AncientSpellFx.Phase.COMMIT
                || packet.flags() != AncientSpellFx.OUTLET_SIGNATURE) return;
        if (!(level.getEntity(packet.casterId()) instanceof Player player) || !player.isAlive()) return;
        var assembly = FxFeedback.Assembly.capture(player.getItemInHand(packet.hand()), packet);
        if (assembly == null) return;
        if (!CASTS.containsKey(player.getId()) && CASTS.size() >= MAX_CASTS)
            CASTS.remove(CASTS.keySet().iterator().next());
        CASTS.put(player.getId(), new Cast(player, packet, assembly));
    }

    static void prune(ClientLevel level) {
        CASTS.values().removeIf(cast -> cast.player().level() != level || !cast.player().isAlive()
                || level.getGameTime() >= cast.commit().worldTick() + TICKS
                || !cast.assembly().matches(cast.player().getItemInHand(cast.commit().hand()), cast.commit()));
    }

    static void clear() {
        CASTS.clear();
    }

    private static Motion motion(Player player, InteractionHand hand, float partialTick) {
        Cast cast = CASTS.get(player.getId());
        if (cast == null || cast.player() != player || cast.commit().hand() != hand) return null;
        float age = player.level().getGameTime() - cast.commit().worldTick() + partialTick;
        if (age < 0 || age >= TICKS) return null;
        float amount = age < 3 ? smooth(age / 3) : age < 6 ? 1 : 1 - smooth((age - 6) / 6);
        float hook = smooth((age - 3) / 3) * (age < 6 ? 1 : amount);
        return amount > .001f ? new Motion(amount, hook) : null;
    }

    public static boolean isActive(Player player, float partialTick) {
        if (player == null) return false;
        for (InteractionHand hand : InteractionHand.values()) {
            if (motion(player, hand, partialTick) != null) return true;
        }
        return false;
    }

    /** 第一人称手部变换；返回 true 表示已接管本帧变换。终极闪光姿态优先，由调用方保证先判断。 */
    public static boolean applyFirstPerson(PoseStack pose, LocalPlayer player, HumanoidArm arm, float partialTick, float equip) {
        InteractionHand hand = arm == player.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        Motion motion = motion(player, hand, partialTick);
        if (motion == null) return false;
        float sign = arm == HumanoidArm.RIGHT ? 1f : -1f;
        float amount = motion.amount(), hook = motion.hook();
        pose.translate(sign * (.56f - .06f * amount), -.52f - equip * .6f + .08f * amount, -.72f - .12f * amount);
        pose.mulPose(Axis.XP.rotationDegrees(-40f * amount + 25f * hook));
        pose.mulPose(Axis.ZP.rotationDegrees(-sign * 15f * hook));
        return true;
    }

    /** 第三人称：持杖手前抬后回勾，另一只手 0.4 倍幅度张掌后撤。 */
    public static void poseArms(Player player, PlayerModel<?> model, float partialTick) {
        for (InteractionHand hand : InteractionHand.values()) {
            Motion motion = motion(player, hand, partialTick);
            if (motion == null) continue;
            HumanoidArm side = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
            float sign = side == HumanoidArm.RIGHT ? 1f : -1f;
            ModelPart wand = side == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
            ModelPart other = side == HumanoidArm.RIGHT ? model.leftArm : model.rightArm;
            blend(wand, -80f + 30f * motion.hook(), sign * -12f, sign * 6f * motion.hook(), motion.amount());
            blend(other, -35f, sign * 18f, sign * 15f, .4f * motion.amount());
            model.rightSleeve.copyFrom(model.rightArm);
            model.leftSleeve.copyFrom(model.leftArm);
            return;
        }
    }

    private static void blend(ModelPart arm, float pitch, float yaw, float roll, float amount) {
        arm.xRot = Mth.rotLerp(amount, arm.xRot * Mth.RAD_TO_DEG, pitch) * Mth.DEG_TO_RAD;
        arm.yRot = Mth.rotLerp(amount, arm.yRot * Mth.RAD_TO_DEG, yaw) * Mth.DEG_TO_RAD;
        arm.zRot = Mth.rotLerp(amount, arm.zRot * Mth.RAD_TO_DEG, roll) * Mth.DEG_TO_RAD;
    }

    private static float smooth(float x) {
        float t = Mth.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
