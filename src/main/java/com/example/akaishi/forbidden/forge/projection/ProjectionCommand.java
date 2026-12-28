package com.example.akaishi.forbidden.forge.projection;

import com.example.akaishi.forbidden.projection.ProjectionApi;
import com.example.akaishi.forbidden.projection.ProjectionPlacement;
import com.example.akaishi.forbidden.projection.ProjectionSpecimen;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.CompoundTagArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.TemplateMirrorArgument;
import net.minecraft.commands.arguments.TemplateRotationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.commands.synchronization.SuggestionProviders;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;

/**
 * {@code /forbidden_hex projection ...}: operator entry for testing blueprints and for content that wants to show a
 * projection without the codex. Display subcommands only reach clients with this mod; build runs on the server.
 */
public final class ProjectionCommand {
    private static final String KEY = "commands.forbidden_hex.projection.";
    private static final DynamicCommandExceptionType UNKNOWN = new DynamicCommandExceptionType(
            id -> Component.translatable(KEY + "unknown", String.valueOf(id)));
    private static final SuggestionProvider<CommandSourceStack> BLUEPRINTS = (context, builder) ->
            SharedSuggestionProvider.suggestResource(ProjectionApi.ids(false), builder);

    private ProjectionCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context) {
        dispatcher.register(Commands.literal("forbidden_hex").then(Commands.literal("projection")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("list").executes(ProjectionCommand::list))
                .then(Commands.literal("clear")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> clear(ctx, EntityArgument.getPlayers(ctx, "targets")))))
                .then(Commands.literal("select")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(blueprint()
                                        .executes(ctx -> select(ctx, 0))
                                        .then(Commands.argument("variant", IntegerArgumentType.integer(0))
                                                .executes(ctx -> select(ctx, IntegerArgumentType.getInteger(ctx, "variant")))))))
                .then(Commands.literal("show")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(placementArguments(blueprint(), ProjectionCommand::show))))
                .then(Commands.literal("build")
                        .then(placementArguments(blueprint(), ProjectionCommand::build)))
                .then(Commands.literal("specimen")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("entity", ResourceArgument.resource(context, Registries.ENTITY_TYPE))
                                        .suggests(SuggestionProviders.SUMMONABLE_ENTITIES)
                                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                                .executes(ctx -> specimen(ctx, 0, 1, new CompoundTag()))
                                                .then(Commands.argument("yaw", FloatArgumentType.floatArg(-360, 360))
                                                        .executes(ctx -> specimen(ctx, FloatArgumentType.getFloat(ctx, "yaw"), 1, new CompoundTag()))
                                                        .then(Commands.argument("scale", FloatArgumentType.floatArg(0.05f, 16))
                                                                .executes(ctx -> specimen(ctx, FloatArgumentType.getFloat(ctx, "yaw"),
                                                                        FloatArgumentType.getFloat(ctx, "scale"), new CompoundTag()))
                                                                .then(Commands.argument("nbt", CompoundTagArgument.compoundTag())
                                                                        .executes(ctx -> specimen(ctx, FloatArgumentType.getFloat(ctx, "yaw"),
                                                                                FloatArgumentType.getFloat(ctx, "scale"),
                                                                                CompoundTagArgument.getCompoundTag(ctx, "nbt"))))))))))));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> blueprint() {
        return Commands.argument("blueprint", ResourceLocationArgument.id()).suggests(BLUEPRINTS);
    }

    @FunctionalInterface
    private interface PlacementAction {
        int run(CommandContext<CommandSourceStack> context, ProjectionPlacement placement) throws CommandSyntaxException;
    }

    /** {@code <blueprint> <pos> [variant] [rotation] [mirror] [stage]} */
    private static ArgumentBuilder<CommandSourceStack, ?> placementArguments(
            com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> blueprint,
            PlacementAction action) {
        return blueprint.then(Commands.argument("pos", BlockPosArgument.blockPos())
                .executes(ctx -> action.run(ctx, placement(ctx, 0, Rotation.NONE, Mirror.NONE, Integer.MAX_VALUE)))
                .then(Commands.argument("variant", IntegerArgumentType.integer(0))
                        .executes(ctx -> action.run(ctx, placement(ctx, IntegerArgumentType.getInteger(ctx, "variant"),
                                Rotation.NONE, Mirror.NONE, Integer.MAX_VALUE)))
                        .then(Commands.argument("rotation", TemplateRotationArgument.templateRotation())
                                .executes(ctx -> action.run(ctx, placement(ctx, IntegerArgumentType.getInteger(ctx, "variant"),
                                        TemplateRotationArgument.getRotation(ctx, "rotation"), Mirror.NONE, Integer.MAX_VALUE)))
                                .then(Commands.argument("mirror", TemplateMirrorArgument.templateMirror())
                                        .executes(ctx -> action.run(ctx, placement(ctx, IntegerArgumentType.getInteger(ctx, "variant"),
                                                TemplateRotationArgument.getRotation(ctx, "rotation"),
                                                TemplateMirrorArgument.getMirror(ctx, "mirror"), Integer.MAX_VALUE)))
                                        .then(Commands.argument("stage", IntegerArgumentType.integer(0))
                                                .executes(ctx -> action.run(ctx, placement(ctx,
                                                        IntegerArgumentType.getInteger(ctx, "variant"),
                                                        TemplateRotationArgument.getRotation(ctx, "rotation"),
                                                        TemplateMirrorArgument.getMirror(ctx, "mirror"),
                                                        IntegerArgumentType.getInteger(ctx, "stage")))))))));
    }

    private static ProjectionPlacement placement(CommandContext<CommandSourceStack> context, int variant,
                                                 Rotation rotation, Mirror mirror, int stage) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(context, "blueprint");
        var blueprint = ProjectionApi.blueprint(id, false).orElseThrow(() -> UNKNOWN.create(id));
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
        return ProjectionApi.normalize(blueprint, new ProjectionPlacement(id, variant, stage, pos, rotation, mirror));
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        var ids = ProjectionApi.ids(false);
        context.getSource().sendSuccess(() -> Component.translatable(KEY + "list", ids.size(),
                String.join(", ", ids.stream().map(ResourceLocation::toString).toList())), false);
        return ids.size();
    }

    private static int clear(CommandContext<CommandSourceStack> context, Collection<ServerPlayer> targets) {
        int reached = 0;
        for (ServerPlayer player : targets) if (ProjectionNetwork.sendClear(player)) reached++;
        return report(context, reached, targets.size());
    }

    private static int select(CommandContext<CommandSourceStack> context, int variant) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(context, "blueprint");
        if (ProjectionApi.blueprint(id, false).isEmpty()) throw UNKNOWN.create(id);
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(context, "targets");
        int reached = 0;
        for (ServerPlayer player : targets) if (ProjectionNetwork.sendSelect(player, id, variant)) reached++;
        return report(context, reached, targets.size());
    }

    private static int show(CommandContext<CommandSourceStack> context, ProjectionPlacement placement)
            throws CommandSyntaxException {
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(context, "targets");
        int reached = 0;
        for (ServerPlayer player : targets) if (ProjectionNetwork.sendShow(player, placement)) reached++;
        return report(context, reached, targets.size());
    }

    private static int build(CommandContext<CommandSourceStack> context, ProjectionPlacement placement)
            throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        var result = ProjectionBuildService.build(player, placement, true);
        context.getSource().sendSuccess(() -> Component.translatable(KEY + "build", placement.blueprint().toString(),
                result.name().toLowerCase(java.util.Locale.ROOT)), true);
        return result == ProjectionBuildService.Result.BUILT ? 1 : 0;
    }

    private static int specimen(CommandContext<CommandSourceStack> context, float yaw, float scale, CompoundTag nbt)
            throws CommandSyntaxException {
        EntityType<?> type = ResourceArgument.getSummonableEntityType(context, "entity").value();
        Vec3 position = Vec3Argument.getVec3(context, "pos");
        ProjectionSpecimen specimen = ProjectionSpecimen.of(type, Vec3.ZERO).withYaw(yaw).withScale(scale)
                .withNbt(nbt).withCaption(type.getDescription());
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(context, "targets");
        int reached = 0;
        for (ServerPlayer player : targets) if (ProjectionNetwork.sendSpecimen(player, specimen, position)) reached++;
        return report(context, reached, targets.size());
    }

    private static int report(CommandContext<CommandSourceStack> context, int reached, int total) {
        context.getSource().sendSuccess(() -> Component.translatable(KEY + "sent", reached, total), false);
        return reached;
    }
}
