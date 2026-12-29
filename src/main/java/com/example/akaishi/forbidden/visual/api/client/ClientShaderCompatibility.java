package com.example.akaishi.forbidden.visual.api.client;

import com.example.akaishi.forbidden.visual.api.compat.ShaderCompatibility;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.ModList;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Optional Oculus public API bridge; read on the client thread at rendering boundaries. */
public final class ClientShaderCompatibility {
    private static final String IRIS_API = "net.irisshaders.iris.api.v0.IrisApi";
    private static MethodHandle shaderPackInUse;
    private static MethodHandle shadowPass;
    private static boolean initialized;
    private static boolean providerPresent;
    private static boolean failed;
    private static volatile boolean reloadPending;
    private static ShaderCompatibility.State lastState;

    private ClientShaderCompatibility() { }

    public static boolean allowsCustomPrograms() {
        return ShaderCompatibility.allowsCustomPrograms(state(), VisualLibrary.settings().forceVanillaRendering());
    }

    public static ShaderCompatibility.State state() {
        if (reloadPending) {
            initialized = false;
            reloadPending = false;
        }
        if (!initialized) initialize();
        ShaderCompatibility.State result;
        if (!providerPresent) {
            result = ShaderCompatibility.State.ABSENT;
        } else if (failed) {
            result = ShaderCompatibility.State.UNKNOWN;
        } else {
            try {
                result = (boolean) shaderPackInUse.invokeExact()
                        ? ShaderCompatibility.State.ACTIVE : ShaderCompatibility.State.INACTIVE;
            } catch (Throwable exception) {
                fail(exception);
                result = ShaderCompatibility.State.UNKNOWN;
            }
        }
        if (result != lastState) {
            lastState = result;
            LogUtils.getLogger().info("Shader-pack compatibility state: {}; custom programs {}", result,
                    ShaderCompatibility.allowsCustomPrograms(result, false) ? "eligible" : "blocked");
        }
        return result;
    }

    /** Call after confirming ACTIVE. Shadow views must not submit a second set of entity surfaces. */
    public static boolean shadowPass() {
        MethodHandle handle = shadowPass;
        if (handle == null || failed) return false;
        try {
            return (boolean) handle.invokeExact();
        } catch (Throwable error) {
            shadowPass = null;
            LogUtils.getLogger().warn("Shadow-pass query unavailable until reload", error);
            return false;
        }
    }

    public static void onResourceReload() {
        reloadPending = true;
    }

    private static void initialize() {
        failed = false;
        shaderPackInUse = null;
        shadowPass = null;
        ModList mods = ModList.get();
        if (mods == null) {
            providerPresent = false;
            return;
        }
        initialized = true;
        providerPresent = mods.isLoaded("oculus") || mods.isLoaded("iris");
        if (!providerPresent) return;
        try {
            Class<?> apiClass = Class.forName(IRIS_API, false, ClientShaderCompatibility.class.getClassLoader());
            Method getInstance = apiClass.getMethod("getInstance");
            Method inUseMethod = apiClass.getMethod("isShaderPackInUse");
            if (!Modifier.isStatic(getInstance.getModifiers()) || inUseMethod.getReturnType() != boolean.class) {
                throw new IllegalStateException("Unsupported Iris public API signature");
            }
            Object api = getInstance.invoke(null);
            if (!apiClass.isInstance(api)) {
                throw new IllegalStateException("Iris public API returned no compatible instance");
            }
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            shaderPackInUse = lookup.unreflect(inUseMethod).bindTo(api).asType(MethodType.methodType(boolean.class));
            try {
                Method shadowMethod = apiClass.getMethod("isRenderingShadowPass");
                if (shadowMethod.getReturnType() == boolean.class) {
                    shadowPass = lookup.unreflect(shadowMethod).bindTo(api).asType(MethodType.methodType(boolean.class));
                }
            } catch (NoSuchMethodException ignored) {
                // A provider without this optional query still supports the normal composition path.
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            fail(exception);
        }
    }

    private static void fail(Throwable exception) {
        if (!failed) {
            LogUtils.getLogger().warn("Oculus/Iris state unavailable; using vanilla visuals and disabling local post effects until resource reload", exception);
        }
        failed = true;
    }
}
