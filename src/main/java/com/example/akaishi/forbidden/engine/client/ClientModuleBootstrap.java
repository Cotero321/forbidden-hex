package com.example.akaishi.forbidden.engine.client;

import com.example.akaishi.forbidden.engine.client.ClientModule.Info;
import com.example.akaishi.forbidden.engine.client.ClientModule.LifecycleHook;
import com.example.akaishi.forbidden.engine.client.ClientModule.Phase;
import net.minecraftforge.eventbus.api.IEventBus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 冻结客户端模块化装配、依赖拓扑及断线/重载钩子归属。
 * 支持按阶段（{@link Phase#MOD_CONSTRUCT} → {@link Phase#CLIENT_SETUP}）先后执行，
 * 并在进入首阶段前一次性校验整张依赖图与全部内置生命周期钩子。
 */
public final class ClientModuleBootstrap {
    public enum Status { NEW, CONSTRUCTING, CONSTRUCTED, SETTING_UP, READY, FAILED }

    public record Result(Status status, List<Info> registered, String diagnostic) {
        public Result {
            registered = List.copyOf(registered);
        }
    }

    private static final int MAX_DIAGNOSTIC = 512;
    private final List<ClientModule> modules;
    private final List<LifecycleHook> logoutHooks;
    private final List<LifecycleHook> reloadHooks;
    private final List<Info> registered = new ArrayList<>();
    private List<ClientModule> resolved;
    private Status status = Status.NEW;
    private String diagnostic = "";

    public ClientModuleBootstrap(List<ClientModule> modules,
                                 List<LifecycleHook> logoutHooks,
                                 List<LifecycleHook> reloadHooks) {
        this.modules = List.copyOf(modules);
        this.logoutHooks = List.copyOf(logoutHooks);
        this.reloadHooks = List.copyOf(reloadHooks);
    }

    public synchronized Result snapshot() {
        return new Result(status, registered, diagnostic);
    }

    /** 无副作用地校验整张客户端依赖图与钩子归属，返回实际执行顺序。 */
    public List<Info> plan() {
        return resolve().stream().map(ClientModule::info).toList();
    }

    /** 在模组构造阶段执行全部 {@link Phase#MOD_CONSTRUCT} 模块。 */
    public synchronized Result registerModConstruction(IEventBus modBus) {
        Objects.requireNonNull(modBus, "modBus");
        if (status == Status.CONSTRUCTED || status == Status.READY) return snapshot();
        if (status == Status.FAILED) throw new IllegalStateException(diagnostic);
        if (status != Status.NEW) throw new IllegalStateException("Unexpected client bootstrap state: " + status);

        status = Status.CONSTRUCTING;
        String context = "Client module validation";
        try {
            resolved = resolve();
            for (ClientModule module : resolved) {
                Info info = module.info();
                if (info.phase() != Phase.MOD_CONSTRUCT) continue;
                context = "Client module " + info.id() + " [" + info.phase() + "]";
                module.register().accept(modBus);
                registered.add(info);
            }
            status = Status.CONSTRUCTED;
            return snapshot();
        } catch (RuntimeException | Error failure) {
            return fail(context, failure);
        }
    }

    /** 在 {@code FMLClientSetupEvent#enqueueWork} 中执行全部 {@link Phase#CLIENT_SETUP} 模块。 */
    public synchronized Result registerClientSetup() {
        if (status == Status.READY) return snapshot();
        if (status == Status.FAILED) throw new IllegalStateException(diagnostic);
        if (status != Status.CONSTRUCTED) {
            throw new IllegalStateException("registerModConstruction must complete before registerClientSetup, state=" + status);
        }

        status = Status.SETTING_UP;
        String context = "Client setup";
        try {
            for (ClientModule module : resolved) {
                Info info = module.info();
                if (info.phase() != Phase.CLIENT_SETUP) continue;
                context = "Client module " + info.id() + " [" + info.phase() + "]";
                module.register().accept(null);
                registered.add(info);
            }
            status = Status.READY;
            return snapshot();
        } catch (RuntimeException | Error failure) {
            return fail(context, failure);
        }
    }

    private Result fail(String context, Throwable failure) {
        status = Status.FAILED;
        String message = context + " failed: " + failure;
        diagnostic = message.length() <= MAX_DIAGNOSTIC ? message : message.substring(0, MAX_DIAGNOSTIC - 3) + "...";
        if (failure instanceof VirtualMachineError || failure instanceof ThreadDeath) throw (Error) failure;
        throw new IllegalStateException(diagnostic, failure);
    }

    private List<ClientModule> resolve() {
        Map<String, Integer> positions = new HashMap<>();
        for (int i = 0; i < modules.size(); i++) {
            Info info = modules.get(i).info();
            Integer first = positions.putIfAbsent(info.id(), i);
            if (first != null) {
                throw new IllegalArgumentException("Duplicate client module " + info.id() + " at #" + (first + 1)
                        + " [" + modules.get(first).info().phase() + "] and #" + (i + 1) + " [" + info.phase() + "]");
            }
        }

        Map<String, Info> providers = new HashMap<>();
        Map<String, String> declaredLogout = new LinkedHashMap<>();
        Map<String, String> declaredReload = new LinkedHashMap<>();
        for (ClientModule module : modules) {
            Info info = module.info();
            for (String capability : info.provides()) {
                Info first = providers.putIfAbsent(capability, info);
                if (first != null) {
                    throw new IllegalArgumentException("Duplicate client capability " + capability + " provided by "
                            + first.id() + " and " + info.id());
                }
            }
            for (String hook : info.logoutHooks()) {
                claim(declaredLogout, hook, info.id(), "logout declaration");
            }
            for (String hook : info.reloadHooks()) {
                claim(declaredReload, hook, info.id(), "reload declaration");
            }
        }
        validateHooks("logout", declaredLogout, logoutHooks);
        validateHooks("reload", declaredReload, reloadHooks);

        List<ClientModule> ordered = new ArrayList<>(modules);
        ordered.sort(Comparator.comparing(module -> module.info().phase()));
        Map<String, Map<String, String>> pending = new LinkedHashMap<>();
        for (ClientModule module : ordered) {
            Info info = module.info();
            Map<String, String> dependencies = new LinkedHashMap<>();
            Set<String> requested = new LinkedHashSet<>(info.requires());
            requested.addAll(info.optional());
            if (requested.size() != info.requires().size() + info.optional().size()) {
                throw new IllegalArgumentException("Duplicate client capability dependency in " + info.id()
                        + ": required " + info.requires() + ", optional " + info.optional());
            }
            for (String capability : requested) {
                if (!providers.containsKey(capability) && info.optional().contains(capability)) continue;
                dependencies.putIfAbsent(provider(info, capability, providers), capability);
            }
            pending.put(info.id(), dependencies);
        }

        List<ClientModule> result = new ArrayList<>(modules.size());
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
            throw new IllegalArgumentException("Missing client capability " + capability + " required by " + consumer.id());
        }
        if (provider.phase().compareTo(consumer.phase()) > 0) {
            throw new IllegalArgumentException(consumer.id() + " [" + consumer.phase() + "] requires " + capability
                    + " from later client module " + provider.id() + " [" + provider.phase() + "]");
        }
        return provider.id();
    }

    private static void claim(Map<String, String> owners, String id, String owner, String source) {
        String first = owners.putIfAbsent(id, owner);
        if (first != null) {
            throw new IllegalArgumentException("Duplicate client " + source + " " + id + ": " + first + " and " + owner);
        }
    }

    private static void validateHooks(String kind, Map<String, String> declared, List<LifecycleHook> wiredList) {
        Map<String, String> wired = new LinkedHashMap<>();
        for (LifecycleHook hook : wiredList) {
            claim(wired, hook.id(), hook.owner(), kind + " binding");
        }
        declared.forEach((id, owner) -> {
            String actual = wired.remove(id);
            if (actual == null) {
                throw new IllegalArgumentException("Missing client " + kind + " hook " + id + " declared by " + owner);
            }
            if (!owner.equals(actual)) {
                throw new IllegalArgumentException("Client " + kind + " hook " + id + " declared by " + owner + " but bound to " + actual);
            }
        });
        if (!wired.isEmpty()) {
            var extra = wired.entrySet().iterator().next();
            throw new IllegalArgumentException("Undeclared client " + kind + " hook " + extra.getKey() + " bound to " + extra.getValue());
        }
    }

    private static IllegalArgumentException cycle(Map<String, Map<String, String>> pending) {
        String id = pending.keySet().iterator().next();
        Map<String, Integer> path = new LinkedHashMap<>();
        while (!path.containsKey(id)) {
            path.put(id, path.size());
            id = pending.get(id).keySet().iterator().next();
        }
        StringBuilder loop = new StringBuilder("Client module cycle: ");
        for (String module : new ArrayList<>(path.keySet()).subList(path.get(id), path.size())) {
            loop.append(module).append(" requires ").append(pending.get(module).values().iterator().next())
                    .append(" -> ");
        }
        return new IllegalArgumentException(loop.append(id).toString());
    }
}
