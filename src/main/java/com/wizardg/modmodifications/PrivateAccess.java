package com.wizardg.modmodifications;

import dev.latvian.mods.rhino.Context;
import dev.latvian.mods.rhino.type.TypeInfo;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.Type;

// Reads and changes an object's fields and calls its methods, private ones included. Pass a class for static ones
public final class PrivateAccess {
    private final Object target;
    private final Class<?> type;

    PrivateAccess(Context cx, Object object) {
        if (object == null) throw new IllegalArgumentException("Can't access null (static methods have no event.self)");

        this.target = object instanceof Class<?> ? null : object;
        this.type = object instanceof Class<?> c ? c : object.getClass();
        ScriptGuard.checkType(cx, type);
    }

    public Object get(String field) throws IllegalAccessException {
        return ScriptGuard.checkValue(field(field).get(target));
    }

    public void set(Context cx, String field, Object value) throws IllegalAccessException {
        Field found = field(field);
        found.set(target, convert(cx, value, found.getType()));
    }

    // `method` may carry a descriptor to pick between overloads, e.g. setPower(D)V
    public Object call(Context cx, String method) throws Throwable {
        return invoke(cx, method);
    }

    // Rhino unpacks a lone null or array given to `Object...`, so the usual numbers of values have their own method
    public Object call(Context cx, String method, Object a) throws Throwable {
        return invoke(cx, method, a);
    }

    public Object call(Context cx, String method, Object a, Object b) throws Throwable {
        return invoke(cx, method, a, b);
    }

    public Object call(Context cx, String method, Object a, Object b, Object c) throws Throwable {
        return invoke(cx, method, a, b, c);
    }

    public Object call(Context cx, String method, Object a, Object b, Object c, Object d, Object... more) throws Throwable {
        List<Object> args = new ArrayList<>(Arrays.asList(a, b, c, d));

        if (more == null) args.add(null);
        else args.addAll(Arrays.asList(more));

        return invoke(cx, method, args.toArray());
    }

    private Object invoke(Context cx, String method, Object... args) throws Throwable {
        Method found = method(method, args.length);
        Class<?>[] types = found.getParameterTypes();
        Object[] converted = new Object[args.length];

        for (int i = 0; i < args.length; i++) converted[i] = convert(cx, args[i], types[i]);

        try {
            return ScriptGuard.checkValue(found.invoke(target, converted));
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private Field field(String name) {
        for (Class<?> c : owners()) {
            for (Field field : c.getDeclaredFields()) {
                if (!field.getName().equals(name) || !reachable(field.getModifiers())) continue;

                field.setAccessible(true);
                return field;
            }
        }

        throw new IllegalArgumentException("No field '" + name + "' that scripts can use in " + type.getName());
    }

    private Method method(String wanted, int argCount) {
        int paren = wanted.indexOf('(');

        for (Class<?> c : owners()) {
            List<Method> matches = Arrays.stream(c.getDeclaredMethods())
                    .filter(m -> !m.isBridge() && reachable(m.getModifiers()) && m.getParameterCount() == argCount)
                    .filter(m -> paren < 0 ? m.getName().equals(wanted) : signature(m).equals(wanted))
                    .toList();

            if (matches.size() > 1) {
                throw new IllegalArgumentException("Several methods match '" + wanted + "', use one of: "
                        + matches.stream().map(PrivateAccess::signature).toList());
            }

            if (!matches.isEmpty()) {
                matches.getFirst().setAccessible(true);
                return matches.getFirst();
            }
        }

        throw new IllegalArgumentException("No method '" + wanted + "' with " + argCount + " values that scripts can use in " + type.getName());
    }

    // The class and everything it inherits from, superclasses before interfaces
    private Set<Class<?>> owners() {
        Set<Class<?>> owners = new LinkedHashSet<>();

        for (Class<?> c = type; c != null; c = c.getSuperclass()) owners.add(c);
        for (Class<?> c = type; c != null; c = c.getSuperclass()) addInterfaces(c, owners);

        owners.removeIf(ScriptGuard::hidesMembers);
        return owners;
    }

    private static void addInterfaces(Class<?> type, Set<Class<?>> owners) {
        for (Class<?> parent : type.getInterfaces()) {
            if (owners.add(parent)) addInterfaces(parent, owners);
        }
    }

    private boolean reachable(int modifiers) {
        return target != null || Modifier.isStatic(modifiers);
    }

    private static String signature(Method method) {
        return method.getName() + Type.getMethodDescriptor(method);
    }

    private static Object convert(Context cx, Object value, Class<?> type) {
        return cx.jsToJava(value, TypeInfo.of(type));
    }
}
