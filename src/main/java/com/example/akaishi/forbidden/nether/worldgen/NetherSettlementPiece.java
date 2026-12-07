package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/** One surveyed module, chunk-clipped writes and one-time authored population. No runtime respawn loop. */
public final class NetherSettlementPiece extends StructurePiece {
    private final NetherSettlementLayout.Plan plan;
    private final NetherSettlementLayout layout;
    private final boolean hasStall;
    private boolean residentInitialized;
    private int populatedSlots;

    public NetherSettlementPiece(NetherSettlementLayout.Plan plan) {
        this(plan, true);
    }

    public NetherSettlementPiece(NetherSettlementLayout.Plan plan, boolean hasStall) {
        this(plan, new NetherSettlementLayout(plan), hasStall);
    }

    private NetherSettlementPiece(NetherSettlementLayout.Plan plan, NetherSettlementLayout layout, boolean hasStall) {
        super(NetherWorldgen.SETTLEMENT_PIECE.get(), 0, layout.box());
        this.plan = plan;
        this.layout = layout;
        this.hasStall = hasStall;
        setOrientation(null);
    }

    public NetherSettlementPiece(StructurePieceSerializationContext context, CompoundTag tag) {
        super(NetherWorldgen.SETTLEMENT_PIECE.get(), tag);
        int version = tag.getInt("SettlementVersion");
        if (version < 1 || version > 3) throw new IllegalArgumentException("Unsupported settlement version");
        NetherSettlementLayout.Kind kind;
        try { kind = NetherSettlementLayout.Kind.valueOf(tag.getString("Kind")); }
        catch (IllegalArgumentException invalid) { throw new IllegalArgumentException("Invalid saved settlement kind", invalid); }
        var passage = new T1PassageLayout.Plan(tag.getInt("X"), tag.getInt("Z"), tag.getInt("Lower"),
                tag.getInt("Upper"), tag.getInt("ExitSign"), tag.getInt("Extra"));
        plan = new NetherSettlementLayout.Plan(passage, kind,
                tag.contains("Habitat") ? tag.getString("Habitat") : "ashen_meadow", version);
        populatedSlots = tag.getInt("PopulationMask");
        residentInitialized = tag.getBoolean("ResidentInitialized");
        hasStall = !tag.contains("HasStall", net.minecraft.nbt.Tag.TAG_BYTE) || tag.getBoolean("HasStall");
        layout = new NetherSettlementLayout(plan);
        if (!layout.box().equals(getBoundingBox()))
            throw new IllegalArgumentException("Saved settlement bounding box mismatch");
        setOrientation(null);
    }

    public NetherSettlementLayout.Plan plan() { return plan; }

    /** Reuse the same immutable program for decoration protection without rebuilding the building. */
    public void visitProgram(ChunkPos chunk, java.util.function.BiConsumer<BlockPos, net.minecraft.world.level.block.state.BlockState> visitor) {
        layout.visit(getBoundingBox(), chunk, visitor);
    }

    @Override protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        var p = plan.passage();
        tag.putInt("SettlementVersion", plan.version());
        if (plan.village()) { tag.putInt("PopulationMask", populatedSlots); tag.putString("Habitat", plan.biome()); }
        tag.putString("Kind", plan.kind().name());
        tag.putInt("X", p.x()); tag.putInt("Z", p.z()); tag.putInt("Lower", p.lower());
        tag.putInt("Upper", p.upper()); tag.putInt("ExitSign", p.exitSign()); tag.putInt("Extra", p.extraConnection());
        tag.putBoolean("ResidentInitialized", residentInitialized);
        tag.putBoolean("HasStall", hasStall);
    }

    @Override public void postProcess(WorldGenLevel level, StructureManager manager, ChunkGenerator generator,
                                      RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos pivot) {
        layout.visit(clip, chunk, (pos, state) -> level.setBlock(pos, state, 2));
        if (plan.village()) {
            synchronized (this) {
                populatedSlots = com.example.akaishi.forbidden.nether.ecology.RemnantSettlementPopulation.populateVillage(
                        level, generator, plan, clip, populatedSlots);
            }
        } else if (!residentInitialized
                && com.example.akaishi.forbidden.nether.ecology.RemnantSettlementPopulation.handle(level, generator, plan, clip, hasStall))
            residentInitialized = true;
    }
}
