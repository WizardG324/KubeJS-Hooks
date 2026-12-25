package com.wizardg.modmodifications.core;

import cpw.mods.modlauncher.api.ITransformer;
import cpw.mods.modlauncher.api.ITransformerVotingContext;
import cpw.mods.modlauncher.api.TargetType;
import cpw.mods.modlauncher.api.TransformerVoteResult;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.coremod.ICoreMod;
import org.objectweb.asm.tree.ClassNode;

public final class ModModificationsCoreMod implements ICoreMod {
    @Override
    public Iterable<? extends ITransformer<?>> getTransformers() {
        Map<String, List<Hook>> hooks;

        try {
            hooks = ScriptLoader.load(FMLPaths.GAMEDIR.get().resolve("kubejs/mod_modifications"));
        } catch (IOException | UncheckedIOException e) {
            Hooks.warn("Couldn't read kubejs/mod_modifications: " + e);
            return List.of();
        }

        Hooks.declare(hooks);
        Hooks.info("Loaded hooks for " + hooks.size() + " classes");
        return hooks.isEmpty() ? List.of() : List.of(new Transformer(hooks));
    }

    private record Transformer(Map<String, List<Hook>> hooks) implements ITransformer<ClassNode> {
        @Override
        public ClassNode transform(ClassNode node, ITransformerVotingContext context) {
            HookInjector.apply(node, hooks.getOrDefault(node.name.replace('/', '.'), List.of()));
            return node;
        }

        @Override
        public TransformerVoteResult castVote(ITransformerVotingContext context) {
            return TransformerVoteResult.YES;
        }

        @Override
        public Set<Target<ClassNode>> targets() {
            return hooks.keySet().stream().map(Target::targetClass).collect(Collectors.toSet());
        }

        @Override
        public TargetType<ClassNode> getTargetType() {
            return TargetType.CLASS;
        }
    }
}
