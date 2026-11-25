package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import com.example.akaishi.forbidden.nether.worldgen.NetherSettlementLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Three authored slots per complete upper settlement, never a loaded-world replenishment loop. */
public final class RemnantSettlementPopulation {
    private static final TagKey<Biome> UPPER = TagKey.create(Registries.BIOME,
            new ResourceLocation("forbidden_hex", "remnant_settlement_habitat"));
    public record Slot(BlockPos home, BlockPos work, BlockPos meeting, BlockPos refuge,
                       RemnantRoutine.Profession profession) { }
    private RemnantSettlementPopulation() { }

    private static BlockPos pos(NetherSettlementLayout.Plan plan, int x, int z) {
        return new BlockPos(plan.passage().x() + x, plan.feet(),
                plan.passage().z() + z * plan.passage().exitSign());
    }

    @Nullable public static Slot slot(NetherSettlementLayout.Plan plan) {
        return slot(plan, true);
    }

    @Nullable public static Slot slot(NetherSettlementLayout.Plan plan, boolean hasStall) {
        return switch (plan.kind()) {
            case WEST_HOME -> new Slot(pos(plan, -13, -25), hasStall ? pos(plan, 12, -11) : pos(plan, -14, -28),
                    pos(plan, -1, -16), pos(plan, -13, -28), RemnantRoutine.Profession.GROCER);
            case EAST_HOME -> new Slot(pos(plan, 13, -25), hasStall ? pos(plan, 14, -11) : pos(plan, 12, -28),
                    pos(plan, 1, -16), pos(plan, 13, -28), RemnantRoutine.Profession.HERDER);
            case STORE -> new Slot(pos(plan, 0, -35), pos(plan, 1, -35),
                    pos(plan, 0, -15), pos(plan, 0, -38), RemnantRoutine.Profession.ARTISAN);
            default -> null;
        };
    }

    /** Caller persists the slot's one-time handled flag, including an unsafe-site veto. */
    public static boolean handle(WorldGenLevel level, ChunkGenerator generator,
                                 NetherSettlementLayout.Plan plan, BoundingBox clip, boolean hasStall) {
        Slot slot = slot(plan, hasStall);
        if (slot == null || !clip.isInside(slot.home())) return false;
        if (!NetherSurvivalRules.isUpperHabitat(level.getLevel().dimension(), generator, slot.home().getY())
                || !level.getBiome(slot.home()).is(UPPER)) return true;
        var resident = AkaishiForbiddenEntities.WITHERED_REMNANT.get().create(level.getLevel());
        if (resident == null) return true;
        resident.setPos(Vec3.atBottomCenterOf(slot.home()));
        if (!level.getBlockState(slot.home().below()).isFaceSturdy(level, slot.home().below(), net.minecraft.core.Direction.UP)
                || !level.getFluidState(slot.home()).isEmpty()
                || !level.noCollision(resident, resident.getBoundingBox())) return true;
        String key = "forbidden_hex:remnant:" + level.getSeed() + ':' + level.getLevel().dimension().location()
                + ':' + slot.home().asLong();
        resident.setUUID(UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)));
        resident.bindSettlement(slot.home(), slot.work(), slot.meeting(), slot.refuge(), slot.profession());
        resident.finalizeSpawn(level, level.getCurrentDifficultyAt(slot.home()), MobSpawnType.STRUCTURE, null, null);
        resident.setAge(0);
        return level.addFreshEntity(resident);
    }
}
