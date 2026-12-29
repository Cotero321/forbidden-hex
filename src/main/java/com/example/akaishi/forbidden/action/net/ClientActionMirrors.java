package com.example.akaishi.forbidden.action.net;

import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionController;
import com.example.akaishi.forbidden.action.core.ActionHost;
import com.example.akaishi.forbidden.action.core.ActionInstance;
import com.example.akaishi.forbidden.action.core.ActionRegistry;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import com.example.akaishi.forbidden.action.net.ActionNetwork.ClientAction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 仅在客户端主线程访问。按实际世界和实体对象隔离同步状态，宿主自有控制器仍由宿主管理。 */
final class ClientActionMirrors {
    private record Synced(ActionInstance instance, ClientAction view) {}

    private static final class Actor {
        final Entity entity;
        final ActionController controller;
        final Map<ActionChannel, Synced> channels = new EnumMap<>(ActionChannel.class);

        Actor(Entity entity) {
            this.entity = entity;
            controller = entity instanceof ActionHost host ? host.actionController() : new ActionController();
        }

        boolean prune(long now) {
            return channels.entrySet().removeIf(entry -> {
                ActionInstance instance = entry.getValue().instance();
                if (controller.active(entry.getKey()) != instance) {
                    return true;
                }
                if (instance.isExpired(now)) {
                    controller.applyRemoteSync(entry.getKey(), null, 0L, 1.0, 0);
                    return true;
                }
                return false;
            });
        }

        void release() {
            channels.forEach((channel, synced) -> {
                if (controller.active(channel) == synced.instance()) {
                    controller.applyRemoteSync(channel, null, 0L, 1.0, 0);
                }
            });
        }
    }

    // 结束后每通道只留最后一份包用于判重。弱引用区分复用同一 ID 的实体，离场即丢弃。
    private static final class History {
        final WeakReference<Entity> owner;
        final Map<ActionChannel, EntityActionSyncS2C> latest = new EnumMap<>(ActionChannel.class);

        History(Entity entity) {
            owner = new WeakReference<>(entity);
        }

        boolean rejects(EntityActionSyncS2C packet) {
            ActionChannel channel = packet.channel();
            for (EntityActionSyncS2C prev : latest.values()) {
                if (channel != prev.channel() && !channel.suppresses(prev.channel())
                        && !prev.channel().suppresses(channel)) {
                    continue;
                }
                if (packet.startGameTime() < prev.startGameTime()) {
                    return true;
                }
                // 同刻可抢占或切变体。elapsed 是补发进度，不能用它或本地校正时刻区分实例。
                if (channel == prev.channel() && packet.startGameTime() == prev.startGameTime()
                        && packet.actionId().equals(prev.actionId())
                        && packet.rate() == prev.rate() && packet.variant() == prev.variant()) {
                    return true;
                }
            }
            return false;
        }
    }

    private final Map<Integer, Actor> active = new HashMap<>();
    private final Map<Integer, History> histories = new HashMap<>();
    @Nullable
    private Level world;
    private long nextInstanceId;
    @Nullable
    private List<ClientAction> snapshot = List.of();

    boolean belongsTo(Level level) {
        return world == level;
    }

    @Nullable
    ActionController controller(Entity entity) {
        Actor actor = active.get(entity.getId());
        return actor != null && actor.entity == entity && entity.level() == world && !entity.isRemoved()
                ? actor.controller : null;
    }

    boolean apply(@Nullable Level level, EntityActionSyncS2C packet) {
        if (level == null || !level.isClientSide() || (world != null && !belongsTo(level))) {
            return false;
        }
        int id = packet.entityId();
        Entity entity = level.getEntity(id);
        History history = histories.get(id);
        if (history != null && (entity == null || history.owner.get() != entity || entity.isRemoved())) {
            evict(id, null);
            history = null;
        }
        // Forge StartTracking 在生成包之后补发。对未追踪的实体不按裸数字 ID 排队。
        if (entity == null || entity.isRemoved() || entity.level() != level) {
            return false;
        }
        ActionChannel channel = packet.channel();
        Actor actor = active.get(id);
        if (packet.actionId() == null) {
            // 旧协议停止包不带实例标识，按到达顺序只取消此通道上仍匹配的同步实例。
            if (actor == null || !actor.channels.containsKey(channel)) {
                return false;
            }
            Synced removed = actor.channels.remove(channel);
            boolean current = actor.controller.active(channel) == removed.instance();
            if (current) {
                actor.controller.applyRemoteSync(channel, null, 0L, 1.0, 0);
            }
            if (actor.channels.isEmpty()) {
                active.remove(id);
            }
            snapshot = null;
            return current;
        }
        ActionSpec spec = ActionRegistry.get(packet.actionId());
        if (spec == null || spec.channel() != channel || packet.elapsedTicks() * packet.rate() >= spec.durationTicks()
                || (history != null && history.rejects(packet))) {
            return false;
        }
        long now = level.getGameTime();
        long start = ActionNetwork.resolveClientStartGameTime(level, packet);
        if ((now - start) * packet.rate() >= spec.durationTicks()) {
            return false;
        }
        world = level;
        if (history == null) {
            history = new History(entity);
            histories.put(id, history);
        }
        history.latest.put(channel, packet);
        if (actor == null) {
            actor = new Actor(entity);
            active.put(id, actor);
        }
        actor.controller.applyRemoteSync(channel, spec, start, packet.rate(), packet.variant());
        actor.prune(now); // 同步剔除被压制或替换的旧实例
        ClientAction view = new ClientAction(id, entity.getUUID(), ++nextInstanceId, spec,
                start, packet.rate(), packet.variant());
        actor.channels.put(channel, new Synced(actor.controller.active(channel), view));
        snapshot = null;
        return true;
    }

    List<ClientAction> snapshot(@Nullable Level level) {
        if (level == null || !belongsTo(level) || active.isEmpty()) {
            return List.of();
        }
        if (snapshot == null) {
            List<ClientAction> views = new ArrayList<>(active.size());
            for (Actor actor : active.values()) {
                for (Synced synced : actor.channels.values()) {
                    views.add(synced.view());
                }
            }
            snapshot = List.copyOf(views);
        }
        return snapshot;
    }

    void prune(long now) {
        if (world == null || active.isEmpty()) {
            return;
        }
        var it = active.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            Actor actor = entry.getValue();
            if (actor.entity.isRemoved() || actor.entity.level() != world
                    || world.getEntity(entry.getKey()) != actor.entity) {
                actor.release();
                histories.remove(entry.getKey());
                it.remove();
                snapshot = null;
            } else if (actor.prune(now)) {
                if (actor.channels.isEmpty()) {
                    it.remove();
                }
                snapshot = null;
            }
        }
    }

    void evict(int id, @Nullable Entity entity) {
        History history = histories.get(id);
        if (entity != null && (history == null || history.owner.get() != entity)) {
            return;
        }
        histories.remove(id);
        Actor actor = active.remove(id);
        if (actor != null) {
            actor.release();
            snapshot = null;
        }
    }

    void clear() {
        active.values().forEach(Actor::release);
        active.clear();
        histories.clear();
        snapshot = List.of();
        world = null;
    }
}
