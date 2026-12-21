package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.equipment.EquipmentBalance;
import com.google.gson.JsonObject;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;

/** Server-owned conditions. Numeric accessors return table units (percent or percentage points). */
public final class ArmorTraitRuntime {
    private static final Map<LivingEntity, ArmorTraitState> STATES = new WeakHashMap<>();

    /** 停服后统一清理护甲特质状态、血量校正队列与加权计算缓存（保留稳定 UUID 表）。 */
    public static void clearAllServerState() {
        STATES.clear();
        ArmorAttributeEvents.clearServerState();
        WeightedArmorPiece.clearCache();
    }
    private static final java.util.UUID MOVEMENT = java.util.UUID.fromString("53f6ca81-e1d4-4776-99ff-83f48b4c381e");
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final String[] RECOVERY_TRAITS = {"复苏", "生体缓冲", "藤脉导流"};

    private ArmorTraitRuntime() {}

    static ArmorTraitState state(LivingEntity wearer) {
        return STATES.computeIfAbsent(wearer, ArmorTraitState::new);
    }

    static double strength(LivingEntity wearer, String name) {
        return ArmorTraitSources.strength(wearer, name);
    }

    static double cap(String pool) {
        return EquipmentBalance.table("sharedPools").getAsJsonObject(pool).get("cap").getAsDouble();
    }

    static JsonObject definition(String name) {
        return EquipmentBalance.table("armorTraits").getAsJsonObject(name);
    }

    static double amount(String name, double e) {
        if (e <= 0) return 0;
        JsonObject trait = definition(name);
        double cap = trait.get("cap").getAsDouble();
        double benefit = EquipmentBalance.boost(Math.min(cap, trait.get("per_e").getAsDouble() * e));
        return name.equals("调和") ? Math.min(cap, benefit) : benefit;
    }

    static double amount(LivingEntity wearer, String name) { return amount(name, strength(wearer, name)); }

    static double secondary(String name, double e) {
        if (e <= 0) return 0;
        JsonObject trait = definition(name).getAsJsonObject("secondary");
        return Math.min(cap(trait.get("pool").getAsString()), EquipmentBalance.boost(trait.get("per_e").getAsDouble() * e));
    }

    static int duration(String name) { return definition(name).get("duration_ticks").getAsInt(); }
    static int cooldown(String name) { return definition(name).get("cooldown_ticks").getAsInt(); }

    static double held(LivingEntity wearer, ArmorTraitState s, String name) {
        var grant = s.grants.get(name);
        return grant == null || grant.until() <= s.tick ? 0 : Math.min(grant.strength(), strength(wearer, name));
    }

    static boolean grant(LivingEntity wearer, ArmorTraitState s, String name, long until, boolean startCooldown) {
        double e = strength(wearer, name);
        if (e <= 0 || !s.ready(name) || s.grants.containsKey(name)) return false;
        s.grants.put(name, new ArmorTraitState.Grant(e, until));
        if (startCooldown) s.cool(wearer, name, cooldown(name));
        return true;
    }

    static void cancel(LivingEntity wearer, ArmorTraitState s, String name) {
        if (s.grants.remove(name) != null && (name.equals("影息") || name.equals("踏风缓冲"))) {
            s.cool(wearer, name, cooldown(name));
        }
    }

    public static void clear(LivingEntity wearer) {
        ArmorTraitState s = STATES.remove(wearer);
        if (s != null) {
            cancel(wearer, s, "影息");
            cancel(wearer, s, "踏风缓冲");
        }
        ArmorTraitCombat.clearToughness(wearer);
        applyMovement(wearer, 0);
    }

    public static void cloneCooldowns(LivingEntity from, LivingEntity to) {
        clear(from);
        if (from.getPersistentData().contains(ArmorTraitState.COOLDOWNS)) {
            to.getPersistentData().put(ArmorTraitState.COOLDOWNS, from.getPersistentData().getCompound(ArmorTraitState.COOLDOWNS).copy());
        }
    }

    static boolean hasArmor(LivingEntity wearer) {
        for (ItemStack stack : wearer.getArmorSlots()) if (stack.getItem() instanceof ForgedArmorItem) return true;
        return false;
    }

    static void equipmentChanged(LivingEntity wearer, double baseMovementPct) {
        ArmorTraitState s = STATES.get(wearer);
        if (s == null) {
            if (!hasArmor(wearer)) return;
            s = state(wearer);
        }
        trackRecovery(wearer, s);
        prune(wearer, s);
        if (strength(wearer, "凝霜步") == 0) s.ice = 0;
        if (strength(wearer, "影息") == 0) s.sneak = 0;
        if (strength(wearer, "卸力") == 0) s.brace = 0;
        if (strength(wearer, "踏风缓冲") == 0) s.sprint = 0;
        if (strength(wearer, "定序") == 0) s.still = 0;
        if (strength(wearer, "藤脉导流") == 0) s.vine = 0;
        if (strength(wearer, "排异脉冲") == 0) { s.pulse = 0; s.pulseFraction = 0; }
        trackWorn(wearer, s);
        ArmorTraitCombat.updateToughness(wearer, s);
        updateMovement(wearer, baseMovementPct);
    }

    private static void prune(LivingEntity wearer, ArmorTraitState s) {
        for (Iterator<Map.Entry<String, ArmorTraitState.Grant>> it = s.grants.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            String name = entry.getKey();
            if (entry.getValue().until() <= s.tick || strength(wearer, name) <= 0) {
                it.remove();
                if (name.equals("影息") || name.equals("踏风缓冲")) s.cool(wearer, name, cooldown(name));
            }
        }
        for (String name : new String[]{"蓄势", "续咏"}) {
            if (strength(wearer, name) > 0) {
                s.equippedSince.putIfAbsent(name, s.tick);
            } else {
                s.equippedSince.remove(name);
                if (name.equals("续咏")) s.casts.clear();
            }
        }
    }

    private static void trackRecovery(LivingEntity wearer, ArmorTraitState s) {
        for (String name : RECOVERY_TRAITS) {
            if (strength(wearer, name) > 0) {
                s.recoveryDue.putIfAbsent(name, s.tick + 200);
            } else {
                s.recoveryDue.remove(name);
            }
        }
    }

    public static void tick(LivingEntity wearer) {
        if (!wearer.isAlive() || wearer.level().isClientSide) return;
        boolean equipped = hasArmor(wearer);
        if (!equipped && !STATES.containsKey(wearer) && !wearer.getPersistentData().contains(ArmorTraitState.COOLDOWNS)) return;
        ArmorTraitState s = state(wearer);
        if (s.lastTick == wearer.tickCount) return;
        s.lastTick = wearer.tickCount;
        if (equipped) trackRecovery(wearer, s);
        s.advance(wearer);
        if (!equipped) {
            // A removed set cannot accumulate progress. Keep advancing any online cooldowns.
            if (s.cooldowns.isEmpty() && s.healing.isEmpty()) clear(wearer);
            else equipmentChanged(wearer, 0);
            return;
        }
        prune(wearer, s);
        boolean moved = wearer.position().distanceToSqr(s.previous) > 1.0E-8;
        s.previous = wearer.position();
        boolean ground = grounded(wearer);
        boolean standing = ground && !moved;
        s.still = progress(s.still, standing && strength(wearer, "定序") > 0, 40);
        s.brace = progress(s.brace, standing && strength(wearer, "卸力") > 0, 20);
        s.vine = progress(s.vine, standing && strength(wearer, "藤脉导流") > 0, 40);

        boolean icy = onIce(wearer);
        if (!icy && s.ice >= 40) grant(wearer, s, "凝霜步", s.tick + duration("凝霜步"), false);
        if (icy) s.grants.remove("凝霜步");
        s.ice = progress(s.ice, icy && moved && strength(wearer, "凝霜步") > 0, 40);

        s.sprint = progress(s.sprint, ground && moved && wearer.isSprinting() && !s.grants.containsKey("踏风缓冲")
                && s.ready("踏风缓冲") && strength(wearer, "踏风缓冲") > 0, 40);
        if (s.sprint == 40) grant(wearer, s, "踏风缓冲", s.tick + duration("踏风缓冲"), false);

        boolean crouched = standing && wearer.isShiftKeyDown();
        s.sneak = progress(s.sneak, crouched && s.ready("影息") && strength(wearer, "影息") > 0, 40);
        if (s.sneak == 40) grant(wearer, s, "影息", Long.MAX_VALUE, false);
        var breath = s.grants.get("影息");
        if (!crouched && breath != null && breath.until() == Long.MAX_VALUE) {
            s.grants.put("影息", new ArmorTraitState.Grant(breath.strength(), s.tick + duration("影息")));
        }
        trackWorn(wearer, s);
        if (s.tick >= s.nextRepair) repair(wearer, s);
        if (s.tick - s.lastCombat >= 200 && !s.recoveryDue.isEmpty()) ArmorTraitCombat.recover(wearer, s);
        ArmorTraitCombat.updateToughness(wearer, s);
        ArmorTraitEffects.pulse(wearer, s);
        updateMovement(wearer, ArmorTraitSources.equipmentMovementPct(wearer));
    }

    private static void updateMovement(LivingEntity wearer, double baseMovementPct) {
        double available = Math.max(0, cap("equipment_movement_pct") - baseMovementPct);
        applyMovement(wearer, Math.min(available, movementPct(wearer)) / 100);
    }

    private static void applyMovement(LivingEntity wearer, double amount) {
        var attribute = wearer.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        if (attribute == null) return;
        var old = attribute.getModifier(MOVEMENT);
        if (old != null && Math.abs(old.getAmount() - amount) < 1E-12) return;
        if (old != null) attribute.removeModifier(MOVEMENT);
        if (amount != 0) attribute.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                MOVEMENT, "forbidden hex conditional ground speed", amount,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_BASE));
    }

    private static int progress(int current, boolean eligible, int threshold) {
        return eligible ? Math.min(current + 1, threshold) : 0;
    }

    private static boolean grounded(LivingEntity wearer) {
        return wearer.onGround() && !wearer.isPassenger() && !wearer.isInWaterOrBubble() && !wearer.isFallFlying()
                && !(wearer instanceof net.minecraft.world.entity.player.Player p && p.getAbilities().flying);
    }

    private static boolean onIce(LivingEntity wearer) {
        if (!grounded(wearer)) return false;
        var surface = wearer.level().getBlockState(wearer.getOnPos());
        return surface.is(BlockTags.ICE) || surface.is(BlockTags.SNOW)
                || wearer.level().getBlockState(wearer.blockPosition()).is(BlockTags.SNOW);
    }

    public static double movementPct(LivingEntity wearer) {
        if (!grounded(wearer)) return 0;
        double movement = amount(wearer, "轻盈") + amount(wearer, "踏风缓冲");
        if (wearer.isShiftKeyDown()) movement += amount(wearer, "潜行") + amount(wearer, "影息");
        if (onIce(wearer)) movement += amount(wearer, "霜行") + amount(wearer, "凝霜步");
        else if (STATES.containsKey(wearer)) movement += .5 * amount("凝霜步", held(wearer, state(wearer), "凝霜步"));
        return Math.min(cap("equipment_movement_pct"), movement);
    }

    public static double naturalRegenPct(LivingEntity wearer) {
        var s = STATES.get(wearer);
        if (s == null) return 0;
        double value = secondary("余流", held(wearer, s, "余流"));
        if (s.vine >= 40) value += amount(wearer, "藤脉导流");
        return Math.min(cap("natural_mana_regen_pct"), value);
    }

    public static void attacked(LivingEntity wearer) {
        if (!wearer.level().isClientSide && (STATES.containsKey(wearer) || hasArmor(wearer))) {
            interrupt(wearer, state(wearer));
        }
    }

    static void interrupt(LivingEntity wearer, ArmorTraitState s) {
        s.lastCombat = s.tick;
        s.nextRepair = s.tick + 200;
        s.still = s.vine = s.sneak = 0;
        cancel(wearer, s, "影息");
    }

    /** One cast instance; retain this object through payment and use its power for every hit. */
    public static final class Cast {
        private final ArmorTraitState owner;
        private final boolean offensive;
        private final double power, speedWithoutStanding, standingSpeed;
        private final ArmorTraitState.Grant breathGrant, flowGrant;
        private boolean committed;
        private double paidBreath;

        private Cast(LivingEntity wearer, ArmorTraitState s, boolean offensive) {
            this.owner = s;
            this.offensive = offensive;
            breathGrant = s.grants.get("影息");
            flowGrant = s.grants.get("顺流缝合");
            double boost = 0;
            if (offensive && s.ready("续咏")) {
                boolean rested = s.tick - s.lastOffensive >= 160;
                if (rested && seasoned(s, "蓄势", 160)) boost += amount(wearer, "蓄势");
                if ((rested || s.casts.size() >= 3) && seasoned(s, "续咏", 160)) boost += amount(wearer, "续咏");
            }
            power = Math.min(cap("prepared_spell_power_pp"), boost);
            double castSpeed = secondary("顺流缝合", held(wearer, s, "顺流缝合"));
            standingSpeed = standing(wearer) ? secondary("定序", strength(wearer, "定序")) : 0;
            if (wearer.hasEffect(MobEffects.BLINDNESS) || wearer.hasEffect(MobEffects.DARKNESS)) {
                castSpeed += secondary("灵视适应", strength(wearer, "灵视适应"));
            }
            speedWithoutStanding = castSpeed;
        }

        public double powerPp() { return power; }
        public double speedPp() { return speedWithoutStanding + standingSpeed; }
        public double speedWithoutStandingPp() { return speedWithoutStanding; }

        private boolean standing(LivingEntity wearer) {
            return owner.still >= 40 && grounded(wearer)
                    && wearer.position().distanceToSqr(owner.previous) <= 1.0E-8;
        }

        public boolean retainsStandingSpeed(LivingEntity wearer) {
            return standingSpeed > 0 && STATES.get(wearer) == owner && standing(wearer)
                    && strength(wearer, "定序") > 0;
        }
        public double costPct(LivingEntity wearer, boolean lowMana, boolean firstPackage) {
            if (firstPackage) {
                paidBreath = breathGrant != null && breathGrant == owner.grants.get("影息")
                        ? secondary("影息", held(wearer, owner, "影息")) : 0;
            }
            return paidBreath + (lowMana ? secondary("节流", strength(wearer, "节流")) : 0);
        }
    }

    static boolean seasoned(ArmorTraitState s, String name, int ticks) {
        Long since = s.equippedSince.get(name);
        return since != null && s.tick - since >= ticks;
    }

    public static Cast beginCast(LivingEntity wearer, boolean offensive) {
        return new Cast(wearer, state(wearer), offensive);
    }

    public static void commitCast(LivingEntity wearer, Cast cast, boolean paidMana) {
        if (wearer.level().isClientSide || cast == null || cast.committed || cast.owner != STATES.get(wearer)) return;
        cast.committed = true;
        var s = cast.owner;
        if (cast.breathGrant != null && cast.breathGrant == s.grants.get("影息")) cancel(wearer, s, "影息");
        if (cast.flowGrant != null && cast.flowGrant == s.grants.get("顺流缝合")) s.grants.remove("顺流缝合");
        else if (paidMana && cast.flowGrant == null) grant(wearer, s, "顺流缝合", s.tick + duration("顺流缝合"), true);
        if (paidMana) {
            grant(wearer, s, "余流", s.tick + duration("余流"), true);
            grant(wearer, s, "折光护幕", s.tick + duration("折光护幕"), true);
        }
        if (cast.offensive) {
            s.lastOffensive = s.tick;
            s.lastCombat = s.tick;
            s.nextRepair = s.tick + 200;
            s.vine = 0;
            if (cast.power > 0) {
                s.cool(wearer, "续咏", cooldown("续咏"));
                s.casts.clear();
            } else if (paidMana && strength(wearer, "续咏") > 0) {
                if (s.casts.size() == 3) s.casts.remove();
                s.casts.add(s.tick);
            }
        }
    }

    private static void trackWorn(LivingEntity wearer, ArmorTraitState s) {
        if (strength(wearer, "应力回织") <= 0) { s.worn.clear(); return; }
        for (var slot : ARMOR) {
            ItemStack stack = wearer.getItemBySlot(slot);
            var old = s.worn.get(slot);
            if (!(stack.getItem() instanceof ForgedArmorItem armor) || armor.part().slot() != slot) s.worn.remove(slot);
            else if (old == null || old.stack != stack) s.worn.put(slot, new ArmorTraitState.Worn(stack, s.tick));
        }
    }

    public static int filterArmorWear(LivingEntity wearer, ItemStack stack, int points) {
        if (points <= 0 || !(stack.getItem() instanceof ArmorItem armor) || wearer.getItemBySlot(armor.getEquipmentSlot()) != stack) return points;
        double chance = Math.min(cap("armor_maintenance_pct"), amount(wearer, "韧铸")) / 100;
        if (chance <= 0) return points;
        int remaining = points;
        for (int i = 0; i < points; i++) if (wearer.getRandom().nextDouble() < chance) remaining--;
        return remaining;
    }

    public static void recordArmorWear(LivingEntity wearer, ItemStack stack, int actualLoss) {
        if (actualLoss <= 0 || !(stack.getItem() instanceof ForgedArmorItem armor)) return;
        var s = STATES.get(wearer);
        if (s == null || wearer.getItemBySlot(armor.part().slot()) != stack) return;
        var worn = s.worn.get(armor.part().slot());
        if (worn == null || worn.stack != stack || s.tick - worn.since < 400) return;
        double limit = cap("armor_maintenance_pct") / 100;
        double avoid = Math.min(limit, amount(wearer, "韧铸") / 100);
        double rate = Math.min(amount(wearer, "应力回织") / 100, (limit - avoid) / (1 - avoid));
        double total = s.worn.values().stream().mapToDouble(piece -> piece.credit).sum();
        worn.credit += Math.min(Math.max(0, 12 - total), rate * actualLoss);
    }

    private static void repair(LivingEntity wearer, ArmorTraitState s) {
        s.nextRepair = s.tick + 20;
        for (var piece : s.worn.values()) {
            piece.credit = Math.min(piece.credit, piece.stack.getDamageValue());
            if (piece.credit < 1) continue;
            piece.stack.setDamageValue(piece.stack.getDamageValue() - 1);
            piece.credit--;
            break;
        }
    }
}
