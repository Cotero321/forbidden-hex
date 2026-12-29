package com.example.akaishi.forbidden;

import com.google.gson.JsonParser;
import org.objectweb.asm.AnnotationVisitor;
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
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Standalone ASM bytecode hygiene test for the built release jar:
 * <ol>
 *   <li>Verifies zero {@code @GameTestHolder} / {@code @GameTest} classes are packaged into the release jar;</li>
 *   <li>Verifies zero dev-only Probe / ClientReview / SceneTest / SmokeTest / VfxGallery / ActionPlaybackCheck classes
 *       are packaged into the release jar;</li>
 *   <li>Verifies every remaining {@code com/example/akaishi/**} class inside the release jar has zero dangling
 *       bytecode references to any excluded dev/test class.</li>
 * </ol>
 */
public final class ReleaseJarHygieneSelfTest {
    private static final String MOD_PREFIX = "com/example/akaishi/";
    private static final Set<String> FORBIDDEN_ANNOTATIONS = Set.of(
            "Lnet/minecraftforge/gametest/GameTestHolder;",
            "Lnet/minecraft/gametest/framework/GameTest;"
    );
    private static final Pattern FORBIDDEN_LEGACY_WORLDGEN_ENTRY = Pattern.compile(
            "^data/(?:forbidden_hex/(?:"
                    + "worldgen/(?:world_preset|noise_settings)/dual_layer_nether_[^/]*\\.json"
                    + "|worldgen/(?:structure|structure_set)/(?:palace_partition_g|t1_passage_g)[^/]*\\.json"
                    + "|worldgen/(?:biome|configured_feature|placed_feature|density_function|noise)/nether/.*\\.json"
                    + "|forge/biome_modifier/move_upper_population\\.json"
                    + "|tags/worldgen/biome/(?:nether_g11[^/]*/.*|has_(?:palace_partition|t1_passage)_g[^/]*\\.json|(?:ecological|upper|lower)_nether\\.json)"
                    + ")|minecraft/(?:tags/worldgen/biome/is_nether|worldgen/world_preset/normal)\\.json)$"
    );
    private static final Pattern FORBIDDEN_LEGACY_WORLDGEN_REF = Pattern.compile(
            "dual_layer_nether_\\w+"
                    + "|forbidden_hex:nether/"
                    + "|nether_g11\\w*/"
                    + "|has_(?:palace_partition|t1_passage)_g\\w+"
                    + "|\\bp0_(?:ash_plain|cinder_hills)\\b"
    );

    private ReleaseJarHygieneSelfTest() {
    }

    public static void main(String[] args) throws IOException {
        Path jarPath = args.length > 0 ? Path.of(args[0]) : findReleaseJar(Path.of("build", "libs"));
        if (!Files.isRegularFile(jarPath)) {
            throw new IllegalStateException("Release jar not found: " + jarPath.toAbsolutePath());
        }

        Set<String> presentModClasses = new LinkedHashSet<>();
        Map<String, Set<String>> referencesByClass = new LinkedHashMap<>();
        List<String> violations = new ArrayList<>();
        int totalClasses = 0;
        int checkedDataJsons = 0;

        try (JarFile jar = new JarFile(jarPath.toFile())) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.startsWith("data/") && name.endsWith(".json")) {
                    checkedDataJsons++;
                    if (FORBIDDEN_LEGACY_WORLDGEN_ENTRY.matcher(name).matches()) {
                        violations.add("Legacy worldgen data file present in release jar: " + name);
                    }
                    try (InputStream in = jar.getInputStream(entry)) {
                        String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                        if (name.contains("/worldgen/") || name.endsWith("is_nether.json")) {
                            try {
                                JsonParser.parseString(text);
                            } catch (RuntimeException badJson) {
                                violations.add("Invalid worldgen JSON in release jar: " + name + " (" + badJson.getMessage() + ")");
                            }
                        }
                        Matcher m = FORBIDDEN_LEGACY_WORLDGEN_REF.matcher(text);
                        if (m.find()) {
                            violations.add("Dangling legacy worldgen reference in " + name + ": " + m.group());
                        }
                    }
                    continue;
                }
                if (!name.endsWith(".class") || !name.startsWith(MOD_PREFIX)) {
                    continue;
                }
                totalClasses++;
                String internalName = name.substring(0, name.length() - ".class".length());
                presentModClasses.add(internalName);

                if (isForbiddenDevClassName(internalName)) {
                    violations.add("Forbidden dev/test class present in release jar: " + internalName);
                }

                try (InputStream in = jar.getInputStream(entry)) {
                    ScanResult result = scanClass(in);
                    if (result.hasGameTestAnnotation) {
                        violations.add("Class carries @GameTest/@GameTestHolder in release jar: " + internalName);
                    }
                    referencesByClass.put(internalName, result.modReferences);
                }
            }
        }

        if (totalClasses < 1000) {
            throw new AssertionError("Unexpectedly few mod classes in release jar (" + totalClasses + "): " + jarPath);
        }

        // Verify no remaining production class references any stripped dev/test class
        for (var entry : referencesByClass.entrySet()) {
            String owner = entry.getKey();
            for (String target : entry.getValue()) {
                if (isForbiddenDevClassName(target)) {
                    violations.add("Production class " + owner + " references stripped dev/test class: " + target);
                } else if (!presentModClasses.contains(target)) {
                    violations.add("Production class " + owner + " has dangling reference to missing mod class: " + target);
                }
            }
        }

        if (!violations.isEmpty()) {
            StringBuilder report = new StringBuilder("ReleaseJarHygieneSelfTest FAILED (")
                    .append(violations.size()).append(" violation(s)) on ")
                    .append(jarPath.getFileName()).append(":\n");
            for (int i = 0; i < Math.min(30, violations.size()); i++) {
                report.append("  - ").append(violations.get(i)).append('\n');
            }
            if (violations.size() > 30) {
                report.append("  ... and ").append(violations.size() - 30).append(" more\n");
            }
            throw new AssertionError(report.toString());
        }

        System.out.println("ReleaseJarHygieneSelfTest: " + jarPath.getFileName() + " verified ("
                + totalClasses + " mod classes, " + checkedDataJsons
                + " data jsons, 0 GameTests, 0 dev probes, 0 legacy worldgen, 0 dangling references)");
    }

    private static Path findReleaseJar(Path libsDir) throws IOException {
        if (!Files.isDirectory(libsDir)) {
            throw new IllegalStateException("Libs directory not found: " + libsDir.toAbsolutePath());
        }
        try (var stream = Files.list(libsDir)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString();
                        return n.startsWith("forbidden-hex-") && n.endsWith(".jar") && !n.endsWith("-slim.jar");
                    })
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("No release jar found in " + libsDir.toAbsolutePath()));
        }
    }

    private static boolean isForbiddenDevClassName(String internalName) {
        String simple = internalName.substring(internalName.lastIndexOf('/') + 1);
        int dollar = simple.indexOf('$');
        String top = dollar >= 0 ? simple.substring(0, dollar) : simple;
        if (top.contains("GameTest")) {
            return true;
        }
        return top.equals("AgaitolosActionPlaybackCheck")
                || top.equals("ClientAudioPreviewCommand")
                || top.equals("ClientSanityVisualSceneTest")
                || top.equals("ClientSpellCircleSceneTest")
                || top.equals("ClientSpellVfxGallery")
                || top.equals("ClientVisualSceneTest")
                || top.equals("ClientVisualSmokeTest")
                || top.equals("ClientWardVisualReview")
                || (top.startsWith("Nether") && (top.endsWith("ClientReview") || top.endsWith("ServerProbe")))
                || (top.startsWith("ThroneHallSeal") && top.endsWith("Probe"));
    }

    private static final class ScanResult {
        boolean hasGameTestAnnotation;
        final Set<String> modReferences = new LinkedHashSet<>();
    }

    private static ScanResult scanClass(InputStream in) throws IOException {
        ScanResult result = new ScanResult();
        ClassReader reader = new ClassReader(in);
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public void visit(int version, int access, String name, String signature,
                              String superName, String[] interfaces) {
                recordInternal(result.modReferences, superName);
                if (interfaces != null) {
                    for (String iface : interfaces) recordInternal(result.modReferences, iface);
                }
            }

            @Override
            public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                if (FORBIDDEN_ANNOTATIONS.contains(descriptor)) {
                    result.hasGameTestAnnotation = true;
                }
                return null;
            }

            @Override
            public FieldVisitor visitField(int access, String name, String descriptor,
                                           String signature, Object value) {
                recordDescriptor(result.modReferences, descriptor);
                return null;
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                                             String signature, String[] exceptions) {
                recordMethodDescriptor(result.modReferences, descriptor);
                if (exceptions != null) {
                    for (String ex : exceptions) recordInternal(result.modReferences, ex);
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                        if (FORBIDDEN_ANNOTATIONS.contains(desc)) {
                            result.hasGameTestAnnotation = true;
                        }
                        return null;
                    }

                    @Override
                    public void visitTypeInsn(int opcode, String type) {
                        recordTypeOperand(result.modReferences, type);
                    }

                    @Override
                    public void visitFieldInsn(int opcode, String owner, String fieldName, String desc) {
                        recordTypeOperand(result.modReferences, owner);
                        recordDescriptor(result.modReferences, desc);
                    }

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String methodName,
                                                String desc, boolean isInterface) {
                        recordTypeOperand(result.modReferences, owner);
                        recordMethodDescriptor(result.modReferences, desc);
                    }

                    @Override
                    public void visitInvokeDynamicInsn(String indyName, String desc,
                                                       Handle bsm, Object... bsmArgs) {
                        recordMethodDescriptor(result.modReferences, desc);
                        recordHandle(result.modReferences, bsm);
                        if (bsmArgs != null) {
                            for (Object arg : bsmArgs) recordConstant(result.modReferences, arg);
                        }
                    }

                    @Override
                    public void visitLdcInsn(Object value) {
                        recordConstant(result.modReferences, value);
                    }

                    @Override
                    public void visitMultiANewArrayInsn(String desc, int numDimensions) {
                        recordDescriptor(result.modReferences, desc);
                    }

                    @Override
                    public void visitTryCatchBlock(Label start, Label end, Label handler, String type) {
                        recordInternal(result.modReferences, type);
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return result;
    }

    private static void recordConstant(Set<String> types, Object value) {
        if (value instanceof Type type) recordType(types, type);
        else if (value instanceof Handle handle) recordHandle(types, handle);
    }

    private static void recordHandle(Set<String> types, Handle handle) {
        if (handle == null) return;
        recordTypeOperand(types, handle.getOwner());
        String desc = handle.getDesc();
        if (desc != null) {
            if (desc.startsWith("(")) recordMethodDescriptor(types, desc);
            else recordDescriptor(types, desc);
        }
    }

    private static void recordMethodDescriptor(Set<String> types, String desc) {
        if (desc == null || !desc.startsWith("(")) return;
        Type methodType = Type.getMethodType(desc);
        for (Type arg : methodType.getArgumentTypes()) recordType(types, arg);
        recordType(types, methodType.getReturnType());
    }

    private static void recordDescriptor(Set<String> types, String desc) {
        if (desc == null || desc.isEmpty()) return;
        recordType(types, Type.getType(desc));
    }

    private static void recordTypeOperand(Set<String> types, String operand) {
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

    private static void recordInternal(Set<String> types, String internalName) {
        if (internalName != null && internalName.startsWith(MOD_PREFIX)) {
            types.add(internalName);
        }
    }
}
