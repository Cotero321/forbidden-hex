package com.example.akaishi.forbidden.nether.survival;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.brewing.BrewingEffectType;
import com.example.akaishi.forbidden.brewing.BrewingStatusEffects;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.SoundActions;
import net.minecraftforge.event.entity.living.LivingBreatheEvent;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.ForgeFlowingFluid;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.function.Consumer;

public final class UpperFluidContent {
    private static final net.minecraftforge.registries.DeferredRegister<FluidType> TYPES =
            net.minecraftforge.registries.DeferredRegister.create(ForgeRegistries.Keys.FLUID_TYPES, AkaishiForbiddenMod.MOD_ID);
    public static final net.minecraftforge.registries.RegistryObject<FluidType> TYPE =
            TYPES.register("sinking_water", HeavyWaterType::new);
    public static RegistrySupplier<FlowingFluid> SINKING_WATER, FLOWING;
    public static RegistrySupplier<LiquidBlock> BLOCK;
    public static RegistrySupplier<Item> BUCKET;

    private UpperFluidContent() {}

    static ResourceLocation id(String name) {
        return new ResourceLocation(AkaishiForbiddenMod.MOD_ID, name);
    }

    public static void register() {
        var registries = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID);
        TYPES.register(net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext.get().getModEventBus());
        var fluids = registries.get(Registries.FLUID);
        SINKING_WATER = fluids.register(id("sinking_water"), () -> new ForgeFlowingFluid.Source(properties()));
        FLOWING = fluids.register(id("flowing_sinking_water"), () -> new ForgeFlowingFluid.Flowing(properties()));
        BLOCK = registries.get(Registries.BLOCK).register(id("sinking_water"), HeavyWaterBlock::new);
        EmberTide.register(registries.get(Registries.BLOCK));
        BUCKET = registries.get(Registries.ITEM).register(id("sinking_water_bucket"),
                () -> new BucketItem(SINKING_WATER, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1)));
        MinecraftForge.EVENT_BUS.addListener(UpperFluidContent::breathe);
    }

    private static ForgeFlowingFluid.Properties properties() {
        return new ForgeFlowingFluid.Properties(TYPE, () -> SINKING_WATER.get(), () -> FLOWING.get())
                .bucket(() -> BUCKET.get()).block(() -> BLOCK.get()).levelDecreasePerBlock(2)
                .slopeFindDistance(3).tickRate(10).explosionResistance(100F);
    }

    public static boolean isSinkingWater(FluidState state) {
        return state.getType().isSame(SINKING_WATER.get());
    }

    private static void breathe(LivingBreatheEvent event) {
        if (!event.canBreathe() && event.getEntity() instanceof Player player && player.getEyeInFluidType() == TYPE.get()
                && !BrewingStatusEffects.has(player, BrewingEffectType.SINKING_WATER_ACCLIMATION)) {
            event.setConsumeAirAmount(event.getConsumeAirAmount() * 2);
        }
    }

    private static final class HeavyWaterType extends FluidType {
        private HeavyWaterType() {
            super(Properties.create().descriptionId("block.forbidden_hex.sinking_water").density(1500)
                    .viscosity(1800).canConvertToSource(false).canDrown(true).canSwim(true)
                    .canExtinguish(true).fallDistanceModifier(0).supportsBoating(true)
                    .sound(SoundActions.BUCKET_FILL, SoundEvents.BUCKET_FILL)
                    .sound(SoundActions.BUCKET_EMPTY, SoundEvents.BUCKET_EMPTY));
        }

        @Override
        public boolean move(FluidState state, LivingEntity entity, Vec3 input, double gravity) {
            if (entity instanceof Player player && !player.getAbilities().flying && !entity.isNoGravity()
                    && entity.getDeltaMovement().y <= 0 && entity.getEyeInFluidType() == this) {
                // Vanilla's fluid step subsequently applies vertical drag and gravity / 16.
                entity.setDeltaMovement(entity.getDeltaMovement().add(0, -gravity / 25.6, 0));
            }
            return false;
        }

        @Override
        public void initializeClient(Consumer<IClientFluidTypeExtensions> consumer) {
            consumer.accept(new com.example.akaishi.forbidden.forge.nether.SinkingWaterAppearance());
        }
    }

    private static final class HeavyWaterBlock extends LiquidBlock {
        HeavyWaterBlock() {
            super(SINKING_WATER, BlockBehaviour.Properties.copy(Blocks.WATER));
        }

        private boolean solidify(Level level, BlockPos pos, BlockState state) {
            if (level.isClientSide) return false;
            for (Direction side : Direction.values()) {
                if (level.getFluidState(pos.relative(side)).is(FluidTags.LAVA)) {
                    var result = state.getFluidState().isSource() ? Blocks.CRYING_OBSIDIAN : NetherTerrainBlocks.CINDERSTONE.get();
                    level.setBlockAndUpdate(pos, result.defaultBlockState());
                    level.levelEvent(1501, pos, 0);
                    return true;
                }
            }
            return false;
        }

        @Override
        public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
            if (!solidify(level, pos, state)) super.onPlace(state, level, pos, oldState, moving);
        }

        @Override
        public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
            if (!solidify(level, pos, state)) super.neighborChanged(state, level, pos, block, from, moving);
        }
    }
}
