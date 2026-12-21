package com.example.akaishi.forbidden.magic.ancient;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
final class AncientTreasure {
    private static final int LIMIT = 48;
    private static final Map<ServerPlayer, Survey> ACTIVE = new IdentityHashMap<>();

    static void clearServerState() {
        ACTIVE.clear();
    }
    private AncientTreasure() { }

    private record Marker(int id, boolean chest) { }
    private record Pending(BlockPos at, BlockState before, boolean chest) { }

    private static final class Survey {
        final ServerLevel level;
        final BlockPos center;
        final int radius, width, volume;
        final long end;
        final Map<BlockPos, Marker> markers = new LinkedHashMap<>();
        final List<Pending> pending = new ArrayList<>();
        int cursor;
        long discoveryReady;
        Survey(ServerPlayer player, float power) {
            level = player.serverLevel();
            center = player.blockPosition();
            radius = (int)Math.min(40, 20 * (1 + .5 * Math.max(0, power - 1)));
            width = radius * 2 + 1;
            volume = width * width * width;
            end = level.getGameTime() + 400;
        }
    }

    static boolean room(ServerPlayer player) { return ACTIVE.containsKey(player) || ACTIVE.size() < 16; }

    static void start(ServerPlayer player, float power) {
        var next = new Survey(player, power);
        var old = ACTIVE.put(player, next);
        if (old != null) clear(player, old);
        AncientFields.burst(player, AncientSpell.TREASURE_SIGHT, player.position(), player.position(), 3, 17, AncientCastFx.Kind.WARD);
    }

    private static boolean inRange(Survey survey, BlockPos at) { return survey.center.distSqr(at) <= survey.radius * survey.radius; }
    private static boolean chest(BlockState state) { return state.getBlock() instanceof ChestBlock; }
    private static boolean ore(BlockState state) { return state.is(Tags.Blocks.ORES); }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        var survey = ACTIVE.get(player);
        if (survey == null) return;
        if (player.level() != survey.level || player.hasDisconnected() || !player.isAlive() || survey.end <= survey.level.getGameTime()) {
            ACTIVE.remove(player);
            clear(player, survey);
            return;
        }
        for (Pending pending : survey.pending) {
            if (!survey.level.hasChunkAt(pending.at())) continue;
            var state = survey.level.getBlockState(pending.at());
            if (pending.chest() ? !chest(state) || unopened(survey.level, pending.at()) : state == pending.before()) continue;
            var seen = survey.level.getDataStorage().computeIfAbsent(Seen::load, Seen::new, "forbidden_hex_ancient_treasure");
            if (!seen.claim(pending.at(), pending.chest())) continue;
            if (player.getRandom().nextFloat() < .10f) {
                var reward = new ItemStack(pending.chest() ? Items.EMERALD : Items.RAW_IRON);
                if (!player.getInventory().add(reward)) player.drop(reward, false);
                AncientFields.burst(player, AncientSpell.TREASURE_SIGHT, player.position(), player.position(), .85f, 13, AncientCastFx.Kind.HEAL);
            }
        }
        survey.pending.clear();
        int remaining = Math.min(1400, survey.volume - survey.cursor);
        var world = survey.level;
        boolean discovered = false;
        for (int i = 0; i < remaining; i++) {
            int cursor = survey.cursor++;
            int x = cursor % survey.width;
            int z = cursor / survey.width % survey.width;
            int y = cursor / survey.width / survey.width;
            BlockPos at = survey.center.offset(x - survey.radius, y - survey.radius, z - survey.radius);
            if (!inRange(survey, at) || !world.hasChunkAt(at) || world.isOutsideBuildHeight(at)) continue;
            var state = world.getBlockState(at);
            if (!ore(state) && !chest(state)) continue;
            boolean chest = chest(state);
            if (survey.markers.size() == LIMIT) {
                var furthest = survey.markers.keySet().stream().max(Comparator.comparingDouble(p -> p.distSqr(survey.center))).orElseThrow();
                if (furthest.distSqr(survey.center) <= at.distSqr(survey.center)) continue;
                stopMarker(player, survey.markers.remove(furthest), furthest);
            }
            survey.markers.put(at, new Marker(AncientFields.visualId(), chest));
            discovered = true;
        }
        // A vein may add dozens of markers in one scan; notify only the surveying player, at most once a second.
        if (discovered && world.getGameTime() >= survey.discoveryReady) {
            survey.discoveryReady = world.getGameTime() + 20;
            AncientSpellAudio.privateCue(player, "treasure_sight_located");
        }
        if (world.getGameTime() % 12 == 0) {
            var entries = survey.markers.entrySet().iterator();
            while (entries.hasNext()) {
                var entry = entries.next();
                var at = entry.getKey();
                var marker = entry.getValue();
                if (!world.hasChunkAt(at) || !(marker.chest() ? chest(world.getBlockState(at)) : ore(world.getBlockState(at)))) {
                    stopMarker(player, marker, at);
                    entries.remove();
                } else {
                    Vec3 center = Vec3.atCenterOf(at);
                    new AncientCastFx(AncientCastFx.Kind.TREASURE, center, center, marker.chest() ? .52f : .42f,
                            marker.chest() ? 0xF6CA6D : 0x83D2BD, 16, marker.id()).sendTo(player);
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void oreBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || player.isCreative() || !ore(event.getState())
                || !player.hasCorrectToolForDrops(event.getState())
                || EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SILK_TOUCH, player.getMainHandItem()) > 0) return;
        var survey = ACTIVE.get(player);
        if (survey != null && player.level() == survey.level && inRange(survey, event.getPos()) && survey.pending.size() < 16)
            survey.pending.add(new Pending(event.getPos().immutable(), event.getState(), false));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void open(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative() || player.isSpectator()) return;
        var survey = ACTIVE.get(player);
        if (survey == null || player.level() != survey.level || !inRange(survey, event.getPos()) || survey.pending.size() >= 16
                || !chest(survey.level.getBlockState(event.getPos())) || !unopened(survey.level, event.getPos())) return;
        survey.pending.add(new Pending(event.getPos().immutable(), survey.level.getBlockState(event.getPos()), true));
    }

    private static boolean unopened(ServerLevel level, BlockPos at) {
        return level.getBlockEntity(at) instanceof RandomizableContainerBlockEntity chest
                && chest.saveWithoutMetadata().contains("LootTable");
    }

    private static void clear(ServerPlayer player, Survey survey) {
        if (player.level() == survey.level) survey.markers.forEach((at, marker) -> stopMarker(player, marker, at));
    }

    private static void stopMarker(ServerPlayer player, Marker marker, BlockPos at) {
        Vec3 position = Vec3.atCenterOf(at);
        new AncientCastFx(AncientCastFx.Kind.STOP, position, position, 1, 0, 1, marker.id()).sendTo(player);
    }

    /** A broken/replaced block at the same position is never rolled twice. Fail closed at capacity. */
    private static final class Seen extends SavedData {
        private static final int CAPACITY = 262_144;
        final Set<Long> mined = new HashSet<>(), opened = new HashSet<>();
        static Seen load(CompoundTag nbt) {
            var seen = new Seen();
            for (long key : nbt.getLongArray("Mined")) if (seen.mined.size() < CAPACITY) seen.mined.add(key);
            for (long key : nbt.getLongArray("Opened")) if (seen.opened.size() < CAPACITY) seen.opened.add(key);
            return seen;
        }
        boolean claim(BlockPos pos, boolean chest) {
            var used = chest ? opened : mined;
            if (used.size() >= CAPACITY || !used.add(pos.asLong())) return false;
            setDirty();
            return true;
        }
        @Override public CompoundTag save(CompoundTag data) {
            data.putLongArray("Mined", mined.stream().mapToLong(Long::longValue).toArray());
            data.putLongArray("Opened", opened.stream().mapToLong(Long::longValue).toArray());
            return data;
        }
    }
}
