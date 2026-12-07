package com.example.akaishi.forbidden.ritual;

import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/**
 * 仪式演出的客户端挂钩（docs/ritual-runtime-flow.md §11；visual/仪式演出_01/视觉规格-v4-光尘.md）。
 * 公共代码只经这里通知客户端，不引用客户端类；客户端启动时注册实现，专用服务端保持空实现。
 * 全部回调都在客户端主线程上调用（方块实体同步包与方块事件包都在主线程处理）。
 */
public final class RitualFxHooks {
    /** 结算种类，作方块事件参数（原版方块事件包每个参数只有 1 字节）。 */
    public static final int END_SUCCESS = 0;
    public static final int END_FAILED = 1;
    public static final int END_ABORTED = 2;

    public interface Client {
        default void chalkMotes(RitualChalkBlockEntity mark, RitualCategory category, RandomSource random) { }

        /** 核心收到同步（中心物品或演出状态变化，含进入区块时的首包）。 */
        void coreSynced(RitualCoreBlockEntity core);

        /**
         * 阶段点吞噬了一件基座祭品（第 6 条）。pedestal 为 {@link RitualLayout#PEDESTALS} 下标；
         * order 为同一批吞噬里的先后（0 起），用于依次起飞。进入区块时的首包不重播旧批次。
         */
        void absorb(RitualCoreBlockEntity core, int pedestal, ItemStack item, int order);

        /** 仪式结算（END_*，与扣 SAN 同一刻）。核心被拆除时方块已不在，原版丢弃这条事件，收不到。 */
        void ended(RitualCoreBlockEntity core, int outcome);
    }

    private static final Client NONE = new Client() {
        @Override
        public void coreSynced(RitualCoreBlockEntity core) { }

        @Override
        public void absorb(RitualCoreBlockEntity core, int pedestal, ItemStack item, int order) { }

        @Override
        public void ended(RitualCoreBlockEntity core, int outcome) { }
    };

    private static volatile Client client = NONE;

    private RitualFxHooks() { }

    public static void setClient(Client value) {
        client = value == null ? NONE : value;
    }

    /** 当前挂钩（公共代码调用；GameTest 借此临时换成记录器后恢复）。 */
    public static Client client() {
        return client;
    }
}
