package com.wizardg.modmodifications;

import com.wizardg.modmodifications.core.Hooks;
import dev.latvian.mods.rhino.Context;
import dev.latvian.mods.rhino.util.ClassVisibilityContext;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// Keeps objects that can run programs, touch files or load code away from scripts
final class ScriptGuard {
    private static final List<String> JDK = List.of("java.", "javax.", "jdk.", "sun.", "com.sun.");
    private static final List<String> BLOCKED_PACKAGES = List.of("java.io.", "java.net.", "java.nio.file.",
            "java.nio.channels.", "java.lang.reflect.", "java.lang.invoke.", "java.util.jar.", "java.util.zip.",
            "javax.script.", "jdk.", "sun.", "com.sun.");
    private static final Set<String> BLOCKED_CLASSES = Set.of("java.lang.Class", "java.lang.ClassLoader",
            "java.lang.Module", "java.lang.ModuleLayer", "java.lang.Runtime", "java.lang.System", "java.lang.Process",
            "java.lang.ProcessBuilder", "java.lang.ProcessHandle", "java.lang.Thread", "java.lang.ThreadGroup",
            "java.util.ServiceLoader");
    // Markers that harmless classes implement all the time
    private static final Set<String> HARMLESS = Set.of("java.io.Serializable", "java.io.Closeable",
            "java.io.Flushable", "java.io.Externalizable");

    private static final ClassValue<Boolean> DANGEROUS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            if (type.isArray()) return DANGEROUS.get(type.getComponentType());

            String name = type.getName();
            if (!HARMLESS.contains(name)
                    && (BLOCKED_CLASSES.contains(name) || BLOCKED_PACKAGES.stream().anyMatch(name::startsWith))) return true;
            if (type.getSuperclass() != null && DANGEROUS.get(type.getSuperclass())) return true;

            for (Class<?> parent : type.getInterfaces()) {
                if (DANGEROUS.get(parent)) return true;
            }

            return false;
        }
    };

    private ScriptGuard() {
    }

    // The first dangerous object in the value, also looking inside arrays, lists, maps and optionals, or null
    static Object findDangerous(Object value) {
        return findDangerous(value, null);
    }

    private static Object findDangerous(Object value, Set<Object> visited) {
        if (value == null) return null;
        if (DANGEROUS.get(value.getClass())) return value;
        if (value instanceof Optional<?> optional) return findDangerous(optional.orElse(null), visited);

        if (!(value instanceof Object[]) && !(value instanceof Collection<?>) && !(value instanceof Map<?, ?>)) return null;

        // Containers can hold themselves
        Set<Object> seen = visited == null ? Collections.newSetFromMap(new IdentityHashMap<>()) : visited;
        if (!seen.add(value)) return null;

        try {
            if (value instanceof Map<?, ?> map) {
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    Object found = findDangerous(entry.getKey(), seen);
                    if (found == null) found = findDangerous(entry.getValue(), seen);
                    if (found != null) return found;
                }

                return null;
            }

            Iterable<?> items = value instanceof Object[] array ? Arrays.asList(array) : (Collection<?>) value;

            for (Object item : items) {
                Object found = findDangerous(item, seen);
                if (found != null) return found;
            }

            return null;
        } catch (RuntimeException e) {
            return value; // Can't be looked through, such as a list another thread is changing
        }
    }

    // Also follows KubeJS's own class block list
    static void checkType(Context cx, Class<?> type) {
        if (DANGEROUS.get(type) || !cx.visibleToScripts(type.getName(), ClassVisibilityContext.CLASS_IN_PACKAGE)) {
            throw new SecurityException("Scripts aren't allowed to use " + type.getName());
        }
    }

    static Object checkValue(Object value) {
        Object dangerous = findDangerous(value);
        if (dangerous != null) throw new SecurityException("Scripts aren't allowed to use " + dangerous.getClass().getName());

        return value;
    }

    // Private members of Java itself, KubeJS and this mod stay private
    static boolean hidesMembers(Class<?> type) {
        return Hooks.isProtected(type.getName()) || JDK.stream().anyMatch(type.getName()::startsWith);
    }
}
