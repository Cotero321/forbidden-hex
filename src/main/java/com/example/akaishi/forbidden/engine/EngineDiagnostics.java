package com.example.akaishi.forbidden.engine;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.action.core.ActionCueOverrides;
import com.example.akaishi.forbidden.magic.exec.MagicScheduler;
import com.example.akaishi.forbidden.magic.link.MagicLinks;
import com.example.akaishi.forbidden.magic.projectile.SpellProjectiles;
import com.example.akaishi.forbidden.state.ForbiddenServerLifecycle;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** 模组内部诊断。统计全模组接入的频道流量、逐维任务耗时与节流错误日志，失败详情仅写日志。 */
public final class EngineDiagnostics {
    private static final Logger LOGGER = LoggerFactory.getLogger(EngineDiagnostics.class);
    private static final Map<ResourceLocation, Traffic> TRAFFIC = new LinkedHashMap<>();
    private static final Map<Failure, Long> LAST_LOG = new LinkedHashMap<>();
    private static final int MAX_FAILURE_KEYS = 128;
    private static final int SUMMARY_TOP_LIMIT = 5;
    private static final long LOG_INTERVAL = TimeUnit.SECONDS.toNanos(30);
    private static long totalFailures;
    private static long totalAoiCulled;
    private static long totalAoiThrottled;

    private EngineDiagnostics() {
    }

    private static final class Traffic {
        long s2cPackets;
        long s2cBytes;
        long c2sPackets;
        long c2sBytes;
        long c2sRejected;
        long clientC2sPackets;
        long clientC2sBytes;
    }

    private record Failure(String module, String operation, String subject, String reason, String errorType) {}

    /** 单个网络频道的只读流量快照。 */
    public record ChannelStats(ResourceLocation channel,
                               long s2cPackets, long s2cBytes,
                               long c2sPackets, long c2sBytes, long c2sRejected,
                               long clientC2sPackets, long clientC2sBytes) {
        public long serverBytes() {
            return s2cBytes + c2sBytes;
        }
    }

    /** 诊断只读快照，供 /fh_engine 命令与离线自检共同使用。 */
    public record Snapshot(long totalFailures, List<ChannelStats> channels, long aoiCulled, long aoiThrottled) {
        public Snapshot {
            channels = List.copyOf(channels);
        }

        public Snapshot(long totalFailures, List<ChannelStats> channels) {
            this(totalFailures, channels, 0L, 0L);
        }
    }

    /** 每位接收者成功提交后调用一次。字节数取自发送前的有效载荷。 */
    public static synchronized void sent(ResourceLocation channel, int payloadBytes) {
        sent(channel, payloadBytes, 1);
    }

    /** 批量向多名接收者提交 S2C 载荷后调用。 */
    public static synchronized void sent(ResourceLocation channel, int payloadBytes, int recipients) {
        if (channel == null || payloadBytes < 0 || recipients <= 0) return;
        try {
            Traffic traffic = TRAFFIC.computeIfAbsent(channel, ignored -> new Traffic());
            traffic.s2cPackets += recipients;
            traffic.s2cBytes += (long) payloadBytes * recipients;
        } catch (RuntimeException error) {
            failure("engine", "count_payload", channel.toString(), "Cannot record sent packet", error);
        }
    }

    /** 客户端向服务端发送 C2S 载荷后调用。 */
    public static synchronized void sentToServer(ResourceLocation channel, int payloadBytes) {
        if (channel == null || payloadBytes < 0) return;
        try {
            Traffic traffic = TRAFFIC.computeIfAbsent(channel, ignored -> new Traffic());
            traffic.clientC2sPackets++;
            traffic.clientC2sBytes += payloadBytes;
        } catch (RuntimeException error) {
            failure("engine", "count_c2s_out", channel.toString(), "Cannot record outbound C2S packet", error);
        }
    }

    /** 服务端收到 C2S 载荷时调用（由 EngineNetwork.registerC2S 自动触发）。 */
    public static synchronized void receivedC2S(ResourceLocation channel, int payloadBytes) {
        if (channel == null || payloadBytes < 0) return;
        try {
            Traffic traffic = TRAFFIC.computeIfAbsent(channel, ignored -> new Traffic());
            traffic.c2sPackets++;
            traffic.c2sBytes += payloadBytes;
        } catch (RuntimeException error) {
            failure("engine", "count_c2s_in", channel.toString(), "Cannot record inbound C2S packet", error);
        }
    }

    /** 服务端在解码或边界校验阶段拒绝非法 C2S 包时调用（仅计数，不刷日志）。 */
    public static synchronized void rejectedC2S(ResourceLocation channel, String reason) {
        if (channel == null) return;
        try {
            Traffic traffic = TRAFFIC.computeIfAbsent(channel, ignored -> new Traffic());
            traffic.c2sRejected++;
        } catch (RuntimeException ignored) {
            // 拒包统计异常不得影响业务拒绝路径。
        }
    }

    /** 记录服务端多人 AOI 距离裁剪掉的远端观察者人次。 */
    public static synchronized void aoiCulled(ResourceLocation channel, int culledRecipients) {
        if (culledRecipients > 0) {
            totalAoiCulled += culledRecipients;
        }
    }

    /** 记录服务端单玩家频控节流丢弃的高频广播人次。 */
    public static synchronized void aoiThrottled(ResourceLocation channel, int throttledRecipients) {
        if (throttledRecipients > 0) {
            totalAoiThrottled += throttledRecipients;
        }
    }

    /** 只传资源 ID、字段和简短原因，禁止传入完整玩家数据或背包。 */
    public static void failure(String module, String operation, String subject, String reason) {
        failure(module, operation, subject, reason, null);
    }

    public static synchronized void failure(String module, String operation, String subject, String reason,
                                            Throwable cause) {
        try {
            totalFailures++;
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

    public static synchronized Snapshot snapshot() {
        List<ChannelStats> list = new ArrayList<>(TRAFFIC.size());
        TRAFFIC.forEach((id, traffic) -> list.add(new ChannelStats(
                id,
                traffic.s2cPackets, traffic.s2cBytes,
                traffic.c2sPackets, traffic.c2sBytes, traffic.c2sRejected,
                traffic.clientC2sPackets, traffic.clientC2sBytes)));
        list.sort(Comparator.comparingLong(ChannelStats::serverBytes).reversed()
                .thenComparing(stats -> stats.channel().toString()));
        return new Snapshot(totalFailures, list, totalAoiCulled, totalAoiThrottled);
    }

    /** 清零本会话累计耗时、频道流量与故障计数，便于实机压测前重置基线。 */
    public static synchronized void resetMetrics() {
        LevelTasks.clearTimings();
        TRAFFIC.clear();
        EngineNetworkAoi.clearServerState();
        totalFailures = 0L;
        totalAoiCulled = 0L;
        totalAoiThrottled = 0L;
    }

    private static String field(String value) {
        if (value == null || value.isBlank()) return "?";
        return value.substring(0, Math.min(value.length(), 256)).replace('\n', ' ').replace('\r', ' ');
    }

    public static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("fh_engine")
                .requires(source -> source.hasPermission(2))
                .executes(context -> reportOverview(context.getSource()))
                .then(Commands.literal("modules").executes(context -> reportModules(context.getSource())))
                .then(Commands.literal("tasks").executes(context -> reportTasks(context.getSource())))
                .then(Commands.literal("net").executes(context -> reportNetwork(context.getSource())))
                .then(Commands.literal("tables").executes(context -> reportTables(context.getSource())))
                .then(Commands.literal("perf").executes(context -> reportPerf(context.getSource())))
                .then(Commands.literal("reset").executes(context -> resetCommand(context.getSource()))));
    }

    private static int reportOverview(CommandSourceStack source) {
        Snapshot snap = snapshot();
        List<LevelTasks.Timing> timings = new ArrayList<>(LevelTasks.timings());
        timings.sort(Comparator.comparingLong(LevelTasks.Timing::totalNanos).reversed());

        List<String> lines = new ArrayList<>();
        lines.add("[FH] Active: scheduled=" + MagicScheduler.pending()
                + " projectiles=" + SpellProjectiles.pending()
                + " links=" + MagicLinks.count()
                + " failures=" + snap.totalFailures()
                + " channels=" + snap.channels().size()
                + " tables_overridden=" + ReloadableEngineRegistry.overriddenCount());
        lines.add("Top level tasks (by total time):");
        int taskLimit = Math.min(SUMMARY_TOP_LIMIT, timings.size());
        for (int i = 0; i < taskLimit; i++) {
            lines.add("  " + formatTiming(timings.get(i)));
        }
        lines.add("Top network channels (by server bytes):");
        int netLimit = Math.min(SUMMARY_TOP_LIMIT, snap.channels().size());
        if (netLimit == 0) {
            lines.add("  (no traffic recorded yet)");
        } else {
            for (int i = 0; i < netLimit; i++) {
                lines.add("  " + formatChannel(snap.channels().get(i)));
            }
        }
        lines.add("Subcommands: /fh_engine [modules | tasks | net | tables | perf | reset]");
        sendLines(source, lines);
        return 1;
    }

    private static int reportModules(CommandSourceStack source) {
        var result = AkaishiForbiddenMod.moduleStatus();
        var plan = AkaishiForbiddenMod.modulePlan();
        List<String> lines = new ArrayList<>();
        lines.add("[FH] ModuleBootstrap status=" + result.status()
                + " registered=" + result.registered().size() + "/" + plan.size()
                + " stopped_hooks=" + ForbiddenServerLifecycle.stoppedHookIds().size());
        if (!result.diagnostic().isEmpty()) {
            lines.add("  diagnostic=" + result.diagnostic());
        }
        for (int i = 0; i < plan.size(); i++) {
            var info = plan.get(i);
            lines.add(String.format(Locale.ROOT, "  #%02d %s [%s] v%d provides=%d hooks=%d",
                    i + 1, info.id(), info.phase(), info.version(),
                    info.provides().size(), info.stoppedHooks().size()));
        }
        sendLines(source, lines);
        return 1;
    }

    private static int reportTasks(CommandSourceStack source) {
        List<LevelTasks.Timing> original = LevelTasks.timings();
        Map<String, Integer> order = new LinkedHashMap<>();
        for (int i = 0; i < original.size(); i++) {
            order.put(original.get(i).id(), i + 1);
        }
        List<LevelTasks.Timing> sorted = new ArrayList<>(original);
        sorted.sort(Comparator.comparingLong(LevelTasks.Timing::totalNanos).reversed());

        List<String> lines = new ArrayList<>();
        long sumNanos = sorted.stream().mapToLong(LevelTasks.Timing::totalNanos).sum();
        lines.add(String.format(Locale.ROOT, "[FH] LevelTasks (%d tasks, total=%.2fms, sorted by total_ns):",
                sorted.size(), sumNanos / 1_000_000.0));
        for (var timing : sorted) {
            lines.add(String.format(Locale.ROOT, "  #%02d %s", order.get(timing.id()), formatTiming(timing)));
        }
        sendLines(source, lines);
        return 1;
    }

    private static int reportNetwork(CommandSourceStack source) {
        Snapshot snap = snapshot();
        List<String> lines = new ArrayList<>();
        long sumS2cP = 0, sumS2cB = 0, sumC2sP = 0, sumC2sB = 0, sumRej = 0;
        lines.add("[FH] Network channels (" + snap.channels().size() + " active, logical payload bytes):");
        for (var ch : snap.channels()) {
            sumS2cP += ch.s2cPackets();
            sumS2cB += ch.s2cBytes();
            sumC2sP += ch.c2sPackets();
            sumC2sB += ch.c2sBytes();
            sumRej += ch.c2sRejected();
            lines.add("  " + formatChannel(ch));
        }
        lines.add(String.format(Locale.ROOT, "Total: s2c=%dp/%dB c2s=%dp/%dB rej=%d aoi_culled=%d aoi_throttled=%d failures=%d",
                sumS2cP, sumS2cB, sumC2sP, sumC2sB, sumRej, snap.aoiCulled(), snap.aoiThrottled(), snap.totalFailures()));
        sendLines(source, lines);
        return 1;
    }

    private static int reportPerf(CommandSourceStack source) {
        PerformanceRedlines.AuditReport report = PerformanceRedlines.auditServer(LevelTasks.timings(), snapshot());
        List<String> lines = new ArrayList<>();
        lines.add("[FH] " + report.headline());
        if (report.findings().isEmpty()) {
            lines.add("  All server task, bandwidth, and failure redlines within budget.");
        } else {
            for (PerformanceRedlines.Finding finding : report.findings()) {
                lines.add("  " + finding.format());
            }
        }
        sendLines(source, lines);
        return 1;
    }

    private static int reportTables(CommandSourceStack source) {
        ReloadableEngineRegistry.ensureAllRegistered();
        List<ReloadableEngineTable.Meta> reloadables = ReloadableEngineRegistry.metas();
        int total = ReloadableEngineRegistry.ALL_ENGINE_TABLE_FILES.size();
        int overridden = ReloadableEngineRegistry.overriddenCount();
        int startupCount = Math.max(0, total - reloadables.size());
        List<String> lines = new ArrayList<>();
        lines.add(String.format(Locale.ROOT,
                "[FH] Engine tables (%d total: %d reloadable [%d overridden], %d startup-frozen):",
                total, reloadables.size(), overridden, startupCount));
        for (int i = 0; i < reloadables.size(); i++) {
            var meta = reloadables.get(i);
            lines.add(String.format(Locale.ROOT,
                    "  #%02d %s [RELOADABLE] source=%s sync=%s entries=%d rev=%d sha=%s",
                    i + 1, meta.id(), meta.source(), meta.syncMode(),
                    meta.entryCount(), meta.revision(), meta.shortHash()));
        }
        StringBuilder startupLine = new StringBuilder("  Startup-frozen (" + startupCount + "): ");
        boolean first = true;
        for (String file : ReloadableEngineRegistry.ALL_ENGINE_TABLE_FILES) {
            if (ReloadableEngineRegistry.byFile(file) != null) continue;
            if (!first) startupLine.append(", ");
            startupLine.append(file.endsWith(".json") ? file.substring(0, file.length() - 5) : file);
            first = false;
        }
        lines.add(startupLine.toString());
        var cueSnap = ActionCueOverrides.snapshot();
        lines.add(String.format(Locale.ROOT,
                "[FH] ActionCue overrides: source=%s actions=%d cues=%d rev=%d sha=%s",
                cueSnap.source(), cueSnap.overriddenActions(), cueSnap.totalCues(),
                cueSnap.revision(), cueSnap.shortHash()));
        if (!cueSnap.actionIds().isEmpty()) {
            StringBuilder ids = new StringBuilder("  Overridden actions: ");
            for (int i = 0; i < cueSnap.actionIds().size(); i++) {
                if (i > 0) ids.append(", ");
                ids.append(cueSnap.actionIds().get(i));
            }
            lines.add(ids.toString());
        }
        sendLines(source, lines);
        return 1;
    }

    private static int resetCommand(CommandSourceStack source) {
        resetMetrics();
        source.sendSuccess(() -> Component.literal("[FH] Engine diagnostics metrics reset."), false);
        return 1;
    }

    private static String formatTiming(LevelTasks.Timing timing) {
        double totalMs = timing.totalNanos() / 1_000_000.0;
        double avgUs = timing.calls() == 0 ? 0.0 : (timing.totalNanos() / (double) timing.calls()) / 1_000.0;
        double maxUs = timing.maxNanos() / 1_000.0;
        return String.format(Locale.ROOT, "%s calls=%d total=%.2fms avg=%.1fus max=%.1fus",
                timing.id(), timing.calls(), totalMs, avgUs, maxUs);
    }

    private static String formatChannel(ChannelStats ch) {
        String base = String.format(Locale.ROOT, "%s s2c=%dp/%dB c2s=%dp/%dB rej=%d",
                ch.channel(), ch.s2cPackets(), ch.s2cBytes(),
                ch.c2sPackets(), ch.c2sBytes(), ch.c2sRejected());
        if (ch.clientC2sPackets() > 0) {
            return base + String.format(Locale.ROOT, " client_out=%dp/%dB",
                    ch.clientC2sPackets(), ch.clientC2sBytes());
        }
        return base;
    }

    private static void sendLines(CommandSourceStack source, List<String> lines) {
        for (String line : lines) {
            source.sendSuccess(() -> Component.literal(line), false);
        }
    }

    public static synchronized void clearServerState() {
        LevelTasks.clearTimings();
        TRAFFIC.clear();
        LAST_LOG.clear();
        EngineNetworkAoi.clearServerState();
        totalFailures = 0L;
        totalAoiCulled = 0L;
        totalAoiThrottled = 0L;
    }
}
