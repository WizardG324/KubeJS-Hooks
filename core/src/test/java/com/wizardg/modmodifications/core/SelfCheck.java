package com.wizardg.modmodifications.core;

import com.wizardg.mmtest.Sample;
import com.wizardg.mmtest.SampleMode;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;

// Runs real early scripts against a small class and checks the changed class behaves
public final class SelfCheck {
    static boolean escaped;
    static final List<String> warnings = new ArrayList<>();
    static final List<String> seen = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("modmods");
        Files.writeString(dir.resolve("a.js"), """
                const name = 'com.wizardg.mmtest.Sample'
                ModModifications.modify(name, cls => {
                    cls.method('insert').before('in').after('out').call('addPower', 'power')
                    cls.method('join(Ljava/lang/String;CF)Ljava/lang/String;').before('join').after('joined')
                    cls.method('bad').after('bad')
                    cls.method('toString').call('toString', 'super')
                    cls.method('twice').replace(10, 20).at(2).replace(10, 1).at(3).replace(10, 9).at(4)
                        .afterCall('scale', 'second').at(2).afterCall('scale', 'both_a').afterCall('scale', 'both_b')
                        .call('scale', 'first').at(1)
                    cls.method('missing').before('x')
                    cls.method('bad').call('nothing', 'y')
                    cls.method('<init>').replace(1000, 5000)
                    cls.method('<clinit>').replace('old label', 'new label')
                    cls.method('describe').replace(0.1, 0.5).replace(5000000000, 6000000000).constant('on', 'on')
                })
                """);
        Files.writeString(dir.resolve("broken.js"), "ModModifications.modify('a.B', cls => cls.method('<init>').before('x'))");
        Files.writeString(dir.resolve("unsafe.js"), "Java.type('java.lang.System').exit(3)");
        // Every one of these must be refused, a script that gets through declares a hook on "escaped.<name>"
        Map<String, String> escapes = Map.of(
                "engine", "engine.factory.scriptEngine.eval('1')",
                "context", "context.getAttribute('x')",
                "no_such", "this.__noSuchProperty__('engine').factory",
                "packages", "java.lang.Runtime.getRuntime()",
                "class", "ModModifications.getClass().getClassLoader()",
                "constructor", "ModModifications.class.forName('java.lang.Runtime')",
                "exit", "quit(); exit(3)",
                "load", "load({name: 'x', script: '1'})",
                "kubejs", "ModModifications.modify('dev.latvian.mods.kubejs.plugin.ClassFilter', c => c.method('a').before('x'))",
                "kubejs_slashes", "ModModifications.modify('dev/latvian/mods/rhino/Context', c => c.method('a').before('x'))");

        for (Map.Entry<String, String> escape : escapes.entrySet()) {
            Path escapeDir = Files.createTempDirectory("modmods-escape");
            Files.writeString(escapeDir.resolve(escape.getKey() + ".js"),
                    escape.getValue() + "\nModModifications.modify('escaped." + escape.getKey() + "', c => c.method('a').before('x'))");
            Map<String, List<Hook>> got = ScriptLoader.load(escapeDir);
            // A refused modify only skips its own block, so the line after it still runs
            boolean refusedBlock = escape.getKey().startsWith("kubejs");
            boolean blocked = refusedBlock ? got.keySet().equals(Set.of("escaped." + escape.getKey())) : got.isEmpty();
            System.out.println((blocked ? "blocked " : "ESCAPED ") + escape.getKey());
            escaped |= !blocked;
        }

        assert !escaped : "a launch script broke out";

        Map<String, List<Hook>> hooks = ScriptLoader.load(dir);
        assert hooks.size() == 1 : hooks;

        Hooks.setHandler(new Hooks.Handler() {
            @Override
            public Object[] before(String id, Object self, Object[] a) {
                if (id.equals("in")) {
                    if (a[1].equals("cancel")) return new Object[]{-1.0};

                    a[2] = 7.0; // Scripts hand over doubles, the method wants a long
                }

                if (id.equals("join")) a[1] = "z";
                return null;
            }

            @Override
            public Object after(String id, Object self, Object[] a, Object result) {
                return switch (id) {
                    case "out" -> ((Integer) result) * 2.0;
                    case "joined" -> result + "!";
                    case "on" -> new StringBuilder("ON");
                    case "bad" -> "not a number";
                    default -> result;
                };
            }

            @Override
            public Object[] call(String id, Object self, Object[] outer, Object target, Object[] a) {
                seen.add(id);

                if (id.equals("first")) {
                    a[0] = 4;
                    return null;
                }

                if (id.equals("super")) return new Object[]{""};

                assert self == target && outer[2].equals(7L) : outer[2];
                if (outer[1].equals("skip")) return new Object[]{null};

                a[0] = (double) a[0] * 10;
                return null;
            }

            @Override
            public Object afterCall(String id, Object self, Object[] outer, Object target, Object[] a, Object result) {
                assert target == null && outer[0].equals(3) : outer[0];
                seen.add(id + a[0] + "," + a[1] + "=" + result);
                return id.equals("second") ? 7.0 : result;
            }

            @Override
            public void warn(String message) {
                warnings.add(message);
            }
        });

        Class<?> type = modify(hooks);
        Method insert = type.getMethod("insert", int.class, String.class, long.class, boolean.class);
        Field power = type.getField("power");
        Object sample = type.getConstructor().newInstance();

        assert insert.invoke(sample, 1, "iron", 3L, false).equals(16);
        assert power.getDouble(sample) == 140 : power.getDouble(sample);
        assert insert.invoke(sample, 1, "skip", 3L, false).equals(16);
        assert insert.invoke(sample, 1, "cancel", 3L, false).equals(-1);
        assert insert.invoke(sample, 1, "iron", 3L, true).equals(16);
        assert power.getDouble(sample) == 140 : "skipped, cancelled and simulated inserts must add nothing";
        assert type.getMethod("join", String.class, char.class, float.class).invoke(null, "a", 'b', 1f).equals("az1.0!");
        assert type.getMethod("bad").invoke(sample).equals(5);
        assert type.getField("capacity").getInt(sample) == 5000;
        assert type.getField("LABEL").get(null).equals("new label");
        assert type.getMethod("describe", boolean.class).invoke(sample, true).equals("ON0.56000000000")
                : type.getMethod("describe", boolean.class).invoke(sample, true);
        seen.clear();
        // The call hook turns 3 into 4, x10 = 40. The second is 3 x20 = 60, replaced by 7. The last 10 became 1
        assert type.getMethod("twice", int.class).invoke(sample, 3).equals(40_008L) : seen;
        assert seen.equals(List.of("first", "both_a4,10.0=40", "both_b4,10.0=40",
                "second3,20.0=60", "both_a3,20.0=7", "both_b3,20.0=7")) : seen;

        for (String bad : List.of("before('x').at(1)", "at(1)", "replace(1, 2).at(0)")) {
            Path badDir = Files.createTempDirectory("modmods-at");
            Files.writeString(badDir.resolve("at.js"), "ModModifications.modify('a.B', c => c.method('m')." + bad + ")");
            assert ScriptLoader.load(badDir).isEmpty() : bad;
        }

        warnings.removeIf(w -> w.contains("at.js"));

        Map<Boolean, Long> outcomes = hooks.values().iterator().next().stream()
                .collect(Collectors.groupingBy(
                        h -> Hooks.APPLIED.equals(Hooks.outcome(Sample.class.getName(), h)),
                        Collectors.counting()));
        assert outcomes.equals(Map.of(true, 18L, false, 3L)) : outcomes;
        assert sample.toString().isEmpty() && seen.contains("super");

        for (String expected : List.of("at(4) is too high, the method only has 3", "broken.js", "unsafe.js", "'missing'", "call nothing", "'bad' gave java.lang.String")) {
            assert warnings.stream().anyMatch(w -> w.contains(expected)) : expected + " not in " + warnings;
        }

        assert warnings.size() == 6 + escapes.size() : warnings;
        System.out.println("Self-check passed. Warnings shown to the user:");
        warnings.forEach(w -> System.out.println("  " + w));

        checkMistakes();
        checkEdgeCases();
        checkFields();
        checkTooLarge();
        checkEnums();
        System.out.println("Edge cases passed");
    }

    private static Class<?> modify(Map<String, List<Hook>> hooks) throws Exception {
        return modify(Sample.class.getName(), hooks);
    }

    private static Class<?> modify(String name, Map<String, List<Hook>> hooks) throws Exception {
        ClassNode node = new ClassNode();
        new ClassReader(name).accept(node, ClassReader.EXPAND_FRAMES);
        HookInjector.apply(node, hooks.values().iterator().next());
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        node.accept(writer);
        byte[] bytes = writer.toByteArray();

        return new ClassLoader(SelfCheck.class.getClassLoader()) {
            Class<?> define() {
                return defineClass(name, bytes, 0, bytes.length);
            }
        }.define();
    }

    private static Map<String, List<Hook>> load(String script) throws Exception {
        Path dir = Files.createTempDirectory("modmods-edge");
        Files.writeString(dir.resolve("edge.js"), script);
        return ScriptLoader.load(dir);
    }

    private static String outcome(Map<String, List<Hook>> hooks, int index) {
        String className = hooks.keySet().iterator().next();
        return Hooks.outcome(className, hooks.get(className).get(index));
    }

    private static void checkMistakes() throws Exception {
        warnings.clear();
        Map<String, List<Hook>> hooks = load("""
                ModModifications.modify('a.Good', cls => {
                    cls.method('one', 'test:one')
                    cls.method('two')
                    cls.method('three').before('three')
                })
                ModModifications.modify('a.Bad', cls => {
                    cls.method('kept_out').before('x')
                    cls.method('four').before('x', 'y')
                })
                ModModifications.modify('a.Unknown', cls => {
                    cls.method('five').befor('x')
                })
                ModModifications.modify('a.Last', cls => cls.method('six').after('six'))
                """);

        assert hooks.keySet().equals(Set.of("a.Good", "a.Last")) : hooks;
        assert hooks.get("a.Good").size() == 1 : hooks;
        assert warnings.size() == 4 : warnings;
        assert warnings.get(0).equals("mod_modifications/edge.js line 2: method(...) only takes the method's name,"
                + " so write method('one').before('test:one'), or use another hook") : warnings;
        assert warnings.get(1).contains("line 3: method('two') does nothing without a hook") : warnings;
        assert warnings.get(2).equals("mod_modifications/edge.js line 8: skipped the changes to a.Bad: before(...) was given the wrong values") : warnings;
        assert warnings.get(3).contains("line 11: skipped the changes to a.Unknown: ") && warnings.get(3).contains("befor") : warnings;
        warnings.forEach(w -> System.out.println("  " + w));

        // Only mistakes in normal scripts go away on /reload
        Hooks.warnOnce("run warning");
        Hooks.warnOnce("run warning");
        assert Hooks.warnings().stream().filter("run warning"::equals).count() == 1 : Hooks.warnings();
        Hooks.scriptsReloaded();
        assert !Hooks.warnings().contains("run warning") && Hooks.warnings().contains(warnings.get(0)) : Hooks.warnings();
    }

    private static void checkEdgeCases() throws Exception {
        Map<String, List<Hook>> hooks = load("""
                ModModifications.modify('com.wizardg.mmtest.Sample', cls => {
                    cls.method('pick').before('pick').replace(0, 100)
                    cls.method('pick(II)I').replace(0, 5).after('picked')
                    cls.method('boxed').after('boxed')
                    cls.method('name').before('wrong')
                    cls.method('bad').before('empty')
                    cls.method('insert').call('addPower', 'shared')
                    cls.method('name').call('addPower', 'shared')
                })
                """);
        List<String> ran = new ArrayList<>();
        warnings.clear();

        Hooks.setHandler(new Hooks.Handler() {
            @Override
            public Object[] before(String id, Object self, Object[] a) {
                if (id.equals("pick")) return a[0].equals(9) ? new Object[]{-1} : null;

                return new Object[]{id.equals("wrong") ? 5.0 : null};
            }

            @Override
            public Object after(String id, Object self, Object[] a, Object result) {
                ran.add(id);
                return id.equals("boxed") ? 2.0 : result;
            }

            @Override
            public Object[] call(String id, Object self, Object[] outer, Object target, Object[] a) {
                return null;
            }

            @Override
            public Object afterCall(String id, Object self, Object[] outer, Object target, Object[] a, Object result) {
                return result;
            }

            @Override
            public void warn(String message) {
                warnings.add(message);
            }
        });

        Class<?> type = modify(hooks);
        Object sample = type.getConstructor().newInstance();
        Method pick = type.getMethod("pick", int.class, int.class);

        // A plain name and a descriptor on one method share a pass, so neither changes the other's code
        assert pick.invoke(sample, 1, 2).equals(103) : pick.invoke(sample, 1, 2);
        assert ran.remove("picked") && pick.invoke(sample, 9, 2).equals(-1) : ran;
        assert ran.stream().noneMatch("picked"::equals) : "after must not run once before has cancelled";
        assert Hooks.APPLIED.equals(outcome(hooks, 1)) : outcome(hooks, 1);
        assert outcome(hooks, 2).contains("another replace") : outcome(hooks, 2);

        assert type.getMethod("boxed").invoke(sample).equals(2);
        assert type.getMethod("name").invoke(sample).equals("name") : "a wrong value must not cancel";
        assert type.getMethod("bad").invoke(sample).equals(0) : "event.cancel() without a value returns 0";

        // The same hook on two methods, where only one has the call
        assert Hooks.APPLIED.equals(outcome(hooks, 7)) : outcome(hooks, 7);
        assert outcome(hooks, 8).contains("doesn't contain") : outcome(hooks, 8);
        assert warnings.stream().anyMatch(w -> w.contains("Sample#name: call addPower 'shared'")) : warnings;
        assert warnings.stream().anyMatch(w -> w.contains("'wrong' gave java.lang.Double")) : warnings;
        assert warnings.stream().noneMatch(w -> w.contains("'empty'")) : warnings;

        assert load("function f() { return f() + 1 }; f()").isEmpty();
        assert warnings.stream().anyMatch(w -> w.contains("calls itself forever")) : warnings;
    }

    private static void checkFields() throws Exception {
        Map<String, List<Hook>> hooks = load("""
                ModModifications.modify('com.wizardg.mmtest.Sample', cls => {
                    cls.method('fields').readField('total', 'read_total').at(1).writeField('total', 'write_total')
                    cls.method('fields').readField('capacity', 'read_a').at(1).readField('capacity', 'read_b').at(1)
                    cls.method('fields').writeField('capacity', 'write_a').writeField('capacity', 'write_b')
                    cls.method('fields').writeField('tag', 'tag').readField('tag', 'wrong_tag').at(1)
                    cls.method('addPower').readField('power', 'power').writeField('power', 'keep')
                    cls.method('fields').readField('power', 'unused')
                    cls.method('fields').writeField('capacity', 'too_high').at(2)
                })
                """);
        List<String> ran = new ArrayList<>();
        warnings.clear();

        Hooks.setHandler(new Hooks.Handler() {
            @Override
            public Object[] before(String id, Object self, Object[] a) {
                return null;
            }

            @Override
            public Object after(String id, Object self, Object[] a, Object result) {
                return result;
            }

            @Override
            public Object[] call(String id, Object self, Object[] outer, Object target, Object[] a) {
                return null;
            }

            @Override
            public Object afterCall(String id, Object self, Object[] outer, Object target, Object[] a, Object result) {
                assert a.length == 0 && outer.length > 0;
                String holder = target == null ? "static" : target == self ? "self" : "other";
                ran.add(id + " " + holder + " " + result);

                return switch (id) {
                    case "read_total" -> 100.0;
                    case "read_a" -> 50.0;
                    case "read_b" -> (int) result + 1;
                    case "write_a" -> (int) result * 2;
                    case "write_b" -> (int) result + 3;
                    case "tag" -> new StringBuilder("new");
                    case "wrong_tag" -> 5.0;
                    case "power" -> 10;
                    default -> result;
                };
            }

            @Override
            public void warn(String message) {
                warnings.add(message);
            }
        });

        Class<?> type = modify(hooks);
        Object sample = type.getConstructor().newInstance();
        Object other = type.getConstructor().newInstance();
        Object result = type.getMethod("fields", type, int.class).invoke(sample, other, 4);

        // (50 + 1 + 4) x2 + 3 = 113, and the total starts from 100
        assert result.equals("113anew104") : result + " " + ran;
        assert ran.equals(List.of("read_total static 0", "write_total static 104", "read_a self 1000", "read_b self 50",
                "write_a other 55", "write_b other 110", "wrong_tag self a", "tag other a4")) : ran;
        assert type.getField("capacity").getInt(sample) == 1000 : "reading must not change the field";
        assert type.getField("capacity").getInt(other) == 113 && type.getField("total").getLong(null) == 104;

        type.getMethod("addPower", double.class).invoke(sample, 1.5);
        assert type.getField("power").getDouble(sample) == 11.5 : type.getField("power").getDouble(sample);

        assert outcome(hooks, 10).contains("doesn't contain") : outcome(hooks, 10);
        assert outcome(hooks, 11).contains("only has 1") : outcome(hooks, 11);
        for (int i = 0; i < 10; i++) assert Hooks.APPLIED.equals(outcome(hooks, i)) : i + " " + outcome(hooks, i);
        assert warnings.stream().anyMatch(w -> w.contains("'wrong_tag' gave java.lang.Double")) : warnings;

        for (String bad : List.of("method('<init>').readField('a', 'x')", "method('m').readField('', 'x')", "method('m').writeField('a')")) {
            assert load("ModModifications.modify('a.B', c => c." + bad + ")").isEmpty() : bad;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void checkEnums() throws Exception {
        Map<String, List<Hook>> hooks = load("""
                ModModifications.modify('com.wizardg.mmtest.SampleMode', cls => {
                    cls.method('<clinit>').replace(10, 11)
                    cls.addEnumValue('TURBO', 500, 1.5, true, 'x', 'fast').addEnumValue('PLAIN')
                    cls.addEnumValue('NAMELESS', 10, 0, false, 'y', null)
                    cls.addEnumValue('FAST')
                    cls.addEnumValue('WRONG', 'text')
                    cls.addEnumValue('FRACTION', 1.5, 1, true, 'x', 'a')
                })
                ModModifications.modify('com.wizardg.mmtest.SampleMode$Abstract', cls => cls.addEnumValue('B'))
                ModModifications.modify('com.wizardg.mmtest.Sample', cls => cls.addEnumValue('B'))
                """);
        String name = SampleMode.class.getName();
        Class<? extends Enum> type = (Class<? extends Enum>) modify(name, Map.of(name, hooks.get(name)));
        Enum[] values = type.getEnumConstants();
        assert Arrays.toString(values).equals("[SLOW, FAST, TURBO, PLAIN, NAMELESS]") : Arrays.toString(values);

        for (int i = 0; i < values.length; i++) {
            assert values[i].ordinal() == i && Enum.valueOf(type, values[i].name()) == values[i];
            assert type.getField(values[i].name()).get(null) == values[i] && type.getField(values[i].name()).isEnumConstant();
        }

        // Maps and sets the enum builds for itself have the new values too
        assert ((Map<?, ?>) type.getField("BY_NAME").get(null)).size() == 5;
        assert EnumSet.allOf(type).size() == 5;
        assert values[0].getClass().getMethod("describe").invoke(values[0]).equals("11 0.5 false a slow");
        assert type.getMethod("describe").invoke(values[2]).equals("500 1.5 true x fast");
        assert type.getMethod("describe").invoke(values[3]).equals("1 1.0 false - none");
        assert type.getMethod("describe").invoke(values[4]).equals("10 0.0 false y null");
        for (int i = 0; i < 4; i++) assert Hooks.APPLIED.equals(outcome(hooks, i)) : outcome(hooks, i);
        assert outcome(hooks, 4).contains("already has a 'FAST'") : outcome(hooks, 4);
        assert outcome(hooks, 5).contains("no constructor") && outcome(hooks, 6).contains("no constructor");

        for (String other : List.of(name + "$Abstract", Sample.class.getName())) {
            modify(other, Map.of(other, hooks.get(other)));
            assert Hooks.outcome(other, hooks.get(other).getFirst()).contains("enum") : other;
        }

        for (String bad : List.of("'A B'", "''", "null", "'A', {}", "'A', undefined")) {
            assert load("ModModifications.modify('a.B', c => c.addEnumValue(" + bad + "))").isEmpty() : bad;
        }
    }

    // Hooks that push a method past Java's size limit are skipped, and the class still loads
    private static void checkTooLarge() throws Exception {
        ClassNode node = new ClassNode();
        node.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "test/Large", null, "java/lang/Object", null);
        MethodVisitor method = node.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "sum", "()I", null, null);
        method.visitCode();
        method.visitInsn(Opcodes.ICONST_0);

        for (int i = 0; i < 3000; i++) {
            method.visitInsn(Opcodes.ICONST_1);
            method.visitInsn(Opcodes.IADD);
        }

        method.visitInsn(Opcodes.IRETURN);
        method.visitMaxs(2, 0);

        Map<String, List<Hook>> hooks = load("ModModifications.modify('test.Large', cls => cls.method('sum').constant(1, 'one'))");
        HookInjector.apply(node, hooks.get("test.Large"));
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        node.accept(writer);
        assert writer.toByteArray().length > 0 && outcome(hooks, 0).contains("too large") : outcome(hooks, 0);
    }
}
