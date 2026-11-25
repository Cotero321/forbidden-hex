package com.example.akaishi.forbidden.nether.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * G07 v1 planning only. No world, chunk, structure, mutation or active-seed cache is available here.
 * Pending plans are predictions, never evidence of a generated building or a traversable passage.
 */
public final class NetherLandmarkPlanner {
    public static final String VERSION = "g07_v1";
    public static final int PALACE_REGION = 384 * 16;
    public static final int PALACE_JITTER_SLOTS = 24;
    public static final int PARTITION_SIZE = 128;
    public static final int PALACE_SIZE = 512;
    public static final int PALACE_TRANSITION = 128;
    /** Only this palace region generates a palace (user 2026-11-24: one per world). */
    public static final int SINGLE_PALACE_REGION = 0;
    /**
     * Fixed core corner (user 2026-11-25): the 16-aligned corner nearest the requested (999,999) centre; centre is (992,992).
     * Each 128-wide partition then holds exactly one 128-block lattice slot, its {@link PalacePartition#startX()} start.
     */
    public static final int SINGLE_PALACE_CORE_X = 736, SINGLE_PALACE_CORE_Z = 736;
    public static final int PASSAGE_REGION = 96 * 16;
    public static final int WORLD_LIMIT = 29_999_984;
    private static final long PALACE_X_SALT = 0x42e6355a87c1d901L;
    private static final long PALACE_Z_SALT = 0x166fa94c23d887b5L;
    private static final long ROTATION_SALT = 0x4bbd7a253c9086e1L;
    private static final long PASSAGE_ORDER_SALT = 0x682712dc957b40a3L;
    private static final long PASSAGE_X_SALT = 0x741fed689c300a25L;
    private static final long PASSAGE_Z_SALT = 0x23915ed7ba6024c9L;

    @FunctionalInterface
    public interface PlanningField { double sample(long x, long z); }
    @FunctionalInterface
    public interface RawUpperTerrain { double height(int x, int z); }

    public enum Status {
        PENDING_TERRAIN, REJECTED_WORLD_LIMIT, REJECTED_PLANNING_NOISE,
        REJECTED_RAW_HEIGHT, REJECTED_PALACE_RESERVATION,
        /** 2026-11-24 user decision: one palace per world, only in region (0,0). */
        REJECTED_SINGLE_PALACE
    }
    public enum PassageMode { DIRECT, CONNECTOR }

    /** All rectangles use half-open block coordinates. */
    public record Area(long minX, long minZ, long maxX, long maxZ) {
        public Area {
            if (maxX <= minX || maxZ <= minZ) throw new IllegalArgumentException("Empty planning area");
        }
        public boolean contains(long x, long z) {
            return x >= minX && x < maxX && z >= minZ && z < maxZ;
        }
        public boolean overlaps(Area other) {
            return minX < other.maxX && maxX > other.minX && minZ < other.maxZ && maxZ > other.minZ;
        }
        public Area expand(int amount) {
            if (amount < 0) throw new IllegalArgumentException("Negative planning margin");
            return new Area(minX - amount, minZ - amount, maxX + amount, maxZ + amount);
        }
        public boolean insideWorld() {
            return minX >= -WORLD_LIMIT && minZ >= -WORLD_LIMIT
                    && maxX <= (long) WORLD_LIMIT + 1 && maxZ <= (long) WORLD_LIMIT + 1;
        }
    }

    public record PalacePlan(int regionX, int regionZ, Area core, int quarterTurns,
                             Status status, double minRawHeight, double maxRawHeight) {
        public String id() { return VERSION + "/palace/" + regionX + "/" + regionZ; }
        public Area reservation() { return core.expand(PALACE_TRANSITION); }
        public List<PalacePartition> partitions() {
            if (status != Status.PENDING_TERRAIN) return List.of();
            List<PalacePartition> result = new ArrayList<>(16);
            for (int z = 0; z < 4; z++) for (int x = 0; x < 4; x++) {
                long px = core.minX + (long) x * PARTITION_SIZE;
                long pz = core.minZ + (long) z * PARTITION_SIZE;
                result.add(new PalacePartition(id(), x, z, quarterTurns,
                        new Area(px, pz, px + PARTITION_SIZE, pz + PARTITION_SIZE)));
            }
            return List.copyOf(result);
        }
    }

    /** World-space partition; rotation of the source template is deferred to G10. */
    public record PalacePartition(String palaceId, int gridX, int gridZ, int quarterTurns, Area area) {
        public String id() { return palaceId + "/part/" + gridX + "/" + gridZ; }
        /** The one 128-block structure-start slot inside this partition; equals the corner only when it is 128-aligned. */
        public int startX() { return (int) (area.minX + Math.floorMod(-area.minX, (long) PARTITION_SIZE)); }
        public int startZ() { return (int) (area.minZ + Math.floorMod(-area.minZ, (long) PARTITION_SIZE)); }
    }

    public record PassageCandidate(int regionX, int regionZ, int ordinal, long x, long z,
                                   PassageMode mode, int horizontalBudget, Status status,
                                   String blockingPlanId, double rawUpperHeight) {
        public String id() { return VERSION + "/t1/" + regionX + "/" + regionZ + "/" + ordinal; }
        public boolean permitsHorizontalConnection(int blocks) {
            return blocks >= 0 && blocks <= horizontalBudget;
        }
    }

    private final PlanningField palaceX;
    private final PlanningField palaceZ;
    private final PlanningField palaceRotation;
    private final PlanningField passageLayout;
    private final RawUpperTerrain rawTerrain;

    /** Fields must belong to the same frozen profile; use NetherPlanningContext for actual worlds. */
    public NetherLandmarkPlanner(PlanningField palaceX, PlanningField palaceZ, PlanningField palaceRotation,
                                PlanningField passageLayout, RawUpperTerrain rawTerrain) {
        this.palaceX = java.util.Objects.requireNonNull(palaceX);
        this.palaceZ = java.util.Objects.requireNonNull(palaceZ);
        this.palaceRotation = java.util.Objects.requireNonNull(palaceRotation);
        this.passageLayout = java.util.Objects.requireNonNull(passageLayout);
        this.rawTerrain = java.util.Objects.requireNonNull(rawTerrain);
    }

    public static int palaceRegionAt(int block) { return Math.floorDiv(block, PALACE_REGION); }
    public static int passageRegionAt(int block) { return Math.floorDiv(block, PASSAGE_REGION); }

    public PalacePlan palace(int regionX, int regionZ) {
        long originX = (long) regionX * PALACE_REGION;
        long originZ = (long) regionZ * PALACE_REGION;
        Area cellCorner = new Area(originX, originZ, originX + PALACE_SIZE, originZ + PALACE_SIZE);
        // Reject outlying cells before narrowing coordinates or invoking caller fields.
        if (!cellCorner.insideWorld()) return rejectedPalace(regionX, regionZ, cellCorner, Status.REJECTED_WORLD_LIMIT);
        // One palace per world: every other region is rejected before sampling any planning noise.
        if (regionX != SINGLE_PALACE_REGION || regionZ != SINGLE_PALACE_REGION)
            return rejectedPalace(regionX, regionZ, cellCorner, Status.REJECTED_SINGLE_PALACE);
        double nx = palaceX.sample(originX, originZ), nz = palaceZ.sample(originX, originZ);
        double nr = palaceRotation.sample(originX, originZ);
        if (!Double.isFinite(nx) || !Double.isFinite(nz) || !Double.isFinite(nr)) {
            return rejectedPalace(regionX, regionZ, cellCorner, Status.REJECTED_PLANNING_NOISE);
        }
        // Fixed position replaces the former per-region jitter (PALACE_X/Z_SALT kept for history only).
        long x = originX + SINGLE_PALACE_CORE_X;
        long z = originZ + SINGLE_PALACE_CORE_Z;
        Area core = new Area(x, z, x + PALACE_SIZE, z + PALACE_SIZE);
        if (!core.expand(PALACE_TRANSITION).insideWorld()) return rejectedPalace(regionX, regionZ, core, Status.REJECTED_WORLD_LIMIT);
        int rotation = pick(nr, regionX, regionZ, ROTATION_SALT, 4);
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        // Original height channel only. A five-point envelope is not a supported floor survey.
        for (int[] offset : new int[][]{{0, 0}, {511, 0}, {0, 511}, {511, 511}, {256, 256}}) {
            double height = rawTerrain.height((int) x + offset[0], (int) z + offset[1]);
            if (!validRawHeight(height)) return new PalacePlan(regionX, regionZ, core, rotation, Status.REJECTED_RAW_HEIGHT, 0, 0);
            min = Math.min(min, height); max = Math.max(max, height);
        }
        return new PalacePlan(regionX, regionZ, core, rotation, Status.PENDING_TERRAIN, min, max);
    }

    /** Up to nine bounded palace cells, with no recursive acceptance or first-generated-wins rule. */
    public List<PalacePlan> nearbyPalaces(int blockX, int blockZ) {
        int rx = palaceRegionAt(blockX), rz = palaceRegionAt(blockZ);
        List<PalacePlan> result = new ArrayList<>(9);
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) result.add(palace(rx + dx, rz + dz));
        return List.copyOf(result);
    }

    /** Recognizes only exact 128-block start slots; no structure has been generated by this query. */
    public Optional<PalacePartition> partitionAt(int blockX, int blockZ) {
        if (Math.floorMod(blockX, PARTITION_SIZE) != 0 || Math.floorMod(blockZ, PARTITION_SIZE) != 0) return Optional.empty();
        for (PalacePlan plan : nearbyPalaces(blockX, blockZ)) for (PalacePartition part : plan.partitions()) {
            if (part.startX() == blockX && part.startZ() == blockZ) return Optional.of(part);
        }
        return Optional.empty();
    }

    /** Sixteen distinct stratified candidates; none is selected or reported as reachable in G07. */
    public List<PassageCandidate> passages(int regionX, int regionZ) {
        long originX = (long) regionX * PASSAGE_REGION, originZ = (long) regionZ * PASSAGE_REGION;
        Area cell = new Area(originX, originZ, originX + PASSAGE_REGION, originZ + PASSAGE_REGION);
        // Invalid cells are explicit rejections and do not sample or load any remote world state.
        if (!cell.insideWorld()) return rejectedPassages(regionX, regionZ, originX, originZ, Status.REJECTED_WORLD_LIMIT);
        double field = passageLayout.sample(originX, originZ);
        if (!Double.isFinite(field)) return rejectedPassages(regionX, regionZ, originX, originZ, Status.REJECTED_PLANNING_NOISE);
        List<PalacePlan> reservations = nearbyPalaces((int) originX + PASSAGE_REGION / 2, (int) originZ + PASSAGE_REGION / 2);
        int[] slots = new int[16];
        for (int i = 0; i < slots.length; i++) slots[i] = i;
        for (int i = 15; i > 0; i--) {
            int j = pick(field, regionX, regionZ, PASSAGE_ORDER_SALT + i, i + 1);
            int swap = slots[i]; slots[i] = slots[j]; slots[j] = swap;
        }
        List<PassageCandidate> result = new ArrayList<>(16);
        for (int i = 0; i < 16; i++) {
            int slot = slots[i];
            long x = originX + (slot % 4) * 384L + 8 + 16L * pick(field, regionX, regionZ, PASSAGE_X_SALT + slot, 24);
            long z = originZ + (slot / 4) * 384L + 8 + 16L * pick(field, regionX, regionZ, PASSAGE_Z_SALT + slot, 24);
            PassageMode mode = i < 8 ? PassageMode.DIRECT : PassageMode.CONNECTOR;
            int budget = i < 8 ? 0 : 32;
            // Conservative envelope includes the later maximum connector; actual shaft geometry is G08/G09.
            Area envelope = new Area(x - 8 - budget, z - 8 - budget, x + 9 + budget, z + 9 + budget);
            Status status = envelope.insideWorld() ? Status.PENDING_TERRAIN : Status.REJECTED_WORLD_LIMIT;
            String blocker = "";
            if (status == Status.PENDING_TERRAIN) for (PalacePlan plan : reservations) {
                if (plan.status == Status.PENDING_TERRAIN && envelope.overlaps(plan.reservation())) {
                    status = Status.REJECTED_PALACE_RESERVATION; blocker = plan.id(); break;
                }
            }
            double height = rawTerrain.height((int) x, (int) z);
            if (!validRawHeight(height)) {
                if (status == Status.PENDING_TERRAIN) status = Status.REJECTED_RAW_HEIGHT;
                height = 0;
            }
            result.add(new PassageCandidate(regionX, regionZ, i, x, z, mode, budget, status, blocker, height));
        }
        return List.copyOf(result);
    }

    PassageCandidate passageAtChunk(int chunkX, int chunkZ) {
        long x = chunkX * 16L + 8, z = chunkZ * 16L + 8;
        var envelope = new Area(x - 40, z - 40, x + 41, z + 41);
        Status status = Status.PENDING_TERRAIN;
        String blocker = "";
        double height = 0;
        if (!envelope.insideWorld()) status = Status.REJECTED_WORLD_LIMIT;
        else {
            height = rawTerrain.height((int) x, (int) z);
            if (!validRawHeight(height)) { status = Status.REJECTED_RAW_HEIGHT; height = 0; }
            else for (var palace : nearbyPalaces((int) x, (int) z)) {
                if (palace.status() == Status.PENDING_TERRAIN && envelope.overlaps(palace.reservation())) {
                    status = Status.REJECTED_PALACE_RESERVATION;
                    blocker = palace.id();
                    break;
                }
            }
        }
        return new PassageCandidate(chunkX, chunkZ, 0, x, z, PassageMode.CONNECTOR, 32, status, blocker, height);
    }

    private static PalacePlan rejectedPalace(int rx, int rz, Area core, Status reason) {
        return new PalacePlan(rx, rz, core, 0, reason, 0, 0);
    }

    private static List<PassageCandidate> rejectedPassages(int rx, int rz, long x, long z, Status reason) {
        List<PassageCandidate> result = new ArrayList<>(16);
        for (int i = 0; i < 16; i++) result.add(new PassageCandidate(rx, rz, i,
                x + (i % 4) * 384L + 8, z + (i / 4) * 384L + 8,
                i < 8 ? PassageMode.DIRECT : PassageMode.CONNECTOR, i < 8 ? 0 : 32, reason, "", 0));
        return List.copyOf(result);
    }

    private static boolean validRawHeight(double height) {
        return Double.isFinite(height) && height >= 135 && height <= 184;
    }

    /** Hash finite noise bits, then floorMod: bounded even for finite values outside [-1,1].
     * This specifies deterministic choices, not a claim that NormalNoise is uniformly distributed. */
    private static int pick(double noise, int rx, int rz, long salt, int bound) {
        long value = Double.doubleToLongBits(noise) ^ salt ^ mix(rx) ^ Long.rotateLeft(mix(rz), 29);
        return (int) Math.floorMod(mix(value), (long) bound);
    }

    private static long mix(long value) {
        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        return value ^ (value >>> 31);
    }
}
