package com.wizardg.modmodifications.core;

import java.io.IOException;
import java.lang.constant.ClassDesc;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.script.ScriptEngine;
import org.openjdk.nashorn.api.scripting.NashornException;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

// Reads kubejs/mod_modifications/*.js with Nashorn, which NeoForge ships, because KubeJS isn't loaded yet
public final class ScriptLoader {
    // The `ModModifications` object in early scripts
    public static final class Api {
        private final Map<String, List<Hook>> hooks;
        private final String source;

        private Api(Map<String, List<Hook>> hooks, String source) {
            this.hooks = hooks;
            this.source = source;
        }

        public void modify(String className, Consumer<ClassModification> callback) {
            List<Hook> own = new ArrayList<>();

            // A mistake only skips its own block, so the rest of the file still works
            try {
                String name = className.replace('/', '.');
                // NeoForge crashes on names that can't be a class
                ClassDesc.of(name);
                if (Hooks.isProtected(name)) throw new IllegalArgumentException(name + " can't be modified, to keep scripts safe");

                ClassModification modification = new ClassModification(own, source);
                callback.accept(modification);
                modification.warnUnused();
                if (!own.isEmpty()) hooks.computeIfAbsent(name, k -> new ArrayList<>()).addAll(own);
            } catch (RuntimeException e) {
                warn(source, line(e), "skipped the changes to " + className + ": " + explain(e));
            }
        }
    }

    // Nashorn describes a call with the wrong values by its Java internals
    private static final Pattern WRONG_VALUES = Pattern.compile("(?s).*Can not invoke method \\[.*?(\\w+)\\([^()]*\\).*");

    static void warn(String source, int line, String message) {
        Hooks.warn("mod_modifications/" + source + (line > 0 ? " line " + line : "") + ": " + message);
    }

    // The script line something happened on, or 0
    static int line(Throwable error) {
        StackTraceElement[] frames = NashornException.getScriptFrames(error);
        return frames.length == 0 ? 0 : frames[0].getLineNumber();
    }

    private static String explain(RuntimeException error) {
        String message = String.valueOf(error.getMessage());
        Matcher matcher = WRONG_VALUES.matcher(message);
        return matcher.matches() ? matcher.group(1) + "(...) was given the wrong values" : message;
    }

    // Nashorn built-ins that could fetch scripts, close the game, or hand out an engine without the filter
    private static final String LOCKDOWN = """
            ['load', 'loadWithNewGlobal', 'exit', 'quit', 'engine', 'context', '__noSuchProperty__', '__noSuchMethod__']
                .forEach(function (name) {
                    Object.defineProperty(this, name, {value: undefined, writable: false, configurable: false})
                }, this)
            """;

    static Map<String, List<Hook>> load(Path dir) throws IOException {
        Files.createDirectories(dir);
        List<Path> files;

        try (Stream<Path> stream = Files.walk(dir)) {
            files = stream.filter(p -> p.toString().endsWith(".js")).sorted().toList();
        }

        Map<String, List<Hook>> all = new LinkedHashMap<>();

        for (Path file : files) {
            String name = dir.relativize(file).toString().replace('\\', '/');
            Map<String, List<Hook>> own = new LinkedHashMap<>();

            try {
                // The filter blocks all Java classes, these scripts only declare hooks
                ScriptEngine engine = new NashornScriptEngineFactory()
                        .getScriptEngine(new String[]{"--language=es6", "--no-java"}, ScriptLoader.class.getClassLoader(), c -> false);
                engine.put("ModModifications", new Api(own, name));
                engine.put(ScriptEngine.FILENAME, name);
                engine.eval(LOCKDOWN);
                engine.eval(Files.readString(file));
            } catch (Exception | LinkageError | StackOverflowError e) {
                Hooks.warn("Skipped mod_modifications/" + name + ": " + (e instanceof StackOverflowError ? "it calls itself forever" : e.getMessage()));
                continue;
            }

            own.forEach((cls, hooks) -> all.computeIfAbsent(cls, k -> new ArrayList<>()).addAll(hooks));
        }

        return all;
    }
}
