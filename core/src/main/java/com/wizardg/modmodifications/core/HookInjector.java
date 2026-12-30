package com.wizardg.modmodifications.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodTooLargeException;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.commons.Method;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

// Writes the hook calls into a class, ModLauncher recomputes frames and max stack afterwards
final class HookInjector {
    private static final Type HOOKS = Type.getType(Hooks.class);
    private static final Type OBJECT = Type.getType(Object.class);
    private static final Method BEFORE =
            Method.getMethod("Object[] before(String, Object, Object[])");
    private static final Method AFTER =
            Method.getMethod("Object after(String, Object, Object[], Object)");
    private static final Method CALL =
            Method.getMethod("Object[] call(String, Object, Object[], Object, Object[])");
    private static final Method AFTER_CALL =
            Method.getMethod("Object afterCall(String, Object, Object[], Object, Object[], Object)");
    private static final Method CANCELLED =
            Method.getMethod("Object[] cancelled(Object[], Class, String)");
    private static final Method COERCE =
            Method.getMethod("Object coerce(Object, Object, Class, String)");

    private final MethodNode method;
    private final Set<Hook> applied = new HashSet<>();
    private final Map<Hook, String> problems = new HashMap<>();
    private final boolean isStatic;
    private final Type[] argTypes;
    private final Type returnType;
    // Local holding the method's arguments, captured on entry
    private final int argsLocal;

    private HookInjector(MethodNode method) {
        this.method = method;
        this.isStatic = (method.access & Opcodes.ACC_STATIC) != 0;
        this.argTypes = Type.getArgumentTypes(method.desc);
        this.returnType = Type.getReturnType(method.desc);
        this.argsLocal = newLocal(OBJECT);
    }

    static void apply(ClassNode node, List<Hook> hooks) {
        String className = node.name.replace('/', '.');
        Set<Hook> applied = new HashSet<>();
        Map<Hook, String> problems = new HashMap<>();

        for (int i = 0; i < node.methods.size(); i++) {
            MethodNode original = node.methods.get(i);
            // Bridge methods only forward to the real one, which would fire hooks twice
            if ((original.access & Opcodes.ACC_BRIDGE) != 0) continue;

            // All at once, so 'fill' and 'fill(II)V' never land on each other's code
            List<Hook> methodHooks = hooks.stream()
                    .filter(h -> h.kind() != Hook.Kind.ENUM_VALUE && Hook.matches(h.method(), original.name, original.desc)).toList();
            if (methodHooks.isEmpty()) continue;

            if ((original.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) {
                for (Hook hook : methodHooks) {
                    problems.put(hook, "the method has no code here; target the class that implements it");
                }

                continue;
            }

            // Work on a copy so a failed hook leaves the mod's method untouched
            try {
                MethodNode copy = copy(original);
                HookInjector injector = new HookInjector(copy);
                injector.inject(methodHooks);
                checkSize(copy);
                node.methods.set(i, copy);
                applied.addAll(injector.applied);
                problems.putAll(injector.problems);
                for (Hook hook : methodHooks) problems.putIfAbsent(hook, "the method doesn't contain that");
            } catch (MethodTooLargeException e) {
                for (Hook hook : methodHooks) problems.put(hook, "its hooks make the method too large for Java");
            } catch (RuntimeException e) {
                for (Hook hook : methodHooks) problems.put(hook, "couldn't change the method: " + e);
            }
        }

        for (Hook hook : hooks) {
            // After the replacements, so those never land on the new value's code
            if (hook.kind() == Hook.Kind.ENUM_VALUE) EnumExtender.apply(node, hook);
            else if (applied.contains(hook)) Hooks.applied(className, hook);
            else Hooks.skipped(className, hook, problems.getOrDefault(hook, "no method '" + hook.method() + "' in the class"));
        }
    }

    static MethodNode copy(MethodNode original) {
        MethodNode copy = new MethodNode(Opcodes.ASM9, original.access, original.name, original.desc,
                original.signature, original.exceptions.toArray(String[]::new));
        original.accept(copy);
        return copy;
    }

    // Throws MethodTooLargeException now, ModLauncher would only find out when it's too late to skip the hooks
    static void checkSize(MethodNode method) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "SizeCheck", null, "java/lang/Object", null);
        MethodVisitor target = writer.visitMethod(method.access, method.name, method.desc, null, null);
        method.accept(new MethodVisitor(Opcodes.ASM9, target) {
            @Override
            public void visitFrame(int type, int localCount, Object[] locals, int stackCount, Object[] stack) {
                // Out of date after the changes, and not part of the size
            }
        });
        writer.toByteArray();
    }

    private void inject(List<Hook> hooks) {
        // Snapshot first, so hooks never land on code added by other hooks
        List<AbstractInsnNode> original = List.of(method.instructions.toArray());

        for (Hook hook : hooks) {
            if (hook.kind() == Hook.Kind.BEFORE) applied.add(hook);

            if (hook.kind() == Hook.Kind.CALL) {
                for (AbstractInsnNode insn : matches(hook, original)) injectCall(hook, (MethodInsnNode) insn);
            }

            if (hook.kind() == Hook.Kind.WRITE_FIELD) {
                for (AbstractInsnNode insn : matches(hook, original)) injectWriteField(hook, (FieldInsnNode) insn);
            }

            if (hook.kind() == Hook.Kind.AFTER) {
                applied.add(hook);

                for (AbstractInsnNode insn : original) {
                    if (insn.getOpcode() >= Opcodes.IRETURN && insn.getOpcode() <= Opcodes.RETURN) {
                        method.instructions.insertBefore(insn, code(g -> filterValue(g, hook, returnType)));
                    }
                }
            }
        }

        // The last one placed behind an instruction runs first, so work backwards to keep script order
        for (Hook hook : hooks.reversed()) {
            if (hook.kind() == Hook.Kind.AFTER_CALL) {
                for (AbstractInsnNode insn : matches(hook, original)) injectAfterCall(hook, (MethodInsnNode) insn);
            }

            if (hook.kind() == Hook.Kind.READ_FIELD) {
                for (AbstractInsnNode insn : matches(hook, original)) injectReadField(hook, (FieldInsnNode) insn);
            }

            if (hook.kind() == Hook.Kind.CONSTANT) {
                for (AbstractInsnNode insn : matches(hook, original)) {
                    method.instructions.insert(insn, code(g -> filterValue(g, hook, constantType(constant(insn)))));
                }
            }
        }

        // Last, because it swaps out instructions the hooks above are placed around
        Set<AbstractInsnNode> replaced = new HashSet<>();

        for (Hook hook : hooks) {
            if (hook.kind() != Hook.Kind.REPLACE) continue;

            for (AbstractInsnNode insn : matches(hook, original)) {
                // The first replacement wins
                if (!replaced.add(insn)) {
                    problems.put(hook, "another replace already changed that");
                    continue;
                }

                applied.add(hook);
                method.instructions.set(insn, new LdcInsnNode(convert(hook.replacement(), constant(insn))));
            }
        }

        // Constructors only ever get replacements, so this never runs before super()
        if (hooks.stream().allMatch(h -> h.kind() == Hook.Kind.REPLACE)) return;

        method.instructions.insert(code(g -> {
            g.loadArgArray();
            g.var(Opcodes.ASTORE, argsLocal);

            for (Hook hook : hooks) {
                if (hook.kind() == Hook.Kind.BEFORE) before(g, hook);
            }
        }));
    }

    // The instructions a hook is about, narrowed down by its `at`. Marks any hook but replace as applied if there are any
    private List<AbstractInsnNode> matches(Hook hook, List<AbstractInsnNode> original) {
        List<AbstractInsnNode> found = original.stream().filter(insn -> switch (hook.kind()) {
            case CALL, AFTER_CALL -> insn instanceof MethodInsnNode call && !call.name.startsWith("<")
                    && Hook.matches((String) hook.detail(), call.name, call.desc);
            case READ_FIELD -> (insn.getOpcode() == Opcodes.GETFIELD || insn.getOpcode() == Opcodes.GETSTATIC)
                    && ((FieldInsnNode) insn).name.equals(hook.detail());
            case WRITE_FIELD -> (insn.getOpcode() == Opcodes.PUTFIELD || insn.getOpcode() == Opcodes.PUTSTATIC)
                    && ((FieldInsnNode) insn).name.equals(hook.detail());
            case CONSTANT, REPLACE -> sameConstant(hook.detail(), constant(insn));
            case BEFORE, AFTER, ENUM_VALUE -> false;
        }).toList();

        if (hook.at() > 0) {
            if (hook.at() > found.size()) {
                if (!found.isEmpty()) {
                    problems.put(hook, "at(" + hook.at() + ") is too high, the method only has " + found.size());
                }

                return List.of();
            }

            found = List.of(found.get(hook.at() - 1));
        }

        if (!found.isEmpty() && hook.kind() != Hook.Kind.REPLACE) applied.add(hook);
        return found;
    }

    // The number or text an instruction puts on the stack, or null
    static Object constant(AbstractInsnNode insn) {
        int op = insn.getOpcode();
        if (op >= Opcodes.ICONST_M1 && op <= Opcodes.ICONST_5) return op - Opcodes.ICONST_0;
        if (op == Opcodes.LCONST_0 || op == Opcodes.LCONST_1) return (long) (op - Opcodes.LCONST_0);
        if (op >= Opcodes.FCONST_0 && op <= Opcodes.FCONST_2) return (float) (op - Opcodes.FCONST_0);
        if (op == Opcodes.DCONST_0 || op == Opcodes.DCONST_1) return (double) (op - Opcodes.DCONST_0);
        if (op == Opcodes.BIPUSH || op == Opcodes.SIPUSH) return ((IntInsnNode) insn).operand;
        if (insn instanceof LdcInsnNode ldc && (ldc.cst instanceof Number || ldc.cst instanceof String)) return ldc.cst;

        return null;
    }

    private static boolean sameConstant(Object wanted, Object value) {
        if (!(wanted instanceof Number w) || !(value instanceof Number v)) return wanted.equals(value);

        // Scripts write 0.1 as a double, which isn't quite the float 0.1
        return v instanceof Float ? w.floatValue() == v.floatValue() : w.doubleValue() == v.doubleValue();
    }

    private static Type constantType(Object value) {
        return switch (value) {
            case Integer i -> Type.INT_TYPE;
            case Long l -> Type.LONG_TYPE;
            case Float f -> Type.FLOAT_TYPE;
            case Double d -> Type.DOUBLE_TYPE;
            default -> Type.getType(String.class);
        };
    }

    private static Object convert(Object replacement, Object original) {
        if (!(replacement instanceof Number n)) return replacement;

        return switch (original) {
            case Integer i -> n.intValue();
            case Long l -> n.longValue();
            case Float f -> n.floatValue();
            default -> n.doubleValue();
        };
    }

    private void before(Gen g, Hook hook) {
        g.push(hook.id());
        loadSelf(g);
        g.var(Opcodes.ALOAD, argsLocal);
        g.invokeStatic(HOOKS, BEFORE);
        ifCancelled(g, hook, returnType, g::returnValue);

        for (int i = 0; i < argTypes.length; i++) {
            loadCoerced(g, argsLocal, i, argTypes[i], hook, i, true);
            g.storeArg(i);
            // Keep the captured copy in step with what the method really uses
            g.var(Opcodes.ALOAD, argsLocal);
            g.push(i);
            g.loadArg(i);
            g.valueOf(argTypes[i]);
            g.arrayStore(OBJECT);
        }
    }

    // Lets the script change the value on top of the stack
    private void filterValue(Gen g, Hook hook, Type type) {
        filterValue(g, hook, type, AFTER, () -> g.var(Opcodes.ALOAD, argsLocal));
    }

    private void filterValue(Gen g, Hook hook, Type type, Method hookMethod, Runnable loadContext) {
        boolean isVoid = type == Type.VOID_TYPE;
        int value = newLocal(OBJECT);

        if (isVoid) g.visitInsn(Opcodes.ACONST_NULL);
        else g.valueOf(type);
        g.var(Opcodes.ASTORE, value);

        g.push(hook.id());
        loadSelf(g);
        loadContext.run();
        g.var(Opcodes.ALOAD, value);
        g.invokeStatic(HOOKS, hookMethod);

        if (isVoid) {
            g.pop();
        } else {
            g.var(Opcodes.ALOAD, value);
            coerce(g, type, hook);
        }
    }

    private void injectCall(Hook hook, MethodInsnNode call) {
        CapturedCall captured = new CapturedCall(call);
        Label end = new Label();

        method.instructions.insertBefore(call, code(g -> {
            captured.capture(g);
            g.push(hook.id());
            loadSelf(g);
            captured.loadContext(g);
            g.invokeStatic(HOOKS, CALL);
            ifCancelled(g, hook, Type.getReturnType(call.desc), () -> g.goTo(end));

            captured.loadTarget(g);

            for (int i = 0; i < captured.types.length; i++) {
                loadCoerced(g, captured.args, i, captured.types[i], hook, captured.locals[i], false);
            }
        }));
        method.instructions.insert(call, code(g -> g.mark(end)));
    }

    private void injectAfterCall(Hook hook, MethodInsnNode call) {
        CapturedCall captured = new CapturedCall(call);
        method.instructions.insertBefore(call, code(g -> {
            captured.capture(g);
            captured.loadTarget(g);

            for (int i = 0; i < captured.types.length; i++) {
                g.var(captured.types[i].getOpcode(Opcodes.ILOAD), captured.locals[i]);
            }
        }));
        method.instructions.insert(call, code(g -> filterValue(g, hook, Type.getReturnType(call.desc),
                AFTER_CALL, () -> captured.loadContext(g))));
    }

    private void injectReadField(Hook hook, FieldInsnNode field) {
        int target = newLocal(OBJECT);

        method.instructions.insertBefore(field, code(g -> {
            if (field.getOpcode() == Opcodes.GETFIELD) g.dup();
            else g.visitInsn(Opcodes.ACONST_NULL);

            g.var(Opcodes.ASTORE, target);
        }));

        method.instructions.insert(field, code(g -> filterField(g, hook, field, target)));
    }

    private void injectWriteField(Hook hook, FieldInsnNode field) {
        Type type = Type.getType(field.desc);
        boolean hasTarget = field.getOpcode() == Opcodes.PUTFIELD;
        int value = newLocal(type);
        int target = newLocal(OBJECT);

        method.instructions.insertBefore(field, code(g -> {
            g.var(type.getOpcode(Opcodes.ISTORE), value);
            if (!hasTarget) g.visitInsn(Opcodes.ACONST_NULL);
            g.var(Opcodes.ASTORE, target);

            if (hasTarget) g.var(Opcodes.ALOAD, target);
            g.var(type.getOpcode(Opcodes.ILOAD), value);
            filterField(g, hook, field, target);
        }));
    }

    // Scripts see a field like a call without values, made on the object that holds it
    private void filterField(Gen g, Hook hook, FieldInsnNode field, int target) {
        filterValue(g, hook, Type.getType(field.desc), AFTER_CALL, () -> {
            g.var(Opcodes.ALOAD, argsLocal);
            g.var(Opcodes.ALOAD, target);
            g.push(0);
            g.newArray(OBJECT);
        });
    }

    // Moves what a call is about to use off the stack and into locals, plus an array for scripts
    private final class CapturedCall {
        private final Type[] types;
        private final int[] locals;
        private final boolean hasTarget;
        private final int target = newLocal(OBJECT);
        private final int args = newLocal(OBJECT);

        private CapturedCall(MethodInsnNode call) {
            types = Type.getArgumentTypes(call.desc);
            hasTarget = call.getOpcode() != Opcodes.INVOKESTATIC;
            locals = new int[types.length];
            for (int i = 0; i < types.length; i++) locals[i] = newLocal(types[i]);
        }

        private void capture(Gen g) {
            for (int i = types.length - 1; i >= 0; i--) g.var(types[i].getOpcode(Opcodes.ISTORE), locals[i]);
            if (!hasTarget) g.visitInsn(Opcodes.ACONST_NULL);
            g.var(Opcodes.ASTORE, target);

            g.push(types.length);
            g.newArray(OBJECT);

            for (int i = 0; i < types.length; i++) {
                g.dup();
                g.push(i);
                g.var(types[i].getOpcode(Opcodes.ILOAD), locals[i]);
                g.valueOf(types[i]);
                g.arrayStore(OBJECT);
            }

            g.var(Opcodes.ASTORE, args);
        }

        private void loadTarget(Gen g) {
            if (hasTarget) g.var(Opcodes.ALOAD, target);
        }

        // Method arguments, call target, call arguments
        private void loadContext(Gen g) {
            g.var(Opcodes.ALOAD, argsLocal);
            g.var(Opcodes.ALOAD, target);
            g.var(Opcodes.ALOAD, args);
        }
    }

    // Expects a hook's Object[] on the stack, if it isn't null unwraps its value and runs `exit`
    private static void ifCancelled(Gen g, Hook hook, Type type, Runnable exit) {
        Label carryOn = new Label();

        if (type != Type.VOID_TYPE) {
            g.push(type);
            g.push(hook.id());
            g.invokeStatic(HOOKS, CANCELLED);
        }

        g.dup();
        g.ifNull(carryOn);

        if (type == Type.VOID_TYPE) {
            g.pop();
        } else {
            g.push(0);
            g.arrayLoad(OBJECT);
            g.unbox(type);
        }

        exit.run();
        g.mark(carryOn);
        g.pop();
    }

    // Loads array[index], falling back to the original value in `oldLocal` (or argument)
    private static void loadCoerced(Gen g, int array, int index, Type type, Hook hook, int oldLocal, boolean oldIsArg) {
        g.var(Opcodes.ALOAD, array);
        g.push(index);
        g.arrayLoad(OBJECT);
        if (oldIsArg) g.loadArg(oldLocal);
        else g.var(type.getOpcode(Opcodes.ILOAD), oldLocal);
        g.valueOf(type);
        coerce(g, type, hook);
    }

    // Stack: new value, old value -> value of `type`
    private static void coerce(Gen g, Type type, Hook hook) {
        g.push(type);
        g.push(hook.id());
        g.invokeStatic(HOOKS, COERCE);
        g.unbox(type);
    }

    private void loadSelf(Gen g) {
        if (isStatic) g.visitInsn(Opcodes.ACONST_NULL);
        else g.loadThis();
    }

    private int newLocal(Type type) {
        int index = method.maxLocals;
        method.maxLocals += type.getSize();
        return index;
    }

    private InsnList code(Consumer<Gen> writer) {
        return code(method, writer);
    }

    static InsnList code(MethodNode method, Consumer<Gen> writer) {
        MethodNode temp = new MethodNode(Opcodes.ASM9, method.access, method.name, method.desc, null, null);
        writer.accept(new Gen(temp));
        return temp.instructions;
    }

    static final class Gen extends GeneratorAdapter {
        private Gen(MethodNode target) {
            super(Opcodes.ASM9, target, target.access, target.name, target.desc);
        }

        // GeneratorAdapter renumbers locals in visitVarInsn, these are already final
        void var(int opcode, int local) {
            mv.visitVarInsn(opcode, local);
        }
    }
}
