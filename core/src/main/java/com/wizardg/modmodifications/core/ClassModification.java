package com.wizardg.modmodifications.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// The `cls` object scripts get
public final class ClassModification {
    private final List<Hook> hooks;
    private final String source;

    ClassModification(List<Hook> hooks, String source) {
        this.hooks = hooks;
        this.source = source;
    }

    public MethodModification method(String method) {
        return new MethodModification(method);
    }

    // Adds a value to the end of an enum. `args` go to its constructor
    public ClassModification addEnumValue(String name, Object... args) {
        if (name == null || !name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            throw new IllegalArgumentException("Enum values are named like NEW_MODE, not " + name);
        }

        List<Object> values = new ArrayList<>();

        // A lone null arrives as no array at all
        for (Object arg : args == null ? new Object[]{null} : args) {
            values.add(arg == null || arg instanceof Boolean ? arg : constantValue(arg));
        }

        hooks.add(new Hook(Hook.Kind.ENUM_VALUE, name, Collections.unmodifiableList(values), null, null, source, 0));
        return this;
    }

    private static Object constantValue(Object value) {
        if (value instanceof Number) return value;
        if (value instanceof CharSequence) return value.toString();

        throw new IllegalArgumentException("Fixed values must be a number or text, not " + value);
    }

    public final class MethodModification {
        private final String method;
        private int last = -1;

        private MethodModification(String method) {
            this.method = method;
        }

        // Runs before the method, can change its arguments or cancel it
        public MethodModification before(String id) {
            return add(Hook.Kind.BEFORE, null, id);
        }

        // Runs whenever the method returns, can change the result
        public MethodModification after(String id) {
            return add(Hook.Kind.AFTER, null, id);
        }

        // Runs just before this method makes that call, can change its arguments or skip it
        public MethodModification call(String call, String id) {
            return add(Hook.Kind.CALL, callName(call), id);
        }

        // Runs just after this method makes that call, can change what it returned
        public MethodModification afterCall(String call, String id) {
            return add(Hook.Kind.AFTER_CALL, callName(call), id);
        }

        // Limits the previous call, afterCall, constant or replace to one match, counted from 1
        public MethodModification at(int number) {
            Hook hook = last < 0 ? null : hooks.get(last);

            if (hook == null || hook.kind() == Hook.Kind.BEFORE || hook.kind() == Hook.Kind.AFTER) {
                throw new IllegalArgumentException("at(...) goes after call, afterCall, constant or replace");
            }

            if (number < 1) throw new IllegalArgumentException("at(...) counts from 1, not " + number);

            hooks.set(last, hook.withAt(number));
            return this;
        }

        private static String callName(String call) {
            if (call.startsWith("<")) throw new IllegalArgumentException("Constructor calls can't be modified");

            return call;
        }

        // Runs whenever the method uses that fixed number or text, can change it
        public MethodModification constant(Object value, String id) {
            return add(Hook.Kind.CONSTANT, constantValue(value), id);
        }

        // Swaps a fixed number or text for another at launch, without an event. Also works in constructors
        public MethodModification replace(Object value, Object replacement) {
            Object from = constantValue(value);
            Object to = constantValue(replacement);

            if (from instanceof Number != to instanceof Number) {
                throw new IllegalArgumentException("Can't replace " + from + " with " + to + ": one is a number, the other text");
            }

            return add(new Hook(Hook.Kind.REPLACE, method, from, to, null, source, 0));
        }

        private MethodModification add(Hook.Kind kind, Object detail, String id) {
            if (method.startsWith("<")) {
                throw new IllegalArgumentException("Only replace(...) works in constructors: " + method);
            }

            if (id == null || id.isBlank()) throw new IllegalArgumentException("Hook for " + method + " needs a name");

            return add(new Hook(kind, method, detail, null, id, source, 0));
        }

        private MethodModification add(Hook hook) {
            last = hooks.size();
            hooks.add(hook);
            return this;
        }
    }
}
