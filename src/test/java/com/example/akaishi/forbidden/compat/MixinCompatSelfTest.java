package com.example.akaishi.forbidden.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Standalone self-test for {@link ForbiddenHexMixinPlugin} and {@link MixinCompatConfig}:
 * <ol>
 *   <li>Verifies 100% bijection between all 89 mixins in {@code forbidden_hex.mixins.json}
 *       and {@link ForbiddenHexMixinPlugin#classifiedMixins()};</li>
 *   <li>Verifies default config file creation, group/compat toggles, emergency per-mixin overrides,
 *       system-property precedence, automatic modpack conflict detection, and accessor locking;</li>
 *   <li>Verifies via ASM bytecode scan that {@link ForbiddenHexMixinPlugin} and {@link MixinCompatConfig}
 *       never reference {@code net/minecraft/*}, {@code com/mojang/blaze3d/*}, or {@code net/minecraftforge/client/*}.</li>
 * </ol>
 */
public final class MixinCompatSelfTest {
    private static final List<String> FORBIDDEN_BOOTSTRAP_PREFIXES = List.of(
            "net/minecraft/",
            "com/mojang/blaze3d/",
            "org/lwjgl/",
            "net/minecraftforge/client/"
    );

    private MixinCompatSelfTest() {
    }

    public static void main(String[] args) throws IOException {
        Path classesRoot = args.length > 0 ? Path.of(args[0]) : Path.of("build", "classes", "java", "main");
        Path mixinsJson = args.length > 1 ? Path.of(args[1]) : Path.of("src", "main", "resources", "forbidden_hex.mixins.json");

        int totalMixins = verifyManifestCoverage(mixinsJson);
        verifyConfigAndPluginBehavior();
        verifyBootstrapBytecodeIsolation(classesRoot);
        System.out.println("MixinCompatSelfTest: " + totalMixins + " mixins 100% classified + config/auto-compat/lock + bootstrap isolation passed");
    }

    private static int verifyManifestCoverage(Path mixinsJsonPath) throws IOException {
        if (!Files.isRegularFile(mixinsJsonPath)) {
            throw new IllegalStateException("Missing mixins json: " + mixinsJsonPath.toAbsolutePath());
        }
        JsonObject root = JsonParser.parseString(Files.readString(mixinsJsonPath, StandardCharsets.UTF_8)).getAsJsonObject();
        Set<String> declared = new LinkedHashSet<>();
        collectArray(root.getAsJsonArray("mixins"), declared);
        collectArray(root.getAsJsonArray("client"), declared);

        Map<String, ForbiddenHexMixinPlugin.Group> classified = ForbiddenHexMixinPlugin.classifiedMixins();
        List<String> errors = new ArrayList<>();
        for (String mixin : declared) {
            if (!classified.containsKey(mixin)) {
                errors.add("Unclassified mixin in forbidden_hex.mixins.json: " + mixin);
            }
        }
        for (String mixin : classified.keySet()) {
            if (!declared.contains(mixin)) {
                errors.add("Stale mixin entry in ForbiddenHexMixinPlugin not in forbidden_hex.mixins.json: " + mixin);
            }
        }
        check(errors.isEmpty(), "Mixin classification drift:\n  " + String.join("\n  ", errors));
        check(declared.size() == 89, "Expected 89 declared mixins, found " + declared.size());
        return declared.size();
    }

    private static void collectArray(JsonArray array, Set<String> out) {
        if (array == null) return;
        for (JsonElement element : array) {
            out.add(element.getAsString());
        }
    }

    private static void verifyConfigAndPluginBehavior() throws IOException {
        Path tempDir = Files.createTempDirectory("fh-mixin-compat-test-");
        try {
            // 1. Default template creation & auto conflict detection
            MixinCompatConfig defaultCfg = MixinCompatConfig.loadOrCreate(tempDir, key -> null);
            Path created = tempDir.resolve(MixinCompatConfig.FILE_NAME);
            check(Files.isRegularFile(created), "Default mixin config file should be created");
            check(defaultCfg.autoCompatDetect(), "auto_compat_detect should default to true");

            ForbiddenHexMixinPlugin plugin = new ForbiddenHexMixinPlugin();
            plugin.configureForTest(defaultCfg, Set.of());
            check(plugin.shouldApplyMixin("net.minecraft.client.main.Main",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "StartupMainMixin"),
                    "StartupMainMixin should apply cleanly with no conflicting mod");
            check(plugin.shouldApplyMixin("net.minecraft.world.entity.player.Player",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "WarhammerHeavyStrikeMixin"),
                    "WarhammerHeavyStrikeMixin should apply by default");

            // 2. Auto-skip startup presentation when FancyMenu is installed
            plugin.configureForTest(defaultCfg, Set.of("fancymenu"));
            check(!plugin.shouldApplyMixin("net.minecraft.client.main.Main",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "StartupMainMixin"),
                    "StartupMainMixin must auto-skip when fancymenu is loaded");
            check(!plugin.shouldApplyMixin("net.minecraftforge.client.loading.ForgeLoadingOverlay",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "StartupForgeOverlayMixin"),
                    "StartupForgeOverlayMixin must auto-skip when fancymenu is loaded");
            check(plugin.shouldApplyMixin("net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "LayeredNetherCarvingMixin"),
                    "Nether worldgen must remain unaffected by fancymenu");

            // 3. Explicit group=true overrides auto-compat skip
            Properties forceOnProps = new Properties();
            forceOnProps.setProperty("auto_compat_detect", "true");
            forceOnProps.setProperty("group.startup_presentation", "true");
            plugin.configureForTest(MixinCompatConfig.fromProperties(forceOnProps, k -> null), Set.of("fancymenu"));
            check(plugin.shouldApplyMixin("net.minecraft.client.main.Main",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "StartupMainMixin"),
                    "Explicit group.startup_presentation=true must override auto-compat skip");

            // 4. Group disable + per-mixin override + sysprop precedence
            Properties customProps = new Properties();
            customProps.setProperty("group.nether_worldgen", "false");
            customProps.setProperty("group.ember_worldgen", "false");
            customProps.setProperty("mixin.LowerNetherFungusMixin", "true");
            customProps.setProperty("mixin.AgaitolosHealthDataAccess", "false");
            customProps.setProperty("mixin.EmberNormalNoiseAccessor", "false");
            customProps.setProperty("mixin.EmberChunkSectionAccessor", "false");
            customProps.setProperty("mixin.BrewingEffectLifecycleMixin", "false");
            customProps.setProperty("mixin.AgaitolosRemovalMixin", "false");
            Map<String, String> sysProps = Map.of(
                    MixinCompatConfig.SYSPROP_PREFIX + "mixin.WarhammerHeavyStrikeMixin", "false"
            );
            plugin.configureForTest(MixinCompatConfig.fromProperties(customProps, sysProps::get), Set.of());
            check(!plugin.shouldApplyMixin("net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "LayeredNetherCarvingMixin"),
                    "group.nether_worldgen=false must disable LayeredNetherCarvingMixin");
            check(!plugin.shouldApplyMixin("net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "EmberChunkGenMixin"),
                    "group.ember_worldgen=false must disable EmberChunkGenMixin");
            check(plugin.shouldApplyMixin("net.minecraft.world.level.levelgen.synth.NormalNoise",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "EmberNormalNoiseAccessor"),
                    "ACCESSOR_LOCKED EmberNormalNoiseAccessor must never be disabled by config");
            check(plugin.shouldApplyMixin("net.minecraft.world.level.chunk.LevelChunkSection",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "EmberChunkSectionAccessor"),
                    "ACCESSOR_LOCKED EmberChunkSectionAccessor must never be disabled by config");
            check(plugin.shouldApplyMixin("net.minecraft.world.level.levelgen.feature.HugeFungusFeature",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "LowerNetherFungusMixin"),
                    "mixin.LowerNetherFungusMixin=true must override group.nether_worldgen=false");
            check(!plugin.shouldApplyMixin("net.minecraft.world.entity.player.Player",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "WarhammerHeavyStrikeMixin"),
                    "JVM sysprop must disable WarhammerHeavyStrikeMixin");
            // Structural accessor and mandatory Boss Health Guard mixins must remain locked
            check(plugin.shouldApplyMixin("net.minecraft.world.entity.LivingEntity",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "AgaitolosHealthDataAccess"),
                    "ACCESSOR_LOCKED mixin must never be disabled by config");
            check(plugin.shouldApplyMixin("net.minecraft.world.entity.LivingEntity",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "BrewingEffectLifecycleMixin"),
                    "BOSS_GUARD_LOCKED BrewingEffectLifecycleMixin must never be disabled by config");
            check(plugin.shouldApplyMixin("net.minecraft.world.entity.Entity",
                    ForbiddenHexMixinPlugin.MIXIN_PACKAGE_PREFIX + "AgaitolosRemovalMixin"),
                    "BOSS_GUARD_LOCKED AgaitolosRemovalMixin must never be disabled by config");
        } finally {
            Files.deleteIfExists(tempDir.resolve(MixinCompatConfig.FILE_NAME));
            Files.deleteIfExists(tempDir);
        }
    }

    private static void verifyBootstrapBytecodeIsolation(Path classesRoot) throws IOException {
        List<String> targets = List.of(
                "com/example/akaishi/forbidden/compat/ForbiddenHexMixinPlugin",
                "com/example/akaishi/forbidden/compat/MixinCompatConfig"
        );
        List<String> violations = new ArrayList<>();
        for (String target : targets) {
            Path primary = classesRoot.resolve(target + ".class");
            Path dir = primary.getParent();
            String simple = primary.getFileName().toString().replace(".class", "");
            try (var stream = Files.list(dir)) {
                List<Path> files = stream.filter(Files::isRegularFile)
                        .filter(p -> {
                            String n = p.getFileName().toString();
                            return n.equals(simple + ".class") || (n.startsWith(simple + "$") && n.endsWith(".class"));
                        }).toList();
                check(!files.isEmpty(), "Missing compiled class files for " + target);
                for (Path file : files) {
                    for (String ref : scanReferences(file)) {
                        for (String prefix : FORBIDDEN_BOOTSTRAP_PREFIXES) {
                            if (ref.startsWith(prefix)) {
                                violations.add(file.getFileName() + " references forbidden bootstrap class: " + ref);
                            }
                        }
                    }
                }
            }
        }
        check(violations.isEmpty(), "Mixin bootstrap classloading violations:\n  " + String.join("\n  ", violations));
    }

    private static Set<String> scanReferences(Path classFile) throws IOException {
        Set<String> types = new LinkedHashSet<>();
        try (InputStream in = Files.newInputStream(classFile)) {
            ClassReader reader = new ClassReader(in);
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                    recordInternal(types, superName);
                    if (interfaces != null) for (String i : interfaces) recordInternal(types, i);
                }

                @Override
                public FieldVisitor visitField(int access, String name, String desc, String sig, Object val) {
                    recordDesc(types, desc);
                    return null;
                }

                @Override
                public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                    recordMethodDesc(types, desc);
                    if (ex != null) for (String e : ex) recordInternal(types, e);
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override public void visitTypeInsn(int op, String type) { recordOperand(types, type); }
                        @Override public void visitFieldInsn(int op, String owner, String n, String d) {
                            recordOperand(types, owner);
                            recordDesc(types, d);
                        }
                        @Override public void visitMethodInsn(int op, String owner, String n, String d, boolean itf) {
                            recordOperand(types, owner);
                            recordMethodDesc(types, d);
                        }
                        @Override public void visitInvokeDynamicInsn(String n, String d, Handle bsm, Object... args) {
                            recordMethodDesc(types, d);
                            if (bsm != null) recordOperand(types, bsm.getOwner());
                            if (args != null) {
                                for (Object arg : args) {
                                    if (arg instanceof Type t) recordType(types, t);
                                    else if (arg instanceof Handle h) recordOperand(types, h.getOwner());
                                }
                            }
                        }
                        @Override public void visitLdcInsn(Object val) {
                            if (val instanceof Type t) recordType(types, t);
                        }
                        @Override public void visitTryCatchBlock(Label s, Label e, Label h, String type) {
                            recordInternal(types, type);
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return types;
    }

    private static void recordMethodDesc(Set<String> types, String desc) {
        if (desc == null || !desc.startsWith("(")) return;
        Type mt = Type.getMethodType(desc);
        for (Type arg : mt.getArgumentTypes()) recordType(types, arg);
        recordType(types, mt.getReturnType());
    }

    private static void recordDesc(Set<String> types, String desc) {
        if (desc != null && !desc.isEmpty()) recordType(types, Type.getType(desc));
    }

    private static void recordOperand(Set<String> types, String operand) {
        if (operand == null || operand.isEmpty()) return;
        if (operand.startsWith("[")) recordType(types, Type.getType(operand));
        else recordInternal(types, operand);
    }

    private static void recordType(Set<String> types, Type type) {
        if (type == null) return;
        if (type.getSort() == Type.ARRAY) recordType(types, type.getElementType());
        else if (type.getSort() == Type.OBJECT) recordInternal(types, type.getInternalName());
        else if (type.getSort() == Type.METHOD) {
            for (Type arg : type.getArgumentTypes()) recordType(types, arg);
            recordType(types, type.getReturnType());
        }
    }

    private static void recordInternal(Set<String> types, String name) {
        if (name != null && !name.isEmpty()) types.add(name);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError("MixinCompatSelfTest failed: " + message);
    }
}
