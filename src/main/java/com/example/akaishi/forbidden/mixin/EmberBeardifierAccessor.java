package com.example.akaishi.forbidden.mixin;

import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import net.minecraft.world.level.levelgen.Beardifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Beardifier.class)
public interface EmberBeardifierAccessor {
    @Accessor("pieceIterator")
    ObjectListIterator<?> forbiddenHex$pieceIterator();

    @Accessor("junctionIterator")
    ObjectListIterator<?> forbiddenHex$junctionIterator();
}
