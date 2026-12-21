package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.magic.rework.ReworkDamageTypes;
import com.example.akaishi.forbidden.magic.rework.ReworkServerSessions;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.cast.MagicPayment;
import com.example.akaishi.forbidden.magic.cast.PaymentReceipt;
import com.example.akaishi.forbidden.magic.rework.ExactValue;
import com.example.akaishi.forbidden.magic.rework.LegacyResourceProjection;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.wand.AkaishiWandItems;
import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.wand.WandSelectionService;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingSwapItemsEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.math.BigInteger;
import java.util.UUID;

/** The original wand has exactly one owner while transformed: the player's saved stance record. */
@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class AncientStanceBlade extends Item {
    public static final int GUARD_TICKS = 10;
    /** Time after a successful parry in which the next landed swing becomes an execution. */
    public static final int RIPOSTE_TICKS = 30;
    public static final int EXECUTION_TICKS = 13;
    public static final float RECOVERY_MULTIPLIER = 1.5f;
    public static final MagicSource SOURCE = AncientSpell.COMBAT_STANCE.source();
    private static final int ATTACK_COST = 10, GUARD_COST = 5, PARRY_COST = 20, EXECUTION_COST = 5;
    private static final float MELEE_DAMAGE = 1.5f, EXECUTION_DAMAGE = 2f, EXECUTION_HEAL = 8f;
    private static final int EXECUTION_RECOVERY = 100;
    private static final String RETURN_PENDING = "ReturnPending";
    private static final String DATA = "ForbiddenHexAncientStance";
    private static final java.util.Map<ServerPlayer, Integer> VISUALS = new java.util.WeakHashMap<>();

    static void clearServerState() {
        VISUALS.clear();
    }
    private static final String TOKEN = "AncientTransformation";
    private static final UUID REACH = UUID.fromString("c785de6d-9cd9-4e63-83de-74fa7c7df0c7");
    private static final UUID SPEED = UUID.fromString("43476bfc-42ac-4647-906c-610327e9ffc8");

    public AncientStanceBlade(Properties properties) { super(properties); }

    public static boolean locked(Player player) {
        return player instanceof ServerPlayer && player.getPersistentData().contains(DATA);
    }

    /** A two-handed stance suppresses equipped use, not the contents of the inventory slot. */
    public static boolean offhandSuppressed(Player player) {
        ItemStack main = player.getInventory().getSelected();
        if (!(main.getItem() instanceof AncientStanceBlade) || !main.hasTag() || !main.getTag().hasUUID(TOKEN)) return false;
        if (!(player instanceof ServerPlayer)) return true;
        CompoundTag record = player.getPersistentData().getCompound(DATA);
        return !returning(record) && matches(main, record);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void preventStanceHandSwap(LivingSwapItemsEvent.Hands event) {
        // The packet handler would otherwise write the effective (empty) equipment back into the inventory.
        if (event.getEntity() instanceof Player player && offhandSuppressed(player)) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void preventStanceOffhandInteraction(PlayerInteractEvent event) {
        if (event.getHand() != InteractionHand.OFF_HAND || !offhandSuppressed(event.getEntity())) return;
        if (event instanceof PlayerInteractEvent.RightClickItem || event instanceof PlayerInteractEvent.RightClickBlock
                || event instanceof PlayerInteractEvent.EntityInteract || event instanceof PlayerInteractEvent.EntityInteractSpecific) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    private static boolean matches(ItemStack blade, CompoundTag record) {
        return blade.getItem() instanceof AncientStanceBlade && blade.hasTag() && blade.getTag().hasUUID(TOKEN)
                && record.hasUUID(TOKEN) && record.getUUID(TOKEN).equals(blade.getTag().getUUID(TOKEN));
    }

    static void start(ServerPlayer player, InteractionHand hand, ItemStack wand, float power, double cooldownFactor) {
        var record = new CompoundTag();
        UUID token = UUID.randomUUID();
        var blade = new ItemStack(AkaishiWandItems.ancientStanceBlade.get());
        blade.getOrCreateTag().putUUID(TOKEN, token);
        blade.getOrCreateTag().putDouble("AttacksPerSecond", Math.min(4, 2 / cooldownFactor));
        record.putUUID(TOKEN, token);
        record.put("Wand", wand.save(new CompoundTag()));
        record.putFloat("Power", power);
        record.putDouble("AttackRate", Math.min(4, 2 / cooldownFactor));
        record.putInt("OriginalSlot", hand == InteractionHand.MAIN_HAND ? player.getInventory().selected : 40);
        player.getPersistentData().put(DATA, record);
        WandSelectionService.clear(player);
        if (hand == InteractionHand.MAIN_HAND && player.isUsingItem() && player.getUsedItemHand() == InteractionHand.OFF_HAND)
            player.stopUsingItem();
        player.setItemInHand(hand, blade);
        publishBalance(player, blade, wand);
        player.inventoryMenu.broadcastChanges();
        AncientStatusFx.burst(player, AncientSpell.COMBAT_STANCE, AncientSpellFx.Phase.BEGIN, player.position(), player.position(), player.getId(), 1.35f, 18);
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        if (slot != EquipmentSlot.MAINHAND || !stack.hasTag() || !stack.getTag().hasUUID(TOKEN)) return super.getAttributeModifiers(slot, stack);
        double rate = Math.max(1, Math.min(4, stack.getTag().getDouble("AttacksPerSecond")));
        return ImmutableMultimap.<Attribute, AttributeModifier>builder()
                .put(ForgeMod.ENTITY_REACH.get(), new AttributeModifier(REACH, "ancient blade reach", 1, AttributeModifier.Operation.ADDITION))
                .put(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED,
                        new AttributeModifier(SPEED, "ancient blade rate", rate - 4, AttributeModifier.Operation.ADDITION)).build();
    }

    public static boolean sameBlade(ItemStack a, ItemStack b) {
        return a.getItem() instanceof AncientStanceBlade && b.getItem() instanceof AncientStanceBlade
                && a.hasTag() && b.hasTag() && a.getTag().hasUUID(TOKEN) && b.getTag().hasUUID(TOKEN)
                && a.getTag().getUUID(TOKEN).equals(b.getTag().getUUID(TOKEN));
    }

    public static ItemStack heldBlade(Player player) {
        ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
        if (player instanceof ServerPlayer server) {
            CompoundTag record = server.getPersistentData().getCompound(DATA);
            if (returning(record)) return ItemStack.EMPTY;
            if (matches(main, record)) return main;
            return matches(off, record) ? off : ItemStack.EMPTY;
        }
        if (main.getItem() instanceof AncientStanceBlade && main.hasTag() && main.getTag().hasUUID(TOKEN)) return main;
        return off.getItem() instanceof AncientStanceBlade && off.hasTag() && off.getTag().hasUUID(TOKEN) ? off : ItemStack.EMPTY;
    }

    private static boolean returning(CompoundTag record) {
        // Legacy saves used Deadline=0 to mark an interrupted transformation after death.
        return record.getBoolean(RETURN_PENDING) || record.contains("Deadline") && record.getLong("Deadline") <= 0;
    }

    public static float extraBalance(ItemStack blade) { return blade.hasTag() ? blade.getTag().getFloat("StanceExtra") : 0; }
    public static float extraCapacity(ItemStack blade) { return blade.hasTag() ? blade.getTag().getFloat("StanceCapacity") : 0; }

    /** Recover only the saved carrier of the active, actually held transformation. */
    public static ItemStack recoveryWand(ServerPlayer player) {
        return heldBlade(player).isEmpty() ? ItemStack.EMPTY : ItemStack.of(player.getPersistentData().getCompound(DATA).getCompound("Wand"));
    }

    public static void saveRecovery(ServerPlayer player, ItemStack wand) {
        saveRecovery(player, wand, true);
    }

    public static void saveRecovery(ServerPlayer player, ItemStack wand, boolean changed) {
        ItemStack blade = heldBlade(player);
        if (blade.isEmpty() || wand.isEmpty()) return;
        if (changed) player.getPersistentData().getCompound(DATA).put("Wand", wand.save(new CompoundTag()));
        if (publishBalance(player, blade, wand)) player.inventoryMenu.broadcastChanges();
    }

    private static boolean publishBalance(ServerPlayer player, ItemStack blade, ItemStack wand) {
        var state = MagicStates.state(player);
        if (state == null || wand.isEmpty()) return false;
        float cap = com.example.akaishi.forbidden.wand.WandModifiers.extraPoolCapacity(WandItem.parts(wand), state.poolCapacity(SOURCE), SOURCE);
        float value = LegacyResourceProjection.projectForDisplay(AncientCastRuntime.account(wand, state, SOURCE).availableExact());
        if (blade.getTag().contains("StanceCapacity") && cap == extraCapacity(blade) && value == extraBalance(blade)) return false;
        blade.getTag().putFloat("StanceCapacity", cap);
        blade.getTag().putFloat("StanceExtra", value);
        return true;
    }

    private static boolean debit(ServerPlayer player, CompoundTag record, ItemStack blade, int price) {
        var wand = ItemStack.of(record.getCompound("Wand"));
        var magic = MagicStates.state(player);
        if (!wand.isEmpty() && magic != null && MagicPayment.payQuoted(player, SOURCE, BigInteger.valueOf(price),
                AncientCastRuntime.account(wand, magic, SOURCE)) != null) {
            record.put("Wand", wand.save(new CompoundTag()));
            if (publishBalance(player, blade, wand)) player.inventoryMenu.broadcastChanges();
            return true;
        }
        player.displayClientMessage(Component.translatable("spell.forbidden_hex.ancient.reject.resources"), true);
        return false;
    }

    private record ExecutionCharge(ItemStack wand, PaymentReceipt receipt) {}

    private static ExecutionCharge reserveExecution(ServerPlayer player, CompoundTag record) {
        var wand = ItemStack.of(record.getCompound("Wand"));
        var state = MagicStates.state(player);
        if (wand.isEmpty() || state == null) return null;
        var receipt = MagicPayment.payQuoted(player, SOURCE, BigInteger.valueOf(EXECUTION_COST),
                AncientCastRuntime.account(wand, state, SOURCE));
        if (receipt == null) return null;
        record.put("Wand", wand.save(new CompoundTag()));
        return new ExecutionCharge(wand, receipt);
    }

    private static void settleExecution(ServerPlayer player, CompoundTag record, ItemStack blade,
                                        ExecutionCharge charge, boolean landed) {
        if (!landed) {
            MagicPayment.refund(player, charge.receipt(), 1f);
            record.put("Wand", charge.wand().save(new CompoundTag()));
            if (publishBalance(player, blade, charge.wand())) player.inventoryMenu.broadcastChanges();
            return;
        }
        record.remove("RiposteUntil");
        var state = MagicStates.state(player);
        if (state != null) {
            var wand = ItemStack.of(record.getCompound("Wand"));
            var account = AncientCastRuntime.account(wand, state, SOURCE);
            account.setBalanceExact(account.availableExact().add(ExactValue.of(EXECUTION_RECOVERY)));
            saveRecovery(player, wand);
        }
        player.heal(EXECUTION_HEAL);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!(player instanceof ServerPlayer server)) return InteractionResultHolder.consume(stack);
        var record = player.getPersistentData().getCompound(DATA);
        if (!matches(stack, record)) return InteractionResultHolder.fail(stack);
        if (player.isShiftKeyDown()) {
            record.putBoolean(RETURN_PENDING, true);
            restore(server, record);
            return InteractionResultHolder.consume(player.getItemInHand(hand));
        }
        long now = now(server);
        if (returning(record) || record.getLong("ParryReady") > now || AncientStatuses.castBlocked(player)
                || !debit(server, record, stack, GUARD_COST)) return InteractionResultHolder.fail(stack);
        record.putLong("ParryUntil", now + GUARD_TICKS);
        record.putBoolean("GuardOffhand", hand == InteractionHand.OFF_HAND);
        record.putLong("ParryReady", now + 40);
        record.remove("RiposteUntil");
        var eye = player.getEyePosition();
        cue(server, AncientSpellFx.Phase.CHARGE, hand, eye, eye.add(player.getLookAngle()), GUARD_TICKS + 2);
        return InteractionResultHolder.consume(stack);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void attack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(player.getMainHandItem().getItem() instanceof AncientStanceBlade)) return;
        event.setCanceled(true);
        if (!(event.getTarget() instanceof LivingEntity victim) || !AncientTargeting.hostile(player, victim)) return;
        if (victim.distanceToSqr(player) > 16 || !AncientFields.visible(player, player.getEyePosition(), victim.getBoundingBox().getCenter())) return;
        strike(player, InteractionHand.MAIN_HAND, victim);
    }

    /** Native misses still carry a swing packet. On a normal hit, AttackEntityEvent settles first. */
    public static void onSwingPacket(ServerPlayer player, InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND && player.getMainHandItem().getItem() instanceof AncientStanceBlade)
            strike(player, hand, null);
    }

    private static void strike(ServerPlayer player, InteractionHand hand, LivingEntity victim) {
        if (!player.isAlive() || player.isSpectator() || AncientStatuses.castBlocked(player)) return;
        var record = player.getPersistentData().getCompound(DATA);
        ItemStack blade = player.getItemInHand(hand);
        long now = now(player);
        if (!matches(blade, record) || returning(record) || record.getLong("AttackReady") > now) return;
        // Commit the attack clock after payment and before hurt callbacks or a second packet can enter.
        if (!debit(player, record, blade, ATTACK_COST)) return;
        double rate = record.getDouble("AttackRate");
        if (!Double.isFinite(rate)) rate = 2;
        record.putLong("AttackReady", now + (long)Math.ceil(20 / Math.max(1, Math.min(4, rate))));
        float damage = 9 * record.getFloat("Power");
        if (!Float.isFinite(damage) || damage <= 0) return;
        boolean landed = false;
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        if (victim != null) {
            Vec3 at = victim.getBoundingBox().getCenter();
            boolean continuing = record.hasUUID("PreviousTarget") && record.getUUID("PreviousTarget").equals(victim.getUUID())
                    && record.getLong("PreviousHit") + 10 > now;
            // Reserve only the extra fee. A rejected hit restores it and grants no recovery or camera cue.
            var execution = record.getLong("RiposteUntil") > now ? reserveExecution(player, record) : null;
            float melee = damage * (execution == null ? MELEE_DAMAGE : EXECUTION_DAMAGE);
            try {
                landed = continuing ? AncientFields.sequencedHit(player, victim, AncientSpell.COMBAT_STANCE, melee)
                        : victim.hurt(ReworkDamageTypes.source(player.serverLevel(), player, "xu"), melee);
            } finally {
                if (execution != null) settleExecution(player, record, blade, execution, landed);
            }
            record.putUUID("PreviousTarget", victim.getUUID());
            record.putLong("PreviousHit", now);
            if (landed) AncientStatusFx.burst(player, AncientSpell.COMBAT_STANCE, AncientSpellFx.Phase.HIT, eye, at, player.getId(), .25f, 6);
            if (landed && execution != null) {
                cue(player, AncientSpellFx.Phase.COMMIT, hand, eye, at, EXECUTION_TICKS, victim.getId());
                if (victim.isAlive() && victim instanceof net.minecraft.world.entity.Mob && !AncientFields.boss(victim))
                    AncientStatuses.stun(victim, 40);
            }
        }
        // Keep the collision origin in the world pose's forward lane; never trust a client-supplied aim or hit list.
        Vec3 origin = eye.add(0, -.38, 0);
        int combo = Math.floorMod(record.getInt("WaveStroke"), 3);
        var stroke = AncientBladeWave.Stroke.fromFlags(combo);
        record.putInt("WaveStroke", (combo + 1) % 3);
        boolean left = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
        AncientBladeWave.launch(player, hand, origin, look, damage, landed ? victim : null, stroke, left, 2);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void parry(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        var record = player.getPersistentData().getCompound(DATA);
        long now = now(player);
        InteractionHand hand = record.getBoolean("GuardOffhand") ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack blade = player.getItemInHand(hand);
        if (record.getLong("ParryUntil") <= now || returning(record) || !matches(blade, record)) return;
        Vec3 origin = event.getSource().getSourcePosition();
        if (origin == null || origin.subtract(player.getEyePosition()).normalize().dot(player.getLookAngle()) < .2) return;
        if (!debit(player, record, blade, PARRY_COST)) return;
        event.setCanceled(true);
        // A fixed window from the moment of the parry: inheriting the guard's remainder left almost nothing
        // for a late parry, and the swing cooldown from before the guard could outlast it entirely.
        record.putLong("RiposteUntil", now + RIPOSTE_TICKS);
        record.putLong("AttackReady", now);
        record.remove("ParryUntil");
        var eye = player.getEyePosition();
        cue(player, AncientSpellFx.Phase.RESIST, hand, eye, eye.add(origin.subtract(eye).normalize()), 7);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void reduceDamage(LivingHurtEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !heldBlade(player).isEmpty())
            event.setAmount(event.getAmount() * .70f);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || !locked(player) || !player.isAlive()) return;
        var record = player.getPersistentData().getCompound(DATA);
        if (returning(record)) {
            restore(player, record);
            return;
        }
        record.remove("Deadline");
        ItemStack blade = heldBlade(player);
        if (!blade.isEmpty()) {
            if (now(player) % 5 == 0) {
                Vec3 at = player.position();
                int visual = VISUALS.computeIfAbsent(player, holder -> AncientSpellFx.nextInstance());
                AncientStatusFx.emit(player, AncientSpell.COMBAT_STANCE, AncientSpellFx.Phase.UPDATE, visual,
                        at, at, player.getId(), 1.15f, 0, 8);
            }
            return;
        }
        if (matches(player.containerMenu.getCarried(), record)) return;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) if (matches(player.getInventory().getItem(i), record)) return;
        // A lost/dropped token cannot leave a permanently locked wand. It becomes unusable once restored.
        record.putBoolean(RETURN_PENDING, true);
        restore(player, record);
    }

    private static void restore(ServerPlayer player, CompoundTag record) {
        var inventory = player.getInventory();
        var wand = ItemStack.of(record.getCompound("Wand"));
        int slot = record.getInt("OriginalSlot");
        for (int i = 0; i < inventory.getContainerSize(); i++) if (matches(inventory.getItem(i), record)) inventory.setItem(i, ItemStack.EMPTY);
        if (matches(player.containerMenu.getCarried(), record)) player.containerMenu.setCarried(ItemStack.EMPTY);
        if (!wand.isEmpty() && slot >= 0 && slot < inventory.getContainerSize() && inventory.getItem(slot).isEmpty()) inventory.setItem(slot, wand);
        else if (!wand.isEmpty() && !inventory.add(wand)) return; // retain the original until the player frees a slot
        player.getPersistentData().remove(DATA);
        Integer visual = VISUALS.remove(player);
        if (visual != null) AncientStatusFx.stop(player, AncientSpell.COMBAT_STANCE, visual);
        AncientCastRuntime.endCooldown(player, AncientSpell.COMBAT_STANCE);
        inventory.setChanged();
        player.inventoryMenu.broadcastChanges();
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (entity instanceof ServerPlayer player && !matches(stack, player.getPersistentData().getCompound(DATA))) stack.setCount(0);
    }

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone event) {
        var original = event.getOriginal().getPersistentData();
        if (!original.contains(DATA)) return;
        var copy = original.getCompound(DATA).copy();
        if (event.isWasDeath()) copy.putBoolean(RETURN_PENDING, true);
        event.getEntity().getPersistentData().put(DATA, copy);
        original.remove(DATA);
    }

    private static void cue(ServerPlayer player, AncientSpellFx.Phase phase, InteractionHand hand,
                            Vec3 start, Vec3 end, int ticks) {
        cue(player, phase, hand, start, end, ticks, player.getId());
    }

    private static void cue(ServerPlayer player, AncientSpellFx.Phase phase, InteractionHand hand,
                            Vec3 start, Vec3 end, int ticks, int targetId) {
        Vec3 boundedEnd = start.distanceToSqr(end) <= 128 * 128 ? end : start.add(end.subtract(start).normalize());
        new AncientSpellFx(AncientSpell.COMBAT_STANCE, phase, AncientSpellFx.nextInstance(), player.level().getGameTime(),
                player.getId(), hand, start, boundedEnd, targetId, 1, 0, AncientStatusFx.SIGNATURE | ticks).send(player.serverLevel());
    }

    private static long now(ServerPlayer player) { return ReworkServerSessions.clock(player); }
}
