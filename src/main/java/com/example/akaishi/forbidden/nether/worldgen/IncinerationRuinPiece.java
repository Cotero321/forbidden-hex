package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.phys.Vec3;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Roofless furnace ruin with two figure-eight cover routes on an open platform. */
public final class IncinerationRuinPiece extends StructurePiece {
    private final BlockPos home;
    private boolean initialized;

    public IncinerationRuinPiece(BlockPos home) {
        super(NetherWorldgen.INCINERATION_PIECE.get(), 0,
                new BoundingBox(home.getX()-6,home.getY()-2,home.getZ()-6,home.getX()+6,home.getY()+4,home.getZ()+6));
        this.home = home.immutable();
    }

    public IncinerationRuinPiece(StructurePieceSerializationContext context, CompoundTag tag) {
        super(NetherWorldgen.INCINERATION_PIECE.get(), tag);
        home = NbtUtils.readBlockPos(tag.getCompound("FurnaceHome"));
        initialized = tag.getBoolean("GuardianInitialized");
    }

    @Override protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.put("FurnaceHome", NbtUtils.writeBlockPos(home));
        tag.putBoolean("GuardianInitialized", initialized);
    }

    void visitProgram(BoundingBox clip, BiConsumer<BlockPos, BlockState> write) {
        for (int z=-6; z<=6; z++) for (int x=-6; x<=6; x++) {
            if (Math.abs(x)==6 && Math.abs(z)==6) continue;
            boolean edge = Math.abs(x)==6 || Math.abs(z)==6;
            boolean cover = Math.abs(x)==3 && z >= -1 && z <= 1;
            boolean post = Math.abs(x)==5 && Math.abs(z)==5;
            boolean vent = x==0 && z==-4;
            for (int y=-2; y<=4; y++) {
                BlockPos at = home.offset(x,y,z);
                if (!clip.isInside(at)) continue;
                BlockState state;
                if (y==-2) state=Blocks.BLACKSTONE.defaultBlockState();
                else if (y==-1) state=(edge || Math.abs(x)<=1 && z>=0 ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.BLACKSTONE).defaultBlockState();
                else if (cover && y < 3 || post && y <= 2+(z<0 ? 1 : 0)) state=(y==1 && x<0 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS : Blocks.POLISHED_BLACKSTONE_BRICKS).defaultBlockState();
                else if (vent && y==0) state=Blocks.MAGMA_BLOCK.defaultBlockState();
                else if (post && z>0 && y==3) state=Blocks.SHROOMLIGHT.defaultBlockState();
                else if (y<=1 && z==-6 && x>=-2 && x<=2) state=Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
                else state=Blocks.AIR.defaultBlockState();
                write.accept(at,state);
            }
        }
    }

    @Override public void postProcess(WorldGenLevel level, StructureManager manager, ChunkGenerator generator,
                                      RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos pivot) {
        if (!clip.isInside(home) || !NetherSurvivalRules.isUpperHabitat(level.getLevel().dimension(), generator, home.getY())) return;
        visitProgram(clip, (pos, state) -> level.setBlock(pos, state, 2));
        if (initialized) return;
        initialized = true;
        var guard = AkaishiForbiddenEntities.INCINERATION_SPIRIT.get().create(level.getLevel());
        if (guard == null) return;
        guard.setPos(Vec3.atBottomCenterOf(home));
        if (!level.getBlockState(home.below()).isFaceSturdy(level, home.below(), Direction.UP)
                || !level.getFluidState(home).isEmpty() || !level.noCollision(guard, guard.getBoundingBox())) return;
        guard.setUUID(UUID.nameUUIDFromBytes(("forbidden_hex:incineration:"+level.getSeed()+":"+home.asLong()).getBytes(StandardCharsets.UTF_8)));
        guard.bindArena(home);
        guard.finalizeSpawn(level, level.getCurrentDifficultyAt(home), MobSpawnType.STRUCTURE, null, null);
        level.addFreshEntity(guard);
    }
}
