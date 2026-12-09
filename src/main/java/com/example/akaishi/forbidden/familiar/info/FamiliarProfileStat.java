package com.example.akaishi.forbidden.familiar.info;

import com.example.akaishi.forbidden.familiar.FamiliarBehaviorService;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.math.BigDecimal;
import java.util.function.ToDoubleFunction;

public enum FamiliarProfileStat {
    ATTACK("attack", 10000, f -> f.getAttributeValue(Attributes.ATTACK_DAMAGE)),
    ARMOR("armor", 10000, f -> f.getAttributeValue(Attributes.ARMOR)),
    SPELL_POWER("spell_power", 10000, FamiliarEntity::spellPower),
    DODGE("dodge", 10, f -> f.dodgeChance() * 100),
    ATTACK_INTERVAL("attack_interval", 100, FamiliarBehaviorService::attackPeriod),
    MAGIC_REDUCTION("magic_reduction", 10, f -> f.magicDamageReduction() * 100),
    CRITICAL("critical", 10, f -> f.criticalChance() * 100),
    KNOCKBACK("knockback", 10, f -> f.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) * 100),
    SPELL_PENETRATION("spell_penetration", 10, f -> f.spellPenetration() * 100),
    MOVEMENT("movement", 10000, f -> f.getAttributeValue(Attributes.MOVEMENT_SPEED)),
    LIFESTEAL("lifesteal", 10, f -> f.lifesteal() * 100),
    ALIGNMENT("alignment", 1, FamiliarEntity::alignment);

    private final String key;
    private final int scale;
    private final ToDoubleFunction<FamiliarEntity> value;

    FamiliarProfileStat(String key, int scale, ToDoubleFunction<FamiliarEntity> value) {
        this.key = key;
        this.scale = scale;
        this.value = value;
    }

    int encode(FamiliarEntity familiar) {
        return (int) Math.round(value.applyAsDouble(familiar) * scale);
    }

    public String key() { return key; }

    public String format(int encoded) {
        return BigDecimal.valueOf(encoded).divide(BigDecimal.valueOf(scale)).stripTrailingZeros().toPlainString();
    }
}
