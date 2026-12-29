package com.example.akaishi.forbidden.engine;

import com.example.akaishi.forbidden.engine.CommonModule.Info;
import com.example.akaishi.forbidden.engine.CommonModule.StoppedHook;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 冻结公共装配及停服归属，不持有任何游戏事件或会话数据。 */
public final class ModuleBootstrap {
    public enum Status { NEW, REGISTERING, READY, FAILED }

    /** 只列出已正常返回的回调。失败只留一条短诊断，不保存异常对象或回调。 */
    public record Result(Status status, List<Info> registered, String diagnostic) {
        public Result {
            registered = List.copyOf(registered);
        }
    }

    private static final int MAX_DIAGNOSTIC = 512;
    private final List<CommonModule> modules;
    private final List<StoppedHook> stoppedHooks;
    private final List<Info> registered = new ArrayList<>();
    private Status status = Status.NEW;
    private String diagnostic = "";

    public ModuleBootstrap(List<CommonModule> modules, List<StoppedHook> stoppedHooks) {
        this.modules = List.copyOf(modules);
        this.stoppedHooks = List.copyOf(stoppedHooks);
    }

    public synchronized Result snapshot() {
        return new Result(status, registered, diagnostic);
    }

    /** 无副作用地检查整张依赖图，返回不带回调的实际执行顺序。 */
    public List<Info> plan() {
        return resolve().stream().map(CommonModule::info).toList();
    }

    /** 只在全部回调完成后标记成功。Forge 注册不可回滚，失败后禁止从头再跑。 */
    public synchronized Result register() {
        if (status == Status.READY) return snapshot();
        if (status == Status.FAILED) throw new IllegalStateException(diagnostic);
        if (status == Status.REGISTERING) throw new IllegalStateException("Reentrant module registration");

        status = Status.REGISTERING;
        String context = "Module validation";
        try {
            for (CommonModule module : resolve()) {
                Info info = module.info();
                context = "Module " + info.id() + " [" + info.phase() + "]";
                module.register().run();
                registered.add(info);
            }
            status = Status.READY;
            return snapshot();
        } catch (RuntimeException | Error failure) {
            status = Status.FAILED;
            String message = context + " failed: " + failure;
            diagnostic = message.length() <= MAX_DIAGNOSTIC ? message : message.substring(0, MAX_DIAGNOSTIC - 3) + "...";
            if (failure instanceof VirtualMachineError || failure instanceof ThreadDeath) throw failure;
            throw new IllegalStateException(diagnostic, failure);
        }
    }

    private List<CommonModule> resolve() {
        Map<String, Integer> positions = new HashMap<>();
        for (int i = 0; i < modules.size(); i++) {
            Info info = modules.get(i).info();
            Integer first = positions.putIfAbsent(info.id(), i);
            if (first != null) {
                throw new IllegalArgumentException("Duplicate module " + info.id() + " at #" + (first + 1)
                        + " [" + modules.get(first).info().phase() + "] and #" + (i + 1) + " [" + info.phase() + "]");
            }
        }

        Map<String, Info> providers = new HashMap<>();
        Map<String, String> owners = new LinkedHashMap<>();
        for (CommonModule module : modules) {
            Info info = module.info();
            for (String capability : info.provides()) {
                Info first = providers.putIfAbsent(capability, info);
                if (first != null) {
                    throw new IllegalArgumentException("Duplicate capability " + capability + " provided by "
                            + first.id() + " and " + info.id());
                }
            }
            for (String hook : info.stoppedHooks()) {
                claim(owners, hook, info.id(), "declaration");
            }
        }
        validateHooks(owners);

        // 同一提供者可满足多项能力。阶段内按声明顺序选择第一个就绪模块。
        List<CommonModule> ordered = new ArrayList<>(modules);
        ordered.sort(Comparator.comparing(module -> module.info().phase()));
        Map<String, Map<String, String>> pending = new LinkedHashMap<>();
        for (CommonModule module : ordered) {
            Info info = module.info();
            Map<String, String> dependencies = new LinkedHashMap<>();
            Set<String> requested = new LinkedHashSet<>(info.requires());
            requested.addAll(info.optional());
            if (requested.size() != info.requires().size() + info.optional().size()) {
                throw new IllegalArgumentException("Duplicate capability dependency in " + info.id()
                        + ": required " + info.requires() + ", optional " + info.optional());
            }
            for (String capability : requested) {
                if (!providers.containsKey(capability) && info.optional().contains(capability)) continue;
                dependencies.putIfAbsent(provider(info, capability, providers), capability);
            }
            pending.put(info.id(), dependencies);
        }

        List<CommonModule> result = new ArrayList<>(modules.size());
        while (!pending.isEmpty()) {
            String ready = pending.entrySet().stream().filter(entry -> entry.getValue().isEmpty())
                    .map(Map.Entry::getKey).findFirst().orElseThrow(() -> cycle(pending));
            result.add(modules.get(positions.get(ready)));
            pending.remove(ready);
            pending.values().forEach(dependencies -> dependencies.remove(ready));
        }
        return result;
    }

    private static String provider(Info consumer, String capability, Map<String, Info> providers) {
        Info provider = providers.get(capability);
        if (provider == null) {
            throw new IllegalArgumentException("Missing capability " + capability + " required by " + consumer.id());
        }
        if (provider.phase().compareTo(consumer.phase()) > 0) {
            throw new IllegalArgumentException(consumer.id() + " [" + consumer.phase() + "] requires " + capability
                    + " from later module " + provider.id() + " [" + provider.phase() + "]");
        }
        return provider.id();
    }

    private static void claim(Map<String, String> owners, String id, String owner, String source) {
        String first = owners.putIfAbsent(id, owner);
        if (first != null) {
            throw new IllegalArgumentException("Duplicate stop hook " + source + " " + id + ": " + first + " and " + owner);
        }
    }

    private void validateHooks(Map<String, String> declared) {
        Map<String, String> wired = new LinkedHashMap<>();
        for (StoppedHook hook : stoppedHooks) {
            claim(wired, hook.id(), hook.owner(), "binding");
        }
        declared.forEach((id, owner) -> {
            String actual = wired.remove(id);
            if (actual == null) {
                throw new IllegalArgumentException("Missing stop hook " + id + " declared by " + owner);
            }
            if (!owner.equals(actual)) {
                throw new IllegalArgumentException("Stop hook " + id + " declared by " + owner + " but bound to " + actual);
            }
        });
        if (!wired.isEmpty()) {
            var extra = wired.entrySet().iterator().next();
            throw new IllegalArgumentException("Undeclared stop hook " + extra.getKey() + " bound to " + extra.getValue());
        }
    }

    /** 无就绪项时每个剩余节点都有未满足的前驱，沿前驱走到首次重复即可排除环外节点。 */
    private static IllegalArgumentException cycle(Map<String, Map<String, String>> pending) {
        String id = pending.keySet().iterator().next();
        Map<String, Integer> path = new LinkedHashMap<>();
        while (!path.containsKey(id)) {
            path.put(id, path.size());
            id = pending.get(id).keySet().iterator().next();
        }
        StringBuilder loop = new StringBuilder("Module cycle: ");
        for (String module : new ArrayList<>(path.keySet()).subList(path.get(id), path.size())) {
            loop.append(module).append(" requires ").append(pending.get(module).values().iterator().next())
                    .append(" -> ");
        }
        return new IllegalArgumentException(loop.append(id).toString());
    }
}
