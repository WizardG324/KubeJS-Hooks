package com.wizardg.modmodifications.core;

import java.util.Arrays;
import java.util.List;
import org.objectweb.asm.MethodTooLargeException;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.commons.Method;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodNode;

// Adds values to the end of an enum, before anything can see its list of values
final class EnumExtender {
    private static final Method COPY_OF = Method.getMethod("Object[] copyOf(Object[], int)");
    private static final int VALUE_ACCESS =
            Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_ENUM;

    private EnumExtender() {
    }

    static void apply(ClassNode node, Hook hook) {
        String className = node.name.replace('/', '.');
        String problem;

        try {
            problem = add(node, hook.method(), (List<?>) hook.detail());
        } catch (MethodTooLargeException e) {
            problem = "it makes the enum too large for Java";
        } catch (RuntimeException e) {
            problem = "couldn't change the enum: " + e;
        }

        if (problem == null) Hooks.applied(className, hook);
        else Hooks.skipped(className, hook, problem);
    }

    // Returns why it couldn't be added, or null. The class only changes once nothing can go wrong anymore
    private static String add(ClassNode node, String name, List<?> args) {
        if ((node.access & Opcodes.ACC_ENUM) == 0) return "the class isn't an enum";
        if ((node.access & Opcodes.ACC_ABSTRACT) != 0) return "every value of this enum needs its own code";
        if (node.fields.stream().anyMatch(f -> f.name.equals(name))) return "the enum already has a '" + name + "'";

        Method constructor = null;
        Object[] values = null;

        for (MethodNode method : node.methods) {
            // Java puts the name and position in front of an enum's own arguments
            if (!method.name.equals("<init>") || !method.desc.startsWith("(Ljava/lang/String;I")) continue;

            values = convert(args, Type.getArgumentTypes(method.desc));

            if (values != null) {
                constructor = new Method("<init>", method.desc);
                break;
            }
        }

        if (constructor == null) return "no constructor of the enum takes " + (args.isEmpty() ? "no values" : args);

        for (int i = 0; i < node.methods.size(); i++) {
            MethodNode original = node.methods.get(i);
            if (!original.name.equals("<clinit>")) continue;

            MethodNode copy = HookInjector.copy(original);

            for (AbstractInsnNode insn : copy.instructions) {
                if (!storesValues(node, insn)) continue;

                copy.instructions.insertBefore(insn, addValue(copy, Type.getObjectType(node.name), name, constructor, values));
                HookInjector.checkSize(copy);
                node.methods.set(i, copy);
                node.fields.add(new FieldNode(VALUE_ACCESS, name, "L" + node.name + ";", null, null));
                return null;
            }
        }

        return "couldn't find the enum's list of values";
    }

    // The hidden array behind values(), usually called $VALUES
    private static boolean storesValues(ClassNode node, AbstractInsnNode insn) {
        return insn.getOpcode() == Opcodes.PUTSTATIC && insn instanceof FieldInsnNode put && put.owner.equals(node.name)
                && put.desc.equals("[L" + node.name + ";")
                && node.fields.stream().anyMatch(f -> f.name.equals(put.name) && (f.access & Opcodes.ACC_SYNTHETIC) != 0);
    }

    // Starts and ends with the array of values on the stack
    private static InsnList addValue(MethodNode method, Type type, String name, Method constructor, Object[] args) {
        Type arrayType = Type.getType("[" + type.getDescriptor());
        Type[] argTypes = constructor.getArgumentTypes();
        int array = method.maxLocals++;

        return HookInjector.code(method, g -> {
            g.var(Opcodes.ASTORE, array);

            // NAME = new Type("NAME", array.length, args...)
            g.newInstance(type);
            g.dup();
            g.push(name);
            g.var(Opcodes.ALOAD, array);
            g.arrayLength();
            for (int i = 0; i < args.length; i++) push(g, args[i], argTypes[i + 2]);
            g.invokeConstructor(type, constructor);
            g.putStatic(type, name, type);

            // array = Arrays.copyOf(array, array.length + 1), with the new value at the end
            g.var(Opcodes.ALOAD, array);
            g.dup();
            g.arrayLength();
            g.push(1);
            g.math(GeneratorAdapter.ADD, Type.INT_TYPE);
            g.invokeStatic(Type.getType(Arrays.class), COPY_OF);
            g.checkCast(arrayType);
            g.dup();
            g.var(Opcodes.ALOAD, array);
            g.arrayLength();
            g.getStatic(type, name, type);
            g.arrayStore(type);
        });
    }

    private static void push(GeneratorAdapter g, Object value, Type type) {
        switch (type.getSort()) {
            case Type.BOOLEAN -> g.push((boolean) value);
            case Type.CHAR -> g.push((int) (char) value);
            case Type.BYTE, Type.SHORT, Type.INT -> g.push(((Number) value).intValue());
            case Type.LONG -> g.push(((Number) value).longValue());
            case Type.FLOAT -> g.push(((Number) value).floatValue());
            case Type.DOUBLE -> g.push(((Number) value).doubleValue());
            default -> g.push((String) value);
        }
    }

    // Null if the values don't fit the constructor
    private static Object[] convert(List<?> args, Type[] types) {
        if (args.size() != types.length - 2) return null;

        Object[] converted = new Object[args.size()];

        for (int i = 0; i < converted.length; i++) {
            Object value = args.get(i);
            Type type = types[i + 2];

            boolean fits = switch (type.getSort()) {
                case Type.BOOLEAN -> value instanceof Boolean;
                case Type.CHAR -> value instanceof String s && s.length() == 1;
                case Type.BYTE -> value instanceof Number n && n.doubleValue() == n.byteValue();
                case Type.SHORT -> value instanceof Number n && n.doubleValue() == n.shortValue();
                case Type.INT -> value instanceof Number n && n.doubleValue() == n.intValue();
                case Type.LONG -> value instanceof Number n && n.doubleValue() == n.longValue();
                case Type.FLOAT, Type.DOUBLE -> value instanceof Number;
                default -> value == null || value instanceof String && type.getClassName().equals("java.lang.String");
            };

            if (!fits) return null;
            converted[i] = type.getSort() == Type.CHAR ? ((String) value).charAt(0) : value;
        }

        return converted;
    }
}
