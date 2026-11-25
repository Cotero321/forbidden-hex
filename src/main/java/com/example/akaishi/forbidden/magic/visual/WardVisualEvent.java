package com.example.akaishi.forbidden.magic.visual;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Immutable S2C presentation only. No client input can install or replenish a ward. */
public record WardVisualEvent(ResourceLocation dimension, UUID owner, int entityId, UUID identity,
        long revision, long worldTick, Kind kind, Vec3 center, Vec3 normal,
        int remainingTicks, int ageTicks, int hitAgeTicks, float remainingRatio, float absorbedRatio, boolean active) {
    public enum Kind { CREATED, HIT, EXPIRED, CLEARED, SYNC }
    public static final int HIT_TICKS=15;
    public WardVisualEvent {
        Objects.requireNonNull(dimension);Objects.requireNonNull(owner);Objects.requireNonNull(identity);Objects.requireNonNull(kind);
        if (entityId<0 || revision<1 || worldTick<0 || !finite(center) || !finite(normal)
                || Math.abs(center.x)>32_000_000 || Math.abs(center.z)>32_000_000 || Math.abs(center.y)>32_000_000
                || normal.lengthSqr()>1.0001 || normal.lengthSqr()>0 && normal.lengthSqr()<0.9999
                || remainingTicks<0 || remainingTicks>200 || ageTicks<0 || ageTicks>200
                || hitAgeTicks<0 || hitAgeTicks>=HIT_TICKS || kind!=Kind.HIT && hitAgeTicks!=0
                || !ratio(remainingRatio) || !ratio(absorbedRatio)
                || active!=(remainingTicks>0 && remainingRatio>0)
                || kind==Kind.HIT && absorbedRatio<=0
                || kind!=Kind.HIT && absorbedRatio!=0
                || (kind==Kind.EXPIRED || kind==Kind.CLEARED) && active)
            throw new IllegalArgumentException("Invalid ward visual event");
    }
    private static boolean finite(Vec3 p) { return p!=null && Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z); }
    private static boolean ratio(float v) { return Float.isFinite(v)&&v>=0&&v<=1; }
    public void write(FriendlyByteBuf b) {
        b.writeResourceLocation(dimension);b.writeUUID(owner);b.writeVarInt(entityId);b.writeUUID(identity);
        b.writeLong(revision);b.writeLong(worldTick);b.writeEnum(kind);
        b.writeDouble(center.x);b.writeDouble(center.y);b.writeDouble(center.z);
        b.writeFloat((float)normal.x);b.writeFloat((float)normal.y);b.writeFloat((float)normal.z);
        b.writeVarInt(remainingTicks);b.writeVarInt(ageTicks);b.writeVarInt(hitAgeTicks);b.writeFloat(remainingRatio);b.writeFloat(absorbedRatio);b.writeBoolean(active);
    }
    public static WardVisualEvent read(FriendlyByteBuf b) {
        return new WardVisualEvent(b.readResourceLocation(),b.readUUID(),b.readVarInt(),b.readUUID(),b.readLong(),b.readLong(),
                b.readEnum(Kind.class),new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),
                new Vec3(b.readFloat(),b.readFloat(),b.readFloat()),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readFloat(),b.readFloat(),b.readBoolean());
    }
}
