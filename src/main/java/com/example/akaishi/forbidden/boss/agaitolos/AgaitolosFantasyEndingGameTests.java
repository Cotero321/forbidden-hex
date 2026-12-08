package com.example.akaishi.forbidden.boss.agaitolos;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.gametest.GameTestHolder;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;

/** Registers compatibility regressions only when the optional target is available. */
@GameTestHolder("forbidden_hex")
public final class AgaitolosFantasyEndingGameTests {
    private AgaitolosFantasyEndingGameTests() { }

    @GameTestGenerator
    public static List<TestFunction> fantasyEndingHealthProtection() throws ReflectiveOperationException {
        Class<?> target;
        try {
            target = Class.forName("com.mega.uom.util.entity.EntityASMUtil", false,
                    AgaitolosFantasyEndingGameTests.class.getClassLoader());
        } catch (ClassNotFoundException absent) {
            return List.of();
        }
        HealthApi api;
        try {
            api = new HealthApi(target);
        } catch (ClassNotFoundException | NoSuchFieldException | NoSuchMethodException unsupported) {
            LoggerFactory.getLogger(AgaitolosFantasyEndingGameTests.class).warn(
                    "Not registering FantasyEnding health tests: unsupported optional test API", unsupported);
            return List.of();
        }
        return List.of(
                new TestFunction("agaitolos_fe_compat", "agaitolosfantasyending.healthoverrides",
                        "forbidden_hex:brewing_empty", 20, 0, true, test -> healthOverrides(test, api)),
                new TestFunction("agaitolos_fe_compat", "agaitolosfantasyending.cappedhitsanddeparture",
                        "forbidden_hex:brewing_empty", 90, 0, true, test -> cappedHitsAndDeparture(test, api)));
    }

    private static void healthOverrides(GameTestHelper test, HealthApi api) {
        AgaitolosEntity queen = spawnQueen(test);
        var pig = EntityType.PIG.create(test.getLevel());
        test.assertTrue(pig != null, "Control entity missing");
        for (float delta : new float[] {-1, -9999, Float.NEGATIVE_INFINITY, Float.NaN}) {
            queen.getEntityData().set(api.deltaData(), 0.0F);
            api.call("setHealthDelta", queen, delta);
            test.assertTrue(queen.getEntityData().get(api.deltaData()) == 0,
                    "FantasyEnding wrote a new Queen health delta");
            queen.getEntityData().set(api.deltaData(), delta);
            test.assertTrue((float) api.call("getHealthDelta", queen) == 0
                            && (float) api.call("special_getHealthDelta", queen) == 0,
                    "A saved or directly written delta must be ignored");
            test.assertTrue((float) api.call("special_getHealth", 17.0F, queen) == 17
                            && queen.getHealth() == 17, "A transformed getter lost mirrored health");
        }
        api.markDead(queen);
        test.assertTrue(queen.getHealth() == 17 && queen.isAlive() && !queen.isDeadOrDying(),
                "FantasyEnding's private death flag overrode the Queen's life state");
        test.assertTrue((boolean) api.call("special_isAlive", true, queen)
                        && !(boolean) api.call("special_isAlive", false, queen)
                        && (boolean) api.call("special_isDeadOrDying", true, queen)
                        && !(boolean) api.call("special_isDeadOrDying", false, queen)
                        && (float) api.call("special_getHealth", 0.0F, queen) == 0,
                "The wrappers must preserve both living and legitimately dead original results");

        api.call("setHealthDelta", pig, -5.0F);
        test.assertTrue((float) api.call("getHealthDelta", pig) == -5
                        && (float) api.call("special_getHealth", 20.0F, pig) == pig.getMaxHealth() - 5,
                "Compatibility changed another entity's FantasyEnding health behavior");
        api.markDead(pig);
        test.assertTrue((float) api.call("special_getHealth", 20.0F, pig) == 0
                        && !(boolean) api.call("special_isAlive", true, pig)
                        && (boolean) api.call("special_isDeadOrDying", false, pig),
                "Compatibility changed another entity's FantasyEnding death behavior");
        queen.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        test.succeed();
    }

    private static void cappedHitsAndDeparture(GameTestHelper test, HealthApi api) {
        AgaitolosEntity queen = spawnQueen(test);
        queen.getEntityData().set(api.deltaData(), Float.NEGATIVE_INFINITY);
        api.markDead(queen);
        var source = queen.damageSources().generic();
        test.assertTrue(queen.hurt(source, Float.POSITIVE_INFINITY) && queen.getHealth() == 5,
                "A transformed getter must still allow one capped hit");
        api.call("addDelta", queen, Float.NEGATIVE_INFINITY);
        queen.setHealth(0);
        queen.die(source);
        queen.kill();
        test.assertTrue(queen.getHealth() == 5 && queen.isAlive() && !queen.isRemoved()
                        && !queen.hurt(source, Float.MAX_VALUE), "Foreign pressure bypassed the health mirror or cooldown");
        test.runAfterDelay(9, () -> test.assertTrue(!queen.hurt(source, 1000) && queen.getHealth() == 5,
                "FantasyEnding pressure bypassed the ninth-tick cooldown"));
        test.runAfterDelay(10, () -> test.assertTrue(queen.hurt(source, 1000) && queen.getHealth() == 0
                        && !queen.isAlive() && queen.isDeadOrDying()
                        && AgaitolosAnimations.DEATH.equals(queen.getVisualAction()),
                "Protection prevented a legitimate lethal hit or departure"));
        test.runAfterDelay(59, () -> test.assertTrue(!queen.isRemoved(), "Departure ended before its 50-tick timeline"));
        test.runAfterDelay(62, () -> {
            test.assertTrue(queen.isRemoved(), "Protected Queen did not finish her legitimate departure");
            test.succeed();
        });
    }

    private static AgaitolosEntity spawnQueen(GameTestHelper test) {
        AgaitolosEntity queen = AkaishiForbiddenEntities.AGAITOLOS.get().create(test.getLevel());
        test.assertTrue(queen != null, "Queen registration missing");
        queen.initialRespawnDone = true;
        queen.setNoAi(true);
        queen.setNoGravity(true);
        queen.setHealth(17);
        queen.setPos(test.absolutePos(new BlockPos(2, 2, 2)).getCenter());
        test.assertTrue(test.getLevel().addFreshEntity(queen) && queen.hasHealthMirror(), "Queen mirror not activated");
        return queen;
    }

    private static final class HealthApi {
        private final Class<?> target;
        private final Field deltaData;
        private final Method contextGetter;

        private HealthApi(Class<?> target) throws ReflectiveOperationException {
            this.target = target;
            deltaData = target.getField("FE_GET_HEALTH_DATA");
            contextGetter = Class.forName("com.mega.uom.util.itf.LivingEntityEC", false,
                    AgaitolosFantasyEndingGameTests.class.getClassLoader()).getMethod("uom$livingECData");
            for (String name : List.of("setHealthDelta", "addDelta", "getHealthDelta", "special_getHealthDelta",
                    "special_getHealth", "special_isAlive", "special_isDeadOrDying")) {
                Method method = method(name);
                Class<?> result = switch (name) {
                    case "setHealthDelta", "addDelta" -> void.class;
                    case "special_isAlive", "special_isDeadOrDying" -> boolean.class;
                    default -> float.class;
                };
                if (method.getDeclaringClass() != target || method.getReturnType() != result
                        || !Modifier.isStatic(method.getModifiers())
                        || Modifier.isNative(method.getModifiers()) || Modifier.isAbstract(method.getModifiers())) {
                    throw new NoSuchMethodException("Unsupported FantasyEnding method: " + method);
                }
            }
        }

        @SuppressWarnings("unchecked")
        private EntityDataAccessor<Float> deltaData() {
            try {
                return (EntityDataAccessor<Float>) deltaData.get(null);
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException("FantasyEnding delta accessor unavailable", failure);
            }
        }

        private Object call(String name, Object... arguments) {
            try {
                return method(name).invoke(null, arguments);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("FantasyEnding health API invocation failed", failure);
            }
        }

        private Method method(String name) throws NoSuchMethodException {
            Class<?>[] types = switch (name) {
                case "setHealthDelta", "addDelta" -> new Class<?>[] {LivingEntity.class, float.class};
                case "getHealthDelta" -> new Class<?>[] {LivingEntity.class};
                case "special_getHealthDelta" -> new Class<?>[] {Object.class};
                case "special_getHealth" -> new Class<?>[] {float.class, Object.class};
                case "special_isAlive", "special_isDeadOrDying" -> new Class<?>[] {boolean.class, Object.class};
                default -> throw new IllegalArgumentException(name);
            };
            return target.getMethod(name, types);
        }

        private void markDead(LivingEntity entity) {
            try {
                Object context = contextGetter.invoke(entity);
                context.getClass().getField("isDead").setBoolean(context, true);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("FantasyEnding death flag fixture failed", failure);
            }
        }
    }
}
