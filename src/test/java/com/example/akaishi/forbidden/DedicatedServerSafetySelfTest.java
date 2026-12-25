package com.example.akaishi.forbidden;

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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Standalone ASM bytecode self-test verifying dedicated-server safety:
 * none of the audited server/common entrypoints, S2C network channels, menu registrars,
 * or armor items may reference client-only Minecraft/OpenGL/Forge-client classes in their
 * compiled bytecode (including synthetic lambda methods and inner classes).
 */
public final class DedicatedServerSafetySelfTest {
    private static final List<String> FORBIDDEN_CLIENT_PREFIXES = List.of(
            "net/minecraft/client/",
            "com/mojang/blaze3d/",
            "org/lwjgl/",
            "net/minecraftforge/client/event/",
            "net/minecraftforge/client/gui/",
            "net/minecraftforge/client/model/"
    );

    private static final List<String> FORBIDDEN_MOD_CLIENT_TARGETS = List.of(
            "com/example/akaishi/forbidden/forge/client/cinematic/AgaitolosPrelude",
            "com/example/akaishi/forbidden/forge/boss/agaitolos/AgaitolosIntroClientFx",
            "com/example/akaishi/forbidden/forge/client/worldgen/EmberGl43ComputeBackend",
            "com/example/akaishi/forbidden/menu/AkaishiInscriptionTableScreen",
            "com/example/akaishi/forbidden/menu/AkaishiMotherAltarScreen",
            "com/example/akaishi/forbidden/menu/SourceAltarScreen"
    );

    private static final List<String> AUDITED_CLASSES = List.of(
            "com/example/akaishi/forbidden/AkaishiForbiddenMod",
            "com/example/akaishi/forbidden/forge/AkaishiForbiddenModForge",
            "com/example/akaishi/forbidden/menu/AkaishiForbiddenMenuRegs",
            "com/example/akaishi/forbidden/sanity/SanitySyncS2C",
            "com/example/akaishi/forbidden/sanity/ClientSanityData",
            "com/example/akaishi/forbidden/magic/MagicSyncS2C",
            "com/example/akaishi/forbidden/magic/ClientMagicData",
            "com/example/akaishi/forbidden/magic/cast/MagicCastStateS2C",
            "com/example/akaishi/forbidden/magic/ClientCastState",
            "com/example/akaishi/forbidden/nether/PalaceMusicSync",
            "com/example/akaishi/effect/ScreenFlashS2C",
            "com/example/akaishi/effect/ScreenFlashClient",
            "com/example/akaishi/forbidden/boss/agaitolos/AgaitolosIntroCueS2C",
            "com/example/akaishi/forbidden/boss/agaitolos/arena/AgaitolosPreludeSync",
            "com/example/akaishi/forbidden/armor/EmberNetherArmorItem",
            "com/example/akaishi/forbidden/armor/ForgedGeoArmorItem",
            "com/example/akaishi/forbidden/action/net/ActionNetwork",
            "com/example/akaishi/forbidden/sound/composer/ModSoundRouter",
            "com/example/akaishi/forbidden/magic/ancient/AncientSpellFx",
            "com/example/akaishi/forbidden/magic/rework/ReworkCastFx",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberWorldgenProfiler",
            "com/example/akaishi/forbidden/nether/worldgen/compute/C2MECompatBridge",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberNoiseSnapshots",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberTerrainProfile",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberNoiseExtractor",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberChunkData",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberCpuFastPath",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberDirectChunkWriter",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberPrecomputedChunkCache",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberColumnClimateCache",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberColumnProbe",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberComputeBackend",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberLatticePayload",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberBatchCoordinator",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberChunkPrefetcher",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberComputeService",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberPerfCommand"
    );

    private DedicatedServerSafetySelfTest() {
    }

    public static void main(String[] args) throws IOException {
        Path classesRoot = args.length > 0
                ? Path.of(args[0])
                : Path.of("build", "classes", "java", "main");
        if (!Files.isDirectory(classesRoot)) {
            throw new IllegalStateException("Compiled classes directory not found: " + classesRoot.toAbsolutePath());
        }

        List<String> failures = new ArrayList<>();
        int scannedFiles = 0;

        for (String internalName : AUDITED_CLASSES) {
            List<Path> family = collectClassFamily(classesRoot, internalName);
            if (family.isEmpty()) {
                failures.add("Missing compiled class for audited target: " + internalName);
                continue;
            }
            for (Path classFile : family) {
                scannedFiles++;
                Set<String> referencedTypes = scanReferencedInternalNames(classFile);
                String relClass = classesRoot.relativize(classFile).toString().replace('\\', '/');
                for (String type : referencedTypes) {
                    if (isForbiddenClientType(type)) {
                        failures.add(relClass + " references forbidden client type: " + type);
                    }
                    if (FORBIDDEN_MOD_CLIENT_TARGETS.contains(type)) {
                        failures.add(relClass + " leaks mod client class: " + type);
                    }
                }
            }
        }

        if (!failures.isEmpty()) {
            StringBuilder report = new StringBuilder("DedicatedServerSafetySelfTest FAILED (")
                    .append(failures.size()).append(" violation(s)):\n");
            for (String failure : failures) {
                report.append("  - ").append(failure).append('\n');
            }
            throw new AssertionError(report.toString());
        }

        System.out.println("DedicatedServerSafetySelfTest: " + AUDITED_CLASSES.size()
                + " audited targets (" + scannedFiles + " class files) passed with 0 client references");
    }

    private static List<Path> collectClassFamily(Path classesRoot, String internalName) throws IOException {
        Path primary = classesRoot.resolve(internalName + ".class");
        Path dir = primary.getParent();
        if (dir == null || !Files.isDirectory(dir)) {
            return List.of();
        }
        String baseName = primary.getFileName().toString();
        String simpleName = baseName.substring(0, baseName.length() - ".class".length());
        String nestedPrefix = simpleName + "$";
        List<Path> found = new ArrayList<>();
        try (Stream<Path> entries = Files.list(dir)) {
            entries.filter(Files::isRegularFile).forEach(path -> {
                String name = path.getFileName().toString();
                if (name.equals(baseName) || (name.startsWith(nestedPrefix) && name.endsWith(".class"))) {
                    found.add(path);
                }
            });
        }
        found.sort(Path::compareTo);
        return found;
    }

    private static boolean isForbiddenClientType(String internalName) {
        for (String prefix : FORBIDDEN_CLIENT_PREFIXES) {
            if (internalName.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> scanReferencedInternalNames(Path classFile) throws IOException {
        Set<String> types = new LinkedHashSet<>();
        try (InputStream in = Files.newInputStream(classFile)) {
            ClassReader reader = new ClassReader(in);
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public void visit(int version, int access, String name, String signature,
                                  String superName, String[] interfaces) {
                    recordInternal(types, superName);
                    if (interfaces != null) {
                        for (String iface : interfaces) {
                            recordInternal(types, iface);
                        }
                    }
                }

                @Override
                public FieldVisitor visitField(int access, String name, String descriptor,
                                               String signature, Object value) {
                    recordDescriptor(types, descriptor);
                    return null;
                }

                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    recordMethodDescriptor(types, descriptor);
                    if (exceptions != null) {
                        for (String ex : exceptions) {
                            recordInternal(types, ex);
                        }
                    }
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitTypeInsn(int opcode, String type) {
                            recordTypeOperand(types, type);
                        }

                        @Override
                        public void visitFieldInsn(int opcode, String owner, String fieldName, String desc) {
                            recordTypeOperand(types, owner);
                            recordDescriptor(types, desc);
                        }

                        @Override
                        public void visitMethodInsn(int opcode, String owner, String methodName,
                                                    String desc, boolean isInterface) {
                            recordTypeOperand(types, owner);
                            recordMethodDescriptor(types, desc);
                        }

                        @Override
                        public void visitInvokeDynamicInsn(String indyName, String desc,
                                                           Handle bsm, Object... bsmArgs) {
                            recordMethodDescriptor(types, desc);
                            recordHandle(types, bsm);
                            if (bsmArgs != null) {
                                for (Object arg : bsmArgs) {
                                    recordConstant(types, arg);
                                }
                            }
                        }

                        @Override
                        public void visitLdcInsn(Object value) {
                            recordConstant(types, value);
                        }

                        @Override
                        public void visitMultiANewArrayInsn(String desc, int numDimensions) {
                            recordDescriptor(types, desc);
                        }

                        @Override
                        public void visitTryCatchBlock(Label start, Label end, Label handler, String type) {
                            recordInternal(types, type);
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return types;
    }

    private static void recordConstant(Set<String> types, Object value) {
        if (value instanceof Type type) {
            recordType(types, type);
        } else if (value instanceof Handle handle) {
            recordHandle(types, handle);
        }
    }

    private static void recordHandle(Set<String> types, Handle handle) {
        if (handle == null) return;
        recordTypeOperand(types, handle.getOwner());
        String desc = handle.getDesc();
        if (desc != null) {
            if (desc.startsWith("(")) {
                recordMethodDescriptor(types, desc);
            } else {
                recordDescriptor(types, desc);
            }
        }
    }

    private static void recordMethodDescriptor(Set<String> types, String desc) {
        if (desc == null || !desc.startsWith("(")) return;
        Type methodType = Type.getMethodType(desc);
        for (Type arg : methodType.getArgumentTypes()) {
            recordType(types, arg);
        }
        recordType(types, methodType.getReturnType());
    }

    private static void recordDescriptor(Set<String> types, String desc) {
        if (desc == null || desc.isEmpty()) return;
        recordType(types, Type.getType(desc));
    }

    private static void recordTypeOperand(Set<String> types, String operand) {
        if (operand == null || operand.isEmpty()) return;
        if (operand.startsWith("[")) {
            recordType(types, Type.getType(operand));
        } else {
            recordInternal(types, operand);
        }
    }

    private static void recordType(Set<String> types, Type type) {
        if (type == null) return;
        if (type.getSort() == Type.ARRAY) {
            recordType(types, type.getElementType());
        } else if (type.getSort() == Type.OBJECT) {
            recordInternal(types, type.getInternalName());
        } else if (type.getSort() == Type.METHOD) {
            for (Type arg : type.getArgumentTypes()) {
                recordType(types, arg);
            }
            recordType(types, type.getReturnType());
        }
    }

    private static void recordInternal(Set<String> types, String internalName) {
        if (internalName != null && !internalName.isEmpty()) {
            types.add(internalName);
        }
    }
}
