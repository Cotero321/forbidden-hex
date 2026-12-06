package com.example.akaishi.forbidden.cinematic;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Objects;

public final class CinematicDebugCommand {
    private static Preview preview;

    private CinematicDebugCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("forbidden_hex").then(Commands.literal("cinematic")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("play").then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests((context, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggestResource(
                                CinematicDefinitionLoader.ids(), builder))
                        .executes(context -> play(context.getSource(), ResourceLocationArgument.getId(context, "id"),
                                context.getSource().getPlayerOrException()))
                        .then(Commands.argument("actor", EntityArgument.entity())
                                .executes(context -> play(context.getSource(), ResourceLocationArgument.getId(context, "id"),
                                        EntityArgument.getEntity(context, "actor"))))))
                .then(Commands.literal("pause").executes(context -> control(context.getSource(), Action.TOGGLE_PAUSE, 0)))
                .then(Commands.literal("step").executes(context -> control(context.getSource(), Action.STEP, 1)))
                .then(Commands.literal("scrub").then(Commands.argument("tick", IntegerArgumentType.integer(0))
                        .executes(context -> control(context.getSource(), Action.SCRUB,
                                IntegerArgumentType.getInteger(context, "tick")))))));
    }

    private static int play(CommandSourceStack source, ResourceLocation id, Entity actor)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer viewer = source.getPlayerOrException();
        var definition = CinematicDefinitionLoader.get(id);
        if (definition.isEmpty()) {
            source.sendFailure(Component.literal("Unknown cinematic: " + id));
            return 0;
        }
        if (actor.level() != viewer.level() || preview == null || !preview.play(viewer, actor, definition.get())) {
            source.sendFailure(Component.literal("Cinematic preview could not start: " + id));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Playing cinematic preview " + id), false);
        return 1;
    }

    private static int control(CommandSourceStack source, Action action, int tick)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (preview == null || !preview.control(source.getPlayerOrException(), action, tick)) {
            source.sendFailure(Component.literal("The cinematic clock could not apply that preview control."));
            return 0;
        }
        return 1;
    }

    /** The core installs a presentation-only timeline scoped to the operator. */
    public static void setPreview(Preview controller) {
        preview = Objects.requireNonNull(controller);
    }

    public enum Action { TOGGLE_PAUSE, STEP, SCRUB }

    public interface Preview {
        boolean play(ServerPlayer viewer, Entity anchor, CinematicDefinition definition);
        boolean control(ServerPlayer viewer, Action action, int tick);
    }
}
