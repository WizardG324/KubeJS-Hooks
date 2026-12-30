package com.wizardg.modmodifications.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Called from injected bytecode, the KubeJS half plugs itself in through setHandler
public final class Hooks {
    public interface Handler {
        // Returns null to carry on, or a one-element array holding the value to return instead
        Object[] before(String id, Object self, Object[] args);

        Object after(String id, Object self, Object[] args, Object result);

        Object[] call(String id, Object self, Object[] methodArgs, Object target, Object[] args);

        Object afterCall(String id, Object self, Object[] methodArgs, Object target, Object[] args, Object result);

        void warn(String message);
    }

    private static final Logger LOGGER = LoggerFactory.getLogger("ModModifications");
    private static final List<String> EARLY_WARNINGS = new ArrayList<>();
    private static final List<String> WARNINGS = new CopyOnWriteArrayList<>();
    // Mistakes in normal scripts, which /reload can fix
    private static final List<String> RUN_WARNINGS = new CopyOnWriteArrayList<>();
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    private static volatile Handler handler;
    private static volatile Map<String, List<Hook>> declared = Map.of();
    // What happened to each hook, missing means its class hasn't loaded yet
    private static final Map<HookKey, String> OUTCOMES = new ConcurrentHashMap<>();
    static final String APPLIED = "applied";

    private Hooks() {
    }

    public static void setHandler(Handler newHandler) {
        synchronized (EARLY_WARNINGS) {
            handler = newHandler;
            EARLY_WARNINGS.forEach(newHandler::warn);
            EARLY_WARNINGS.clear();
        }
    }

    static void declare(Map<String, List<Hook>> hooks) {
        declared = Collections.unmodifiableMap(new LinkedHashMap<>(hooks));
    }

    // Hooking KubeJS or this mod could switch off the checks that keep scripts safe
    public static boolean isProtected(String className) {
        return className.startsWith("dev.latvian.mods.kubejs.") || className.startsWith("dev.latvian.mods.rhino.")
                || className.startsWith("com.wizardg.modmodifications.");
    }

    public static void warnOnce(String message) {
        warnOnce(message, message);
    }

    private static void warnOnce(String key, String message) {
        if (WARNED.add(key)) warn(message, RUN_WARNINGS);
    }

    // Everything that's still wrong, oldest first
    public static List<String> warnings() {
        List<String> all = new ArrayList<>(WARNINGS);
        all.addAll(RUN_WARNINGS);
        return all;
    }

    public static void scriptsReloaded() {
        RUN_WARNINGS.clear();
        WARNED.clear();
    }

    public static Map<String, List<Hook>> declared() {
        return declared;
    }

    public static boolean isApplied(String className, Hook hook) {
        return APPLIED.equals(outcome(className, hook));
    }

    // The number or text an instruction puts on the stack, or null
    public static Object constant(AbstractInsnNode insn) {
        return HookInjector.constant(insn);
    }

    // Null while the class hasn't loaded, "applied", or the reason it was skipped
    public static String outcome(String className, Hook hook) {
        return OUTCOMES.get(new HookKey(className, hook));
    }

    static void applied(String className, Hook hook) {
        OUTCOMES.put(new HookKey(className, hook), APPLIED);
    }

    // One match is enough, with overloads a hook may fit only some of them
    static void skipped(String className, Hook hook, String reason) {
        if (OUTCOMES.putIfAbsent(new HookKey(className, hook), reason) == null) {
            warn(className + "#" + hook.method() + ": " + hook + " was skipped: " + reason);
        }
    }

    static void info(String message) {
        LOGGER.info(message);
    }

    public static void warn(String message) {
        warn(message, WARNINGS);
    }

    private static void warn(String message, List<String> warnings) {
        warnings.add(message);

        synchronized (EARLY_WARNINGS) {
            if (handler != null) {
                handler.warn(message);
            } else {
                LOGGER.warn(message);
                EARLY_WARNINGS.add(message);
            }
        }
    }

    public static Object[] before(String id, Object self, Object[] args) {
        Handler h = handler;
        return h == null ? null : h.before(id, self, args);
    }

    public static Object after(String id, Object self, Object[] args, Object result) {
        Handler h = handler;
        return h == null ? result : h.after(id, self, args, result);
    }

    public static Object[] call(String id, Object self, Object[] methodArgs, Object target, Object[] args) {
        Handler h = handler;
        return h == null ? null : h.call(id, self, methodArgs, target, args);
    }

    public static Object afterCall(String id, Object self, Object[] methodArgs, Object target, Object[] args, Object result) {
        Handler h = handler;
        return h == null ? result : h.afterCall(id, self, methodArgs, target, args, result);
    }

    // Makes a script-provided value safe for the bytecode that follows, a wrong type keeps the old value
    public static Object coerce(Object value, Object old, Class<?> type, String id) {
        if (value == null && !type.isPrimitive()) return null;

        Object converted = convert(value, type);
        if (converted != null) return converted;

        warnWrongType(value, type, id, "it was ignored");
        return old;
    }

    // Makes the value from event.cancel(...) safe to return, a wrong type means the hook didn't cancel
    public static Object[] cancelled(Object[] result, Class<?> type, String id) {
        if (result == null) return null;

        Object value = result[0];
        if (value == null) return new Object[]{emptyValue(type)};

        Object converted = convert(value, type);
        if (converted != null) return new Object[]{converted};

        warnWrongType(value, type, id, "the cancel was ignored");
        return null;
    }

    // Null if the value doesn't fit the type
    private static Object convert(Object value, Class<?> type) {
        if (type.isInstance(value)) return value;
        if (type == String.class && value instanceof CharSequence) return value.toString();
        if (type == boolean.class && value instanceof Boolean) return value;

        if (type == char.class || type == Character.class) {
            if (value instanceof Character) return value;
            return value instanceof CharSequence s && s.length() == 1 ? s.charAt(0) : null;
        }

        if (!(value instanceof Number n)) return null;
        if (type == int.class || type == Integer.class) return n.intValue();
        if (type == long.class || type == Long.class) return n.longValue();
        if (type == double.class || type == Double.class) return n.doubleValue();
        if (type == float.class || type == Float.class) return n.floatValue();
        if (type == short.class || type == Short.class) return n.shortValue();
        if (type == byte.class || type == Byte.class) return n.byteValue();

        return null;
    }

    private static Object emptyValue(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == char.class) return '\0';

        return 0; // The bytecode unboxes every number through Number
    }

    private static void warnWrongType(Object value, Class<?> type, String id, String outcome) {
        warnOnce(id + type.getName(), "Hook '" + id + "' gave " + (value == null ? "null" : value.getClass().getName())
                + " where " + type.getName() + " is needed, so " + outcome);
    }

    private record HookKey(String className, Hook hook) {
    }
}
