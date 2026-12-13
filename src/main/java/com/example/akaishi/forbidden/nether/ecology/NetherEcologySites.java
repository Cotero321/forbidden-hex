package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.nether.worldgen.EmberSettlement;
import com.example.akaishi.forbidden.nether.worldgen.NetherSettlementPiece;
import com.example.akaishi.forbidden.nether.worldgen.PalacePartitionPiece;
import com.example.akaishi.forbidden.nether.worldgen.T1PassagePiece;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

final class NetherEcologySites {
    private static final int SETTLEMENT_BUFFER = 64;

    private NetherEcologySites() {
    }

    static boolean isNearBuiltArea(ServerLevel level, BlockPos pos) {
        // Ember's wells and villages are clipped features, not Nether structure starts.
        if (level.dimension() == EmberGate.EMBER) return EmberSettlement.sheltered(level, pos);
        // Inspect only existing loaded structure starts. Avoid planner sampling and forced chunks.
        for (int x = (pos.getX() - SETTLEMENT_BUFFER) >> 4; x <= (pos.getX() + SETTLEMENT_BUFFER) >> 4; x++) {
            for (int z = (pos.getZ() - SETTLEMENT_BUFFER) >> 4; z <= (pos.getZ() + SETTLEMENT_BUFFER) >> 4; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (var start : chunk.getAllStarts().values()) {
                    if (!start.isValid()) continue;
                    for (var piece : start.getPieces()) {
                        if (!(piece instanceof NetherSettlementPiece || piece instanceof PalacePartitionPiece
                                || piece instanceof T1PassagePiece)) continue;
                        var box = piece.getBoundingBox();
                        int nearestX = Math.max(box.minX(), Math.min(box.maxX(), pos.getX()));
                        int nearestZ = Math.max(box.minZ(), Math.min(box.maxZ(), pos.getZ()));
                        int dx = nearestX - pos.getX(), dz = nearestZ - pos.getZ();
                        if (dx * dx + dz * dz <= SETTLEMENT_BUFFER * SETTLEMENT_BUFFER) return true;
                    }
                }
            }
        }
        return false;
    }
}
