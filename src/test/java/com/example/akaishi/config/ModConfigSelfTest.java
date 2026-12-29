package com.example.akaishi.config;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Standalone self-test for the modular server config architecture:
 * <ol>
 *   <li>Verifies default values of all 6 config sections match original design baselines and reset cleanly;</li>
 *   <li>Verifies live tuning propagation in pure-logic consumers ({@link AgaitolosPace}, {@link AgaitolosScaling});</li>
 *   <li>Verifies via ASM bytecode scan that all 6 sections are registered in {@code ModConfig},
 *       all 6 tuned subsystems read their corresponding config section, and {@code com.example.akaishi.config.*}
 *       has zero client-only class references.</li>
 * </ol>
 */
public final class ModConfigSelfTest {
    private static final List<String> FORBIDDEN_CLIENT_PREFIXES = List.of(
            "net/minecraft/client/",
            "com/mojang/blaze3d/",
            "org/lwjgl/",
            "net/minecraftforge/client/"
    );

    private static final List<String> EXPECTED_SECTIONS = List.of(
            "com/example/akaishi/config/RitualConfig",
            "com/example/akaishi/config/SanityConfig",
            "com/example/akaishi/config/AltarConfig",
            "com/example/akaishi/config/CinematicsConfig",
            "com/example/akaishi/config/MagicConfig",
            "com/example/akaishi/config/BossConfig"
    );

    private static final Map<String, String> EXPECTED_SUBSYSTEM_READERS = buildExpectedReaders();

    private ModConfigSelfTest() {
    }

    private static Map<String, String> buildExpectedReaders() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("com/example/akaishi/forbidden/boss/agaitolos/AgaitolosScaling", "com/example/akaishi/config/BossConfig");
        map.put("com/example/akaishi/forbidden/boss/agaitolos/AgaitolosPace", "com/example/akaishi/config/BossConfig");
        map.put("com/example/akaishi/forbidden/magic/MagicPoolRegen", "com/example/akaishi/config/MagicConfig");
        map.put("com/example/akaishi/forbidden/magic/MagicHeatSettlement", "com/example/akaishi/config/MagicConfig");
        map.put("com/example/akaishi/forbidden/sanity/SanityKillReward", "com/example/akaishi/config/SanityConfig");
        map.put("com/example/akaishi/forbidden/sanity/shadow/ShadowCombat", "com/example/akaishi/config/SanityConfig");
        return Map.copyOf(map);
    }

    public static void main(String[] args) throws IOException {
        Path classesRoot = args.length > 0 ? Path.of(args[0]) : Path.of("build", "classes", "java", "main");
        if (!Files.isDirectory(classesRoot)) {
            throw new IllegalStateException("Compiled classes directory not found: " + classesRoot.toAbsolutePath());
        }

        verifySectionDefaultsAndReset();
        verifyBytecodeWiringAndSafety(classesRoot);
        System.out.println("ModConfigSelfTest: 6 server config sections + bytecode wiring + zero client references passed");
    }

    private static void verifySectionDefaultsAndReset() {
        // SanityConfig
        SanityConfig s = SanityConfig.INSTANCE;
        check("sanity".equals(s.sectionId()), "SanityConfig sectionId");
        check(s.enabled && s.darkLightCooldownTicks == 18_000 && s.netherRoofY == 128, "SanityConfig core defaults");
        check(s.killRewardHostileSan == 3.0f && s.killRewardShadowSan == 5.0f
                && s.killRewardTempSancRelief == 5.0f && s.killRewardDailySanCap == 30.0f, "SanityConfig kill defaults");
        check(s.shadowMeleeDamage == 4.0f && s.shadowBoltDamage == 3.0f
                && s.shadowMeleeCooldownTicks == 40 && s.shadowBoltCooldownTicks == 60, "SanityConfig shadow defaults");

        s.enabled = false;
        s.shadowMeleeDamage = 9.5f;
        s.resetDefaults();
        check(s.enabled && s.shadowMeleeDamage == 4.0f, "SanityConfig resetDefaults");

        // AltarConfig
        AltarConfig a = AltarConfig.INSTANCE;
        check("altar".equals(a.sectionId()), "AltarConfig sectionId");
        check(a.drainEnabled && a.drainRadius == 64 && a.newRecipeProgressMax == 800_000L, "AltarConfig defaults");
        a.drainRadius = 12;
        a.resetDefaults();
        check(a.drainRadius == 64, "AltarConfig resetDefaults");

        // RitualConfig
        RitualConfig r = RitualConfig.INSTANCE;
        check("ritual".equals(r.sectionId()), "RitualConfig sectionId");
        check(!r.excavationDiscardDrops && r.meteorBreakBlocks, "RitualConfig defaults");
        r.excavationDiscardDrops = true;
        r.meteorBreakBlocks = false;
        r.resetDefaults();
        check(!r.excavationDiscardDrops && r.meteorBreakBlocks, "RitualConfig resetDefaults");

        // MagicConfig
        MagicConfig m = MagicConfig.INSTANCE;
        check("magic".equals(m.sectionId()), "MagicConfig sectionId");
        check(m.poolRegenPerInterval == 10.0f && m.poolSleepRegenMultiplier == 3.0f
                && m.heatCoolingPerSecond == 10.0f && m.heatOverloadCoolingPerSecond == 25.0f, "MagicConfig defaults");
        m.heatCoolingPerSecond = 2.0f;
        m.resetDefaults();
        check(m.heatCoolingPerSecond == 10.0f, "MagicConfig resetDefaults");

        // CinematicsConfig
        CinematicsConfig c = CinematicsConfig.INSTANCE;
        check("cinematics".equals(c.sectionId()), "CinematicsConfig sectionId");
        check(c.skipPolicyOverride == com.example.akaishi.forbidden.cinematic.CinematicDefinition.SkipPolicyOverride.DEFINITION,
                "CinematicsConfig defaults");
        c.skipPolicyOverride = com.example.akaishi.forbidden.cinematic.CinematicDefinition.SkipPolicyOverride.ALWAYS;
        c.resetDefaults();
        check(c.skipPolicyOverride == com.example.akaishi.forbidden.cinematic.CinematicDefinition.SkipPolicyOverride.DEFINITION,
                "CinematicsConfig resetDefaults");

        // BossConfig
        BossConfig b = BossConfig.INSTANCE;
        check("boss".equals(b.sectionId()), "BossConfig sectionId");
        check(Math.abs(b.agaitolosDamagePerExtraPlayer - 0.15) < 1e-9 && b.agaitolosMaxScaledPlayers == 8
                && Math.abs(b.agaitolosMinionAttrPerExtraPlayer - 0.30) < 1e-9
                && b.agaitolosMinionExtraMeleePerPlayer == 1 && b.agaitolosMinionExtraRangedPerPlayer == 1
                && b.agaitolosMinionMaxMelee == 9 && b.agaitolosMinionMaxRanged == 9
                && Math.abs(b.agaitolosFallbackPlayerRadius - 64.0) < 1e-9
                && Math.abs(b.agaitolosPhase2MoveSpeed - 1.25) < 1e-9
                && Math.abs(b.agaitolosPhase3CooldownScale - 0.60) < 1e-9, "BossConfig defaults");

        // Live propagation in AgaitolosPace & AgaitolosScaling
        b.agaitolosDamagePerExtraPlayer = 0.25;
        b.agaitolosMaxScaledPlayers = 4;
        b.agaitolosMinionAttrPerExtraPlayer = 0.50;
        b.agaitolosMinionExtraMeleePerPlayer = 2;
        b.agaitolosMinionExtraRangedPerPlayer = 3;
        b.agaitolosMinionMaxMelee = 12;
        b.agaitolosMinionMaxRanged = 10;
        b.agaitolosFallbackPlayerRadius = 96.0;
        b.agaitolosPhase2MoveSpeed = 1.50;
        b.agaitolosPhase3CooldownScale = 0.50;
        check(Math.abs(com.example.akaishi.forbidden.boss.agaitolos.AgaitolosPace.moveSpeed(
                com.example.akaishi.forbidden.boss.agaitolos.AgaitolosPhase.PHASE_2) - 1.50) < 1e-9,
                "AgaitolosPace live phase2 moveSpeed propagation");
        check(Math.abs(com.example.akaishi.forbidden.boss.agaitolos.AgaitolosPace.cooldownScale(
                com.example.akaishi.forbidden.boss.agaitolos.AgaitolosPhase.PHASE_3) - 0.50) < 1e-9,
                "AgaitolosPace live phase3 cooldownScale propagation");
        check(com.example.akaishi.forbidden.boss.agaitolos.AgaitolosScaling.clampPlayerCount(7) == 4,
                "AgaitolosScaling live maxScaledPlayers clamp");
        check(Math.abs(com.example.akaishi.forbidden.boss.agaitolos.AgaitolosScaling.damageScale(7) - 1.75) < 1e-9,
                "AgaitolosScaling live damageScale propagation");
        check(Math.abs(com.example.akaishi.forbidden.boss.agaitolos.AgaitolosScaling.minionAttributeScale(7) - 2.50) < 1e-9,
                "AgaitolosScaling live minionAttributeScale propagation");
        check(com.example.akaishi.forbidden.boss.agaitolos.AgaitolosScaling.scaledMeleeMinionCount(5, 7) == 11,
                "AgaitolosScaling live melee minion count propagation");
        check(com.example.akaishi.forbidden.boss.agaitolos.AgaitolosScaling.scaledRangedMinionCount(5, 7) == 10,
                "AgaitolosScaling live ranged minion hardCap propagation");

        b.resetDefaults();
        check(Math.abs(b.agaitolosDamagePerExtraPlayer - 0.15) < 1e-9 && b.agaitolosMaxScaledPlayers == 8
                && Math.abs(b.agaitolosMinionAttrPerExtraPlayer - 0.30) < 1e-9
                && b.agaitolosMinionExtraMeleePerPlayer == 1 && b.agaitolosMinionExtraRangedPerPlayer == 1
                && b.agaitolosMinionMaxMelee == 9 && b.agaitolosMinionMaxRanged == 9
                && Math.abs(b.agaitolosFallbackPlayerRadius - 64.0) < 1e-9
                && Math.abs(com.example.akaishi.forbidden.boss.agaitolos.AgaitolosPace.moveSpeed(
                com.example.akaishi.forbidden.boss.agaitolos.AgaitolosPhase.PHASE_2) - 1.25) < 1e-9
                && Math.abs(com.example.akaishi.forbidden.boss.agaitolos.AgaitolosScaling.damageScale(5) - 1.60) < 1e-9
                && com.example.akaishi.forbidden.boss.agaitolos.AgaitolosScaling.scaledMeleeMinionCount(5, 6) == 9
                && com.example.akaishi.forbidden.boss.agaitolos.AgaitolosScaling.scaledRangedMinionCount(5, 1) == 5,
                "BossConfig resetDefaults");
    }

    private static void verifyBytecodeWiringAndSafety(Path classesRoot) throws IOException {
        List<String> failures = new ArrayList<>();

        Set<String> modConfigRefs = scanTypes(classesRoot.resolve("com/example/akaishi/config/ModConfig.class"));
        for (String section : EXPECTED_SECTIONS) {
            if (!modConfigRefs.contains(section)) {
                failures.add("ModConfig does not wire section: " + section);
            }
        }

        for (var entry : EXPECTED_SUBSYSTEM_READERS.entrySet()) {
            Path classFile = classesRoot.resolve(entry.getKey() + ".class");
            Set<String> refs = scanTypes(classFile);
            if (!refs.contains(entry.getValue())) {
                failures.add(entry.getKey() + " does not reference config section " + entry.getValue());
            }
        }

        Path configDir = classesRoot.resolve("com/example/akaishi/config");
        try (var stream = Files.list(configDir)) {
            List<Path> classFiles = stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".class")).toList();
            check(classFiles.size() >= 8, "Expected >= 8 compiled config class files, found " + classFiles.size());
            for (Path classFile : classFiles) {
                for (String ref : scanTypes(classFile)) {
                    for (String forbidden : FORBIDDEN_CLIENT_PREFIXES) {
                        if (ref.startsWith(forbidden)) {
                            failures.add(classFile.getFileName() + " references client class: " + ref);
                        }
                    }
                }
            }
        }

        check(failures.isEmpty(), "Bytecode verification failed:\n  " + String.join("\n  ", failures));
    }

    private static Set<String> scanTypes(Path classFile) throws IOException {
        if (!Files.isRegularFile(classFile)) {
            throw new IllegalStateException("Missing compiled class: " + classFile);
        }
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
        if (!condition) throw new AssertionError("ModConfigSelfTest failed: " + message);
    }
}
