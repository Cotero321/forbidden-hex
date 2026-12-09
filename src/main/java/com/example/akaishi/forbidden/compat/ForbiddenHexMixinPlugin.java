package com.example.akaishi.forbidden.compat;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.io.IOException;
import java.util.List;
import java.util.Set;

/** Gates optional foreign hooks without loading the target or any Minecraft classes. */
public final class ForbiddenHexMixinPlugin implements IMixinConfigPlugin {
    private static final String HEALTH_MIXIN =
            "com.example.akaishi.forbidden.mixin.AgaitolosFantasyEndingHealthMixin";
    private static final List<String> HEALTH_METHODS = List.of(
            "special_getHealth(FLjava/lang/Object;)F",
            "special_isAlive(ZLjava/lang/Object;)Z",
            "special_isDeadOrDying(ZLjava/lang/Object;)Z",
            "getHealthDelta(Lnet/minecraft/world/entity/LivingEntity;)F",
            "setHealthDelta(Lnet/minecraft/world/entity/LivingEntity;F)V");
    private static final String CHURCH_LOOT_MIXIN =
            "com.example.akaishi.forbidden.mixin.GoetyRevelationChurchLootHeightMixin";
    private static final String CHURCH_PROTECTION_MIXIN =
            "com.example.akaishi.forbidden.mixin.GoetyRevelationChurchProtectionHeightMixin";
    private static final String BLUEPRINT_SOURCE_MIXIN =
            "com.example.akaishi.forbidden.mixin.BlueprintBiomeSourceAccessor";

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (BLUEPRINT_SOURCE_MIXIN.equals(mixinClassName)) {
            return supportsBlueprintSource(targetClassName);
        }
        if (CHURCH_LOOT_MIXIN.equals(mixinClassName) || CHURCH_PROTECTION_MIXIN.equals(mixinClassName)) {
            return supportsChurchHook(targetClassName, CHURCH_LOOT_MIXIN.equals(mixinClassName));
        }
        if (!HEALTH_MIXIN.equals(mixinClassName)) {
            return true;
        }
        try {
            // ModLauncher's bytecode provider runs transformers but does not define/initialize the class.
            ClassNode target = MixinService.getService().getBytecodeProvider().getClassNode(targetClassName);
            String unsupported = unsupportedHealthMethod(target);
            if (unsupported == null) {
                return true;
            }
            warnUnsupported(targetClassName, "missing concrete static method " + unsupported);
        } catch (ClassNotFoundException absent) {
            return false;
        } catch (IOException unreadable) {
            warnUnsupported(targetClassName, "could not read target bytecode: " + unreadable);
        }
        return false;
    }

    private static boolean supportsBlueprintSource(String target) {
        try {
            ClassNode node = MixinService.getService().getBytecodeProvider().getClassNode(target);
            if (node.fields.stream().anyMatch(field -> field.name.equals("originalSource")
                    && field.desc.equals("Lnet/minecraft/world/level/biome/BiomeSource;")
                    && (field.access & Opcodes.ACC_STATIC) == 0)) return true;
            MixinService.getService().getLogger("forbidden_hex").warn(
                    "Skipping optional Blueprint biome source bridge for {}: unsupported field layout", target);
        } catch (ClassNotFoundException absent) {
            return false;
        } catch (IOException unreadable) {
            MixinService.getService().getLogger("forbidden_hex").warn(
                    "Skipping optional Blueprint biome source bridge for {}: {}", target, unreadable);
        }
        return false;
    }

    private static boolean supportsChurchHook(String target, boolean loot) {
        String descriptor = loot
                ? "(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/levelgen/structure/BoundingBox;Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/core/BlockPos;)V"
                : "(Lnet/minecraft/world/level/levelgen/structure/BoundingBox;Lnet/minecraft/world/level/chunk/ChunkGeneratorStructureState;Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/world/level/biome/BiomeSource;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager;JLnet/minecraft/world/level/LevelHeightAccessor;Ljava/util/function/Function;)Ljava/util/List;";
        try {
            ClassNode node = MixinService.getService().getBytecodeProvider().getClassNode(target);
            for (var method : node.methods) {
                if (!method.name.equals(loot ? "placeChurch" : "boxesNear") || !method.desc.equals(descriptor)
                        || (method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0
                        || ((method.access & Opcodes.ACC_STATIC) != 0) == loot) continue;
                int constants = 0;
                for (var instruction : method.instructions) {
                    if (instruction instanceof IntInsnNode push && push.operand == (loot ? 128 : 201)) constants++;
                }
                if (constants == (loot ? 3 : 1)) return true;
            }
            MixinService.getService().getLogger("forbidden_hex").warn(
                    "Skipping optional church height bridge for {}: unsupported method layout", target);
        } catch (ClassNotFoundException absent) {
            return false;
        } catch (IOException unreadable) {
            MixinService.getService().getLogger("forbidden_hex").warn(
                    "Skipping optional church height bridge for {}: {}", target, unreadable);
        }
        return false;
    }

    private static void warnUnsupported(String target, String reason) {
        MixinService.getService().getLogger("forbidden_hex").warn(
                "Skipping optional FantasyEnding health compatibility for {}: {}. "
                        + "Its health overrides are not covered by this compatibility bridge.", target, reason);
    }

    static String unsupportedHealthMethod(ClassNode target) {
        for (String signature : HEALTH_METHODS) {
            boolean supported = target.methods.stream().anyMatch(method ->
                    signature.equals(method.name + method.desc)
                            && (method.access & Opcodes.ACC_STATIC) != 0
                            && (method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0);
            if (!supported) {
                return signature;
            }
        }
        return null;
    }

    @Override public void onLoad(String mixinPackage) { }
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName,
                                   IMixinInfo mixinInfo) { }
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName,
                                    IMixinInfo mixinInfo) { }
}
