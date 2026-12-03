package com.example.akaishi.forbidden.ritual.pact;

import com.example.akaishi.forbidden.boss.guard.GuardedBoss;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.ritual.RitualContent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.Tags;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.UUID;

/** Stable identity and authoritative target resolution for ritual credentials. */
public final class LifePact {
    static final String ROOT = "LifePact";
    static final String NAME = "Name";
    static final String BOUND_AT = "BoundAt";
    static final String BROKEN = "Broken";
    static final String MESSAGE = "message.forbidden_hex.life_pact.";
    private static final int VERSION = 1;

    private LifePact() {
    }

    public static boolean isPact(ItemStack stack) {
        return stack.is(RitualContent.LIFE_PACT.get());
    }

    /** Reads stack data. Ritual callers must use the server's stack and resolve before acting. */
    public static ReadResult read(ItemStack stack) {
        if (!isPact(stack)) return new ReadResult(Status.NOT_PACT, null);
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(ROOT)) return new ReadResult(Status.UNBOUND, null);
        if (!root.contains(ROOT, Tag.TAG_COMPOUND)) return new ReadResult(Status.INVALID_DATA, null);
        Identity identity = Identity.load(root.getCompound(ROOT));
        return new ReadResult(identity == null ? Status.INVALID_DATA : Status.OK, identity);
    }

    public static Resolution resolve(ServerLevel level, UUID actorId, Identity identity, boolean allowPlayers) {
        if (!identity.ownerId().equals(actorId)) return rejected(Status.OWNER_MISMATCH);
        if (!identity.dimension().equals(level.dimension().location())) return rejected(Status.WRONG_DIMENSION);

        if (!BuiltInRegistries.ENTITY_TYPE.containsKey(identity.entityType())) return rejected(Status.INVALID_DATA);

        boolean player = identity.entityType().equals(BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.PLAYER));
        if (player && !allowPlayers) return rejected(Status.PLAYER_NOT_ALLOWED);

        Entity entity;
        if (player) {
            var online = level.getServer().getPlayerList().getPlayer(identity.targetId());
            if (online == null) return rejected(Status.PLAYER_OFFLINE);
            if (online.serverLevel() != level) return rejected(Status.WRONG_DIMENSION);
            entity = online;
        } else {
            if (LifePactDeaths.contains(level, identity.targetId())) return rejected(Status.TARGET_DEAD);
            entity = level.getEntity(identity.targetId());
            if (entity == null) return rejected(Status.TARGET_UNLOADED);
        }

        if (!(entity instanceof LivingEntity target) || !identity.matches(target)) {
            return rejected(Status.TARGET_MISMATCH);
        }
        Status status = checkTarget(target, actorId, allowPlayers);
        return status == Status.OK ? new Resolution(status, target) : rejected(status);
    }

    public static Status checkTarget(LivingEntity target, UUID actorId, boolean allowPlayers) {
        if (target instanceof GuardedBoss || target.getType().is(Tags.EntityTypes.BOSSES)
                || target.getType() == EntityType.WITHER
                || target.getType() == EntityType.ENDER_DRAGON) return Status.BOSS;
        if (target instanceof FamiliarEntity) return Status.FAMILIAR;
        if (target.isDeadOrDying()) return Status.TARGET_DEAD;
        if (!target.isAlive()) return Status.TARGET_UNLOADED;
        if (target instanceof Player player) {
            if (!allowPlayers) return Status.PLAYER_NOT_ALLOWED;
            if (player.isSpectator()) return Status.UNSUPPORTED_TARGET;
        }

        UUID ownerId = target instanceof OwnableEntity ownable ? ownable.getOwnerUUID()
                : target instanceof AbstractHorse horse ? horse.getOwnerUUID() : null;
        if (ownerId != null && !ownerId.equals(actorId)) return Status.OTHER_OWNER;
        if (target.isPassenger() || target.isVehicle()) return Status.RIDING;
        if (target instanceof Mob mob && mob.isLeashed()) return Status.LEASHED;
        if (target instanceof Player || target instanceof Animal || target instanceof WaterAnimal || ownerId != null) {
            return Status.OK;
        }
        return Status.UNSUPPORTED_TARGET;
    }

    private static Resolution rejected(Status status) {
        return new Resolution(status, null);
    }

    public enum Status {
        OK, NOT_PACT, UNBOUND, INVALID_DATA, OWNER_MISMATCH, WRONG_DIMENSION,
        PLAYER_NOT_ALLOWED, PLAYER_OFFLINE, TARGET_UNLOADED, TARGET_DEAD, TARGET_MISMATCH,
        BOSS, FAMILIAR, OTHER_OWNER, RIDING, LEASHED, UNSUPPORTED_TARGET, PLAYER_SNEAKING, ALREADY_BOUND;

        public Component message() {
            return Component.translatable(MESSAGE + name().toLowerCase(Locale.ROOT));
        }
    }

    public record ReadResult(Status status, @Nullable Identity identity) {}

    public record Resolution(Status status, @Nullable LivingEntity target) {}

    public record Identity(UUID pactId, UUID ownerId, UUID targetId, ResourceLocation entityType,
                           ResourceLocation dimension) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("Version", VERSION);
            tag.putUUID("Pact", pactId);
            tag.putUUID("Owner", ownerId);
            tag.putUUID("Target", targetId);
            tag.putString("Type", entityType.toString());
            tag.putString("Dimension", dimension.toString());
            return tag;
        }

        @Nullable
        public static Identity load(CompoundTag tag) {
            if (!tag.contains("Version", Tag.TAG_INT) || tag.getInt("Version") != VERSION
                    || !tag.hasUUID("Pact") || !tag.hasUUID("Owner") || !tag.hasUUID("Target")
                    || !tag.contains("Type", Tag.TAG_STRING) || !tag.contains("Dimension", Tag.TAG_STRING)) {
                return null;
            }
            ResourceLocation type = parseId(tag.getString("Type"));
            ResourceLocation world = parseId(tag.getString("Dimension"));
            if (type == null || world == null) return null;
            return new Identity(tag.getUUID("Pact"), tag.getUUID("Owner"), tag.getUUID("Target"), type, world);
        }

        private static ResourceLocation parseId(String id) {
            ResourceLocation parsed = ResourceLocation.tryParse(id);
            return parsed != null && parsed.toString().equals(id) ? parsed : null;
        }

        public boolean matches(Entity target) {
            return targetId.equals(target.getUUID())
                    && entityType.equals(BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()))
                    && dimension.equals(target.level().dimension().location());
        }
    }
}
