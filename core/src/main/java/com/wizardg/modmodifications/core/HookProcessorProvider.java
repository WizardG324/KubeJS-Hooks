package com.wizardg.modmodifications.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.transformation.ClassProcessor;
import net.neoforged.neoforgespi.transformation.ClassProcessorIds;
import net.neoforged.neoforgespi.transformation.ClassProcessorProvider;
import net.neoforged.neoforgespi.transformation.ProcessorName;

public final class HookProcessorProvider implements ClassProcessorProvider {
    @Override
    public void createProcessors(Context context, Collector collector) {
        Map<String, List<Hook>> hooks;

        try {
            hooks = ScriptLoader.load(FMLPaths.GAMEDIR.get().resolve("kubejs/mod_modifications"));
        } catch (IOException | UncheckedIOException e) {
            Hooks.warn("Couldn't read kubejs/mod_modifications: " + e);
            return;
        }

        Hooks.declare(hooks);
        Hooks.info("Loaded hooks for " + hooks.size() + " classes");
        if (!hooks.isEmpty()) collector.add(new HookProcessor(hooks));
    }

    private static final class HookProcessor implements ClassProcessor {
        private final Map<String, List<Hook>> hooks;

        private HookProcessor(Map<String, List<Hook>> hooks) {
            this.hooks = hooks;
        }

        @Override
        public ProcessorName name() {
            return new ProcessorName("kubejs_mod_modifications", "hooks");
        }

        @Override
        public Set<ProcessorName> runsAfter() {
            return Set.of(ClassProcessorIds.COMPUTING_FRAMES, ClassProcessorIds.RUNTIME_ENUM_EXTENDER, ClassProcessorIds.ACCESS_TRANSFORMERS);
        }

        // Mixins would change the code that hooks look for
        @Override
        public Set<ProcessorName> runsBefore() {
            return Set.of(ClassProcessorIds.MIXIN);
        }

        @Override
        public boolean handlesClass(SelectionContext context) {
            return hooks.containsKey(context.type().getClassName());
        }

        @Override
        public ComputeFlags processClass(TransformationContext context) {
            HookInjector.apply(context.node(), hooks.get(context.type().getClassName()));
            return ComputeFlags.COMPUTE_FRAMES;
        }
    }
}
