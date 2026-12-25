package com.wizardg.modmodifications;

import dev.latvian.mods.kubejs.event.EventGroup;
import dev.latvian.mods.kubejs.event.EventGroupRegistry;
import dev.latvian.mods.kubejs.event.EventTargetType;
import dev.latvian.mods.kubejs.event.TargetedEventHandler;
import dev.latvian.mods.kubejs.plugin.KubeJSPlugin;
import dev.latvian.mods.kubejs.script.ScriptTypePredicate;

public final class ModModificationsPlugin implements KubeJSPlugin {
    static final EventGroup GROUP = EventGroup.of("ModModifications");
    static final TargetedEventHandler<String> ON = GROUP
            .add("on", ScriptTypePredicate.ALL, () -> HookKubeEvent.class)
            .hasResult()
            .requiredTarget(EventTargetType.STRING);

    @Override
    public void registerEvents(EventGroupRegistry registry) {
        registry.register(GROUP);
    }
}
