package com.example.akaishi.forbidden.action.client.pose;

import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.net.ActionNetwork;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Forbidden Hex 本体原生玩家/人形实体姿态与手持渲染总管线。
 *
 * <p>职责：
 * <ul>
 *   <li>取代旧 Ulib 迁入的 {@code WeaponSwingRenderer/Dispatcher} 以及分散的 {@code AncientFlashPlayerPoseMixin} /
 *       {@code AncientExecutionHandMixin}。</li>
 *   <li>按 {@link PoseLayer#priority()} 降序和 {@link ActionChannel} 压制关系统一仲裁多姿态层。</li>
 *   <li>单层异常按 {@code 类名#阶段} 只记一次日志并回退原版；所有渲染钩子外层强制 {@code pushPose/popPose} 平衡。</li>
 * </ul>
 */
public final class ActionPosePipeline {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<Item, PoseLayer> BY_ITEM = new ConcurrentHashMap<>();
    private static final List<PoseLayer> GLOBALS = new ArrayList<>();
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();
    private static volatile List<PoseLayer> distinct = List.of();

    private record ActiveLayer(PoseLayer layer, InteractionHand hand, ItemStack stack, boolean active) {
        ActionChannel effectiveChannel() {
            ActionChannel declared = layer.channel();
            // 若单手武器层挂在副手，按副手通道仲裁以免误压主手
            if (declared == ActionChannel.MAIN_HAND && hand == InteractionHand.OFF_HAND) {
                return ActionChannel.OFF_HAND;
            }
            return declared;
        }
    }

    private ActionPosePipeline() {
    }

    public static synchronized void registerItem(Item item, PoseLayer layer) {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(layer, "layer");
        PoseLayer previous = BY_ITEM.put(item, layer);
        if (previous != null && previous != layer) {
            LOGGER.warn("Action pose layer for {} replaced: {} -> {}", item,
                    previous.getClass().getName(), layer.getClass().getName());
        }
        rebuildDistinct();
    }

    public static synchronized void registerGlobal(PoseLayer layer) {
        Objects.requireNonNull(layer, "layer");
        if (!GLOBALS.contains(layer)) {
            GLOBALS.add(layer);
            GLOBALS.sort(Comparator.comparingInt(PoseLayer::priority).reversed());
            rebuildDistinct();
        }
    }

    public static synchronized boolean unregisterGlobal(PoseLayer layer) {
        if (layer == null) {
            return false;
        }
        boolean removed = GLOBALS.remove(layer);
        if (removed) {
            rebuildDistinct();
        }
        return removed;
    }

    @Nullable
    public static PoseLayer findItemLayer(ItemStack stack) {
        return stack == null || stack.isEmpty() ? null : BY_ITEM.get(stack.getItem());
    }

    private static void rebuildDistinct() {
        Set<PoseLayer> unique = Collections.newSetFromMap(new IdentityHashMap<>());
        unique.addAll(GLOBALS);
        unique.addAll(BY_ITEM.values());
        List<PoseLayer> sorted = new ArrayList<>(unique);
        sorted.sort(Comparator.comparingInt(PoseLayer::priority).reversed());
        distinct = List.copyOf(sorted);
    }

    /** 收集当前对 {@code entity} 参与评估的层（按优先级降序排列，仅真正 active 的层才会占用通道压制低层）。 */
    private static List<ActiveLayer> resolveActive(@Nullable LivingEntity entity, float partialTick) {
        if (entity == null || (BY_ITEM.isEmpty() && GLOBALS.isEmpty())) {
            return List.of();
        }
        List<ActiveLayer> candidates = new ArrayList<>(4);
        Set<PoseLayer> seenGlobals = Collections.newSetFromMap(new IdentityHashMap<>());
        ItemStack mainStack = entity.getMainHandItem();
        ItemStack offStack = entity.getOffhandItem();

        for (PoseLayer global : GLOBALS) {
            if (test(global, "appliesTo", () -> global.appliesTo(entity)) && seenGlobals.add(global)) {
                boolean active = test(global, "isActive",
                        () -> global.isActive(entity, InteractionHand.MAIN_HAND, mainStack, partialTick));
                candidates.add(new ActiveLayer(global, InteractionHand.MAIN_HAND, mainStack, active));
            }
        }
        PoseLayer mainLayer = findItemLayer(mainStack);
        if (mainLayer != null) {
            boolean active = test(mainLayer, "isActive",
                    () -> mainLayer.isActive(entity, InteractionHand.MAIN_HAND, mainStack, partialTick));
            candidates.add(new ActiveLayer(mainLayer, InteractionHand.MAIN_HAND, mainStack, active));
        }
        PoseLayer offLayer = findItemLayer(offStack);
        // 主副手允许共享同一个单手武器层实例（如双持两把锻造武器）；双持同一全身/上身双手层实例（如两把古剑/两本秘典）只取一次
        if (offLayer != null && (offLayer != mainLayer || offLayer.channel() == ActionChannel.MAIN_HAND)) {
            boolean active = test(offLayer, "isActive",
                    () -> offLayer.isActive(entity, InteractionHand.OFF_HAND, offStack, partialTick));
            candidates.add(new ActiveLayer(offLayer, InteractionHand.OFF_HAND, offStack, active));
        }
        if (candidates.size() > 1) {
            candidates.sort(Comparator.comparingInt((ActiveLayer a) -> a.layer().priority()).reversed());
        }
        // 仅真正处于 active 接管态的高优层才占用其 ActionChannel，并压制同通道及下级通道的低优先级层
        List<ActiveLayer> filtered = new ArrayList<>(candidates.size());
        EnumSet<ActionChannel> occupiedChannels = EnumSet.noneOf(ActionChannel.class);
        for (ActiveLayer candidate : candidates) {
            ActionChannel ch = candidate.effectiveChannel();
            boolean suppressed = false;
            for (ActionChannel higher : occupiedChannels) {
                if (higher == ch || higher.suppresses(ch)) {
                    suppressed = true;
                    break;
                }
            }
            if (!suppressed) {
                filtered.add(candidate);
                if (candidate.active()) {
                    occupiedChannels.add(ch);
                }
            }
        }
        return filtered;
    }

    /** Hook: {@code LivingEntity#swing} 客户端挥手起始。直接派发给被挥动之手的绑定层与激活全局层。 */
    public static void swingStarted(LivingEntity entity, InteractionHand hand, int durationTicks) {
        if (entity == null || hand == null) {
            return;
        }
        ItemStack stack = entity.getItemInHand(hand);
        PoseContext.SwingStart ctx = new PoseContext.SwingStart(entity, hand, stack, durationTicks);
        for (PoseLayer global : GLOBALS) {
            if (test(global, "appliesTo", () -> global.appliesTo(entity))) {
                run(global, "onSwingStart", () -> global.onSwingStart(ctx));
            }
        }
        PoseLayer handLayer = findItemLayer(stack);
        if (handLayer != null) {
            run(handLayer, "onSwingStart", () -> handLayer.onSwingStart(ctx));
        }
    }

    /** Hook: {@code HumanoidModel#setupAnim} HEAD。 */
    public static boolean suppressesVanillaSwing(LivingEntity entity) {
        float partial = Minecraft.getInstance().getFrameTime();
        List<ActiveLayer> layers = resolveActive(entity, partial);
        if (layers.isEmpty()) {
            return false;
        }
        InteractionHand hand = entity.swingingArm == null ? InteractionHand.MAIN_HAND : entity.swingingArm;
        ItemStack stack = entity.getItemInHand(hand);
        for (ActiveLayer active : layers) {
            if (test(active.layer(), "replacesVanillaSwing",
                    () -> active.layer().replacesVanillaSwing(entity, hand, stack))) {
                return true;
            }
        }
        return false;
    }

    /** Hook: {@code ItemInHandRenderer#renderHandsWithItems} HEAD。 */
    public static boolean hidesFirstPersonHands(LocalPlayer player, float partialTick) {
        List<ActiveLayer> layers = resolveActive(player, partialTick);
        for (ActiveLayer active : layers) {
            if (test(active.layer(), "hidesFirstPersonHands",
                    () -> active.layer().hidesFirstPersonHands(player, partialTick))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Hook: {@code HumanoidModel#setupAnim} TAIL。
     * 按优先级从低到高叠加（高优先级覆盖低优先级），最后统一同步 PlayerModel 衣袖覆盖层。
     */
    public static boolean poseModel(LivingEntity entity, HumanoidModel<?> model, float attackProgress) {
        if (model == null) {
            return false;
        }
        float partial = Minecraft.getInstance().getFrameTime();
        List<ActiveLayer> layers = resolveActive(entity, partial);
        if (layers.isEmpty()) {
            return false;
        }
        boolean posed = false;
        // 低优先级先写、高优先级后写，确保高优先级拥有最终骨骼控制权
        for (int i = layers.size() - 1; i >= 0; i--) {
            ActiveLayer active = layers.get(i);
            PoseContext.ModelPose ctx = new PoseContext.ModelPose(entity, model, active.hand(),
                    active.stack(), attackProgress, partial);
            posed |= run(active.layer(), "poseModel", () -> active.layer().poseModel(ctx));
        }
        if (posed && model instanceof PlayerModel<?> playerModel) {
            HumanoidTorsoGuard.syncOverlays(playerModel);
        }
        return posed;
    }

    /** Hook: {@code ItemInHandLayer#renderArmWithItem} HEAD。强制 PoseStack 平衡保护。 */
    public static boolean renderHeldItem(LivingEntity entity, ArmedModel model, ItemStack stack,
                                         ItemDisplayContext display, HumanoidArm arm, PoseStack pose,
                                         MultiBufferSource buffers, int packedLight) {
        if (arm == null || pose == null || buffers == null) {
            return false;
        }
        float partial = Minecraft.getInstance().getFrameTime();
        List<ActiveLayer> layers = resolveActive(entity, partial);
        if (layers.isEmpty()) {
            return false;
        }
        InteractionHand hand = arm == entity.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        PoseContext.HeldItem ctx = new PoseContext.HeldItem(entity, model, hand, arm, stack, display,
                pose, buffers, packedLight);
        Set<PoseLayer> tried = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ActiveLayer active : layers) {
            if (!tried.add(active.layer())) {
                continue;
            }
            pose.pushPose();
            boolean handled;
            try {
                handled = test(active.layer(), "renderHeldItem", () -> active.layer().renderHeldItem(ctx));
            } finally {
                pose.popPose();
            }
            if (handled) {
                return true;
            }
        }
        return false;
    }

    /** Hook: Forge {@code RenderHandEvent}。强制 PoseStack 平衡保护。 */
    public static boolean firstPerson(AbstractClientPlayer player, InteractionHand hand, ItemStack stack,
                                      float swingProgress, float equipProgress, float partialTick, PoseStack pose,
                                      MultiBufferSource buffers, int packedLight) {
        if (hand == null || pose == null || buffers == null) {
            return false;
        }
        List<ActiveLayer> layers = resolveActive(player, partialTick);
        if (layers.isEmpty()) {
            return false;
        }
        PoseContext.FirstPerson ctx = new PoseContext.FirstPerson(player, hand, stack, swingProgress,
                equipProgress, partialTick, pose, buffers, packedLight);
        Set<PoseLayer> tried = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ActiveLayer active : layers) {
            if (!tried.add(active.layer())) {
                continue;
            }
            pose.pushPose();
            boolean handled;
            try {
                handled = test(active.layer(), "renderFirstPerson", () -> active.layer().renderFirstPerson(ctx));
            } finally {
                pose.popPose();
            }
            if (handled) {
                return true;
            }
        }
        return false;
    }

    /** 登出/切世界统一重置所有姿态层、躯干缓存与动作网络镜像。 */
    public static void resetAll() {
        for (PoseLayer layer : distinct) {
            run(layer, "reset", layer::reset);
        }
        HumanoidTorsoGuard.clear();
        ActionNetwork.clearClientMirrors();
    }

    private static boolean run(PoseLayer layer, String stage, Runnable action) {
        try {
            action.run();
            return true;
        } catch (RuntimeException failure) {
            report(layer, stage, failure);
            return false;
        }
    }

    private static boolean test(PoseLayer layer, String stage, BooleanSupplier action) {
        try {
            return action.getAsBoolean();
        } catch (RuntimeException failure) {
            report(layer, stage, failure);
            return false;
        }
    }

    private static void report(PoseLayer layer, String stage, RuntimeException failure) {
        String name = layer.getClass().getName();
        if (REPORTED.add(name + '#' + stage)) {
            LOGGER.error("Action pose layer {} failed in {}; falling back to vanilla (logged once)",
                    name, stage, failure);
        }
    }
}
