package com.example.akaishi.forbidden.forge.projection;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.projection.ProjectionApi;
import com.example.akaishi.forbidden.projection.ProjectionPlacement;
import com.example.akaishi.forbidden.projection.ProjectionSpecimen;
import com.example.akaishi.forbidden.projection.data.DataBlueprint;
import dev.architectury.networking.NetworkManager;
import dev.architectury.networking.transformers.SplitPacketTransformer;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.event.EventNetworkChannel;
import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Channels of the projection system: build intents (C2S), datapack snapshots and command controls (S2C). */
public final class ProjectionNetwork {
    private static final Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    static final ResourceLocation BUILD = id("projection_build");
    static final ResourceLocation DATA = id("projection_data");
    static final ResourceLocation CONTROL = id("projection_control");
    private static final String VERSION = "1";
    private static final int MAX_BUILD_BYTES = 512;
    private static final SplitPacketTransformer SPLITTER = new SplitPacketTransformer();
    private static EventNetworkChannel protocol;

    private static final byte OP_CLEAR = 0, OP_SELECT = 1, OP_SHOW = 2, OP_SPECIMEN = 3;

    private ProjectionNetwork() {
    }

    /** Client-side handlers for server controls. All calls arrive on the client thread. */
    public interface ControlReceiver {
        void clear();

        void select(ResourceLocation blueprint, int variant);

        void show(ProjectionPlacement placement);

        void specimen(ProjectionSpecimen specimen, Vec3 position);
    }

    public static void register() {
        // Forge negotiates this marker before the first datapack sync, so vanilla-only clients never get the payload.
        protocol = NetworkRegistry.ChannelBuilder.named(id("projection_protocol"))
                .networkProtocolVersion(() -> VERSION)
                .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
                .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
                .eventNetworkChannel();
        EngineNetwork.registerC2S(BUILD, (buf, context) -> {
            if (buf.readableBytes() > MAX_BUILD_BYTES) {
                EngineNetwork.rejectC2S(BUILD, "payload_too_large");
                return;
            }
            ProjectionPlacement placement;
            try {
                placement = ProjectionPlacement.read(buf);
            } catch (RuntimeException malformed) {
                EngineNetwork.rejectC2S(BUILD, "malformed");
                return;
            }
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player) {
                    ProjectionBuildService.build(player, placement, false);
                }
            });
        });
    }

    public static void registerClient(ControlReceiver controls) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, DATA, (buf, context) ->
                SPLITTER.inbound(NetworkManager.Side.S2C, DATA, buf, context, (side, id, payload) -> {
                    byte[] bytes = new byte[payload.readableBytes()];
                    payload.readBytes(bytes);
                    ProjectionApi.DataSet data = decode(bytes);
                    context.queue(() -> ProjectionApi.installData(true, data));
                }));
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CONTROL, (buf, context) -> {
            byte op = buf.readByte();
            switch (op) {
                case OP_CLEAR -> context.queue(controls::clear);
                case OP_SELECT -> {
                    ResourceLocation id = buf.readResourceLocation();
                    int variant = buf.readVarInt();
                    context.queue(() -> controls.select(id, variant));
                }
                case OP_SHOW -> {
                    ProjectionPlacement placement = ProjectionPlacement.read(buf);
                    context.queue(() -> controls.show(placement));
                }
                case OP_SPECIMEN -> {
                    CompoundTag tag = buf.readNbt();
                    Vec3 position = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
                    ProjectionSpecimen specimen = tag == null ? null : DataBlueprint.readSpecimen(tag);
                    if (specimen != null) context.queue(() -> controls.specimen(specimen, position));
                }
                default -> {
                }
            }
        });
    }

    /** Client side: ask the server to fill the projection's missing blocks. */
    public static void sendBuild(ProjectionPlacement placement) {
        if (NetworkManager.canServerReceive(BUILD)) {
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            placement.write(buffer);
            EngineNetwork.sendToServer(BUILD, buffer);
        }
    }

    static boolean sendClear(ServerPlayer player) {
        return control(player, buffer -> buffer.writeByte(OP_CLEAR));
    }

    static boolean sendSelect(ServerPlayer player, ResourceLocation blueprint, int variant) {
        return control(player, buffer -> {
            buffer.writeByte(OP_SELECT);
            buffer.writeResourceLocation(blueprint);
            buffer.writeVarInt(variant);
        });
    }

    static boolean sendShow(ServerPlayer player, ProjectionPlacement placement) {
        return control(player, buffer -> {
            buffer.writeByte(OP_SHOW);
            placement.write(buffer);
        });
    }

    static boolean sendSpecimen(ServerPlayer player, ProjectionSpecimen specimen, Vec3 position) {
        return control(player, buffer -> {
            buffer.writeByte(OP_SPECIMEN);
            buffer.writeNbt(DataBlueprint.writeSpecimen(specimen));
            buffer.writeDouble(position.x);
            buffer.writeDouble(position.y);
            buffer.writeDouble(position.z);
        });
    }

    private static boolean control(ServerPlayer player, java.util.function.Consumer<FriendlyByteBuf> writer) {
        if (!NetworkManager.canPlayerReceive(player, CONTROL)) return false;
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        writer.accept(buffer);
        EngineNetwork.sendToPlayer(player, CONTROL, buffer);
        return true;
    }

    static void sendData(OnDatapackSyncEvent event) {
        ServerPlayer target = event.getPlayer();
        List<ServerPlayer> recipients = target == null ? event.getPlayerList().getPlayers() : List.of(target);
        List<ServerPlayer> readers = recipients.stream().filter(ProjectionNetwork::supports).toList();
        if (readers.isEmpty()) return;
        byte[] bytes = encode(ProjectionApi.data(false));
        // Architectury 9 registers S2C receivers only on physical clients; frame the payload on both server types.
        EngineNetwork.sendSplit(SPLITTER, readers, DATA, bytes);
    }

    private static boolean supports(ServerPlayer player) {
        if (player.connection == null) return false;
        var connection = player.connection.connection;
        return connection.isConnected() && (connection.isMemoryConnection() || protocol.isRemotePresent(connection));
    }

    private static byte[] encode(ProjectionApi.DataSet data) {
        ListTag list = new ListTag();
        for (var blueprint : data.blueprints().values()) {
            if (blueprint instanceof DataBlueprint parsed) list.add(parsed.write());
        }
        CompoundTag root = new CompoundTag();
        root.put("blueprints", list);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            NbtIo.writeCompressed(root, out);
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        return out.toByteArray();
    }

    private static ProjectionApi.DataSet decode(byte[] bytes) {
        Map<ResourceLocation, com.example.akaishi.forbidden.projection.ProjectionBlueprint> blueprints = new LinkedHashMap<>();
        java.util.List<com.example.akaishi.forbidden.projection.CodexProjectionBinding> bindings = new java.util.ArrayList<>();
        try {
            CompoundTag root = NbtIo.readCompressed(new ByteArrayInputStream(bytes));
            for (Tag raw : root.getList("blueprints", Tag.TAG_COMPOUND)) {
                try {
                    DataBlueprint blueprint = DataBlueprint.read((CompoundTag) raw);
                    blueprints.put(blueprint.id(), blueprint);
                    bindings.addAll(blueprint.bindings());
                } catch (RuntimeException skipped) {
                    LOGGER.warn("Skipping unreadable projection blueprint from server: {}", skipped.toString());
                }
            }
        } catch (IOException exception) {
            LOGGER.warn("Could not read projection blueprints from server", exception);
        }
        return new ProjectionApi.DataSet(blueprints, bindings);
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }
}
