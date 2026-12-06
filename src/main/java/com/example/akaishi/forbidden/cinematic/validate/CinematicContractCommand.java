package com.example.akaishi.forbidden.cinematic.validate;

import com.example.akaishi.forbidden.cinematic.CinematicDefinition;
import com.example.akaishi.forbidden.cinematic.CinematicDefinitionLoader;
import com.example.akaishi.forbidden.cinematic.CinematicEvent;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Entry point for the offline Gradle cinematicContractCheck task. */
public final class CinematicContractCommand {
    private CinematicContractCommand() {
    }

    public static void main(String[] args) {
        if (args.length < 3) {
            System.err.println("Usage: gradlew cinematicContractCheck --args=\"<cinematic-id> <boss-model-class> <render-geo-id>...\"");
            System.exit(2);
        }
        List<String> errors = new ArrayList<>();
        try {
            check(args, errors);
        } catch (IOException | RuntimeException ex) {
            errors.add(ex.toString());
        }
        if (!errors.isEmpty()) {
            errors.forEach(System.err::println);
            System.exit(1);
        }
        System.out.println(args[0] + ": cinematic contract passed");
    }

    private static void check(String[] args, List<String> errors) throws IOException {
        ResourceLocation id = new ResourceLocation(args[0]);
        List<Path> roots = new ArrayList<>();
        String extraResources = System.getProperty("forbiddenHex.cinematicResources");
        if (extraResources != null) {
            roots.add(Path.of(extraResources));
        }
        roots.add(Path.of("src/main/resources"));
        roots.add(Path.of("src/generated/resources"));
        String definitionPath = id.getNamespace() + "/cinematics/" + id.getPath() + ".json";
        JsonObject definitionJson = read(roots, "data/" + definitionPath);
        JsonObject presentationJson = read(roots, "assets/" + definitionPath);
        var definition = CinematicDefinitionLoader.parseDefinition(id, definitionJson);
        var presentation = CinematicDefinitionLoader.parsePresentation(id, presentationJson);

        ResourceLocation animation = definition.animation();
        if (!animation.getPath().startsWith("animations/")) {
            animation = animation.withPath("animations/" + animation.getPath() + ".animation.json");
        }
        JsonObject clips = readAsset(roots, animation);
        JsonObject stage = readAsset(roots, presentation.geo());
        Map<String, JsonObject> renderGeos = new LinkedHashMap<>();
        for (int index = 2; index < args.length; index++) {
            var geo = new ResourceLocation(args[index]);
            renderGeos.put(geo.toString(), readAsset(roots, geo));
        }

        try {
            CinematicContractCheck.checkBossModel(CinematicContractCommand.class.getClassLoader(), args[1]);
        } catch (IOException | IllegalArgumentException ex) {
            errors.add(ex.getMessage());
        }
        errors.addAll(CinematicContractCheck.check(id, definitionJson, presentationJson, stage, clips, renderGeos));
        checkReferences(roots, definition, presentation, errors);
    }

    private static void checkReferences(List<Path> roots, CinematicDefinition definition,
                                        CinematicDefinition.Presentation presentation, List<String> errors) throws IOException {
        if (!presentation.subtitles().isEmpty()) {
            for (String locale : List.of("zh_cn", "en_us")) {
                String path = "assets/" + definition.id().getNamespace() + "/lang/" + locale + ".json";
                JsonObject keys = new JsonObject();
                for (Path root : roots) {
                    Path file = root.resolve(path);
                    if (Files.isRegularFile(file)) {
                        read(file).entrySet().forEach(entry -> keys.add(entry.getKey(), entry.getValue()));
                    }
                }
                for (var subtitle : presentation.subtitles()) {
                    if (!keys.has(subtitle.key())) {
                        errors.add(path + ": missing subtitle key " + subtitle.key());
                    }
                }
            }
        }
        Set<ResourceLocation> sounds = new LinkedHashSet<>();
        addSounds(sounds, definition.events());
        definition.branches().values().forEach(branch -> addSounds(sounds, branch.events()));
        presentation.music().ifPresent(music -> sounds.add(music.sound()));

        Map<String, JsonObject> soundTables = new HashMap<>();
        for (ResourceLocation sound : sounds) {
            String namespace = sound.getNamespace();
            String path = "assets/" + namespace + "/sounds.json";
            if (!soundTables.containsKey(namespace)) {
                try {
                    soundTables.put(namespace, read(roots, path));
                } catch (IOException ignored) {
                    soundTables.put(namespace, new JsonObject());
                }
            }
            if (!soundTables.get(namespace).has(sound.getPath())) {
                errors.add(path + ": missing sound ID " + sound);
            }
        }
    }

    private static void addSounds(Set<ResourceLocation> sounds, List<CinematicEvent> events) {
        for (CinematicEvent event : events) {
            if (event.type() == CinematicEvent.Type.SOUND) {
                sounds.add(new ResourceLocation(event.parameters().get("sound").getAsString()));
            }
        }
    }

    private static JsonObject readAsset(List<Path> roots, ResourceLocation resource) throws IOException {
        return read(roots, "assets/" + resource.getNamespace() + "/" + resource.getPath());
    }

    private static JsonObject read(List<Path> roots, String relativePath) throws IOException {
        if (relativePath.contains("..")) {
            throw new IllegalArgumentException("Invalid resource path " + relativePath);
        }
        for (Path root : roots) {
            Path file = root.resolve(relativePath);
            if (Files.isRegularFile(file)) {
                return read(file);
            }
        }
        throw new IOException("Missing source resource " + relativePath);
    }

    private static JsonObject read(Path file) throws IOException {
        try (Reader reader = Files.newBufferedReader(file)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException(file + ": " + ex.getMessage(), ex);
        }
    }
}
