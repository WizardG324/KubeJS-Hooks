package com.wizardg.modmodifications;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

// Ready-made scripts for the find command to copy
final class HookScripts {
    private final String className;
    private final String method;
    private final String idPrefix;

    HookScripts(ClassNode node, MethodNode method) {
        this.className = className(node);
        // The descriptor is only needed to pick between methods with the same name
        boolean unique = node.methods.stream().filter(m -> m.name.equals(method.name)).count() == 1;
        this.method = unique ? method.name : method.name + method.desc;
        this.idPrefix = className.substring(className.lastIndexOf('.') + 1) + "_" + method.name;
    }

    static String className(ClassNode node) {
        return node.name.replace('/', '.');
    }

    static String forClass(ClassNode node) {
        return modify(className(node), "");
    }

    static String forField(ClassNode node, FieldNode field, boolean isStatic) {
        String owner = isStatic ? "Java.loadClass(" + quote(className(node)) + ")" : "event.self";
        return "event.access(" + owner + ").get(" + quote(field.name) + ")";
    }

    String method() {
        return "cls.method(" + quote(method) + ")";
    }

    // `types` are what the event's values hold, shown as a hint. Null when it's not known
    String before(Type[] types) {
        return hook("before(", "before", argsHint(types));
    }

    String after(Type type) {
        return hook("after(", "after", resultHint(type));
    }

    String call(String name, Type[] types) {
        return hook("call(" + quote(name) + ", ", "call_" + name, argsHint(types));
    }

    String afterCall(String name, Type type) {
        return hook("afterCall(" + quote(name) + ", ", "after_" + name, resultHint(type));
    }

    String readField(String name, Type type) {
        return hook("readField(" + quote(name) + ", ", "read_" + name, resultHint(type));
    }

    String writeField(String name, Type type) {
        return hook("writeField(" + quote(name) + ", ", "write_" + name, resultHint(type));
    }

    String constant(String value, Type type) {
        return hook("constant(" + value + ", ", "constant_" + shorten(value), resultHint(type));
    }

    String replace(String value) {
        return modify(className, method() + ".replace(" + value + ", " + value + ")");
    }

    private String hook(String start, String idEnd, String hint) {
        String id = quote((idPrefix + "_" + idEnd).replaceAll("[^A-Za-z0-9_]", "_"));

        return "// In kubejs/mod_modifications, needs a restart\n" + modify(className, method() + "." + start + id + ")")
                + "\n\n// In kubejs/server_scripts\nModModifications.on(" + id + ", event => {\n    " + hint + "\n})";
    }

    private static String shorten(String value) {
        String text = value.replaceAll("^'|'$", "");
        return text.length() > 20 ? text.substring(0, 20) : text;
    }

    private static String modify(String className, String body) {
        return "ModModifications.modify(" + quote(className) + ", cls => {\n    " + body + "\n})";
    }

    private static String argsHint(Type[] types) {
        if (types == null) return "// Change event.args";
        if (types.length == 0) return "// No values to change, but event.cancel() skips it";

        StringBuilder hint = new StringBuilder("// ");

        for (int i = 0; i < types.length; i++) {
            hint.append(i > 0 ? ", " : "").append("event.args[").append(i).append("] is ").append(shortName(types[i]));
        }

        return hint.toString();
    }

    private static String resultHint(Type type) {
        if (type == null) return "// Change event.result";

        return type == Type.VOID_TYPE ? "// Returns nothing, so there's no event.result" : "// event.result is " + shortName(type);
    }

    static String shortName(Type type) {
        String name = type.getClassName();
        return name.substring(name.lastIndexOf('.') + 1);
    }

    static String quote(String text) {
        return "'" + text.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n").replace("\r", "\\r") + "'";
    }
}
