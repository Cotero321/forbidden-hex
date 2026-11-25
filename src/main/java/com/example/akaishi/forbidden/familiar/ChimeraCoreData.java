package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.soul.SoulAffinity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** NBT contract for a chimera core's rolled requirement and six bounded stat modifiers. */
public final class ChimeraCoreData {
    public static final String KEY = "ChimeraCore";
    public static final String CLAWS = "claws";
    public static final String FLIGHT = "flight";
    public static final String AMPHIBIOUS = "amphibious";

    private ChimeraCoreData() { }

    public record Data(String requirement, SoulAffinity affinity, double[] modifiers) {
        public Data {
            requirement = requirement == null ? "" : requirement;
            modifiers = clamp(modifiers);
        }
        @Override public double[] modifiers() { return modifiers.clone(); }
    }

    public static Data random(net.minecraft.util.RandomSource random) {
        String[] requirements = {CLAWS, FLIGHT, AMPHIBIOUS};
        double[] modifiers = new double[6];
        for (int i = 0; i < modifiers.length; i++) modifiers[i] = -0.10D + random.nextDouble() * 0.25D;
        SoulAffinity[] affinities = SoulAffinity.values();
        return new Data(requirements[random.nextInt(requirements.length)], affinities[random.nextInt(affinities.length)], modifiers);
    }

    /** Roll once from the legal pool, so failed button presses cannot be used to fish for free rolls. */
    public static Data randomForContract(net.minecraft.util.RandomSource random, FamiliarTemplateId template, SoulAffinity main) {
        Data rolled = random(random);
        SoulAffinity[] candidates = java.util.Arrays.stream(SoulAffinity.values())
                .filter(soul -> soul != main && soul.isVirtue() == main.isVirtue()).toArray(SoulAffinity[]::new);
        String[] requirements = java.util.stream.Stream.of(CLAWS, FLIGHT, AMPHIBIOUS)
                .filter(requirement -> satisfies(template, requirement)).toArray(String[]::new);
        if (requirements.length == 0) throw new IllegalArgumentException("No chimera requirement for template " + template);
        return new Data(requirements[random.nextInt(requirements.length)], candidates[random.nextInt(candidates.length)], rolled.modifiers());
    }

    public static void write(ItemStack stack, Data data) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Requirement", data.requirement());
        if (data.affinity() != null) tag.putString("Affinity", data.affinity().id());
        double[] modifiers = clamp(data.modifiers());
        int[] encoded = new int[modifiers.length];
        for (int i = 0; i < encoded.length; i++) encoded[i] = (int) Math.round(modifiers[i] * 10000.0D);
        tag.putIntArray("Modifiers", encoded);
        stack.getOrCreateTag().put(KEY, tag);
    }

    public static Data read(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTag() || !stack.getTag().contains(KEY, CompoundTag.TAG_COMPOUND)) return null;
        CompoundTag tag = stack.getTag().getCompound(KEY);
        String requirement = tag.getString("Requirement");
        if (!requirement.equals(CLAWS) && !requirement.equals(FLIGHT) && !requirement.equals(AMPHIBIOUS)) return null;
        SoulAffinity affinity = SoulAffinity.byId(tag.getString("Affinity")).orElse(null);
        if (affinity == null) return null;
        int[] encoded = tag.getIntArray("Modifiers");
        if (encoded.length != 6) return null;
        double[] modifiers = new double[6];
        for (int i = 0; i < 6; i++) modifiers[i] = encoded[i] / 10000.0D;
        return new Data(requirement, affinity, modifiers);
    }

    public static boolean satisfies(FamiliarTemplateId template, String requirement) {
        return switch (requirement == null ? "" : requirement) {
            case CLAWS -> template == FamiliarTemplateId.WOLF || template == FamiliarTemplateId.CAT || template == FamiliarTemplateId.DRAGON;
            case FLIGHT -> template == FamiliarTemplateId.BAT || template == FamiliarTemplateId.PARROT || template == FamiliarTemplateId.DRAGON;
            case AMPHIBIOUS -> template == FamiliarTemplateId.FROG;
            default -> false;
        };
    }

    private static double[] clamp(double[] values) {
        double[] result = new double[6];
        if (values != null) for (int i = 0; i < Math.min(values.length, 6); i++) {
            result[i] = Double.isFinite(values[i]) ? Math.max(-0.10D, Math.min(0.15D, values[i])) : 0.0D;
        }
        return result;
    }
}
