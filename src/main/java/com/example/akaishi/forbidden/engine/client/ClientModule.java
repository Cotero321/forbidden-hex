package com.example.akaishi.forbidden.engine.client;

import net.minecraftforge.eventbus.api.IEventBus;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * 客户端专属启动声明，与 {@code CommonModule} 对称，严格隔离在 {@code engine/client} 包下，
 * 独立服务端永不加载。
 */
public record ClientModule(Info info, Consumer<IEventBus> register) {
    /**
     * 客户端装配阶段，严格对齐 Forge 1.20.1 生命周期时序：
     * <ul>
     *   <li>{@link #MOD_CONSTRUCT}：模组构造期同步执行（客户端配置、内置 Shader 元数据、S2C 接收器、mod 总线注册事件与生命周期总线安装）；</li>
     *   <li>{@link #CLIENT_SETUP}：{@code FMLClientSetupEvent#enqueueWork} 阶段执行（渲染器、屏幕、动作姿态、视觉/音效导演与 GPU 计算后端）。</li>
     * </ul>
     */
    public enum Phase {
        MOD_CONSTRUCT, CLIENT_SETUP
    }

    /** 从实际客户端生命周期表导出的只读归属描述，不向装配层暴露回调。 */
    public record LifecycleHook(String id, String owner) {
        public LifecycleHook {
            Info.checkId(id);
            Info.checkId(owner);
        }
    }

    /** requires/optional 只引用 provides 中的能力，logoutHooks/reloadHooks 声明由本模块负责的清理与重载钩子。 */
    public record Info(String id, int version, Phase phase, List<String> requires, List<String> optional,
                       List<String> provides, List<String> logoutHooks, List<String> reloadHooks) {
        private static final Pattern ID = Pattern.compile("[a-z0-9_]+(?:[.][a-z0-9_]+)*");

        public Info {
            checkId(id);
            if (version < 1) throw new IllegalArgumentException("Invalid client module version for " + id);
            Objects.requireNonNull(phase, "phase");
            requires = ids(requires);
            optional = ids(optional);
            provides = ids(provides);
            logoutHooks = ids(logoutHooks);
            reloadHooks = ids(reloadHooks);
        }

        private static List<String> ids(List<String> values) {
            List<String> copy = List.copyOf(values);
            copy.forEach(Info::checkId);
            return copy;
        }

        private static void checkId(String id) {
            if (id.length() > 96 || !ID.matcher(id).matches()) {
                throw new IllegalArgumentException("Invalid client module identifier: " + id);
            }
        }
    }

    public ClientModule {
        Objects.requireNonNull(info, "info");
        Objects.requireNonNull(register, "register");
    }

    /** 适用于 {@link Phase#CLIENT_SETUP} 的无参注册简写。 */
    public static ClientModule setup(Info info, Runnable register) {
        Objects.requireNonNull(register, "register");
        return new ClientModule(info, ignored -> register.run());
    }
}
