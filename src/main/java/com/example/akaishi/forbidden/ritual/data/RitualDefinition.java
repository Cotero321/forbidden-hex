package com.example.akaishi.forbidden.ritual.data;

import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.RitualStabilizerKind;
import com.example.akaishi.forbidden.ritual.RitualTrait;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Set;

/**
 * 一个仪式的数据定义（数据包 JSON 解析后的不可变结果），格式见 docs/ritual-runtime-flow.md §7。
 * 这里只存数据，不含运行逻辑；成功率计算、阶段推进和产出处理器都在后续实现。
 *
 * @param unlockKey   解锁用的秘典节点，可为 null（首批测试仪式不挂节点）
 * @param failAtStage 失败判定发生的阶段，从 1 开始
 */
public record RitualDefinition(
        ResourceLocation id,
        RitualCategory category,
        ResourceLocation unlockKey,
        Conditions conditions,
        Success success,
        List<Stage> stages,
        int failAtStage,
        int holdTicks,
        int sanLoss,
        List<Outcome> outcomes) {

    /** 全部阶段的总源能（点，不是半点；调用 SourceEnergyNetwork.request 时要 ×2）。 */
    public int totalEnergy() {
        int total = 0;
        for (Stage stage : stages) total += stage.durationSeconds() * stage.energyPerSecond();
        return total;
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

        /** offset 相对核心，{x, y, z}。 */
        record Block(ResourceLocation id, int[] offset) implements Offering {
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

        /** targets 为 "initiator" 或 "within_blocks"（后者包含发起者，radius 为格数）。 */
        record Teleport(String destination, String targets, int radius) implements Outcome {
        }
    }
}