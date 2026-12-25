package com.wizardg.modmodifications;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.wizardg.modmodifications.core.Hook;
import com.wizardg.modmodifications.core.Hooks;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

// /modmodifications find and status
final class ModModificationsCommand {
    private static final int MAX_LINES = 30;

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("modmodifications")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("find").then(Commands.argument("class or class#method", StringArgumentType.greedyString())
                        .executes(c -> find(c.getSource(), StringArgumentType.getString(c, "class or class#method"))))));
    }

    private static int status(CommandSourceStack source) {
        Map<String, List<Hook>> declared = Hooks.declared();
        if (declared.isEmpty()) return fail(source, "No hooks. Add scripts to kubejs/mod_modifications and restart.");

        declared.forEach((className, hooks) -> {
            line(source, Component.literal(className).withStyle(ChatFormatting.GOLD));
            for (Hook hook : hooks) line(source, status(className, hook));
        });
        return declared.size();
    }

    private static Component status(String className, Hook hook) {
        String outcome = Hooks.outcome(className, hook);
        String text;
        ChatFormatting color;

        if (Hooks.isApplied(className, hook)) {
            boolean unused = hook.id() != null && !ModModificationsPlugin.ON.hasListeners(hook.id());
            text = unused ? "applied, but no script listens for it" : "applied";
            color = unused ? ChatFormatting.YELLOW : ChatFormatting.GREEN;
        } else if (outcome != null) {
            text = "skipped: " + outcome;
            color = ChatFormatting.RED;
        } else if (!ModModificationsMod.classExists(className)) {
            text = "skipped: the class doesn't exist";
            color = ChatFormatting.RED;
        } else {
            text = "waiting: the game hasn't used this class yet";
            color = ChatFormatting.GRAY;
        }

        return Component.literal("  " + hook.method() + " " + hook + ": ").append(Component.literal(text).withStyle(color));
    }

    private static int find(CommandSourceStack source, String query) {
        int hash = query.indexOf('#');
        String wantedClass = (hash < 0 ? query : query.substring(0, hash)).trim().replace('/', '.');
        List<String> classes = findClasses(wantedClass);

        if (classes.isEmpty()) return fail(source, "No mod class matches '" + wantedClass + "'");

        if (classes.size() > 1) {
            line(source, Component.literal(classes.size() + " classes match, click one:").withStyle(ChatFormatting.GOLD));

            for (String name : classes.subList(0, Math.min(MAX_LINES, classes.size()))) {
                line(source, clickable(name, ClickEvent.Action.RUN_COMMAND, "/modmodifications find " + name, "Show its methods"));
            }

            if (classes.size() > MAX_LINES) line(source, Component.literal("...type more of the name to narrow it down"));
            return classes.size();
        }

        String name = classes.getFirst();
        ClassNode node;

        try (InputStream stream = ModModificationsMod.class.getClassLoader().getResourceAsStream(name.replace('.', '/') + ".class")) {
            if (stream == null) return fail(source, "Couldn't read " + name);

            node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.SKIP_FRAMES);
        } catch (IOException e) {
            return fail(source, "Couldn't read " + name + ": " + e.getMessage());
        }

        line(source, clickable(name, ClickEvent.Action.COPY_TO_CLIPBOARD,
                "ModModifications.modify('" + name + "', cls => {\n    \n})", "Copy the script for this class")
                .withStyle(ChatFormatting.GOLD));
        return hash < 0 ? listMethods(source, node) : describeMethod(source, node, query.substring(hash + 1).trim());
    }

    // An exact name (with or without its package) wins over partial matches
    private static List<String> findClasses(String query) {
        String lower = query.toLowerCase(Locale.ROOT);
        List<String> partial = ModList.get().getAllScanData().stream()
                .flatMap(data -> data.getClasses().stream()).map(c -> c.clazz().getClassName())
                .filter(name -> name.toLowerCase(Locale.ROOT).contains(lower)).distinct().sorted().toList();
        List<String> exact = partial.stream().filter(name -> name.equals(query) || name.endsWith("." + query)).toList();
        return exact.isEmpty() ? partial : exact;
    }

    private static int listMethods(CommandSourceStack source, ClassNode node) {
        if ((node.access & Opcodes.ACC_ENUM) != 0) {
            line(source, Component.literal("  enum values: " + node.fields.stream().filter(f -> (f.access & Opcodes.ACC_ENUM) != 0)
                    .map(f -> f.name).collect(Collectors.joining(", "))).withStyle(ChatFormatting.GRAY));
        }

        for (MethodNode method : node.methods) {
            if ((method.access & (Opcodes.ACC_BRIDGE | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) continue;

            line(source, clickable("  " + describe(method), ClickEvent.Action.RUN_COMMAND,
                    "/modmodifications find " + node.name.replace('/', '.') + "#" + method.name + method.desc,
                    "Show what it calls and its fixed values"));
        }

        return node.methods.size();
    }

    private static int describeMethod(CommandSourceStack source, ClassNode node, String wanted) {
        int found = 0;

        for (MethodNode method : node.methods) {
            if (!wanted.equals(method.name) && !wanted.equals(method.name + method.desc)) continue;

            found++;
            line(source, clickable("  " + describe(method), ClickEvent.Action.COPY_TO_CLIPBOARD,
                    "cls.method('" + method.name + method.desc + "')", "Copy this method for a script"));
            Map<String, Integer> calls = new LinkedHashMap<>();
            Map<String, Integer> constants = new LinkedHashMap<>();

            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof MethodInsnNode call && !call.name.startsWith("<")) calls.merge(call.name, 1, Integer::sum);
                Object value = Hooks.constant(insn);
                if (value != null) constants.merge(constantText(value), 1, Integer::sum);
            }

            line(source, Component.literal("    calls: " + counted(calls)).withStyle(ChatFormatting.GRAY));
            line(source, Component.literal("    fixed values: " + counted(constants)).withStyle(ChatFormatting.GRAY));
        }

        return found > 0 ? found : fail(source, "No method '" + wanted + "' in that class");
    }

    // Hooks treat 1 and 1.0 as the same number, so they're counted as one here too
    private static String constantText(Object value) {
        if (!(value instanceof Number number)) return "'" + value + "'";

        double exact = number.doubleValue();
        return exact == Math.rint(exact) && Math.abs(exact) < 1e15 ? Long.toString((long) exact) : value.toString();
    }

    // Shows how many there are, for at(n)
    private static String counted(Map<String, Integer> counts) {
        return counts.entrySet().stream().map(e -> e.getValue() > 1 ? e.getKey() + " (x" + e.getValue() + ")" : e.getKey())
                .collect(Collectors.joining(", "));
    }

    private static String describe(MethodNode method) {
        String args = Arrays.stream(Type.getArgumentTypes(method.desc)).map(ModModificationsCommand::shortName)
                .collect(Collectors.joining(", "));
        return method.name + "(" + args + "): " + shortName(Type.getReturnType(method.desc));
    }

    private static String shortName(Type type) {
        String name = type.getClassName();
        return name.substring(name.lastIndexOf('.') + 1);
    }

    private static MutableComponent clickable(String text, ClickEvent.Action action, String value, String hover) {
        return Component.literal(text).withStyle(style -> style.withClickEvent(new ClickEvent(action, value))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
    }

    private static void line(CommandSourceStack source, Component text) {
        source.sendSuccess(() -> text, false);
    }

    private static int fail(CommandSourceStack source, String message) {
        source.sendFailure(Component.literal(message));
        return 0;
    }
}
