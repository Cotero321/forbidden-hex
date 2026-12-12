package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import com.example.akaishi.forbidden.nether.worldgen.NetherSettlementLayout;
import net.minecraft.core.BlockPos;
import com.example.akaishi.forbidden.nether.worldgen.UpperVillagePlan;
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
        return spawn(level,generator,slot,null);
    }

    public static int populateVillage(WorldGenLevel level, ChunkGenerator generator, NetherSettlementLayout.Plan plan,
                                      BoundingBox clip, int mask) {
        return populateVillage(level, generator, plan, clip, mask, 0);
    }

    public static int populateVillage(WorldGenLevel level, ChunkGenerator generator, NetherSettlementLayout.Plan plan,
                                      BoundingBox clip, int mask, int dy) {
        if (!NetherSurvivalRules.isUpperHabitat(level.getLevel().dimension(),generator,plan.feet())) return mask;
        int index = 0;
        for (var resident : UpperVillagePlan.residents(plan)) {
            var r = dy == 0 ? resident : new UpperVillagePlan.Resident(resident.home().above(dy),
                    resident.work().above(dy), resident.meeting().above(dy), resident.refuge().above(dy),
                    resident.bed().above(dy), resident.sheepShelter().above(dy), resident.trade());
            int bit = 1 << index++;
            if ((bit & mask) == 0 && clip.isInside(r.home()) && spawn(level, generator,
                    new Slot(r.home(),r.work(),r.meeting(),r.refuge(),r.trade()),r)) mask |= bit;
            if (r.trade() == RemnantRoutine.Profession.HERDER) {
                for (int x : new int[]{-1,1}) {
                    int sheepBit = 1 << index++;
                    var pos = r.sheepShelter().offset(x,0,0);
                    if ((sheepBit & mask) == 0 && clip.isInside(pos)) {
                        var sheep = AkaishiForbiddenEntities.WITHERED_SHEEP.get().create(level.getLevel());
                        if (sheep != null) {
                            sheep.setPos(Vec3.atBottomCenterOf(pos));
                            sheep.setPersistenceRequired();
                            sheep.finalizeSpawn(level,level.getCurrentDifficultyAt(pos),MobSpawnType.STRUCTURE,null,null);
                            level.addFreshEntity(sheep);
                        }
                        mask |= sheepBit;
                    }
                }
            }
        }
        return mask;
    }

    private static boolean spawn(WorldGenLevel level, ChunkGenerator generator, Slot slot,
                                 @Nullable UpperVillagePlan.Resident village) {
        if (!NetherSurvivalRules.isUpperHabitat(level.getLevel().dimension(), generator, slot.home().getY())
                || (level.getLevel().dimension() != com.example.akaishi.forbidden.ember.EmberGate.EMBER
                && !level.getBiome(slot.home()).is(UPPER))) return true;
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
        if (village != null) resident.assignBed(village.bed(), village.sheepShelter());
        resident.finalizeSpawn(level, level.getCurrentDifficultyAt(slot.home()), MobSpawnType.STRUCTURE, null, null);
        resident.setAge(0);
        return level.addFreshEntity(resident);
    }
}
