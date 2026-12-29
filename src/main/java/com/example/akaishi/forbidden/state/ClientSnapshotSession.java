package com.example.akaishi.forbidden.state;

import com.example.akaishi.forbidden.magic.ClientMagicData;
import com.example.akaishi.forbidden.sanity.ClientSanityData;
import dev.architectury.networking.NetworkManager;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;
import java.util.function.Function;

/** 两个客户端镜像共享连接生命周期，换维和重生不更换连接。 */
public final class ClientSnapshotSession {
    private static volatile long generation;
    private static Connection connection;

    private ClientSnapshotSession() {}

    public static void login(Connection next) {
        if (connection != null && connection != next) logout(connection);
        // 首包可能已在网络线程解码，等排在它前面的登录事件在主线程建立连接。
        connection = next;
    }

    public static void logout(Connection previous) {
        if (previous != null && connection != null && connection != previous) return;
        generation++;
        connection = null;
        ClientSanityData.reset();
        ClientMagicData.reset();
    }

    public static <T> void register(ResourceLocation channel, Function<FriendlyByteBuf, T> decode, Consumer<T> apply) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, channel, (buf, context) -> {
            long receivedIn = generation;
            T snapshot = decode.apply(buf);
            context.queue(() -> {
                if (receivedIn == generation && connection != null && connection.isConnected()) {
                    apply.accept(snapshot);
                }
            });
        });
    }
}
