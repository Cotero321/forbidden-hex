package com.example.akaishi.forbidden.engine;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 双端公共启动声明。只在原 Forge 构造入口组合，客户端专用回调仍由客户端 setup 持有。
 * ID 是模组内部的稳定名称，不写入资源注册表、协议或存档。
 */
public record CommonModule(Info info, Runnable register) {
    public enum Phase {
        CONTENT, BLOCK_ENTITIES, SETUP, ACTIONS, SYNC, RUNTIME, LIFECYCLE, SOUNDS
    }

    /** 从实际停服表导出的只读接线，不向装配层暴露清理回调。 */
    public record StoppedHook(String id, String owner) {
        public StoppedHook {
            Info.checkId(id);
            Info.checkId(owner);
        }
    }

    /** requires 和 optional 只引用 provides 中的能力，stoppedHooks 声明由本模块负责的停服钩子。 */
    public record Info(String id, int version, Phase phase, List<String> requires, List<String> optional,
                       List<String> provides, List<String> stoppedHooks) {
        private static final Pattern ID = Pattern.compile("[a-z0-9_]+(?:[.][a-z0-9_]+)*");

        public Info {
            checkId(id);
            if (version < 1) throw new IllegalArgumentException("Invalid module version for " + id);
            Objects.requireNonNull(phase, "phase");
            requires = ids(requires);
            optional = ids(optional);
            provides = ids(provides);
            stoppedHooks = ids(stoppedHooks);
        }

        private static List<String> ids(List<String> values) {
            List<String> copy = List.copyOf(values);
            copy.forEach(Info::checkId);
            return copy;
        }

        private static void checkId(String id) {
            if (id.length() > 96 || !ID.matcher(id).matches()) {
                throw new IllegalArgumentException("Invalid common module identifier: " + id);
            }
        }
    }

    public CommonModule {
        Objects.requireNonNull(info, "info");
        Objects.requireNonNull(register, "register");
    }

    /** 单项能力的简写，默认版本 1，能力名与模块 ID 一致。 */
    public CommonModule(String id, Phase phase, Runnable register, String... requires) {
        this(new Info(id, 1, phase, List.of(requires), List.of(), List.of(id), List.of()), register);
    }
}
