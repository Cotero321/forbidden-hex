package com.example.akaishi.forbidden.compat;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.function.Function;

/**
 * Early bootstrap Mixin compatibility configuration ({@code config/forbidden_hex-mixins.properties}).
 *
 * <p>Uses only JDK standard library classes so it can safely run inside {@code IMixinConfigPlugin}
 * before Minecraft or Forge config systems initialize. Supports tri-state toggles
 * ({@code auto} / {@code true} / {@code false}):
 * <ul>
 *   <li>Feature-group toggles ({@code group.<name>=auto|true|false});</li>
 *   <li>Optional third-party compatibility bridge toggles ({@code compat.<name>=true|false});</li>
 *   <li>Automatic conflict avoidance ({@code auto_compat_detect=true|false});</li>
 *   <li>Emergency per-mixin overrides ({@code mixin.<SimpleName>=true|false});</li>
 *   <li>JVM system property overrides ({@code -Dforbidden_hex.mixin.<key>=auto|true|false}) taking highest precedence.</li>
 * </ul>
 */
public final class MixinCompatConfig {
    public static final String FILE_NAME = "forbidden_hex-mixins.properties";
    public static final String SYSPROP_PREFIX = "forbidden_hex.mixin.";
    public static final String AUTO_COMPAT_DETECT_KEY = "auto_compat_detect";

    public enum Toggle {
        AUTO,
        TRUE,
        FALSE
    }

    public enum Decision {
        ALLOW,
        DISABLED_BY_GROUP_FLAG,
        DISABLED_BY_MIXIN_FLAG,
        SKIPPED_AUTO_COMPAT
    }

    private static final String DEFAULT_TEMPLATE = """
            # Forbidden Hex - Early Mixin Compatibility Config
            # Evaluated during Mixin bootstrap BEFORE Forge configs load. Restart the game after editing.
            # Any key can also be overridden via JVM flag: -Dforbidden_hex.mixin.<key>=auto|true|false
            #
            # Priority (highest to lowest):
            #   1. JVM system property: -Dforbidden_hex.mixin.mixin.<MixinSimpleName>=false
            #   2. Config file entry:   mixin.<MixinSimpleName>=false
            #   3. Group / compat flag: group.<groupName>=false|true|auto  (or compat.<bridgeName>=false)
            #   4. Automatic modpack conflict avoidance (when group=auto and auto_compat_detect=true)
            #
            # Note: Structural @Accessor/@Invoker mixins and mandatory Boss Health Guard mixins are locked
            # and cannot be disabled because compiled mod code and boss protection invariants depend on them.

            # Automatically skip known high-conflict cosmetic mixins (e.g. startup overlay when FancyMenu is installed)
            auto_compat_detect=true

            # --- High-conflict presentation & worldgen groups ---
            # Custom loading/startup ritual overlay (4 mixins; auto = skip if FancyMenu/DrippyLoadingScreen is present)
            group.startup_presentation=auto
            # Dual-layer Nether carving, roof structure relocation & lower decoration hooks (7 mixins)
            group.nether_worldgen=auto
            # Ember dimension terrain, surface, fluid & portal travel hooks (6 mixins)
            group.ember_worldgen=auto
            # Nether ambient lightmap tinting (1 client mixin; safe to disable with custom lighting mods)
            group.nether_ambience=auto

            # --- Client presentation & audio groups ---
            group.client_cinematics=auto
            group.client_visuals=auto
            group.client_audio=auto

            # --- Gameplay & combat groups (disabling may reduce mod mechanics) ---
            # Warhammer heavy strike, food exhaustion & armor effect/wear hooks (4 mixins)
            group.combat_weapon=auto
            # Brewing cloud immunity, fluid walking, perception, jump/sprint/sleep hooks (7 mixins)
            group.brewing_mechanics=auto
            # Word-magic rework & ancient spell combat hooks (11 mixins)
            group.magic_hooks=auto
            # Ritual curses, horse input & source altar block watchers (6 mixins)
            group.world_mechanics=auto

            # --- Optional third-party mod compatibility bridges ---
            compat.fantasy_ending_health=auto
            compat.blueprint_biome_source=auto

            # --- Emergency per-mixin overrides (uncomment and set false to isolate a specific crash) ---
            # mixin.WarhammerHeavyStrikeMixin=false
            # mixin.NetherAmbientLightmapMixin=false
            """;

    private final Map<String, Toggle> flags;

    private MixinCompatConfig(Map<String, Toggle> flags) {
        this.flags = Collections.unmodifiableMap(flags);
    }

    public static MixinCompatConfig defaults() {
        return new MixinCompatConfig(Map.of());
    }

    /** Loads {@code <configDir>/forbidden_hex-mixins.properties}, creating a documented default file if absent. */
    public static MixinCompatConfig loadOrCreate(Path configDir) {
        return loadOrCreate(configDir, System::getProperty);
    }

    static MixinCompatConfig loadOrCreate(Path configDir, Function<String, String> systemProperties) {
        Properties props = new Properties();
        if (configDir != null) {
            Path file = configDir.resolve(FILE_NAME);
            if (!Files.exists(file)) {
                try {
                    Files.createDirectories(configDir);
                    Files.writeString(file, DEFAULT_TEMPLATE, StandardCharsets.UTF_8);
                } catch (IOException ignored) {
                    // Read-only filesystem or sandboxed environment: fall back to in-memory defaults.
                }
            }
            if (Files.isRegularFile(file)) {
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    props.load(reader);
                } catch (IOException ignored) {
                    // Malformed or unreadable file: continue safely with defaults + sysprops.
                }
            }
        }
        return fromProperties(props, systemProperties);
    }

    static MixinCompatConfig fromProperties(Properties fileProps, Function<String, String> systemProperties) {
        Map<String, Toggle> parsed = new LinkedHashMap<>();
        if (fileProps != null) {
            for (String key : fileProps.stringPropertyNames()) {
                String normalized = key.trim();
                Toggle toggle = parseToggle(fileProps.getProperty(key));
                if (!normalized.isEmpty() && toggle != null) {
                    parsed.put(normalized, toggle);
                }
            }
        }
        if (systemProperties != null) {
            Set<String> candidateKeys = new LinkedHashSet<>(parsed.keySet());
            candidateKeys.add(AUTO_COMPAT_DETECT_KEY);
            for (ForbiddenHexMixinPlugin.Group group : ForbiddenHexMixinPlugin.Group.values()) {
                if (group.configKey() != null) {
                    candidateKeys.add(group.configKey());
                }
            }
            for (String mixinKey : ForbiddenHexMixinPlugin.allManagedSimpleNames()) {
                candidateKeys.add("mixin." + mixinKey);
            }
            for (String key : candidateKeys) {
                Toggle sys = parseToggle(systemProperties.apply(SYSPROP_PREFIX + key));
                if (sys != null) {
                    parsed.put(key, sys);
                }
            }
        }
        return new MixinCompatConfig(parsed);
    }

    public boolean autoCompatDetect() {
        return flags.getOrDefault(AUTO_COMPAT_DETECT_KEY, Toggle.TRUE) != Toggle.FALSE;
    }

    /** Returns the configured toggle for {@code key}, defaulting to {@link Toggle#AUTO}. */
    public Toggle toggle(String key) {
        Objects.requireNonNull(key, "key");
        return flags.getOrDefault(key, Toggle.AUTO);
    }

    /** Returns the explicit boolean override ({@code true}/{@code false}), or {@code null} for {@code auto}/absent. */
    public Boolean explicitFlag(String key) {
        Toggle value = toggle(key);
        return switch (value) {
            case TRUE -> Boolean.TRUE;
            case FALSE -> Boolean.FALSE;
            case AUTO -> null;
        };
    }

    /**
     * Resolves whether a mixin should be applied given its group, simple name, and any detected conflicting mod.
     */
    public Decision evaluate(ForbiddenHexMixinPlugin.Group group, String simpleName, String autoSkipConflictMod) {
        if (group.isLocked()) {
            return Decision.ALLOW;
        }
        Toggle perMixin = toggle("mixin." + simpleName);
        if (perMixin == Toggle.FALSE) {
            return Decision.DISABLED_BY_MIXIN_FLAG;
        }
        if (perMixin == Toggle.TRUE) {
            return Decision.ALLOW;
        }
        String groupKey = group.configKey();
        Toggle groupToggle = groupKey != null ? toggle(groupKey) : Toggle.AUTO;
        if (groupToggle == Toggle.FALSE) {
            return Decision.DISABLED_BY_GROUP_FLAG;
        }
        if (groupToggle == Toggle.AUTO && autoSkipConflictMod != null && autoCompatDetect()) {
            return Decision.SKIPPED_AUTO_COMPAT;
        }
        return Decision.ALLOW;
    }

    private static Toggle parseToggle(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.equalsIgnoreCase("auto")) return Toggle.AUTO;
        if (trimmed.equalsIgnoreCase("true")) return Toggle.TRUE;
        if (trimmed.equalsIgnoreCase("false")) return Toggle.FALSE;
        return null;
    }
}
