package com.example.akaishi.forbidden.nether.worldgen.compute;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

/**
 * Operator diagnostics command
 * {@code /fh_ember_perf [status|reset|toggle|prefetch|backend <auto|cpu|gpu>|parity [radius]|bench [radius]]}.
 */
public final class EmberPerfCommand {
    private EmberPerfCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("fh_ember_perf")
                .requires(src -> src.hasPermission(2))
                .executes(ctx -> sendStatus(ctx.getSource()))
                .then(Commands.literal("status").executes(ctx -> sendStatus(ctx.getSource())))
                .then(Commands.literal("reset").executes(ctx -> {
                    EmberWorldgenProfiler.reset();
                    EmberComputeService.resetCircuitBreaker();
                    ctx.getSource().sendSuccess(() -> Component.literal(
                            "[EmberPerf] Profiler counters, CPU/GPU fault latches reset."), false);
                    return 1;
                }))
                .then(Commands.literal("toggle").executes(ctx -> {
                    boolean next = EmberComputeService.setFastPathEnabled(!EmberComputeService.isFastPathEnabled());
                    EmberPrecomputedChunkCache.clearAll();
                    ctx.getSource().sendSuccess(() -> Component.literal(
                            "[EmberPerf] Ember fastPath is now " + (next ? "ENABLED" : "DISABLED")), false);
                    return 1;
                }))
                .then(Commands.literal("prefetch").executes(ctx -> {
                    boolean next = EmberBatchCoordinator.setPrefetchEnabled(!EmberBatchCoordinator.isPrefetchEnabled());
                    ctx.getSource().sendSuccess(() -> Component.literal(
                            "[EmberPerf] Ember predictive prefetcher is now " + (next ? "ENABLED" : "DISABLED")), false);
                    return 1;
                }))
                .then(Commands.literal("backend")
                        .then(Commands.literal("auto").executes(ctx -> setBackend(ctx.getSource(), EmberComputeBackend.BackendMode.AUTO)))
                        .then(Commands.literal("cpu").executes(ctx -> setBackend(ctx.getSource(), EmberComputeBackend.BackendMode.CPU)))
                        .then(Commands.literal("gpu").executes(ctx -> setBackend(ctx.getSource(), EmberComputeBackend.BackendMode.GPU))))
                .then(Commands.literal("parity")
                        .executes(ctx -> runParity(ctx.getSource(), 2))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(0, 6))
                                .executes(ctx -> runParity(ctx.getSource(),
                                        IntegerArgumentType.getInteger(ctx, "radius")))))
                .then(Commands.literal("bench")
                        .executes(ctx -> runBench(ctx.getSource(), 2))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(0, 5))
                                .executes(ctx -> runBench(ctx.getSource(),
                                        IntegerArgumentType.getInteger(ctx, "radius"))))));
    }

    private static int setBackend(CommandSourceStack source, EmberComputeBackend.BackendMode mode) {
        EmberBatchCoordinator.setBackendMode(mode);
        source.sendSuccess(() -> Component.literal(
                "[EmberPerf] Backend mode set to " + mode.name()
                        + " (" + EmberBatchCoordinator.statusSummary() + ")"), false);
        return 1;
    }

    private static int sendStatus(CommandSourceStack source) {
        String report = EmberWorldgenProfiler.formatReport(
                EmberComputeService.isFastPathEnabled(),
                EmberComputeService.isCircuitOpen(),
                EmberComputeService.tripReason(),
                C2MECompatBridge.isC2meLoaded());
        source.sendSuccess(() -> Component.literal(report), false);
        return 1;
    }

    private static int runParity(CommandSourceStack source, int radius) {
        ServerLevel ember = source.getServer().getLevel(EmberGate.EMBER);
        if (ember == null) {
            source.sendFailure(Component.literal("[EmberPerf] Ember dimension is not loaded."));
            return 0;
        }
        String result = EmberComputeService.runLiveParityAudit(ember, radius);
        source.sendSuccess(() -> Component.literal(result), false);
        return 1;
    }

    private static int runBench(CommandSourceStack source, int radius) {
        ServerLevel ember = source.getServer().getLevel(EmberGate.EMBER);
        if (ember == null) {
            source.sendFailure(Component.literal("[EmberPerf] Ember dimension is not loaded."));
            return 0;
        }
        String result = EmberComputeService.runLiveBenchmark(ember, radius);
        source.sendSuccess(() -> Component.literal(result), false);
        return 1;
    }
}
