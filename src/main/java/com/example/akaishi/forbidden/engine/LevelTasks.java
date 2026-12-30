package com.example.akaishi.forbidden.engine;

import dev.architectury.event.events.common.TickEvent;
import net.minecraft.server.level.ServerLevel;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/** 按公共模块的实际注册顺序分发逐维任务。定义常驻，统计只属于当前服务端会话。 */
public final class LevelTasks {
    private static final Map<String, Task> PENDING = new LinkedHashMap<>();
    private static volatile List<Task> ordered = List.of();

    private LevelTasks() {
    }

    public static synchronized void register(String id, Consumer<ServerLevel> action) {
        if (!ordered.isEmpty()) throw new IllegalStateException("Level tasks already frozen: " + id);
        if (id == null || id.isBlank() || !id.equals(id.strip())) {
            throw new IllegalArgumentException("Invalid level task id: " + id);
        }
        Task task = new Task(id, Objects.requireNonNull(action, "action"));
        Task first = PENDING.putIfAbsent(id, task);
        if (first != null) {
            throw new IllegalStateException("Duplicate level task " + id + ": "
                    + first.action.getClass().getNestHost().getName() + " and " + action.getClass().getNestHost().getName());
        }
    }

    /** 在最后一个逐维任务注册后调用一次。集成服换档不再注册事件。 */
    public static synchronized void freeze() {
        if (PENDING.isEmpty()) throw new IllegalStateException("No pending level tasks to freeze");
        ordered = List.copyOf(PENDING.values());
        PENDING.clear();
        TickEvent.SERVER_LEVEL_POST.register(LevelTasks::tick);
    }

    private static void tick(ServerLevel level) {
        // 仍在原服务端线程上调用。异常沿原调用栈传播，不重放已经执行过的任务。
        List<Task> tasks = ordered;
        for (int i = 0; i < tasks.size(); i++) {
            Task task = tasks.get(i);
            long start = System.nanoTime();
            try {
                task.action.accept(level);
            } finally {
                long elapsed = System.nanoTime() - start;
                task.calls++;
                task.totalNanos += elapsed;
                task.maxNanos = Math.max(task.maxNanos, elapsed);
            }
        }
    }

    public record Timing(String id, long calls, long totalNanos, long maxNanos) {}

    static List<Timing> timings() {
        return ordered.stream().map(t -> new Timing(t.id, t.calls, t.totalNanos, t.maxNanos)).toList();
    }

    static void clearTimings() {
        for (Task task : ordered) {
            task.calls = task.totalNanos = task.maxNanos = 0;
        }
    }

    private static final class Task {
        final String id;
        final Consumer<ServerLevel> action;
        long calls;
        long totalNanos;
        long maxNanos;

        Task(String id, Consumer<ServerLevel> action) {
            this.id = id;
            this.action = action;
        }
    }
}
