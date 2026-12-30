package com.wizardg.modmodifications;

import com.wizardg.modmodifications.core.Hooks;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

@Mod("kubejs_mod_modifications")
public final class ModModificationsMod {
    public ModModificationsMod() {
        Hooks.setHandler(new HookHandler());
        NeoForge.EVENT_BUS.addListener(ModModificationsCommand::register);
        NeoForge.EVENT_BUS.addListener(WarningChat::loggedIn);
        NeoForge.EVENT_BUS.addListener(WarningChat::synced);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> ExtraData.clear());

        for (String name : Hooks.declared().keySet()) {
            if (!classExists(name)) {
                Hooks.warn("Class " + name + " doesn't exist, so its hooks do nothing. Is the mod installed?");
            }
        }
    }

    // Looks the file up without loading the class, which would be too early for some mods
    static boolean classExists(String name) {
        return ModModificationsMod.class.getClassLoader().getResource(name.replace('.', '/') + ".class") != null;
    }
}
