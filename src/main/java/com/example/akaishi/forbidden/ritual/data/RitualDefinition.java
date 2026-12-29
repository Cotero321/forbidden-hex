package com.example.akaishi.forbidden.ritual.data;

import com.example.akaishi.forbidden.codex.CodexUnlocks;
import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.RitualStabilizerKind;
import com.example.akaishi.forbidden.ritual.RitualTrait;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * 一个仪式的数据定义（数据包 JSON 解析后的不可变结果），格式见 docs/ritual-runtime-flow.md §7。
 * executionJson 是校验时冻结的同一份配方，包含文件 ID 和解析出的传送策略。
 *
 * @param centerItem  放在核心（兼中心基座）上的中心物品，参与识别仪式（v3）
 * @param unlockKey   解锁用的秘典节点，可为 null（首批测试仪式不挂节点）
 * @param failAtStage 失败判定发生的阶段，从 1 开始
 */
public record RitualDefinition(
        ResourceLocation id,
        RitualCategory category,
        ResourceLocation centerItem,
        ResourceLocation unlockKey,
        Conditions conditions,
        Success success,
        List<Stage> stages,
        int failAtStage,
        int holdTicks,
        int sanLoss,
        List<Outcome> outcomes,
        String executionJson) {

    /** The effective recipe owns the unlock, including shared and non-matching research keys. */
    public boolean unlockedBy(Player player) {
        return unlockKey == null || CodexUnlocks.hasUnlocked(player, unlockKey);
    }

    /** 全部阶段的总源能（点，不是半点；调用 SourceEnergyNetwork.request 时要 ×2）。 */
    public int totalEnergy() {
        int total = 0;
        for (Stage stage : stages) total += stage.durationSeconds() * stage.energyPerSecond();
        return total;
    }

    /** 阶段 1 的物品祭品，按物品 id 合并件数（有序，便于比较和输出）。 */
    public Map<ResourceLocation, Integer> firstStageItems() {
        Map<ResourceLocation, Integer> items = new TreeMap<>();
        if (!stages.isEmpty()) {
            for (Offering offering : stages.get(0).offerings()) {
                if (offering instanceof Offering.Item item) items.merge(item.id(), item.count(), Integer::sum);
                else if (offering instanceof Offering.Credential credential) items.merge(credential.id(), 1, Integer::sum);
            }
        }
        return items;
    }

    /** 阶段 1 物品祭品的总件数；识别时多个仪式都满足，取件数多的。 */
    public int firstStageItemCount() {
        int total = 0;
        for (int count : firstStageItems().values()) total += count;
        return total;
    }

    /** 识别组合（docs/ritual-runtime-flow.md v3 §7.1）：组合相同的两个仪式无法区分，加载时一并拒绝。 */
    public Identity identity() {
        return new Identity(category, centerItem, firstStageItems());
    }

    public record Identity(RitualCategory category, ResourceLocation centerItem, Map<ResourceLocation, Integer> firstStageItems) {
    }

    /**
     * 开始条件。每一项为 null 或空集合表示不限制。
     *
     * @param time      "day" 或 "night"
     * @param weather   "clear"、"rain" 或 "thunder"
     * @param startOnly 只在开始时检查、不参与运行中复查的条件名
     */
    public record Conditions(String time, String weather, Set<Integer> moonPhases, Set<ResourceLocation> biomes,
                             Set<ResourceLocation> dimensions, Set<String> startOnly) {
        public static final Conditions NONE = new Conditions(null, null, Set.of(), Set.of(), Set.of(), Set.of());

        public boolean isStartOnly(String condition) {
            return startOnly.contains(condition);
        }
    }

    /** 成功率加成或扣减项；avoid 列表里 value 是扣减量（正数）。 */
    public record Bonus<T>(T key, double value) {
    }

    public record Success(double base, double cap, double perStabilizer,
                          List<Bonus<RitualStabilizerKind>> preferKind,
                          List<Bonus<RitualTrait>> preferTrait,
                          List<Bonus<RitualTrait>> avoidTrait) {
    }

    /** 特效和音效只存名字，不在这里校验资源是否存在（首批为占位）。 */
    public record Fx(String effect, String sound) {
        public static final Fx NONE = new Fx(null, null);
    }

    public record Stage(int durationSeconds, int energyPerSecond, List<Offering> offerings, Fx fx) {
    }

    public sealed interface Offering {
        record Item(ResourceLocation id, int count) implements Offering {
        }

        record Credential(ResourceLocation id) implements Offering {
        }

        /** offset 相对核心，{x, y, z}。 */
        record Block(ResourceLocation id, int[] offset) implements Offering {
            public Block {
                offset = offset.clone();
            }

            @Override
            public int[] offset() {
                return offset.clone();
            }
        }

        record Entity(ResourceLocation id, int count) implements Offering {
        }

        /** amount 是生命值点数（2 = 1 颗心）。 */
        record Health(float amount) implements Offering {
        }
    }

    public sealed interface Outcome {
        /** 把世界时间推进到下一个 timeOfDay（0..23999）。 */
        record SetTime(int timeOfDay, ResourceLocation dimension) implements Outcome {
        }

        record Lightning(int count, int intervalTicks, int minRadius, int maxRadius, int avoidPlayerRadius,
                         int retries, boolean ignite) implements Outcome {
        }

        /** FIXED 按阶段收取固定费用。DISTANCE 用水平距离报价并锁定安全落点。 */
        enum TravelPolicy { FIXED, DISTANCE }

        record Teleport(String destination, String targets, int radius, TravelPolicy policy) implements Outcome {
            public Teleport {
                Objects.requireNonNull(policy, "policy");
            }
        }

        record Recall() implements Outcome {
        }

        record FollowBond() implements Outcome {
        }

        record Swap() implements Outcome {
        }

        record MutationFeather(int durationSeconds) implements Outcome {
        }

        record LifeDrain(int donorRadius, int halfHpPerSecond, int maxTotalHalfHp) implements Outcome {
        }

        record InfernalEmpower(int radius, int durationSeconds, int energyPerSecond) implements Outcome {
        }

        record BoundWound(int amountHalfHp, int radius) implements Outcome {
        }

        record WitheringCurse(int radius, int durationSeconds) implements Outcome {
        }

        record Weather(boolean rain, int durationSeconds) implements Outcome {
        }

        /** Health in half-HP increments and source energy in the altar's native half-units. */
        record LifeEnergy(int donorRadius, int altarRadius, int halfHpPerSecond, int unitsPerHalfHp,
                          Set<ResourceLocation> donors) implements Outcome {
        }

        record Manuscript(String type) implements Outcome {}

        record SummonChimera() implements Outcome {
        }
    }
}
