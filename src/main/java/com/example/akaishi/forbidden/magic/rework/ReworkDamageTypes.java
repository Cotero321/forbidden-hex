package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.MagicDamageTypes;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** v3 damage keeps native armor/resistance/enchantments and adds no legacy SAN bonus.
 * Deliberately outside the legacy spell family, whose datapack tags bypass those defenses.
 */
public final class ReworkDamageTypes {
    public static final TagKey<DamageType> FAMILY=TagKey.create(Registries.DAMAGE_TYPE,new ResourceLocation("forbidden_hex","rework_spell"));
    public static final Map<String,ResourceKey<DamageType>> INK_TYPES=Map.copyOf(MagicDamageTypes.INK_TYPES.entrySet().stream()
            .collect(Collectors.toMap(Map.Entry::getKey,e->ResourceKey.create(Registries.DAMAGE_TYPE,
                    new ResourceLocation("forbidden_hex","rework_"+e.getValue().location().getPath())))));
    private ReworkDamageTypes() {}
    public static DamageSource source(Level level,Entity caster,String ink) {
        ResourceKey<DamageType> key=INK_TYPES.get(ink);
        if (key==null) throw new IllegalArgumentException("Unknown purchased ink");
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key),caster,caster);
    }
}
