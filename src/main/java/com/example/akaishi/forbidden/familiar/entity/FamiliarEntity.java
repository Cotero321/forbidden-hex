package com.example.akaishi.forbidden.familiar.entity;

import com.example.akaishi.forbidden.action.core.ActionController;
import com.example.akaishi.forbidden.action.core.ActionHost;
import com.example.akaishi.forbidden.action.net.ActionNetwork;
import com.example.akaishi.forbidden.familiar.core.FamiliarBookLoadout;
import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import com.example.akaishi.forbidden.familiar.core.FamiliarProgression;
import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.core.FamiliarStats;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateData;
import com.example.akaishi.forbidden.familiar.core.FamiliarMaterialData;
import com.example.akaishi.forbidden.familiar.FamiliarContent;
import com.example.akaishi.forbidden.familiar.FamiliarBehaviorService;
import com.example.akaishi.forbidden.familiar.FamiliarCombatActions;
import com.example.akaishi.forbidden.familiar.FamiliarCombatCommands;
import com.example.akaishi.forbidden.familiar.FamiliarBond;
import com.example.akaishi.forbidden.familiar.FamiliarSoulAbilityService;
import com.example.akaishi.forbidden.familiar.FamiliarSoulBudget;
import com.example.akaishi.forbidden.familiar.FamiliarRuntimeService;
import com.example.akaishi.forbidden.familiar.item.FamiliarContractItem;
import com.example.akaishi.forbidden.familiar.item.FamiliarBoundGearItem;
import com.example.akaishi.forbidden.familiar.info.FamiliarInfoMenu;
import com.example.akaishi.forbidden.material.SageMaterialIdentity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.tags.DamageTypeTags;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;

/**
 * Common-side familiar entity shell. Template behavior and Geo rendering are added by the
 * data-driven behavior/rendering layers; this class owns persistent identity and sync state.
 */
public class FamiliarEntity extends PathfinderMob implements GeoEntity, ActionHost {
    private static final EntityDataAccessor<String> TEMPLATE =
            SynchedEntityData.defineId(FamiliarEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> AFFINITY =
            SynchedEntityData.defineId(FamiliarEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> LEVEL =
            SynchedEntityData.defineId(FamiliarEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ALIGNMENT =
            SynchedEntityData.defineId(FamiliarEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> HUNGER =
            SynchedEntityData.defineId(FamiliarEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MOOD =
            SynchedEntityData.defineId(FamiliarEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> AFFECTION =
            SynchedEntityData.defineId(FamiliarEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BOND_SOURCE =
            SynchedEntityData.defineId(FamiliarEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<CompoundTag> MATERIAL_COLORS =
            SynchedEntityData.defineId(FamiliarEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> BOOK_LOADOUT =
            SynchedEntityData.defineId(FamiliarEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final String BOOK_COMBAT_UNTIL = "bookCombatUntil";
    private FamiliarBookLoadout bookLoadout = FamiliarBookLoadout.EMPTY;
    private final FamiliarCombatActions combatActions = new FamiliarCombatActions();
    private final FamiliarCombatCommands combatCommands = new FamiliarCombatCommands();

    public FamiliarCombatActions combatActions() { return combatActions; }
    public FamiliarCombatCommands combatCommands() { return combatCommands; }
    private FamiliarMaterialColors materialColors = FamiliarMaterialColors.BASE;

    private UUID ownerId;
    private UUID familiarId = UUID.randomUUID();
    private FamiliarMode mode = FamiliarMode.FOLLOW;
    private long experience;
    private int sourceEnergy;
    private int sourceEnergyCapacity;
    private float saturation;
    private final FamiliarBond bond = new FamiliarBond();
    private CompoundTag soulScores = new CompoundTag();
    private int resonanceTier = 1;
    private String secondAffinity = "";
    private int secondResonanceTier = 1;
    private final com.example.akaishi.forbidden.familiar.FamiliarSoulState soulState =
            new com.example.akaishi.forbidden.familiar.FamiliarSoulState();

    public int resonanceTier() { return resonanceTier; }
    public String secondAffinity() { return secondAffinity; }
    public int secondResonanceTier() { return secondResonanceTier; }
    public com.example.akaishi.forbidden.familiar.FamiliarSoulState soulState() { return soulState; }
    private List<String> dataMaterials = new ArrayList<>();
    private int dataActivatedMaterialSlots;
    private CompoundTag dataReplacedLegacyMaterials = new CompoundTag();
    private int dataBiomassCost;
    private String chimeraRequirement = "";
    private double[] chimeraStatModifiers = new double[6];
    private ItemStack equipment = ItemStack.EMPTY;
    private ItemStack accessory = ItemStack.EMPTY;
    private FamiliarMaterialData.Modifiers materialModifiers = FamiliarMaterialData.Modifiers.none();
    private boolean deathPending;
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private final ActionController actionController = new ActionController();

    public FamiliarEntity(EntityType<? extends FamiliarEntity> type, Level level) {
        super(type, level);
        this.setPersistenceRequired();
        this.actionController.setSyncListener((channel, instance) -> ActionNetwork.broadcast(this, channel, instance));
    }

    @Override
    public ActionController actionController() {
        return actionController;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.ATTACK_DAMAGE, 2.0D)
                .add(Attributes.ARMOR, 0.0D)
                .add(Attributes.ATTACK_SPEED, 4.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.25D)
                .add(Attributes.FOLLOW_RANGE, 32.0D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(TEMPLATE, FamiliarTemplateId.NONE.id());
        entityData.define(AFFINITY, "");
        entityData.define(LEVEL, 0);
        entityData.define(ALIGNMENT, 0);
        entityData.define(HUNGER, FamiliarData.MAX_HUNGER);
        entityData.define(MOOD, FamiliarData.MAX_MOOD);
        entityData.define(AFFECTION, 0);
        entityData.define(BOND_SOURCE, 0);
        entityData.define(MATERIAL_COLORS, new CompoundTag());
        entityData.define(BOOK_LOADOUT, new CompoundTag());
    }

    @Override
    protected void registerGoals() {
        // Template-specific goals are installed after the template definition is loaded.
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            actionController.pruneExpired(level().getGameTime());
        } else {
            actionController.tick(level().getGameTime(), null);
        }
        FamiliarBehaviorService.tick(this);
        FamiliarSoulAbilityService.tick(this);
        if (!level().isClientSide && getTarget() != null) markBookCombat();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!level().isClientSide && amount > 0.0F) {
            if (dodgeChance() > 0.0D && random.nextDouble() < dodgeChance()) return false;
            if (magicDamageReduction() > 0.0D && source.is(DamageTypeTags.WITCH_RESISTANT_TO)) {
                amount *= (float) (1.0D - magicDamageReduction());
            }
        }
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide) markBookCombat();
        return hurt;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        FamiliarAnimations.registerControllers(this, controllers);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animationCache;
    }

    @Override
    public void die(DamageSource source) {
        if (!level().isClientSide) {
            actionController.clearAll();
            deathPending = true;
            FamiliarRuntimeService.storeDeathPending(this);
        }
        super.die(source);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!isOwnedBy(player)) return InteractionResult.PASS;
        if (!player.isShiftKeyDown()) {
            if (feedFromHand(player, hand)) return InteractionResult.CONSUME;
            if (player instanceof ServerPlayer serverPlayer) FamiliarInfoMenu.open(serverPlayer, this);
            return InteractionResult.CONSUME;
        }
        var stack = FamiliarRuntimeService.findContractForEntity(player, getUUID());
        if (stack != null) {
            FamiliarData data = toFamiliarData();
            data.setActive(false);
            data.setActiveEntity(null);
            FamiliarContractItem.writeData(stack, data);
            discard();
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    private boolean feedFromHand(Player player, InteractionHand hand) {
        if (!isAlive() || player.isSpectator() || hunger() >= FamiliarData.MAX_HUNGER) return false;
        ItemStack stack = player.getItemInHand(hand);
        var food = stack.getFoodProperties(player);
        if (food == null || food.getNutrition() <= 0) return false;
        if (!player.getAbilities().instabuild) {
            ItemStack remainder = stack.getCraftingRemainingItem();
            stack.shrink(1);
            if (!remainder.isEmpty()) {
                if (stack.isEmpty()) player.setItemInHand(hand, remainder);
                else if (!player.getInventory().add(remainder)) player.drop(remainder, false);
            }
        }
        int before = hunger();
        setHunger(before + food.getNutrition());
        if (hunger() > before && !player.getAbilities().instabuild && player instanceof ServerPlayer owner) {
            bond.feed(this, owner);
        }
        return true;
    }

    public void bindOwner(@Nullable UUID owner) {
        this.ownerId = owner;
    }

    @Nullable
    public UUID ownerId() {
        return ownerId;
    }

    public UUID familiarId() {
        return familiarId;
    }

    public ItemStack equipment() {
        return equipment.copy();
    }

    public ItemStack accessory() {
        return accessory.copy();
    }

    public void setGear(FamiliarBoundGearItem.SlotType slotType, ItemStack stack) {
        if (slotType == FamiliarBoundGearItem.SlotType.EQUIPMENT) equipment = stack == null ? ItemStack.EMPTY : stack.copy();
        else accessory = stack == null ? ItemStack.EMPTY : stack.copy();
    }

    public boolean isOwnedBy(@Nullable Player player) {
        return player != null && ownerId != null && ownerId.equals(player.getUUID());
    }

    public FamiliarTemplateId template() {
        return FamiliarTemplateId.fromId(templateId());
    }

    public String templateId() {
        return entityData.get(TEMPLATE);
    }

    public FamiliarMaterialColors materialColors() {
        return materialColors;
    }

    /** Client presentation only; old entity data without this optional field retains its ordinary skin. */
    public int sageMaterialProfile(int slot) {
        byte[] profiles = entityData.get(MATERIAL_COLORS).getByteArray("SageProfiles");
        if (profiles.length != 5 || slot < 0 || slot >= profiles.length) return -1;
        int profile = profiles[slot];
        return profile >= 1 && profile <= 3 ? profile : -1;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (MATERIAL_COLORS.equals(key)) {
            materialColors = FamiliarMaterialColors.fromSync(entityData.get(MATERIAL_COLORS).getIntArray("Parts"));
        }
        if (BOOK_LOADOUT.equals(key) && level().isClientSide) {
            bookLoadout = FamiliarBookLoadout.load(entityData.get(BOOK_LOADOUT));
        }
    }

    public FamiliarBookLoadout bookLoadout() { return bookLoadout; }

    public int bookTraitMask() {
        return dataActivatedMaterialSlots | (!chimeraRequirement.isBlank() && !secondAffinity.isBlank() ? 32 : 0);
    }

    public boolean hasEquippedSkill(FamiliarBookSkill skill) {
        return skill != null && bookLoadout.slotOf(skill) >= 0 && levelValue() >= skill.minLevel()
                && (level().isClientSide ? skill.supports(template()) : skill.supports(template(), bookTraitMask()));
    }

    public void setBookLoadout(FamiliarBookLoadout value) {
        FamiliarBookLoadout valid = value.forForm(levelValue(), template(), bookTraitMask());
        if (bookLoadout == valid) return;
        bookLoadout = valid;
        entityData.set(BOOK_LOADOUT, valid.save());
    }

    private void markBookCombat() {
        soulState.time(BOOK_COMBAT_UNTIL, FamiliarSoulBudget.now(this) + 100L);
    }

    public boolean bookCombatLocked() {
        return getTarget() != null || !soulState.ready(BOOK_COMBAT_UNTIL, FamiliarSoulBudget.now(this));
    }

    public void setTemplate(FamiliarTemplateId template) {
        entityData.set(TEMPLATE, (template == null ? FamiliarTemplateId.NONE : template).id());
        setBookLoadout(bookLoadout);
        applyTemplateStats();
    }

    public String affinity() {
        return entityData.get(AFFINITY);
    }

    public void setAffinity(String affinity) {
        entityData.set(AFFINITY, affinity == null ? "" : affinity);
    }

    public int levelValue() {
        return entityData.get(LEVEL);
    }

    public void setLevelValue(int level) {
        entityData.set(LEVEL, Math.max(0, Math.min(FamiliarData.MAX_LEVEL, level)));
        setBookLoadout(bookLoadout);
        applyTemplateStats();
    }

    public int alignment() {
        return entityData.get(ALIGNMENT);
    }

    public void setAlignment(int alignment) {
        entityData.set(ALIGNMENT, Math.max(-7, Math.min(7, alignment)));
    }

    public int hunger() {
        return entityData.get(HUNGER);
    }

    public void setHunger(int hunger) {
        entityData.set(HUNGER, Math.max(0, Math.min(FamiliarData.MAX_HUNGER, hunger)));
    }

    public int mood() {
        return entityData.get(MOOD);
    }

    public void setMood(int mood) {
        entityData.set(MOOD, Math.max(0, Math.min(FamiliarData.MAX_MOOD, mood)));
    }

    public int affection() { return entityData.get(AFFECTION); }

    public FamiliarBond bond() { return bond; }
    public FamiliarBond.Source lastBondSource() { return FamiliarBond.Source.byCode(entityData.get(BOND_SOURCE)); }

    public void awardBond(ServerPlayer owner, FamiliarBond.Source source, int points) {
        if (level().isClientSide || !isOwnedBy(owner) || points <= 0 || affection() >= FamiliarData.MAX_AFFECTION) return;
        var previous = FamiliarBond.Tier.at(affection());
        setAffection(affection() + points);
        entityData.set(BOND_SOURCE, source.ordinal());
        var contract = FamiliarRuntimeService.findContractForEntity(owner, getUUID());
        var stored = contract == null ? null : FamiliarContractItem.readData(contract);
        if (stored != null && stored.active() && !stored.deathPending() && stored.familiarId().equals(familiarId)) {
            var tag = contract.getOrCreateTagElement(FamiliarContractItem.DATA_KEY);
            tag.putInt("Affection", affection());
            tag.putLong("LastAffectionFeed", bond.lastFeed());
            tag.put("BondRuntime", bond.save(lastBondSource()));
            owner.getInventory().setChanged();
        }
        var tier = FamiliarBond.Tier.at(affection());
        if (tier != previous) owner.displayClientMessage(Component.translatable(
                "familiar.forbidden_hex.bond.level_up", getDisplayName(), Component.translatable(tier.key())), true);
    }

    private void setAffection(int value) {
        entityData.set(AFFECTION, Math.max(0, Math.min(FamiliarData.MAX_AFFECTION, value)));
    }

    public FamiliarMode mode() {
        return mode;
    }

    public void setMode(FamiliarMode mode) {
        this.mode = mode == null ? FamiliarMode.FOLLOW : mode;
    }

    public double chimeraAttackSpeedModifier() {
        return chimeraStatModifiers[4];
    }

    public long experience() {
        return experience;
    }

    public void setExperience(long experience) {
        this.experience = Math.max(0L, experience);
    }

    /** Awards progress on the server and refreshes attributes once, even if several levels are gained. */
    public boolean gainExperience(int points) {
        if (points <= 0 || level().isClientSide || !isAlive() || deathPending
                || !template().isConfigured() || levelValue() >= FamiliarData.MAX_LEVEL) return false;
        experience = Math.min(experience, Long.MAX_VALUE - points) + points;
        int nextLevel = levelValue();
        while (nextLevel < FamiliarData.MAX_LEVEL) {
            int cost = FamiliarProgression.experienceToNextLevel(nextLevel);
            if (experience < cost) break;
            experience -= cost;
            nextLevel++;
        }
        if (nextLevel != levelValue()) setLevelValue(nextLevel);
        return true;
    }

    public void setSourceEnergy(int current, int capacity) {
        sourceEnergyCapacity = Math.max(0, capacity);
        sourceEnergy = Math.max(0, Math.min(current, sourceEnergyCapacity));
    }

    private void setSaturation(float saturation) {
        this.saturation = Float.isFinite(saturation) ? Math.max(0.0F, saturation) : 0.0F;
    }

    public int sourceEnergy() {
        return sourceEnergy;
    }

    public int sourceEnergyCapacity() {
        return sourceEnergyCapacity;
    }

    /** Aggregated non-vanilla material modifiers for skill and combat services. */
    public FamiliarMaterialData.Modifiers materialModifiers() {
        return materialModifiers;
    }

    public double spellPower() {
        FamiliarStats base = FamiliarTemplateData.statsAtLevel(template(), levelValue());
        double power = Math.max(0.0D, base.spellPower() * (1.0D + materialModifiers.spellPowerMultiplier())
                * (1.0D + chimeraStatModifiers[2]));
        if (pureSpellDamage()) {
            power += 0.10D * Math.max(0.0D, getAttributeValue(Attributes.ATTACK_DAMAGE));
        }
        return power;
    }

    private boolean pureSpellDamage() {
        if (hasEquippedSkill(FamiliarBookSkill.WHEELING_SWEEP)) return false;
        if (template() == FamiliarTemplateId.BAT) return hasEquippedSkill(FamiliarBookSkill.ECHO_DISCIPLINE);
        return template() == FamiliarTemplateId.PARROT && (hasEquippedSkill(FamiliarBookSkill.SPIRIT_BOLT)
                || hasEquippedSkill(FamiliarBookSkill.CRYSTAL_FAN) || hasEquippedSkill(FamiliarBookSkill.EMBER_BRAND));
    }

    public double hungerConsumptionMultiplier() {
        return Math.max(0.0D, 1.0D + materialModifiers.hungerConsumptionMultiplier());
    }

    public double dodgeChance() {
        return Math.max(0.0D, Math.min(1.0D, materialModifiers.dodgeChance()));
    }

    public double knockbackResistanceBonus() {
        return Math.max(0.0D, materialModifiers.knockbackResistance());
    }

    public double criticalChance() {
        return Math.max(0.0D, Math.min(1.0D, materialModifiers.criticalChance()));
    }

    public double lifesteal() {
        return Math.max(0.0D, Math.min(1.0D, materialModifiers.lifesteal()));
    }

    public double regenerationMultiplier() {
        return Math.max(0.0D, 1.0D + materialModifiers.regenerationMultiplier());
    }

    public double spellPenetration() {
        return 0.0D;
    }

    public double magicDamageReduction() {
        return Math.max(0.0D, Math.min(1.0D, materialModifiers.magicDamageReduction()));
    }

    public double soulAttackMultiplier() {
        return FamiliarSoulAbilityService.attackDamageMultiplier(this);
    }

    /** Apply the level, material and Chimera contributions to the base attributes. */
    private void applyTemplateStats() {
        FamiliarTemplateId template = template();
        if (!template.isConfigured()) return;
        FamiliarStats stats = FamiliarTemplateData.statsAtLevel(template, levelValue());
        double[] chimera = chimeraStatModifiers;
        materialModifiers = FamiliarMaterialData.combined(template, dataMaterials, dataActivatedMaterialSlots);
        applyBaseAttribute(Attributes.ATTACK_DAMAGE,
                stats.attack() * (1.0D + materialModifiers.attackMultiplier()) * (1.0D + chimera[1]));
        applyBaseAttribute(Attributes.ARMOR,
                Math.max(0.0D, (stats.armor() * (1.0D + materialModifiers.armorMultiplier())
                        + materialModifiers.armorPoints()) * (1.0D + chimera[3])));
        applyBaseAttribute(Attributes.MOVEMENT_SPEED,
                Math.max(0.0D, stats.moveSpeed() * (1.0D + materialModifiers.moveSpeedMultiplier()) * (1.0D + chimera[5])));
        applyBaseAttribute(Attributes.ATTACK_SPEED,
                Math.max(0.0D, stats.attackSpeed() * (1.0D + materialModifiers.attackSpeedMultiplier()) * (1.0D + chimera[4])));
        AttributeInstance maxHealth = getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) {
            double oldMax = Math.max(1.0D, maxHealth.getValue());
            float ratio = oldMax > 0.0D ? Math.min(1.0F, getHealth() / (float) oldMax) : 1.0F;
            double effectiveMaxHealth = materialModifiers.maxHealth(stats, chimera[0]);
            maxHealth.setBaseValue(effectiveMaxHealth);
            setHealth(Math.max(0.0F, Math.min((float) effectiveMaxHealth, (float) effectiveMaxHealth * ratio)));
        }
        sourceEnergyCapacity = materialModifiers.sourceCapacity(stats);
        sourceEnergy = Math.min(sourceEnergy, sourceEnergyCapacity);
        applyBaseAttribute(Attributes.KNOCKBACK_RESISTANCE,
                Math.max(0.0D, Math.min(1.0D, materialModifiers.knockbackResistance())));
    }

    private void applyBaseAttribute(net.minecraft.world.entity.ai.attributes.Attribute attribute, double value) {
        var instance = getAttribute(attribute);
        if (instance != null) instance.setBaseValue(value);
    }

    public void setDeathPending(boolean pending) {
        deathPending = pending;
    }

    public boolean deathPending() {
        return deathPending;
    }

    public FamiliarData toFamiliarData() {
        FamiliarData data = new FamiliarData();
        data.setOwner(ownerId);
        data.setFamiliarId(familiarId);
        data.setTemplate(template());
        data.setLevel(levelValue());
        data.setExperience(experience);
        data.setAlignment(alignment());
        data.setAffinity(affinity());
        data.setSoulScores(soulScores);
        data.setResonanceTier(resonanceTier);
        data.setSecondAffinity(secondAffinity);
        data.setSecondResonanceTier(secondResonanceTier);
        data.setChimeraRequirement(chimeraRequirement);
        data.setChimeraStatModifiers(chimeraStatModifiers);
        data.setSoulRuntime(soulState.save());
        data.setHunger(hunger());
        data.setSaturation(saturation);
        data.setMood(mood());
        data.setAffection(affection());
        data.setLastAffectionFeed(bond.lastFeed());
        data.setBondRuntime(bond.save(lastBondSource()));
        if (getCustomName() != null) data.setCustomName(getCustomName().getString());
        data.setMode(mode);
        data.setSourceEnergy(sourceEnergy);
        data.setSourceEnergyCapacity(sourceEnergyCapacity);
        data.setHealth(getHealth());
        data.setMaterials(dataMaterials);
        data.setActivatedMaterialSlots(dataActivatedMaterialSlots);
        data.setBookLoadout(bookLoadout);
        data.setReplacedLegacyMaterials(dataReplacedLegacyMaterials);
        data.setMaterialBiomassCost(dataBiomassCost);
        data.setEquipment(equipment);
        data.setAccessory(accessory);
        data.setActive(true);
        data.setActiveEntity(getUUID());
        data.setDeathPending(deathPending);
        return data;
    }

    public void applyFamiliarData(FamiliarData data) {
        if (data == null) return;
        bindOwner(data.owner());
        familiarId = data.familiarId();
        setTemplate(data.template());
        setLevelValue(data.level());
        setExperience(data.experience());
        setAlignment(data.alignment());
        setAffinity(data.affinity());
        soulScores = data.soulScores();
        resonanceTier = data.resonanceTier();
        secondAffinity = data.secondAffinity();
        secondResonanceTier = data.secondResonanceTier();
        chimeraRequirement = data.chimeraRequirement();
        chimeraStatModifiers = data.chimeraStatModifiers();
        soulState.load(data.soulRuntime());
        dataMaterials = new ArrayList<>(data.materials());
        CompoundTag colors = new CompoundTag();
        colors.putIntArray("Parts", FamiliarMaterialColors.fromMaterials(dataMaterials));
        byte[] sageProfiles = new byte[5];
        java.util.Arrays.fill(sageProfiles, (byte) -1);
        for (int slot = 0; slot < sageProfiles.length && slot < dataMaterials.size(); slot++) {
            String material = dataMaterials.get(slot);
            // Legacy contracts store unqualified material paths; preserve that existing representation.
            int profile = SageMaterialIdentity.profile(material.indexOf(':') < 0 ? "forbidden_hex:" + material : material);
            if (profile >= 1) sageProfiles[slot] = (byte) profile;
        }
        colors.putByteArray("SageProfiles", sageProfiles);
        entityData.set(MATERIAL_COLORS, colors);
        dataActivatedMaterialSlots = data.activatedMaterialSlots();
        setBookLoadout(data.bookLoadout());
        dataReplacedLegacyMaterials = data.replacedLegacyMaterials();
        dataBiomassCost = data.materialBiomassCost();
        equipment = data.equipment();
        accessory = data.accessory();
        setHunger(data.hunger());
        setSaturation(data.saturation());
        setMood(data.mood());
        setAffection(data.affection());
        entityData.set(BOND_SOURCE, bond.load(data.bondRuntime(), data.lastAffectionFeed()).ordinal());
        setCustomName(data.customName().isEmpty() ? null : Component.literal(data.customName()));
        setMode(data.mode());
        float savedHealth = data.health();
        applyTemplateStats();
        sourceEnergy = Math.min(data.sourceEnergy(), sourceEnergyCapacity);
        if (savedHealth > 0.0F) {
            setHealth(Math.min(savedHealth, (float) getMaxHealth()));
        }
        deathPending = data.deathPending();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        FamiliarData data = toFamiliarData();
        tag.put("FamiliarData", data.save());
        if (ownerId != null) tag.putUUID("Owner", ownerId);
        tag.putString("Mode", mode.id());
        tag.putLong("Experience", experience);
        tag.putInt("SourceEnergy", sourceEnergy);
        tag.putInt("SourceEnergyCapacity", sourceEnergyCapacity);
        tag.putFloat("Saturation", saturation);
        tag.putFloat("SavedHealth", getHealth());
        tag.put("SoulScores", soulScores.copy());
        tag.putBoolean("DeathPending", deathPending);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        actionController.clearAll();
        // Vanilla Health is the live entity snapshot, including in saves written before
        // FamiliarData stopped retaining the health from the last summon.
        float loadedHealth = getHealth();
        boolean hasFamiliarData = tag.contains("FamiliarData", CompoundTag.TAG_COMPOUND);
        CompoundTag saved = tag.getCompound("FamiliarData");
        if (hasFamiliarData) {
            Component legacyName = getCustomName();
            applyFamiliarData(FamiliarData.load(saved));
            if (saved.getInt("DataVersion") < 4 && legacyName != null) setCustomName(legacyName);
        }
        if (tag.contains("Health", net.minecraft.nbt.Tag.TAG_ANY_NUMERIC)) {
            setHealth(Math.min(loadedHealth, getMaxHealth()));
        } else if (!hasFamiliarData
                && tag.contains("SavedHealth", net.minecraft.nbt.Tag.TAG_ANY_NUMERIC)) {
            setHealth(Math.max(0.0F, Math.min(tag.getFloat("SavedHealth"), getMaxHealth())));
        }
        if (tag.hasUUID("Owner")) ownerId = tag.getUUID("Owner");
        mode = FamiliarMode.fromId(tag.getString("Mode"));
        if (tag.contains("Experience", net.minecraft.nbt.Tag.TAG_ANY_NUMERIC)) {
            setExperience(tag.getLong("Experience"));
        }
        if (!hasFamiliarData) {
            setSourceEnergy(tag.getInt("SourceEnergy"), tag.getInt("SourceEnergyCapacity"));
        } else if (!saved.contains("SourceEnergy", CompoundTag.TAG_ANY_NUMERIC)) {
            setSourceEnergy(tag.getInt("SourceEnergy"), sourceEnergyCapacity);
        }
        setSaturation(tag.getFloat("Saturation"));
        soulScores = tag.contains("SoulScores", CompoundTag.TAG_COMPOUND)
                ? tag.getCompound("SoulScores").copy() : new CompoundTag();
        deathPending = tag.getBoolean("DeathPending");
    }
}
