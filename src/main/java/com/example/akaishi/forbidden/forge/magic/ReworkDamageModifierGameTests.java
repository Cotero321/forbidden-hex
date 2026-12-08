package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.magic.rework.ExactValue;
import com.example.akaishi.forbidden.magic.rework.ReworkCompiledPlan;
import com.example.akaishi.forbidden.magic.rework.ReworkControl;
import com.example.akaishi.forbidden.magic.rework.ReworkDamageTypes;
import com.example.akaishi.forbidden.magic.rework.ReworkPlanCompiler;
import com.example.akaishi.forbidden.magic.rework.ReworkPlanCompilerSelfCheck;
import com.example.akaishi.forbidden.magic.rework.ReworkRestraint;
import com.example.akaishi.forbidden.magic.rework.ReworkWandProfile;
import com.mojang.authlib.GameProfile;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.gameevent.BlockPositionSource;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gameevent.GameEventListener;
import net.minecraft.world.level.gameevent.GameEventListenerRegistry;
import net.minecraft.world.level.gameevent.PositionSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkDamageModifierGameTests {
    private static final ExactValue BREACH = ExactValue.decimal(".25");

    private ReworkDamageModifierGameTests() {}

    @GameTest(template = "brewing_empty")
    public static void breach_runs_vanilla_damage_and_keeps_resistance_and_immunity(GameTestHelper h) {
        var caster = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "breach-caster"));
        var target = armorTarget(h, 20, 4);
        try {
            target.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 0));
            var source = ReworkDamageTypes.source(h.getLevel(), caster, "hun", BREACH);
            h.assertTrue(source.is(ReworkDamageTypes.INK_TYPES.get("hun")) && source.getDirectEntity() == caster
                    && source.getEntity() == caster, "Breach changed the paid ink type or damage attribution");
            float before = target.getHealth();
            h.assertTrue(target.hurt(source, 8), "Initial native breach hit was rejected");
            near(h, before - target.getHealth(), CombatRules.getDamageAfterAbsorb(8, 15, 4) * .8f,
                    "Breach did not use native armor toughness and resistance");
            h.assertTrue(!target.hurt(source, 8), "Breach bypassed same-tick vanilla hurt invulnerability");
            h.assertTrue(target.getArmorValue() == 20, "Breach mutated the target's armor attribute");
            h.succeed();
        } finally {
            target.discard();
            caster.discard();
        }
    }

    @GameTest(template = "brewing_empty")
    public static void breach_and_weaken_share_a_single_cap_and_skip_boss_armor(GameTestHelper h) {
        var caster = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "breach-cap"));
        var target = armorTarget(h, 10, 2);
        try {
            // Actual original armor is 20 despite the base value being 10. 削's additive -4 leaves 12.
            target.getAttribute(Attributes.ARMOR).addTransientModifier(new AttributeModifier(
                    UUID.randomUUID(), "test armor multiplier", 1, AttributeModifier.Operation.MULTIPLY_TOTAL));
            h.assertTrue(target.getArmorValue() == 20, "Armor fixture multiplier failed");
            h.assertTrue(ReworkControl.weaken(target, UUID.randomUUID(), 4, 40, h.getLevel().getGameTime()),
                    "Weaken fixture failed");
            h.assertTrue(target.getArmorValue() == 12, "Weaken fixture did not leave 12 armor");
            var source = ReworkDamageTypes.source(h.getLevel(), caster, "hun", BREACH);
            float before = target.getHealth();
            h.assertTrue(target.hurt(source, 8), "Capped native breach hit was rejected");
            near(h, before - target.getHealth(), CombatRules.getDamageAfterAbsorb(8, 10, 2),
                    "Breach after a different owner's Weaken exceeded the 50% original armor cap");
            var boss = EntityType.WITHER.create(h.getLevel());
            try {
                h.assertTrue(ReworkControl.boss(boss), "Wither fixture was not recognized as a boss");
                near(h, ReworkDamageTypes.armorAfterBreach(boss, source, 20), 20,
                        "Breach unexpectedly ignored boss armor");
            } finally {
                boss.discard();
            }
            h.succeed();
        } finally {
            target.discard();
            caster.discard();
        }
    }

    @GameTest(template = "brewing_empty")
    public static void restraint_halves_seeded_scatter_and_limits_real_vibration_receivers(GameTestHelper h) {
        var caster = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "restrain-caster"));
        var plain = plan("投击", ExactValue.ZERO);
        var quiet = plan("投击敛", ExactValue.ZERO);
        var clear = plan("投击", ExactValue.ONE);
        Vec3 direction = new Vec3(0, 0, 1);
        long intent = 123456789;
        Vec3 scattered = ReworkRestraint.initialDirection(plain, intent, caster.getUUID(), direction);
        Vec3 restrained = ReworkRestraint.initialDirection(quiet, intent, caster.getUUID(), direction);
        double scatterDegrees = Math.toDegrees(Math.acos(direction.dot(scattered)));
        double quietDegrees = Math.toDegrees(Math.acos(direction.dot(restrained)));
        h.assertTrue(scatterDegrees > 0 && scatterDegrees <= 2.00001 && Math.abs(quietDegrees * 2 - scatterDegrees) < 1e-6,
                "Restraint did not halve the sampled angle: " + scatterDegrees + " / " + quietDegrees);
        h.assertTrue(scattered.equals(ReworkRestraint.initialDirection(plain, intent, caster.getUUID(), direction)),
                "Scatter is not seeded by cast identity");
        h.assertTrue(direction.equals(ReworkRestraint.initialDirection(clear, intent, caster.getUUID(), direction)),
                "Full SAN unexpectedly scattered the cast");

        BlockPos origin = h.absolutePos(new BlockPos(1, 4, 1));
        int radius = GameEvent.PROJECTILE_SHOOT.getNotificationRadius();
        AlarmListener near = new AlarmListener(origin.offset(radius / 2, 0, 0), radius, caster.getUUID());
        AlarmListener far = new AlarmListener(origin.offset(radius * 4 / 5, 0, 0), radius, caster.getUUID());
        var nearRegistry = registry(h.getLevel(), near);
        var farRegistry = registry(h.getLevel(), far);
        nearRegistry.register(near);
        farRegistry.register(far);
        try {
            ReworkRestraint.castAlarm(caster, quiet, Vec3.atCenterOf(origin));
            h.assertTrue(near.count == 1 && far.count == 0, "Quiet event missed the close listener or reached beyond 70%");
            ReworkRestraint.castAlarm(caster, plain, Vec3.atCenterOf(origin));
            h.assertTrue(near.count == 2 && far.count == 1, "Quiet scope affected a later ordinary event");
            h.succeed();
        } finally {
            nearRegistry.unregister(near);
            farRegistry.unregister(far);
            caster.discard();
        }
    }

    private static Cow armorTarget(GameTestHelper h, double armor, double toughness) {
        var target = h.spawn(EntityType.COW, 1, 2, 1);
        target.setNoAi(true);
        target.getAttribute(Attributes.ARMOR).setBaseValue(armor);
        target.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(toughness);
        return target;
    }

    private static ReworkCompiledPlan plan(String text, ExactValue sanity) {
        var wand = ReworkWandProfile.of("forbidden_hex_wand_tip_copper", "forbidden_hex_wand_handle_wood",
                "forbidden_hex_wand_core_rate_rough");
        return ReworkPlanCompiler.compile(ReworkPlanCompilerSelfCheck.request(text, wand, "san", Map.of(), 0, 0, sanity, Set.of()));
    }

    private static void near(GameTestHelper h, float actual, float expected, String reason) {
        h.assertTrue(Math.abs(actual - expected) < .002f, reason + ": " + actual + " != " + expected);
    }

    private static GameEventListenerRegistry registry(ServerLevel level, AlarmListener listener) {
        return level.getChunkAt(listener.pos).getListenerRegistry(SectionPos.blockToSectionCoord(listener.pos.getY()));
    }

    private static final class AlarmListener implements GameEventListener {
        private final BlockPos pos;
        private final int radius;
        private final UUID owner;
        private int count;

        private AlarmListener(BlockPos pos, int radius, UUID owner) {
            this.pos = pos;
            this.radius = radius;
            this.owner = owner;
        }

        public PositionSource getListenerSource() { return new BlockPositionSource(pos); }
        public int getListenerRadius() { return radius; }

        public boolean handleGameEvent(ServerLevel level, GameEvent event, GameEvent.Context context, Vec3 origin) {
            if (event != GameEvent.PROJECTILE_SHOOT || context.sourceEntity() == null
                    || !owner.equals(context.sourceEntity().getUUID())) return false;
            count++;
            return true;
        }
    }
}
