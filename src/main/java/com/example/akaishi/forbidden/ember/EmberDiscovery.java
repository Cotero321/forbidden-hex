package com.example.akaishi.forbidden.ember;

import com.example.akaishi.forbidden.nether.worldgen.EmberSettlement;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class EmberDiscovery extends SavedData {
    private final Set<BlockPos> ruins = new HashSet<>();

    private static EmberDiscovery data(ServerLevel nether) {
        return nether.getDataStorage().computeIfAbsent(tag -> {
            var index = new EmberDiscovery();
            for (long packed : tag.getLongArray("Sites")) index.ruins.add(BlockPos.of(packed));
            return index;
        }, EmberDiscovery::new, "forbidden_hex_ember_sites");
    }

    @Override public CompoundTag save(CompoundTag tag) {
        tag.putLongArray("Sites", ruins.stream().mapToLong(BlockPos::asLong).toArray());
        return tag;
    }

    @SubscribeEvent
    public static void loaded(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension()!=Level.NETHER
                || !(event.getChunk() instanceof LevelChunk chunk)) return;
        var c = chunk.getPos();
        var core = EmberGate.CORE.get();
        // The section palette filters ordinary chunks and also discovers gates generated before the spacing change.
        for (int bottom = 128; bottom <= 241; bottom += 16) {
            int section = chunk.getSectionIndex(bottom);
            if (section >= chunk.getSectionsCount()) break;
            if (section < 0 || !chunk.getSection(section).maybeHas(state -> state.is(core))) continue;
            for (int x = 5; x <= 10; x++) for (int z = 4; z <= 7; z++) {
                for (int y = bottom; y <= Math.min(bottom + 15, 241); y++) {
                    BlockPos p = c.getBlockAt(x, y, z);
                    if (!chunk.getBlockState(p).is(core)) continue;
                    var sites = data(level);
                    if (sites.ruins.add(p)) sites.setDirty();
                    return;
                }
            }
        }
    }

    private static void directions(ServerPlayer player, BlockPos from) {
        BlockPos target = null;
        double best = 1024*1024;
        for (BlockPos p : data(player.serverLevel()).ruins) {
            double d = p.atY(from.getY()).distSqr(from);
            if (d<=best) { best=d; target=p; }
        }
        if (target==null) { EmberGate.tell(player,"no_trace"); return; }
        int dx=target.getX()-from.getX(), dz=target.getZ()-from.getZ();
        int sector=Math.floorMod((int)Math.round(Math.atan2(dz,dx)*4/Math.PI),8);
        var heading=Component.translatable("message.forbidden_hex.ember.heading."+sector);
        EmberGate.tell(player,"trace",heading,Math.max(1,Mth.ceil(Math.sqrt(best)/16)));
    }

    @SubscribeEvent
    public static void investigate(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || event.getHand()!=InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()) return;
        var level=player.serverLevel();
        var p=event.getPos();
        var state=level.getBlockState(p);
        if (level.dimension()==Level.NETHER && p.getY()<128 && state.is(Blocks.CHISELED_POLISHED_BLACKSTONE)
                && level.getBlockState(p.below()).is(com.example.akaishi.forbidden.nether.vegetation.NetherVegetation.STRIPPED_DUSKROOT_LOG.get())) {
            directions(player,p);
            return;
        }
        if (level.dimension()!=EmberGate.EMBER) return;
        boolean tower=p.getY()==-201 && state.is(Blocks.BELL);
        boolean archive=p.getY()==-213 && state.is(Blocks.LECTERN);
        if (!tower && !archive) return;
        BlockPos site=EmberSettlement.deepSite(level,Math.floorDiv(p.getX(),576),Math.floorDiv(p.getZ(),576));
        if (site==null || !p.equals(site.offset(tower ? 44 : -44,0,tower ? -18 : -21).atY(p.getY()))) return;
        if (tower) {
            var result=state.use(level,player,event.getHand(),event.getHitVec());
            if (!result.consumesAction()) return;
            event.setCancellationResult(result);
            event.setCanceled(true);
        } else {
            player.sendSystemMessage(Component.translatable("message.forbidden_hex.ember.last_page"));
        }
        var root=player.getPersistentData();
        if (!root.contains(Player.PERSISTED_NBT_TAG,CompoundTag.TAG_COMPOUND))
            root.put(Player.PERSISTED_NBT_TAG,new CompoundTag());
        var journal=root.getCompound(Player.PERSISTED_NBT_TAG);
        String key="forbidden_hex:ember_city_"+site.asLong();
        int previous=journal.getInt(key);
        int progress=previous | (tower ? 1 : 2);
        journal.putInt(key,progress);
        if (progress==3) {
            if (previous!=3) player.sendSystemMessage(Component.translatable("message.forbidden_hex.ember.last_bell"));
            com.example.akaishi.forbidden.forge.CodexReadingProgress.mark(player, "ember_harbor_bell");
            EmberGate.tell(player,"well",site.getX(),site.getZ()-32);
        } else EmberGate.tell(player,tower ? "find_archive" : "find_bell");
    }
}
