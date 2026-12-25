package com.wizardg.mmtest;

import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Stands in for a mod that keeps dangerous objects in private fields
public final class Secrets implements Named {
    private static final Runtime RUNTIME = Runtime.getRuntime();
    private static final ClassLoader LOADER = Secrets.class.getClassLoader();
    private static final Class<?> RUNTIME_CLASS = Runtime.class;
    private static final File FILE = new File("server.properties");
    private static final List<File> FILES = List.of(FILE);
    private static final Map<String, Optional<Object[]>> NESTED = Map.of("a", Optional.of(new Object[]{FILE}));
    // KubeJS blocks java.lang, but this isn't on the mod's own list
    private static final ThreadLocal<String> KUBEJS_BLOCKED = new ThreadLocal<>();
    private static final Secrets INSTANCE = new Secrets();
    private static final String HARMLESS = "fine";

    private static boolean isNull(Object value) {
        return value == null;
    }

    private static String join(String a, String b, String c, String d, String e) {
        return a + b + c + d + e;
    }

    private static int count(String name, Object nothing, String[] values) {
        return values.length;
    }

    private static int sum(int[] values) {
        return Arrays.stream(values).sum();
    }

    static String describe(File file) {
        return file.getName();
    }
}

interface Named {
    default String label() {
        return "label";
    }
}
