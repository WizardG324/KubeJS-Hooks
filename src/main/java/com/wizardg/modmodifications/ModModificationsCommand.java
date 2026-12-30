package com.wizardg.modmodifications;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.wizardg.modmodifications.core.Hook;
import com.wizardg.modmodifications.core.Hooks;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

// /modmodifications find and status
final class ModModificationsCommand {
    private static final int PAGE_SIZE = 30;
    private static final String NARROW_TIP = "type more of the name to narrow it down";
    private static final Pattern PAGE = Pattern.compile("\\s+(\\d{1,4})$");

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("modmodifications")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("warnings").executes(c -> warnings(c.getSource())))
                .then(Commands.literal("find").then(Commands.argument("class or class#method", StringArgumentType.greedyString())
                        .executes(c -> find(c.getSource(), StringArgumentType.getString(c, "class or class#method"))))));
    }

    private static int status(CommandSourceStack source) {
        Map<String, List<Hook>> declared = Hooks.declared();

        if (declared.isEmpty()) {
            return fail(source, Hooks.warnings().isEmpty() ? "No hooks. Add scripts to kubejs/mod_modifications and restart."
                    : "No hooks loaded, see /modmodifications warnings");
        }

        declared.forEach((className, hooks) -> {
            line(source, Component.literal(className).withStyle(ChatFormatting.GOLD));
            for (Hook hook : hooks) line(source, status(className, hook));
        });
        return declared.size();
    }

    private static int warnings(CommandSourceStack source) {
        List<String> warnings = Hooks.warnings();
        if (warnings.isEmpty()) line(source, Component.literal("No warnings").withStyle(ChatFormatting.GREEN));

        for (String warning : warnings) line(source, Component.literal("- " + warning).withStyle(ChatFormatting.YELLOW));
        return warnings.size();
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

    private static int find(CommandSourceStack source, String text) {
        // A number after the name is the page
        Matcher matcher = PAGE.matcher(text);
        boolean hasPage = matcher.find();
        String query = hasPage ? text.substring(0, matcher.start()) : text;
        int page = hasPage ? Integer.parseInt(matcher.group(1)) : 1;

        int hash = query.indexOf('#');
        String wantedClass = (hash < 0 ? query : query.substring(0, hash)).trim().replace('/', '.');
        List<String> classes = findClasses(wantedClass);

        if (classes.isEmpty()) return fail(source, "No mod class matches '" + wantedClass + "'");

        if (classes.size() > 1) {
            line(source, Component.literal(classes.size() + " classes match, click one:").withStyle(ChatFormatting.GOLD));

            List<MutableComponent> lines = new ArrayList<>();

            for (String name : classes) {
                lines.add(clickable(name, ClickEvent.Action.RUN_COMMAND, "/modmodifications find " + name, "Show its methods"));
            }

            showPage(source, lines, page, query, NARROW_TIP);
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

        line(source, copyable(name, HookScripts.forClass(node), "Copy the script for this class").withStyle(ChatFormatting.GOLD));
        String wanted = hash < 0 ? "" : query.substring(hash + 1).trim();
        return wanted.isEmpty() ? listMembers(source, node, page) : findMethods(source, node, wanted, page);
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

    private static int listMembers(CommandSourceStack source, ClassNode node, int page) {
        // The other pages are only methods
        if (page <= 1) listFields(source, node);

        return listMethods(source, node, "", page);
    }

    private static void listFields(CommandSourceStack source, ClassNode node) {
        if ((node.access & Opcodes.ACC_ENUM) != 0) {
            line(source, Component.literal("  enum values: " + node.fields.stream().filter(f -> (f.access & Opcodes.ACC_ENUM) != 0)
                    .map(f -> f.name).collect(Collectors.joining(", "))).withStyle(ChatFormatting.GRAY));
        }

        List<MutableComponent> fields = new ArrayList<>();

        for (FieldNode field : node.fields) {
            if ((field.access & (Opcodes.ACC_ENUM | Opcodes.ACC_SYNTHETIC)) != 0) continue;

            boolean isStatic = (field.access & Opcodes.ACC_STATIC) != 0;
            String text = (isStatic ? "static " : "") + field.name + ": " + HookScripts.shortName(Type.getType(field.desc));
            fields.add(copyable(text, HookScripts.forField(node, field, isStatic), "Copy how to read this in an event"));
        }

        list(source, "  fields: ", fields);
    }

    private static int listMethods(CommandSourceStack source, ClassNode node, String search, int page) {
        String className = HookScripts.className(node);
        String lower = search.toLowerCase(Locale.ROOT);
        List<MutableComponent> lines = new ArrayList<>();

        for (MethodNode method : node.methods) {
            if ((method.access & (Opcodes.ACC_BRIDGE | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) continue;
            if (!method.name.toLowerCase(Locale.ROOT).contains(lower)) continue;

            lines.add(clickable("  " + describe(method), ClickEvent.Action.RUN_COMMAND,
                    "/modmodifications find " + className + "#" + method.name + method.desc,
                    "Show what you can hook in it"));
        }

        boolean searching = !search.isEmpty();
        showPage(source, lines, page, searching ? className + "#" + search : className,
                searching ? NARROW_TIP : "add #name to search the methods");
        return lines.size();
    }

    // An exact name wins over partial matches
    private static int findMethods(CommandSourceStack source, ClassNode node, String wanted, int page) {
        int found = 0;

        for (MethodNode method : node.methods) {
            if (!wanted.equals(method.name) && !wanted.equals(method.name + method.desc)) continue;

            found++;
            describeMethod(source, method, new HookScripts(node, method));
        }

        if (found == 0) found = listMethods(source, node, wanted, page);

        return found > 0 ? found : fail(source, "No method matches '" + wanted + "' in that class");
    }

    // Chat only keeps 100 lines, so long lists are split up
    private static void showPage(CommandSourceStack source, List<MutableComponent> lines, int wantedPage, String query, String tip) {
        int pages = Math.max(1, (lines.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.clamp(wantedPage, 1, pages);
        int start = (page - 1) * PAGE_SIZE;

        for (MutableComponent text : lines.subList(start, Math.min(start + PAGE_SIZE, lines.size()))) line(source, text);

        if (pages == 1) return;

        MutableComponent footer = Component.literal("Page " + page + " of " + pages).withStyle(ChatFormatting.GOLD);
        if (page > 1) footer.append(pageButton("previous", query, page - 1));
        if (page < pages) footer.append(pageButton("next", query, page + 1));

        line(source, footer.append(Component.literal(" or " + tip).withStyle(ChatFormatting.GRAY)));
    }

    private static MutableComponent pageButton(String name, String query, int page) {
        return Component.literal(" ").append(clickable("[" + name + "]", ClickEvent.Action.RUN_COMMAND,
                "/modmodifications find " + query + " " + page, "Go to page " + page).withStyle(ChatFormatting.AQUA));
    }

    private static void describeMethod(CommandSourceStack source, MethodNode method, HookScripts scripts) {
        // Constructors and static setup only support replace
        boolean canHook = !method.name.startsWith("<");
        boolean hasCode = (method.access & (Opcodes.ACC_BRIDGE | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0;
        MutableComponent title = copyable("  " + describe(method), scripts.method(), "Copy this method for a script");

        if (canHook && hasCode) {
            title.append(option("before", scripts.before(Type.getArgumentTypes(method.desc)), "Copy a script that runs before this method"));
            title.append(option("after", scripts.after(Type.getReturnType(method.desc)), "Copy a script that runs when this method returns"));
        }

        line(source, title);

        Map<String, Found> calls = new LinkedHashMap<>();
        Map<String, Found> reads = new LinkedHashMap<>();
        Map<String, Found> writes = new LinkedHashMap<>();
        Map<String, Found> constants = new LinkedHashMap<>();

        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call && !call.name.startsWith("<")) {
                calls.merge(call.name, new Found(1, Type.getMethodType(call.desc)), Found::add);
            }

            if (insn instanceof FieldInsnNode field) {
                boolean isRead = field.getOpcode() == Opcodes.GETFIELD || field.getOpcode() == Opcodes.GETSTATIC;
                (isRead ? reads : writes).merge(field.name, new Found(1, Type.getType(field.desc)), Found::add);
            }

            Object value = Hooks.constant(insn);
            if (value != null) constants.merge(constantText(value), new Found(1, constantType(value)), Found::add);
        }

        list(source, "    calls: ", entries(calls, (name, call) -> {
            if (!canHook) return plain(name, call);

            Type[] types = call.type == null ? null : call.type.getArgumentTypes();
            Type result = call.type == null ? null : call.type.getReturnType();
            return entry(name, call, scripts.call(name, types), "Copy a script that runs just before this call")
                    .append(option("after", scripts.afterCall(name, result), "Copy a script that changes what this call returns"));
        }));

        list(source, "    reads fields: ", entries(reads, (name, field) -> !canHook ? plain(name, field)
                : entry(name, field, scripts.readField(name, field.type), "Copy a script that changes the value it reads")));

        list(source, "    writes fields: ", entries(writes, (name, field) -> !canHook ? plain(name, field)
                : entry(name, field, scripts.writeField(name, field.type), "Copy a script that changes the value it sets")));

        list(source, "    fixed values: ", entries(constants, (value, constant) -> !canHook
                ? entry(value, constant, scripts.replace(value), "Copy a script that swaps this value")
                : entry(value, constant, scripts.constant(value, constant.type), "Copy a script that changes this value in an event")
                .append(option("replace", scripts.replace(value), "Copy a script that swaps this value at launch"))));
    }

    // How often something is in a method, and its type unless they differ
    private record Found(int count, Type type) {
        Found add(Found other) {
            return new Found(count + other.count, other.type.equals(type) ? type : null);
        }
    }

    private static List<MutableComponent> entries(Map<String, Found> found, BiFunction<String, Found, MutableComponent> entry) {
        List<MutableComponent> entries = new ArrayList<>();
        found.forEach((name, value) -> entries.add(entry.apply(name, value)));
        return entries;
    }

    private static MutableComponent entry(String name, Found found, String script, String hover) {
        String more = found.count > 1 ? "\nIt's in here " + found.count + " times, add .at(2) after it for just the 2nd" : "";
        return copyable(counted(name, found), script, hover + more);
    }

    private static MutableComponent plain(String name, Found found) {
        return Component.literal(counted(name, found));
    }

    // Shows how many there are, for at(n)
    private static String counted(String name, Found found) {
        return found.count > 1 ? name + " (x" + found.count + ")" : name;
    }

    private static MutableComponent option(String name, String script, String hover) {
        return Component.literal(" ").append(copyable("[" + name + "]", script, hover).withStyle(ChatFormatting.AQUA));
    }

    private static void list(CommandSourceStack source, String label, List<MutableComponent> entries) {
        if (entries.isEmpty()) return;

        MutableComponent text = Component.literal(label).withStyle(ChatFormatting.GRAY);

        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) text.append(", ");
            text.append(entries.get(i));
        }

        line(source, text);
    }

    private static Type constantType(Object value) {
        return value instanceof String ? Type.getType(String.class)
                : value instanceof Integer ? Type.INT_TYPE
                : value instanceof Long ? Type.LONG_TYPE
                : value instanceof Float ? Type.FLOAT_TYPE
                : Type.DOUBLE_TYPE;
    }

    // Hooks treat 1 and 1.0 as the same number, so they're counted as one here too
    private static String constantText(Object value) {
        if (!(value instanceof Number number)) return HookScripts.quote((String) value);

        double exact = number.doubleValue();
        return exact == Math.rint(exact) && Math.abs(exact) < 1e15 ? Long.toString((long) exact) : value.toString();
    }

    private static String describe(MethodNode method) {
        String args = Arrays.stream(Type.getArgumentTypes(method.desc)).map(HookScripts::shortName)
                .collect(Collectors.joining(", "));
        return method.name + "(" + args + "): " + HookScripts.shortName(Type.getReturnType(method.desc));
    }

    private static MutableComponent copyable(String text, String script, String hover) {
        return clickable(text, ClickEvent.Action.COPY_TO_CLIPBOARD, script, hover);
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
