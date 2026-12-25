package com.example.akaishi.forbidden.mixin;

import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Direct block-count setters for bulk-written Ember chunk sections. */
@Mixin(LevelChunkSection.class)
public interface EmberChunkSectionAccessor {
    @Accessor("nonEmptyBlockCount")
    short forbiddenHex$getNonEmptyBlockCount();

    @Accessor("nonEmptyBlockCount")
    void forbiddenHex$setNonEmptyBlockCount(short count);

    @Accessor("tickingBlockCount")
    short forbiddenHex$getTickingBlockCount();

    @Accessor("tickingBlockCount")
    void forbiddenHex$setTickingBlockCount(short count);

    @Accessor("tickingFluidCount")
    short forbiddenHex$getTickingFluidCount();

    @Accessor("tickingFluidCount")
    void forbiddenHex$setTickingFluidCount(short count);
}
