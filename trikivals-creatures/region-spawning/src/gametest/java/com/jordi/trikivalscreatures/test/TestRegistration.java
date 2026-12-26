package com.jordi.trikivalscreatures.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Registers our GameTests with vanilla Minecraft (no Fabric GameTest API: its {@code @GameTest} annotation can't be
 * read in a production game, and the module isn't in the Fabric API jar players install).
 * <ul>
 *     <li>Every public {@code void name(TestContext)} method of a test class becomes the test function
 *     {@code trikivals-creatures-test:<class_in_snake_case>_<method>} (same ids as Fabric would give), e.g.
 *     {@code region_tests_g10_08_highest_subregion_wins}.</li>
 *     <li>Each also needs a test instance file with the same name in
 *     {@code data/trikivals-creatures-test/test_instance/} (type {@code minecraft:function}, structure
 *     {@code minecraft:empty}, max ticks...): that's what {@code /test run} finds.</li>
 * </ul>
 * To add a test class: list it in {@link #TEST_CLASSES} (and add its preset in {@code session/Presets}).
 */
public final class TestRegistration implements ModInitializer {
    public static final String MOD_ID = "trikivals-creatures-test";

    private static final List<Class<?>> TEST_CLASSES = List.of(RegionTests.class);

    @Override
    public void onInitialize() {
        int count = 0;
        for (Class<?> testClass : TEST_CLASSES) {
            Object instance;
            try {
                instance = testClass.getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("test class " + testClass.getName() + " needs a public no-argument constructor", e);
            }
            String prefix = snake(testClass.getSimpleName()) + "_";
            Method[] methods = testClass.getDeclaredMethods();
            Arrays.sort(methods, Comparator.comparing(Method::getName));
            for (Method method : methods) {
                if (!isTest(method)) continue;
                Identifier id = Identifier.of(MOD_ID, prefix + method.getName());
                Registry.register(Registries.TEST_FUNCTION, id, function(instance, method));
                count++;
            }
        }
        System.out.println("[tvc-test] registered " + count + " test functions");
    }

    private static boolean isTest(Method method) {
        int mod = method.getModifiers();
        return Modifier.isPublic(mod) && !Modifier.isStatic(mod) && method.getReturnType() == void.class
                && method.getParameterCount() == 1 && method.getParameterTypes()[0] == TestContext.class;
    }

    private static Consumer<TestContext> function(Object instance, Method method) {
        return ctx -> {
            try {
                method.invoke(instance, ctx);
            } catch (InvocationTargetException e) {
                // keep the test's own failure (GameTestException with "G10-x: ..."), not the reflection wrapper
                Throwable cause = e.getCause();
                if (cause instanceof RuntimeException runtime) throw runtime;
                if (cause instanceof Error error) throw error;
                throw new IllegalStateException(cause);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        };
    }

    /** "RegionTests" -> "region_tests" (the same rule Fabric uses for test names). */
    static String snake(String name) {
        return name.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }
}
