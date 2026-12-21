package com.example.akaishi.forbidden.magic.rework;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * 标 (2026-11-26, user Q4=A): owner-bound mark on one entity or one block position, from 投标 contact.
 *
 * <p>At most 8 live marks per player. A 9th is refused before payment (the 影 rule: check the cap, then charge,
 * never delete an old one first). Lifetime is the compiled one (200, 400 with 续). A paid hit-trigger template binds to the exact mark intent. Transient: owned by {@code MagicState}, never serialized; an
 * entity mark ends when that entity is gone or leaves the owner's level. Re-marking the same object only lands
 * when it would end later and does not take a new slot.
 */
public final class ReworkMarks {
    public static final int MAX = 8;

    public record Mark(UUID entity, ResourceKey<Level> dimension, BlockPos pos, long intent, long until) {
        boolean sameObject(UUID e, ResourceKey<Level> d, BlockPos p) {
            return e != null ? e.equals(entity) : entity == null && dimension.equals(d) && pos.equals(p);
        }
    }

    private final List<Mark> marks = new ArrayList<>();

    /** Stable reservation key of one block position (投标 on a block has no entity UUID). */
    public static UUID positionKey(ResourceKey<Level> dimension, BlockPos pos) {
        return UUID.nameUUIDFromBytes(("forbidden_hex:mark:" + dimension.location() + ":" + pos.asLong())
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    /** Position keys currently being reserved/delivered on the server thread; the carrier host admits only these. */
    private static final Set<UUID> PENDING = new HashSet<>();
    static void clearServerState() { PENDING.clear(); }
    public static boolean pending(UUID key) { return PENDING.contains(key); }
    static void begin(UUID key) { PENDING.add(key); }
    static void end(UUID key) { PENDING.remove(key); }

    public List<Mark> live(ServerPlayer owner, long now) { prune(owner, now); return List.copyOf(marks); }

    private void prune(ServerPlayer owner, long now) {
        marks.removeIf(m -> m.until <= now || m.entity != null && (owner == null
                || !(owner.serverLevel().getEntity(m.entity) instanceof LivingEntity e) || !e.isAlive()));
    }

    /** Pure admission: true when a mark on this object would land. */
    public boolean canMark(ServerPlayer owner, UUID entity, BlockPos pos, int ticks, long now) {
        if (owner == null || ticks < 1 || ticks > 400 || now < 0 || now > Long.MAX_VALUE - ticks) return false;
        if (entity == null && pos == null) return false;
        prune(owner, now);
        var dim = owner.level().dimension();
        for (var m : marks) if (m.sameObject(entity, dim, pos)) return now + ticks > m.until;
        return marks.size() < MAX;
    }

    public boolean mark(ServerPlayer owner, UUID entity, BlockPos pos, long intent, int ticks, long now) {
        if (!canMark(owner, entity, pos, ticks, now)) return false;
        var dim = owner.level().dimension();
        marks.removeIf(m -> m.sameObject(entity, dim, pos));
        marks.add(new Mark(entity, dim, entity == null ? pos.immutable() : null, intent, now + ticks));
        return true;
    }

    public boolean marked(ServerPlayer owner, UUID entity, long now) {
        prune(owner, now);
        return marks.stream().anyMatch(m -> entity.equals(m.entity));
    }

    boolean hasIntent(ServerPlayer owner, UUID entity, long intent, long now) {
        prune(owner, now);
        return marks.stream().anyMatch(m -> entity.equals(m.entity) && m.intent == intent);
    }

    boolean consumeIntent(ServerPlayer owner, UUID entity, long intent, long now) {
        prune(owner, now);
        return marks.removeIf(m -> entity.equals(m.entity) && m.intent == intent);
    }

    /** 断: ends this owner's mark on {@code entity}; true when one was removed. Block marks are untouched. */
    public boolean unmark(UUID entity) {
        return entity != null && marks.removeIf(m -> entity.equals(m.entity));
    }

    public void clear() { marks.clear(); }
}
