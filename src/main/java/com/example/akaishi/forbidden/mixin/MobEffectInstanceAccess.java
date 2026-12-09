package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.armor.ArmorTraitEffects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.objectweb.asm.Opcodes;

@Mixin(MobEffectInstance.class)
public abstract class MobEffectInstanceAccess implements ArmorTraitEffects.Budget {
    @Unique private int forbiddenHex$remaining;

    @Nullable
    @Accessor("hiddenEffect")
    public abstract MobEffectInstance forbiddenHex$hidden();

    @Accessor("duration")
    public abstract void forbiddenHex$duration(int duration);

    public int forbiddenHex$budget() { return forbiddenHex$remaining; }
    public void forbiddenHex$budget(int remaining) { forbiddenHex$remaining = Math.max(0, remaining); }

    @Inject(method = "setDetailsFrom", at = @At("RETURN"))
    private void forbiddenHex$copyBudget(MobEffectInstance source, CallbackInfo ci) {
        forbiddenHex$remaining = ((ArmorTraitEffects.Budget)source).forbiddenHex$budget();
    }

    // Exactly the two vanilla branches which replace the active duration. A cosmetic refresh
    // or a rejected weaker application cannot mint another budget.
    @Inject(method = "update", at = @At(value = "FIELD", target = "Lnet/minecraft/world/effect/MobEffectInstance;duration:I",
            opcode = Opcodes.PUTFIELD), require = 2)
    private void forbiddenHex$updatedDuration(MobEffectInstance source, CallbackInfoReturnable<Boolean> cir) {
        forbiddenHex$remaining = ((ArmorTraitEffects.Budget)source).forbiddenHex$budget();
    }

    @Inject(method = "writeDetailsTo", at = @At("RETURN"))
    private void forbiddenHex$saveBudget(CompoundTag nbt, CallbackInfo ci) {
        if (forbiddenHex$remaining > 0) nbt.putInt("ForbiddenHexPulseTicks", forbiddenHex$remaining);
    }

    @Inject(method = "loadSpecifiedEffect", at = @At("RETURN"))
    private static void forbiddenHex$loadBudget(MobEffect effect, CompoundTag nbt,
            CallbackInfoReturnable<MobEffectInstance> cir) {
        // Older saves have no original duration. Treat a missing budget as spent across reloads.
        if (cir.getReturnValue() != null) ((ArmorTraitEffects.Budget)cir.getReturnValue())
                .forbiddenHex$budget(nbt.getInt("ForbiddenHexPulseTicks"));
    }
}
