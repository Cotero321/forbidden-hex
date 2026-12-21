package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

final class WhiteRitualBiomes extends SavedData {
    // Keys are absolute QUART coordinates. Each lease covers exactly one 4x4x4 biome cell.
    private record Lease(String original, String applied, long until) {}
    private final Map<BlockPos, Lease> leases = new HashMap<>();

    static WhiteRitualBiomes get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(WhiteRitualBiomes::load,
                WhiteRitualBiomes::new, "forbidden_hex_ritual_biomes");
    }

    private static WhiteRitualBiomes load(CompoundTag data) {
        var result = new WhiteRitualBiomes();
        for (Tag raw : data.getList("Cells", Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) raw;
            result.leases.put(BlockPos.of(tag.getLong("QuartPos")),
                    new Lease(tag.getString("Original"), tag.getString("Applied"), tag.getLong("Until")));
        }
        return result;
    }

    @Override
    public CompoundTag save(CompoundTag data) {
        var cells = new ListTag();
        leases.forEach((pos, lease) -> {
            var tag = new CompoundTag();
            tag.putLong("QuartPos", pos.asLong());
            tag.putString("Original", lease.original());
            tag.putString("Applied", lease.applied());
            tag.putLong("Until", lease.until());
            cells.add(tag);
        });
        data.put("Cells", cells);
        return data;
    }

    private static LevelChunk chunk(ServerLevel level, BlockPos q) {
        return level.getChunkSource().getChunkNow(QuartPos.toSection(q.getX()), QuartPos.toSection(q.getZ()));
    }

    private static Holder<Biome> current(LevelChunk chunk, BlockPos q) {
        int section = chunk.getSectionIndex(QuartPos.toBlock(q.getY()));
        if (section < 0 || section >= chunk.getSectionsCount()) return null;
        return chunk.getSection(section).getNoiseBiome(q.getX() & 3, q.getY() & 3, q.getZ() & 3);
    }

    private static Holder<Biome> biome(ServerLevel level, String name) {
        ResourceLocation id = ResourceLocation.tryParse(name);
        if (id == null) return null;
        return level.registryAccess().registryOrThrow(Registries.BIOME)
                .getHolder(ResourceKey.create(Registries.BIOME, id)).orElse(null);
    }

    boolean change(ServerLevel level, BlockPos core, Player actor, String name, boolean apply) {
        var target = biome(level, name);
        if (target == null || leases.size() + 27 > 432) return false;
        BlockPos center = new BlockPos(QuartPos.fromBlock(core.getX()), QuartPos.fromBlock(core.getY()),
                QuartPos.fromBlock(core.getZ()));
        Map<BlockPos, Lease> additions = new HashMap<>();
        Map<BlockPos, Holder<Biome>> changes = new HashMap<>();
        for (BlockPos q : BlockPos.betweenClosed(center.offset(-1,-1,-1), center.offset(1,1,1))) {
            BlockPos min = new BlockPos(QuartPos.toBlock(q.getX()), QuartPos.toBlock(q.getY()), QuartPos.toBlock(q.getZ()));
            BlockPos max = min.offset(3,3,3);
            LevelChunk chunk = chunk(level, q);
            if (chunk == null || level.isOutsideBuildHeight(min) || level.isOutsideBuildHeight(max)
                    || !level.getWorldBorder().isWithinBounds(min) || !level.getWorldBorder().isWithinBounds(max)
                    || leases.containsKey(q)) return false;
            for (BlockPos pos : BlockPos.betweenClosed(min, max)) if (!level.mayInteract(actor, pos)) return false;
            Holder<Biome> old = current(chunk, q);
            if (old.unwrapKey().isEmpty()) return false;
            var pos = q.immutable();
            additions.put(pos, new Lease(old.unwrapKey().orElseThrow().location().toString(), name,
                    level.getGameTime() + 6000));
            if (!old.equals(target)) changes.put(pos, target);
        }
        if (changes.isEmpty()) return false;
        if (apply) {
            write(level, changes);
            leases.putAll(additions);
            setDirty();
        }
        return true;
    }

    void restore(ServerLevel level) {
        if (leases.isEmpty()) return;
        Map<BlockPos, Holder<Biome>> changes = new HashMap<>();
        var it = leases.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var lease = entry.getValue();
            if (lease.until() > level.getGameTime()) continue;
            var pos = entry.getKey();
            var chunk = chunk(level, pos);
            if (chunk == null) continue; // Wait for naturally loaded chunks, also after a restart.
            var now = current(chunk, pos).unwrapKey();
            if (now.isPresent() && now.get().location().toString().equals(lease.applied())
                    && !lease.original().equals(lease.applied())) {
                var old = biome(level, lease.original());
                if (old == null) continue; // A temporarily disabled datapack may supply this biome.
                changes.put(pos, old);
            }
            it.remove();
            setDirty();
        }
        write(level, changes);
    }

    private static void write(ServerLevel level, Map<BlockPos, Holder<Biome>> changes) {
        if (changes.isEmpty()) return;
        var sections = new HashSet<SectionPos>();
        for (var q : changes.keySet()) {
            sections.add(SectionPos.of(QuartPos.toSection(q.getX()), QuartPos.toSection(q.getY()),
                    QuartPos.toSection(q.getZ())));
        }
        var chunks = new HashSet<ChunkAccess>();
        var sampler = level.getChunkSource().randomState().sampler();
        for (var pos : sections) {
            var chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
            if (chunk == null) continue;
            int sectionIndex = chunk.getSectionIndexFromSectionY(pos.y());
            if (sectionIndex < 0 || sectionIndex >= chunk.getSectionsCount()) continue;
            var section = chunk.getSection(sectionIndex);
            // fillBiomesFromNoise uses a fresh palette and assigns it after all 64 callbacks.
            section.fillBiomesFromNoise((x,y,z,ignored) -> {
                var replacement = changes.get(new BlockPos(x,y,z));
                return replacement != null ? replacement : section.getNoiseBiome(x & 3, y & 3, z & 3);
            }, sampler, QuartPos.fromSection(pos.x()), QuartPos.fromSection(pos.y()), QuartPos.fromSection(pos.z()));
            chunk.setUnsaved(true);
            chunks.add(chunk);
        }
        if (!chunks.isEmpty()) level.getChunkSource().chunkMap.resendBiomesForChunks(new ArrayList<>(chunks));
    }
}
