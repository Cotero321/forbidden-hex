package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.MagicDamageTypes;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

/** v3 damage keeps native armor/resistance/enchantments and adds no legacy SAN bonus.
 * Deliberately outside the legacy spell family, whose datapack tags bypass those defenses.
 */
public final class ReworkDamageTypes {
    public static final TagKey<DamageType> FAMILY=TagKey.create(Registries.DAMAGE_TYPE,new ResourceLocation("forbidden_hex","rework_spell"));
    public static final Map<String,ResourceKey<DamageType>> INK_TYPES=Map.copyOf(MagicDamageTypes.INK_TYPES.entrySet().stream()
            .collect(Collectors.toMap(Map.Entry::getKey,e->ResourceKey.create(Registries.DAMAGE_TYPE,
                    new ResourceLocation("forbidden_hex","rework_"+e.getValue().location().getPath())))));
    private static final ExactValue MAX_BREACH_RATIO = ExactValue.decimal(".25");
    private ReworkDamageTypes() {}
    public static DamageSource source(Level level,Entity caster,String ink) {
        return source(level, caster, ink, ExactValue.ZERO);
    }

    /** The paid effect still has its own ink damage type and normal native attacker attribution. */
    public static DamageSource source(Level level, Entity caster, String ink, ExactValue armorIgnoreRatio) {
        ResourceKey<DamageType> key = INK_TYPES.get(ink);
        if (key == null) throw new IllegalArgumentException("Unknown purchased ink");
        var type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key);
        float ratio = ReworkWorldAmounts.hp(armorIgnoreRatio.clamp(ExactValue.ZERO, MAX_BREACH_RATIO));
        return ratio > 0 ? new BreachSource(type, caster, ratio) : new DamageSource(type, caster, caster);
    }

    /** Used only at CombatRules' armor argument. Vanilla durability, toughness, resistance, and events stay native. */
    public static float armorAfterBreach(LivingEntity target, DamageSource source, float armor) {
        if (!(source instanceof BreachSource breach) || ReworkControl.boss(target)) return armor;
        var attribute = target.getAttribute(Attributes.ARMOR);
        if (attribute == null || attribute.getModifier(ReworkControl.WEAKEN_ID) == null)
            return armor * (1 - breach.ratio);
        float original = Mth.floor(ReworkControl.originalArmor(target));
        return Math.max(armor * (1 - breach.ratio), original * .5f);
    }

    private static final class BreachSource extends DamageSource {
        private final float ratio;

        private BreachSource(Holder<DamageType> type, Entity caster, float ratio) {
            super(type, caster, caster);
            this.ratio = ratio;
        }
    }
}
