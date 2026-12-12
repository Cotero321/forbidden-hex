package com.example.akaishi.forbidden.ember;

import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

public final class EmberGate {
    public static final ResourceKey<Level> EMBER = ResourceKey.create(Registries.DIMENSION, id("ember"));
    public static RegistrySupplier<Block> CORE, STONE, PORTAL, FIRE;

    private EmberGate() {}

    private static ResourceLocation id(String name) {
        return new ResourceLocation("forbidden_hex", name);
    }

    public static void register() {
        var manager = RegistrarManager.get("forbidden_hex");
        var blocks = manager.get(Registries.BLOCK);
        CORE = blocks.register(id("ember_gate_core"), Core::new);
        STONE = blocks.register(id("crimson_obsidian"), Stone::new);
        PORTAL = blocks.register(id("ember_gate"), () -> new Block(BlockBehaviour.Properties.of()
                .noCollission().noOcclusion().strength(-1, 3600000).lightLevel(s -> 12)
                .pushReaction(PushReaction.BLOCK).noLootTable()));
        FIRE = blocks.register(id("crimson_fire"), CrimsonFire::new);
        manager.get(Registries.ITEM).register(id("crimson_obsidian"), () -> new BlockItem(STONE.get(), new Item.Properties()));
    }

    static void tell(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("message.forbidden_hex.ember." + key, args), true);
    }

    private static final class Stone extends Block {
        Stone() {
            super(Properties.copy(Blocks.OBSIDIAN).pushReaction(PushReaction.BLOCK));
        }

        @Override
        public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos from, boolean moving) {
            if (!level.isClientSide && level.getBlockState(pos.above()).is(Blocks.FIRE))
                level.scheduleTick(pos, this, 1);
        }

        @Override
        public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            if (level.getBlockState(pos.above()).is(Blocks.FIRE))
                level.setBlockAndUpdate(pos.above(), FIRE.get().defaultBlockState());
        }
    }

    private static final class CrimsonFire extends Block {
        CrimsonFire() {
            super(Properties.of().noCollission().noOcclusion().instabreak().noLootTable()
                    .lightLevel(s -> 15).pushReaction(PushReaction.DESTROY));
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState adjacent,
                                      net.minecraft.world.level.LevelAccessor world, BlockPos pos, BlockPos from) {
            return side == Direction.DOWN && !adjacent.is(STONE.get()) ? Blocks.AIR.defaultBlockState() : state;
        }

        @Override
        public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
            if (!level.isClientSide) level.scheduleTick(pos, this, 10);
        }

        @Override
        public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            EmberRitual.burn(level, pos);
            level.scheduleTick(pos, this, 10);
        }
    }

    private static final class Core extends Block {
        Core() {
            super(Properties.copy(Blocks.BEDROCK).pushReaction(PushReaction.BLOCK).noLootTable().lightLevel(s -> 6));
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                     InteractionHand hand, BlockHitResult hit) {
            var held = player.getItemInHand(hand);
            if (held.isEmpty() && hand == InteractionHand.MAIN_HAND && player.getOffhandItem().is(Items.NETHER_STAR))
                return InteractionResult.PASS;
            if (!held.isEmpty() && !held.is(Items.NETHER_STAR)) return InteractionResult.PASS;
            if (player instanceof ServerPlayer sp && level instanceof ServerLevel server) {
                if (held.isEmpty()) {
                    EmberKnowledge.inspect(sp);
                    tell(sp, "missing", GateNetwork.missing(server, pos));
                } else if (!EmberKnowledge.unlocked(sp)) {
                    tell(sp, "study");
                } else if (GateNetwork.activate(server, pos, sp) && !sp.getAbilities().instabuild) {
                    held.shrink(1);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
