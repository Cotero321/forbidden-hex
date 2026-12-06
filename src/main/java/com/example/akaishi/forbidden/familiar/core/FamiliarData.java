package com.example.akaishi.forbidden.familiar.core;

import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Persistent state shared by a released familiar and its contract item. */
public final class FamiliarData {
    public static final int DATA_VERSION = 5;
    public static final String TEMPLATE_TAG = "Template";
    private static final int MATERIAL_SLOT_MASK = 0b11111;
    public static final int MAX_LEVEL = 10;
    public static final int MAX_ALIGNMENT = 7;
    public static final int MAX_HUNGER = 20;
    public static final int MAX_MOOD = 100;
    public static final int MAX_AFFECTION = 100;
    public static final int MAX_NAME_LENGTH = 32;

    private UUID owner;
    private UUID familiarId = UUID.randomUUID();
    private FamiliarTemplateId template = FamiliarTemplateId.NONE;
    private int level;
    private long experience;
    private int alignment;
    private String affinity = "";
    private CompoundTag soulScores = new CompoundTag();
    private int resonanceTier;
    private String secondAffinity = "";
    private int secondResonanceTier = 1;
    private String chimeraRequirement = "";
    private double[] chimeraStatModifiers = new double[6];
    private CompoundTag soulRuntime = new CompoundTag();
    private int hunger = MAX_HUNGER;
    private float saturation;
    private int mood = MAX_MOOD;
    private int affection;
    private long lastAffectionFeed = -1;
    private CompoundTag bondRuntime = new CompoundTag();
    private String customName = "";
    private FamiliarMode mode = FamiliarMode.FOLLOW;
    private FamiliarBookLoadout bookLoadout = FamiliarBookLoadout.EMPTY;
    private int sourceEnergy;
    private int sourceEnergyCapacity;
    private float health;
    private boolean active;
    private boolean deathPending;
    private long deathGameTime = -1L;
    private UUID activeEntity;
    private List<String> materials = new ArrayList<>();
    private int activatedMaterialSlots;
    private CompoundTag replacedLegacyMaterials = new CompoundTag();
    private int materialBiomassCost;
    private ItemStack equipment = ItemStack.EMPTY;
    private ItemStack accessory = ItemStack.EMPTY;

    public FamiliarData() {
    }

    public FamiliarData copy() {
        FamiliarData copy = new FamiliarData();
        copy.owner = owner;
        copy.familiarId = familiarId;
        copy.template = template;
        copy.level = level;
        copy.experience = experience;
        copy.alignment = alignment;
        copy.affinity = affinity;
        copy.soulScores = soulScores.copy();
        copy.resonanceTier = resonanceTier;
        copy.secondAffinity = secondAffinity;
        copy.secondResonanceTier = secondResonanceTier;
        copy.chimeraRequirement = chimeraRequirement;
        copy.chimeraStatModifiers = chimeraStatModifiers.clone();
        copy.soulRuntime = soulRuntime.copy();
        copy.hunger = hunger;
        copy.saturation = saturation;
        copy.mood = mood;
        copy.affection = affection;
        copy.lastAffectionFeed = lastAffectionFeed;
        copy.bondRuntime = bondRuntime.copy();
        copy.customName = customName;
        copy.mode = mode;
        copy.bookLoadout = bookLoadout;
        copy.sourceEnergy = sourceEnergy;
        copy.sourceEnergyCapacity = sourceEnergyCapacity;
        copy.health = health;
        copy.active = active;
        copy.deathPending = deathPending;
        copy.deathGameTime = deathGameTime;
        copy.activeEntity = activeEntity;
        copy.materials = new ArrayList<>(materials);
        copy.activatedMaterialSlots = activatedMaterialSlots;
        copy.replacedLegacyMaterials = replacedLegacyMaterials.copy();
        copy.materialBiomassCost = materialBiomassCost;
        copy.equipment = equipment.copy();
        copy.accessory = accessory.copy();
        return copy;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("DataVersion", DATA_VERSION);
        if (owner != null) tag.putUUID("Owner", owner);
        if (familiarId != null) tag.putUUID("FamiliarId", familiarId);
        tag.putString(TEMPLATE_TAG, template.id());
        tag.putInt("Level", level);
        tag.putLong("Experience", experience);
        tag.putInt("Alignment", alignment);
        if (!affinity.isBlank()) tag.putString("Affinity", affinity);
        if (!soulScores.isEmpty()) tag.put("SoulScores", soulScores.copy());
        tag.putInt("ResonanceTier", resonanceTier());
        tag.putString("SecondAffinity", secondAffinity);
        tag.putInt("SecondResonanceTier", secondResonanceTier());
        if (!chimeraRequirement.isBlank()) tag.putString("ChimeraRequirement", chimeraRequirement);
        tag.putIntArray("ChimeraStatModifiers", java.util.Arrays.stream(chimeraStatModifiers).mapToInt(v -> (int) Math.round(v * 10000.0D)).toArray());
        tag.put("SoulRuntime", soulRuntime.copy());
        tag.putInt("Hunger", hunger);
        tag.putFloat("Saturation", saturation);
        tag.putInt("Mood", mood);
        tag.putInt("Affection", affection);
        tag.putLong("LastAffectionFeed", lastAffectionFeed);
        if (!bondRuntime.isEmpty()) tag.put("BondRuntime", bondRuntime.copy());
        if (!customName.isEmpty()) tag.putString("FamiliarName", customName);
        tag.putString("Mode", mode.id());
        if (bookLoadout != FamiliarBookLoadout.EMPTY) tag.put("BookLoadout", bookLoadout.save());
        tag.putInt("SourceEnergy", sourceEnergy);
        tag.putInt("SourceEnergyCapacity", sourceEnergyCapacity);
        tag.putFloat("Health", health);
        tag.putBoolean("Active", active);
        tag.putBoolean("DeathPending", deathPending);
        if (deathPending && deathGameTime >= 0L) tag.putLong("DeathGameTime", deathGameTime);
        if (activeEntity != null) tag.putUUID("ActiveEntity", activeEntity);
        if (!materials.isEmpty()) tag.putString("Materials", String.join("\u0000", materials));
        if (activatedMaterialSlots != 0) tag.putInt("ActivatedMaterialSlots", activatedMaterialSlots);
        if (!replacedLegacyMaterials.isEmpty()) tag.put("ReplacedLegacyMaterials", replacedLegacyMaterials.copy());
        tag.putInt("MaterialBiomassCost", materialBiomassCost);
        if (!equipment.isEmpty()) tag.put("Equipment", equipment.save(new CompoundTag()));
        if (!accessory.isEmpty()) tag.put("Accessory", accessory.save(new CompoundTag()));
        return tag;
    }

    public static FamiliarData load(CompoundTag tag) {
        FamiliarData data = new FamiliarData();
        if (tag == null) return data;
        if (tag.hasUUID("Owner")) data.owner = tag.getUUID("Owner");
        if (tag.hasUUID("FamiliarId")) data.familiarId = tag.getUUID("FamiliarId");
        data.template = FamiliarTemplateId.fromId(tag.getString(TEMPLATE_TAG));
        data.level = clampLevel(tag.getInt("Level"));
        data.experience = Math.max(0L, tag.getLong("Experience"));
        data.alignment = clampAlignment(tag.getInt("Alignment"));
        data.affinity = tag.getString("Affinity");
        data.resonanceTier = tag.contains("ResonanceTier", Tag.TAG_INT)
                ? clamp(tag.getInt("ResonanceTier"), 1, 3) : 0;
        data.secondAffinity = tag.getString("SecondAffinity");
        data.secondResonanceTier = tag.contains("SecondResonanceTier", Tag.TAG_INT) ? clamp(tag.getInt("SecondResonanceTier"), 1, 3) : 1;
        data.chimeraRequirement = tag.getString("ChimeraRequirement");
        int[] modifiers = tag.getIntArray("ChimeraStatModifiers");
        if (modifiers.length == 6) for (int i = 0; i < 6; i++) data.chimeraStatModifiers[i] = Math.max(-0.10D, Math.min(0.15D, modifiers[i] / 10000.0D));
        data.soulRuntime = tag.getCompound("SoulRuntime").copy();
        if (tag.contains("SoulScores", Tag.TAG_COMPOUND)) data.soulScores = tag.getCompound("SoulScores").copy();
        data.hunger = clamp(tag.getInt("Hunger"), 0, MAX_HUNGER);
        data.setSaturation(tag.getFloat("Saturation"));
        data.mood = clamp(tag.getInt("Mood"), 0, MAX_MOOD);
        data.setAffection(tag.getInt("Affection"));
        data.setBondRuntime(tag.getCompound("BondRuntime"));
        if (tag.contains("LastAffectionFeed", Tag.TAG_ANY_NUMERIC)) data.setLastAffectionFeed(tag.getLong("LastAffectionFeed"));
        data.setCustomName(tag.getString("FamiliarName"));
        data.mode = FamiliarMode.fromId(tag.getString("Mode"));
        data.sourceEnergy = Math.max(0, tag.getInt("SourceEnergy"));
        data.sourceEnergyCapacity = Math.max(0, tag.getInt("SourceEnergyCapacity"));
        data.setHealth(tag.getFloat("Health"));
        data.active = tag.getBoolean("Active");
        data.deathPending = tag.getBoolean("DeathPending");
        if (data.deathPending && tag.contains("DeathGameTime", Tag.TAG_LONG)) {
            data.setDeathGameTime(tag.getLong("DeathGameTime"));
        }
        if (tag.hasUUID("ActiveEntity")) data.activeEntity = tag.getUUID("ActiveEntity");
        if (tag.contains("Materials", Tag.TAG_STRING)) {
            String raw = tag.getString("Materials");
            if (!raw.isBlank()) {
                List<String> savedMaterials = new ArrayList<>();
                for (String material : raw.split("\\u0000", -1)) {
                    if (!material.isBlank()) savedMaterials.add(material);
                }
                data.setMaterials(savedMaterials);
            }
        }
        data.setActivatedMaterialSlots(tag.getInt("ActivatedMaterialSlots"));
        data.setBookLoadout(FamiliarBookLoadout.load(tag.getCompound("BookLoadout")));
        data.setReplacedLegacyMaterials(tag.getCompound("ReplacedLegacyMaterials"));
        data.materialBiomassCost = Math.max(0, tag.getInt("MaterialBiomassCost"));
        if (tag.contains("Equipment", Tag.TAG_COMPOUND)) {
            data.equipment = ItemStack.of(tag.getCompound("Equipment"));
        }
        if (tag.contains("Accessory", Tag.TAG_COMPOUND)) {
            data.accessory = ItemStack.of(tag.getCompound("Accessory"));
        }
        return data;
    }

    private static int clampAlignment(int value) {
        return clamp(value, -MAX_ALIGNMENT, MAX_ALIGNMENT);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public UUID owner() { return owner; }
    public void setOwner(UUID owner) { this.owner = owner; }
    public UUID familiarId() { return familiarId; }
    public void setFamiliarId(UUID familiarId) { this.familiarId = familiarId == null ? UUID.randomUUID() : familiarId; }
    public boolean isOwnedBy(UUID uuid) { return owner != null && owner.equals(uuid); }
    public FamiliarTemplateId template() { return template; }
    public void setTemplate(FamiliarTemplateId template) {
        this.template = template == null ? FamiliarTemplateId.NONE : template;
        setBookLoadout(bookLoadout);
    }
    public int level() { return level; }
    public void setLevel(int level) {
        this.level = clampLevel(level);
        setBookLoadout(bookLoadout);
    }
    public FamiliarBookLoadout bookLoadout() { return bookLoadout; }
    public void setBookLoadout(FamiliarBookLoadout value) { bookLoadout = value.forForm(level, template, activatedMaterialSlots | (!chimeraRequirement.isBlank() && !secondAffinity.isBlank() ? 32 : 0)); }
    public long experience() { return experience; }
    public void setExperience(long experience) { this.experience = Math.max(0L, experience); }
    public int alignment() { return alignment; }
    public void setAlignment(int alignment) { this.alignment = clampAlignment(alignment); }
    public String affinity() { return affinity; }
    public int resonanceTier() {
        if (resonanceTier > 0) return resonanceTier;
        int magnitude = Math.abs(alignment);
        return magnitude >= 6 ? 3 : magnitude >= 3 ? 2 : 1;
    }
    public void setResonanceTier(int value) { resonanceTier = clamp(value, 1, 3); }
    public String secondAffinity() { return secondAffinity; }
    public void setSecondAffinity(String value) { secondAffinity = value == null ? "" : value; }
    public int secondResonanceTier() { return clamp(secondResonanceTier, 1, 3); }
    public void setSecondResonanceTier(int value) { secondResonanceTier = clamp(value, 1, 3); }
    public String chimeraRequirement() { return chimeraRequirement; }
    public void setChimeraRequirement(String value) { chimeraRequirement = value == null ? "" : value; }
    public double[] chimeraStatModifiers() { return chimeraStatModifiers.clone(); }
    public void setChimeraStatModifiers(double[] values) {
        chimeraStatModifiers = new double[6];
        if (values == null) return;
        for (int i = 0; i < Math.min(6, values.length); i++) {
            double value = Double.isFinite(values[i]) ? values[i] : 0.0D;
            chimeraStatModifiers[i] = Math.max(-0.10D, Math.min(0.15D, value));
        }
    }
    public CompoundTag soulRuntime() { return soulRuntime.copy(); }
    public void setSoulRuntime(CompoundTag value) { soulRuntime = value == null ? new CompoundTag() : value.copy(); }
    public void setAffinity(String affinity) { this.affinity = affinity == null ? "" : affinity; }
    public CompoundTag soulScores() { return soulScores.copy(); }
    public void setSoulScores(CompoundTag soulScores) { this.soulScores = soulScores == null ? new CompoundTag() : soulScores.copy(); }
    public int hunger() { return hunger; }
    public void setHunger(int hunger) { this.hunger = clamp(hunger, 0, MAX_HUNGER); }
    public float saturation() { return saturation; }
    public void setSaturation(float saturation) {
        this.saturation = Float.isFinite(saturation) ? Math.max(0.0F, saturation) : 0.0F;
    }
    public int mood() { return mood; }
    public void setMood(int mood) { this.mood = clamp(mood, 0, MAX_MOOD); }

    public int affection() { return affection; }
    public void setAffection(int value) { affection = clamp(value, 0, MAX_AFFECTION); }
    public CompoundTag bondRuntime() { return bondRuntime.copy(); }
    public void setBondRuntime(CompoundTag value) { bondRuntime = value.copy(); }
    public long lastAffectionFeed() { return lastAffectionFeed; }
    public void setLastAffectionFeed(long tick) { lastAffectionFeed = Math.max(-1, tick); }
    public String customName() { return customName; }
    public void setCustomName(String name) {
        String filtered = normalizeName(name);
        customName = filtered.length() <= MAX_NAME_LENGTH ? filtered : "";
    }

    public static String normalizeName(String name) {
        return name == null ? "" : SharedConstants.filterText(name).strip();
    }
    public FamiliarMode mode() { return mode; }
    public void setMode(FamiliarMode mode) { this.mode = mode == null ? FamiliarMode.FOLLOW : mode; }
    public int sourceEnergy() { return sourceEnergy; }
    public void setSourceEnergy(int sourceEnergy) { this.sourceEnergy = Math.max(0, sourceEnergy); }
    public int sourceEnergyCapacity() { return sourceEnergyCapacity; }
    public void setSourceEnergyCapacity(int sourceEnergyCapacity) { this.sourceEnergyCapacity = Math.max(0, sourceEnergyCapacity); }
    public float health() { return health; }
    public void setHealth(float health) {
        this.health = Float.isFinite(health) ? Math.max(0.0F, health) : 0.0F;
    }
    public boolean active() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public boolean deathPending() { return deathPending; }
    public void setDeathPending(boolean deathPending) {
        this.deathPending = deathPending;
        if (!deathPending) deathGameTime = -1L;
    }
    public long deathGameTime() { return deathGameTime; }
    public void setDeathGameTime(long tick) { deathGameTime = Math.max(-1L, tick); }
    public UUID activeEntity() { return activeEntity; }
    public void setActiveEntity(UUID activeEntity) { this.activeEntity = activeEntity; }
    public FamiliarContractState contractState() {
        if (!template.isConfigured()) return FamiliarContractState.UNCONFIGURED;
        if (deathPending) return FamiliarContractState.DEATH_PENDING;
        if (active || activeEntity != null) return FamiliarContractState.SUMMONED;
        if (hasLegacyAuxiliaryMaterials()) return FamiliarContractState.STORED_LEGACY_MATERIALS;
        return FamiliarContractState.STORED;
    }
    public boolean hasLegacyAuxiliaryMaterials() {
        return materials.stream().anyMatch(FamiliarMaterialItems::isLegacyAuxiliaryId);
    }
    public List<String> materials() { return Collections.unmodifiableList(materials); }
    public void setMaterials(List<String> materials) {
        this.materials = new ArrayList<>();
        activatedMaterialSlots = 0;
        if (materials == null) return;
        for (String material : materials) {
            if (material != null && !material.isBlank()) this.materials.add(material);
        }
    }
    public int activatedMaterialSlots() { return activatedMaterialSlots; }
    public boolean isMaterialActivated(int index) {
        return index >= 0 && index < Math.min(5, materials.size()) && (activatedMaterialSlots & (1 << index)) != 0;
    }
    public void setActivatedMaterialSlots(int mask) {
        int accepted = 0;
        for (int i = 0; i < Math.min(5, materials.size()); i++) {
            var definition = FamiliarMaterialItems.definition(materials.get(i));
            if (definition != null && definition.activationAllowed()) accepted |= 1 << i;
        }
        activatedMaterialSlots = mask & MATERIAL_SLOT_MASK & accepted;
    }
    public CompoundTag replacedLegacyMaterials() { return replacedLegacyMaterials.copy(); }
    public void setReplacedLegacyMaterials(CompoundTag value) {
        replacedLegacyMaterials = new CompoundTag();
        for (int i = 0; i < 5; i++) {
            String key = Integer.toString(i);
            String oldId = value.getString(key);
            if (!oldId.isBlank()) replacedLegacyMaterials.putString(key, oldId);
        }
    }
    public int materialBiomassCost() { return materialBiomassCost; }
    public void setMaterialBiomassCost(int materialBiomassCost) { this.materialBiomassCost = Math.max(0, materialBiomassCost); }
    public ItemStack equipment() { return equipment.copy(); }
    public void setEquipment(ItemStack equipment) { this.equipment = equipment == null ? ItemStack.EMPTY : equipment.copy(); }
    public ItemStack accessory() { return accessory.copy(); }
    public void setAccessory(ItemStack accessory) { this.accessory = accessory == null ? ItemStack.EMPTY : accessory.copy(); }

    private static int clampLevel(int value) {
        return Math.max(0, Math.min(MAX_LEVEL, value));
    }
}
