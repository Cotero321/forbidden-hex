package com.example.akaishi.forbidden.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 服务端与客户端统一性能回归红线审计器（纯 Java、零客户端类引用，离线/在线共享）。
 *
 * <p>把 {@link LevelTasks} 逐维任务耗时、{@link EngineDiagnostics} 网络带宽与 AOI 效率、
 * 以及客户端帧率/世界视觉管线耗时收口为明确的可量化红线：</p>
 * <ul>
 *   <li>服务端单任务平均耗时 ≤ {@value #SERVER_TASK_AVG_WARN_MS} ms（红线 {@value #SERVER_TASK_AVG_BREACH_MS} ms）、
 *       单次峰值 ≤ {@value #SERVER_TASK_MAX_BREACH_MS} ms；</li>
 *   <li>服务端单频道平均包长 ≤ {@value #NET_AVG_PACKET_BREACH_BYTES} B、非法 C2S 拒包占比预警；</li>
 *   <li>客户端 p95 帧间隔 ≤ {@value #CLIENT_FRAME_P95_BREACH_MS} ms（≥ 45 FPS 地板），
 *       视觉世界渲染平均耗时 ≤ 配置预算（默认 2.5 ms）且零管线异常。</li>
 * </ul>
 */
public final class PerformanceRedlines {
    public static final double SERVER_TASK_AVG_WARN_MS = 1.0;
    public static final double SERVER_TASK_AVG_BREACH_MS = 2.5;
    public static final double SERVER_TASK_MAX_WARN_MS = 8.0;
    public static final double SERVER_TASK_MAX_BREACH_MS = 15.0;
    public static final double SERVER_TOTAL_AVG_WARN_MS = 3.0;
    public static final double SERVER_TOTAL_AVG_BREACH_MS = 6.0;
    public static final long NET_AVG_PACKET_WARN_BYTES = 8 * 1024L;
    public static final long NET_AVG_PACKET_BREACH_BYTES = 16 * 1024L;

    public static final double CLIENT_FRAME_P95_WARN_MS = 18.0;
    public static final double CLIENT_FRAME_P95_BREACH_MS = 25.0;

    public enum Status {
        PASS,
        WARN,
        BREACH
    }

    public record Finding(Status severity, String domain, String subject, String detail) {
        public String format() {
            return String.format(Locale.ROOT, "[%s] %s/%s: %s", severity.name(), domain, subject, detail);
        }
    }

    public record AuditReport(Status status, List<Finding> findings, String headline) {
        public AuditReport {
            findings = List.copyOf(findings);
        }
    }

    private PerformanceRedlines() {
    }

    /** 审计服务端逐维任务耗时、频道载荷、故障计数与 AOI 裁剪健康度。 */
    public static AuditReport auditServer(List<LevelTasks.Timing> timings, EngineDiagnostics.Snapshot netSnap) {
        List<Finding> findings = new ArrayList<>();
        Status worst = Status.PASS;

        double totalAvgMs = 0.0;
        if (timings != null) {
            for (LevelTasks.Timing t : timings) {
                if (t.calls() <= 0L) continue;
                double avgMs = (t.totalNanos() / (double) t.calls()) / 1_000_000.0;
                double maxMs = t.maxNanos() / 1_000_000.0;
                totalAvgMs += avgMs;
                if (avgMs > SERVER_TASK_AVG_BREACH_MS) {
                    worst = worse(worst, Status.BREACH);
                    findings.add(new Finding(Status.BREACH, "server.task", t.id(),
                            String.format(Locale.ROOT, "avg=%.2fms exceeds redline %.2fms", avgMs, SERVER_TASK_AVG_BREACH_MS)));
                } else if (avgMs > SERVER_TASK_AVG_WARN_MS) {
                    worst = worse(worst, Status.WARN);
                    findings.add(new Finding(Status.WARN, "server.task", t.id(),
                            String.format(Locale.ROOT, "avg=%.2fms exceeds warn %.2fms", avgMs, SERVER_TASK_AVG_WARN_MS)));
                }
                if (maxMs > SERVER_TASK_MAX_BREACH_MS) {
                    worst = worse(worst, Status.BREACH);
                    findings.add(new Finding(Status.BREACH, "server.task", t.id(),
                            String.format(Locale.ROOT, "peak=%.2fms exceeds redline %.2fms", maxMs, SERVER_TASK_MAX_BREACH_MS)));
                } else if (maxMs > SERVER_TASK_MAX_WARN_MS) {
                    worst = worse(worst, Status.WARN);
                    findings.add(new Finding(Status.WARN, "server.task", t.id(),
                            String.format(Locale.ROOT, "peak=%.2fms exceeds warn %.2fms", maxMs, SERVER_TASK_MAX_WARN_MS)));
                }
            }
        }
        if (totalAvgMs > SERVER_TOTAL_AVG_BREACH_MS) {
            worst = worse(worst, Status.BREACH);
            findings.add(new Finding(Status.BREACH, "server.tick", "all_level_tasks",
                    String.format(Locale.ROOT, "combined avg=%.2fms exceeds redline %.2fms", totalAvgMs, SERVER_TOTAL_AVG_BREACH_MS)));
        } else if (totalAvgMs > SERVER_TOTAL_AVG_WARN_MS) {
            worst = worse(worst, Status.WARN);
            findings.add(new Finding(Status.WARN, "server.tick", "all_level_tasks",
                    String.format(Locale.ROOT, "combined avg=%.2fms exceeds warn %.2fms", totalAvgMs, SERVER_TOTAL_AVG_WARN_MS)));
        }

        long aoiCulled = 0L;
        long aoiThrottled = 0L;
        if (netSnap != null) {
            aoiCulled = netSnap.aoiCulled();
            aoiThrottled = netSnap.aoiThrottled();
            if (netSnap.totalFailures() > 0L) {
                worst = worse(worst, Status.WARN);
                findings.add(new Finding(Status.WARN, "server.diag", "failures",
                        "recorded " + netSnap.totalFailures() + " runtime diagnostics failure(s)"));
            }
            for (EngineDiagnostics.ChannelStats ch : netSnap.channels()) {
                if (ch.s2cPackets() > 0L) {
                    long avgBytes = ch.s2cBytes() / ch.s2cPackets();
                    if (avgBytes > NET_AVG_PACKET_BREACH_BYTES) {
                        worst = worse(worst, Status.BREACH);
                        findings.add(new Finding(Status.BREACH, "server.net", ch.channel().toString(),
                                "avg S2C payload " + avgBytes + "B exceeds redline " + NET_AVG_PACKET_BREACH_BYTES + "B"));
                    } else if (avgBytes > NET_AVG_PACKET_WARN_BYTES) {
                        worst = worse(worst, Status.WARN);
                        findings.add(new Finding(Status.WARN, "server.net", ch.channel().toString(),
                                "avg S2C payload " + avgBytes + "B exceeds warn " + NET_AVG_PACKET_WARN_BYTES + "B"));
                    }
                }
            }
        }

        String headline = String.format(Locale.ROOT,
                "ServerPerf=%s | tasksAvg=%.2fms | aoiCulled=%d throttled=%d | findings=%d",
                worst.name(), totalAvgMs, aoiCulled, aoiThrottled, findings.size());
        return new AuditReport(worst, findings, headline);
    }

    /** 审计客户端帧间隔 p95、世界视觉管线平均耗时与管线异常计数（向后兼容 6 参重载）。 */
    public static AuditReport auditClient(long frameSamples, long p95FrameNanos,
                                          double visualAvgMs, double worldBudgetMs,
                                          int visualFailures, int gpuParticleFaulted) {
        return auditClient(frameSamples, p95FrameNanos, visualAvgMs, worldBudgetMs,
                0L, -1L, -1L, visualFailures, gpuParticleFaulted);
    }

    /** 审计客户端帧间隔 p95、世界视觉管线 CPU 平均耗时、真实 GL33 GPU 耗时（p95/peak）与管线异常计数。 */
    public static AuditReport auditClient(long frameSamples, long p95FrameNanos,
                                          double visualAvgMs, double worldBudgetMs,
                                          long worldGpuSamples, long worldGpuP95Nanos, long worldGpuPeakNanos,
                                          int visualFailures, int gpuParticleFaulted) {
        List<Finding> findings = new ArrayList<>();
        Status worst = Status.PASS;
        double safeBudget = Math.max(0.25, Double.isFinite(worldBudgetMs) ? worldBudgetMs : 2.5);
        double p95Ms = p95FrameNanos / 1_000_000.0;

        if (frameSamples >= 10) {
            if (p95Ms > CLIENT_FRAME_P95_BREACH_MS) {
                worst = worse(worst, Status.BREACH);
                findings.add(new Finding(Status.BREACH, "client.frame", "p95_interval",
                        String.format(Locale.ROOT, "p95=%.2fms exceeds redline %.2fms", p95Ms, CLIENT_FRAME_P95_BREACH_MS)));
            } else if (p95Ms > CLIENT_FRAME_P95_WARN_MS) {
                worst = worse(worst, Status.WARN);
                findings.add(new Finding(Status.WARN, "client.frame", "p95_interval",
                        String.format(Locale.ROOT, "p95=%.2fms exceeds warn %.2fms", p95Ms, CLIENT_FRAME_P95_WARN_MS)));
            }
        }
        if (Double.isFinite(visualAvgMs) && visualAvgMs > 0.0) {
            if (visualAvgMs > safeBudget * 1.5) {
                worst = worse(worst, Status.BREACH);
                findings.add(new Finding(Status.BREACH, "client.visual", "world_pipeline",
                        String.format(Locale.ROOT, "avg=%.2fms exceeds 1.5x budget (%.2fms)", visualAvgMs, safeBudget)));
            } else if (visualAvgMs > safeBudget) {
                worst = worse(worst, Status.WARN);
                findings.add(new Finding(Status.WARN, "client.visual", "world_pipeline",
                        String.format(Locale.ROOT, "avg=%.2fms exceeds budget %.2fms", visualAvgMs, safeBudget)));
            }
        }
        double gpuP95Ms = worldGpuP95Nanos >= 0L ? worldGpuP95Nanos / 1_000_000.0 : -1.0;
        double gpuPeakMs = worldGpuPeakNanos >= 0L ? worldGpuPeakNanos / 1_000_000.0 : -1.0;
        if (worldGpuSamples >= 10L) {
            if (gpuP95Ms > safeBudget * 1.5) {
                worst = worse(worst, Status.BREACH);
                findings.add(new Finding(Status.BREACH, "client.visual", "world_gpu_p95",
                        String.format(Locale.ROOT, "gpuP95=%.2fms exceeds 1.5x budget (%.2fms)", gpuP95Ms, safeBudget)));
            } else if (gpuP95Ms > safeBudget) {
                worst = worse(worst, Status.WARN);
                findings.add(new Finding(Status.WARN, "client.visual", "world_gpu_p95",
                        String.format(Locale.ROOT, "gpuP95=%.2fms exceeds budget %.2fms", gpuP95Ms, safeBudget)));
            }
            double peakBreachMs = Math.max(8.0, safeBudget * 3.0);
            double peakWarnMs = Math.max(5.0, safeBudget * 2.0);
            if (gpuPeakMs > peakBreachMs) {
                worst = worse(worst, Status.BREACH);
                findings.add(new Finding(Status.BREACH, "client.visual", "world_gpu_peak",
                        String.format(Locale.ROOT, "gpuPeak=%.2fms exceeds redline %.2fms", gpuPeakMs, peakBreachMs)));
            } else if (gpuPeakMs > peakWarnMs) {
                worst = worse(worst, Status.WARN);
                findings.add(new Finding(Status.WARN, "client.visual", "world_gpu_peak",
                        String.format(Locale.ROOT, "gpuPeak=%.2fms exceeds warn %.2fms", gpuPeakMs, peakWarnMs)));
            }
        }
        if (visualFailures > 0) {
            worst = worse(worst, Status.BREACH);
            findings.add(new Finding(Status.BREACH, "client.visual", "graph_failures",
                    visualFailures + " render-graph failure(s) recorded"));
        }
        if (gpuParticleFaulted > 0) {
            worst = worse(worst, Status.WARN);
            findings.add(new Finding(Status.WARN, "client.visual", "gpu_particles",
                    "GPU particle backend fell back to CPU due to runtime fault"));
        }

        String gpuSegment = worldGpuSamples > 0L && gpuP95Ms >= 0.0
                ? String.format(Locale.ROOT, "gpuP95=%.2fms(peak=%.2fms,n=%d)", gpuP95Ms, Math.max(0.0, gpuPeakMs), worldGpuSamples)
                : "gpu=n/a";
        String headline = String.format(Locale.ROOT,
                "ClientPerf=%s | frameP95=%.2fms | visualAvg=%.2fms/%.2fms | %s | failures=%d | findings=%d",
                worst.name(), p95Ms, visualAvgMs, safeBudget, gpuSegment, visualFailures, findings.size());
        return new AuditReport(worst, findings, headline);
    }

    private static Status worse(Status a, Status b) {
        return a.ordinal() >= b.ordinal() ? a : b;
    }
}
