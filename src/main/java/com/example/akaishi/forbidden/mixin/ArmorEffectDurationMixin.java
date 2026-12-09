package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.armor.ArmorTraitEffects;
import java.util.ArrayList;
import java.util.Optional;
import java.util.stream.Collectors;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LivingEntity.class)
public abstract class ArmorEffectDurationMixin {
    // Vanilla and Forge have approved the effect here. Vanilla still owns stacking and replacement.
    @ModifyVariable(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
            at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/LivingEntity;activeEffects:Ljava/util/Map;",
                    opcode = Opcodes.GETFIELD, ordinal = 0),
            argsOnly = true, ordinal = 0)
    private MobEffectInstance forbiddenHex$shortenHarmfulEffect(MobEffectInstance incoming) {
        LivingEntity target = (LivingEntity) (Object) this;
        if (!(target.level() instanceof ServerLevel) || incoming.getDuration() <= 1
                || incoming.getEffect().isInstantenous()
                || incoming.getEffect().getCategory() != MobEffectCategory.HARMFUL) return incoming;

        int original = incoming.getDuration();
        int duration = ArmorTraitEffects.shortened(target, incoming);
        if (!ArmorTraitEffects.eligible(incoming.getEffect()) && duration == original) return incoming;
        MobEffectInstance copy = forbiddenHex$copyEffect(incoming, duration);
        if (ArmorTraitEffects.eligible(incoming.getEffect())) {
            ((ArmorTraitEffects.Budget)copy).forbiddenHex$budget(ArmorTraitEffects.limit(original) - (original - duration));
        }
        return copy;
    }

    private static MobEffectInstance forbiddenHex$copyEffect(MobEffectInstance incoming, int duration) {
        ArmorTraitEffects.Budget budget = (ArmorTraitEffects.Budget)incoming;
        MobEffectInstance hidden = budget.forbiddenHex$hidden();
        MobEffectInstance hiddenCopy = hidden == null ? null : forbiddenHex$copyEffect(hidden, hidden.getDuration());
        Optional<MobEffectInstance.FactorData> factors = incoming.getFactorData().flatMap(data ->
                MobEffectInstance.FactorData.CODEC.encodeStart(NbtOps.INSTANCE, data)
                        .flatMap(tag -> MobEffectInstance.FactorData.CODEC.parse(NbtOps.INSTANCE, tag))
                        .result().or(() -> incoming.getEffect().createFactorData()));
        // The vanilla copy constructor resets factor data and drops the hidden effect chain.
        MobEffectInstance copy = new MobEffectInstance(incoming.getEffect(), duration, incoming.getAmplifier(),
                incoming.isAmbient(), incoming.isVisible(), incoming.showIcon(), hiddenCopy, factors);
        copy.setCurativeItems(incoming.getCurativeItems().stream().map(ItemStack::copy)
                .collect(Collectors.toCollection(ArrayList::new)));
        ((ArmorTraitEffects.Budget)copy).forbiddenHex$budget(budget.forbiddenHex$budget());
        return copy;
    }
}
