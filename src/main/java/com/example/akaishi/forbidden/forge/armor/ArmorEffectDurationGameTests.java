package com.example.akaishi.forbidden.forge.armor;

import com.example.akaishi.forbidden.magic.MagicAttributes;
import com.example.akaishi.forbidden.armor.ArmorForgeAssembly;
import com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ArmorEffectDurationGameTests {
    private ArmorEffectDurationGameTests() {
    }

    @GameTest(template = "brewing_empty")
    public static void harmfulDurationIsAdjustedPerRecipient(GameTestHelper helper) {
        var resistant = helper.spawn(EntityType.COW, new BlockPos(3, 3, 3));
        var unprotected = helper.spawn(EntityType.COW, new BlockPos(6, 3, 3));
        setReduction(helper, resistant);

        MobEffectInstance shared = new MobEffectInstance(MobEffects.POISON, 100, 1, true, false, false);
        shared.setCurativeItems(new ArrayList<>(List.of(new ItemStack(Items.HONEY_BOTTLE))));
        helper.assertTrue(resistant.addEffect(shared) && unprotected.addEffect(shared), "Poison must be applied to both cows");

        MobEffectInstance shortened = resistant.getEffect(MobEffects.POISON);
        helper.assertTrue(shortened.save(new CompoundTag()).getInt("ForbiddenHexPulseTicks") == 1
                        && unprotected.getEffect(MobEffects.POISON).save(new CompoundTag()).getInt("ForbiddenHexPulseTicks") == 21,
                "Instant shortening and later pulses must share one original-duration budget per recipient");
        helper.assertTrue(shortened.getDuration() == 80 && shortened.getAmplifier() == 1
                        && shortened.isAmbient() && !shortened.isVisible() && !shortened.showIcon(),
                "Only the resistant cow's poison duration should change");
        helper.assertTrue(shortened.getCurativeItems().size() == 1 && shortened.getCurativeItems().get(0).is(Items.HONEY_BOTTLE),
                "The shortened instance must preserve custom curative items");
        shortened.getCurativeItems().clear();
        helper.assertTrue(shared.getDuration() == 100 && shared.getCurativeItems().size() == 1
                        && unprotected.getEffect(MobEffects.POISON).getDuration() == 100,
                "Applying poison to the resistant cow must leave the shared instance intact");
        var recipe = ArmorForgeAssembly.CHEST;
        var wells = new net.minecraft.world.SimpleContainer(ArmorForgeSlotLayout.MACHINE_SLOTS);
        for (var required : recipe.requirements()) {
            ItemStack raw = switch (required.role()) {
                case "thread" -> FamiliarMaterialItems.stack("windwhisper_thread");
                case "leather" -> FamiliarMaterialItems.stack("hardened_leather");
                default -> FamiliarMaterialItems.activatedCopy(FamiliarMaterialItems.stack("corroded_copper"));
            };
            wells.setItem(required.slot(), required.part().craft(raw.copyWithCount(required.part().inputCount()))
                    .copyWithCount(required.count()));
        }
        ItemStack armor = recipe.assemble(wells);
        helper.assertTrue(!armor.isEmpty(), "A real activated copper chestplate is required");
        resistant.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, armor);
        helper.runAfterDelay(12, () -> {
            var current = resistant.getEffect(MobEffects.POISON);
            var control = unprotected.getEffect(MobEffects.POISON);
            helper.assertTrue(current != null && control != null && control.getDuration() - current.getDuration() == 21
                            && current.save(new CompoundTag()).getInt("ForbiddenHexPulseTicks") == 0,
                    "A worn pulse must consume exactly the one remaining tick from this poison application");
            helper.succeed();
        });
    }

    @GameTest(template = "brewing_empty")
    public static void beneficialInfiniteAndRejectedEffectsRemainUnchanged(GameTestHelper helper) {
        var cow = helper.spawn(EntityType.COW, new BlockPos(3, 3, 3));
        var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(6, 3, 3));
        setReduction(helper, cow);
        setReduction(helper, zombie);

        cow.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100));
        cow.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, -1));
        helper.assertTrue(cow.getEffect(MobEffects.REGENERATION).getDuration() == 100,
                "Beneficial effect duration must stay unchanged");
        helper.assertTrue(cow.getEffect(MobEffects.WEAKNESS).isInfiniteDuration(),
                "An infinite harmful effect must stay infinite");
        helper.assertTrue(!zombie.addEffect(new MobEffectInstance(MobEffects.POISON, 100))
                        && !zombie.hasEffect(MobEffects.POISON), "Undead poison immunity must still apply");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void harmfulDurationKeepsVanillaEffectStacking(GameTestHelper helper) {
        var cow = helper.spawn(EntityType.COW, new BlockPos(3, 3, 3));
        cow.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200));
        setReduction(helper, cow);
        cow.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 1));

        MobEffectInstance active = cow.getEffect(MobEffects.WEAKNESS);
        helper.assertTrue(active.getDuration() == 80 && active.getAmplifier() == 1,
                "The stronger incoming effect must take over at its adjusted duration");
        helper.assertTrue(active.save(new CompoundTag()).getCompound("HiddenEffect").getInt("Duration") == 200,
                "The prior effect must keep its original duration in the vanilla queue");

        cow.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 300));
        helper.assertTrue(active.getDuration() == 80 && active.getAmplifier() == 1,
                "A longer, weaker effect must leave the stronger effect active");
        CompoundTag saved = active.save(new CompoundTag());
        helper.assertTrue(saved.getInt("ForbiddenHexPulseTicks") == 1
                        && saved.getCompound("HiddenEffect").getInt("ForbiddenHexPulseTicks") == 4,
                "A queued weaker refresh must replace only the hidden effect's shortening budget");
        helper.assertTrue(active.save(new CompoundTag()).getCompound("HiddenEffect").getInt("Duration") == 240,
                "The longer, weaker effect must enter the vanilla queue with its adjusted duration");
        helper.succeed();
    }

    private static void setReduction(GameTestHelper helper, LivingEntity entity) {
        var resistance = entity.getAttribute(MagicAttributes.NEGATIVE_DURATION_SHORTENING.get());
        helper.assertTrue(resistance != null, "The status resistance attribute must be registered on living entities");
        resistance.setBaseValue(0.20);
    }
}
