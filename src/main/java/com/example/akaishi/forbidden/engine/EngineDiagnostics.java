package com.example.akaishi.forbidden.engine;

import com.example.akaishi.forbidden.magic.exec.MagicScheduler;
import com.example.akaishi.forbidden.magic.link.MagicLinks;
import com.example.akaishi.forbidden.magic.projectile.SpellProjectiles;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** 模组内部诊断。只统计已接入的发送路径，失败详情仅写日志，不向命令调用者展示。 */
public final class EngineDiagnostics {
    private static final Logger LOGGER = LoggerFactory.getLogger(EngineDiagnostics.class);
    private static final Map<ResourceLocation, Traffic> TRAFFIC = new LinkedHashMap<>();
    private static final Map<Failure, Long> LAST_LOG = new LinkedHashMap<>();
    private static final int MAX_FAILURE_KEYS = 128;
    private static final long LOG_INTERVAL = TimeUnit.SECONDS.toNanos(30);

    private EngineDiagnostics() {
    }

    private static final class Traffic {
        long packets;
        long bytes;
    }

    private record Failure(String module, String operation, String subject, String reason, String errorType) {}

    /** 每位接收者成功提交后调用一次。字节数取自发送前的有效载荷。 */
    public static synchronized void sent(ResourceLocation channel, int payloadBytes) {
        if (channel == null || payloadBytes < 0) return;
        try {
            Traffic traffic = TRAFFIC.computeIfAbsent(channel, ignored -> new Traffic());
            traffic.packets++;
            traffic.bytes += payloadBytes;
        } catch (RuntimeException error) {
            failure("engine", "count_payload", channel.toString(), "Cannot record sent packet", error);
        }
    }

    /** 只传资源 ID、字段和简短原因，禁止传入完整玩家数据或背包。 */
    public static void failure(String module, String operation, String subject, String reason) {
        failure(module, operation, subject, reason, null);
    }

    public static synchronized void failure(String module, String operation, String subject, String reason,
                                            Throwable cause) {
        try {
            Failure key = new Failure(field(module), field(operation), field(subject), field(reason),
                    cause == null ? "" : cause.getClass().getName());
            long now = System.nanoTime();
            Long previous = LAST_LOG.get(key);
            if (previous != null && now - previous < LOG_INTERVAL) return;
            if (previous == null && LAST_LOG.size() >= MAX_FAILURE_KEYS) {
                LAST_LOG.remove(LAST_LOG.keySet().iterator().next());
            }
            LAST_LOG.put(key, now);
            LOGGER.error("[Forbidden Hex] module={} operation={} subject={} reason={}",
                    key.module(), key.operation(), key.subject(), key.reason(), cause);
        } catch (RuntimeException ignored) {
            // 诊断本身出错时，不能让调用者误判为发送或结算失败。
        }
    }

    private static String field(String value) {
        if (value == null || value.isBlank()) return "?";
        return value.substring(0, Math.min(value.length(), 256)).replace('\n', ' ').replace('\r', ' ');
    }

    public static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("fh_engine")
                .requires(source -> source.hasPermission(2))
                .executes(context -> report(context.getSource())));
    }

    private static int report(CommandSourceStack source) {
        List<String> lines = new ArrayList<>();
        lines.add("[FH] Server-wide active: scheduled=" + MagicScheduler.pending()
                + " projectiles=" + SpellProjectiles.pending() + " links=" + MagicLinks.count());
        lines.add("Level tasks (all dimensions, registration order):");
        for (var timing : LevelTasks.timings()) {
            lines.add(timing.id() + " calls=" + timing.calls() + " total_ns=" + timing.totalNanos()
                    + " max_ns=" + timing.maxNanos());
        }
        lines.add("Tracked payloads only (before compression or splitting, no transport headers):");
        synchronized (EngineDiagnostics.class) {
            TRAFFIC.forEach((id, traffic) -> lines.add(id + " packets=" + traffic.packets
                    + " payload_bytes=" + traffic.bytes));
        }
        for (String line : lines) {
            source.sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }

    public static synchronized void clearServerState() {
        LevelTasks.clearTimings();
        TRAFFIC.clear();
        LAST_LOG.clear();
    }
}
