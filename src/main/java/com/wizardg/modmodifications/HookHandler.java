package com.wizardg.modmodifications;

import com.wizardg.modmodifications.core.Hooks;
import dev.latvian.mods.kubejs.event.EventResult;
import dev.latvian.mods.kubejs.script.ScriptType;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

// Passes hooks on to KubeJS scripts
final class HookHandler implements Hooks.Handler {
    @Override
    public Object[] before(String id, Object self, Object[] args) {
        return post(new HookKubeEvent(id, self, args, args, self, null));
    }

    @Override
    public Object after(String id, Object self, Object[] args, Object result) {
        HookKubeEvent event = new HookKubeEvent(id, self, args, args, self, result);
        post(event);
        return event.result;
    }

    @Override
    public Object[] call(String id, Object self, Object[] methodArgs, Object target, Object[] args) {
        return post(new HookKubeEvent(id, self, args, methodArgs, target, null));
    }

    @Override
    public Object afterCall(String id, Object self, Object[] methodArgs, Object target, Object[] args, Object result) {
        HookKubeEvent event = new HookKubeEvent(id, self, args, methodArgs, target, result);
        post(event);
        return event.result;
    }

    @Override
    public void warn(String message) {
        ScriptType.STARTUP.console.warn("[KubeJS Hooks] " + message);
        WarningChat.tell(message);
    }

    private static Object[] post(HookKubeEvent event) {
        if (!ModModificationsPlugin.ON.hasListeners(event.id)) return null;

        ScriptType type = currentType();
        if (type == null) return null;

        Object dangerous = event.dangerousValue();

        if (dangerous != null) {
            Hooks.warnOnce("Hook '" + event.id + "' didn't run: scripts aren't allowed to use " + dangerous.getClass().getName());
            return null;
        }

        EventResult result = ModModificationsPlugin.ON.post(type, event.id, event);
        return result.interruptFalse() ? new Object[]{result.value()} : null;
    }

    // Scripts aren't thread-safe, so hooks only fire on the main server and client threads
    private static ScriptType currentType() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null && server.isSameThread()) return ScriptType.SERVER;

        return FMLEnvironment.getDist().isClient() && Client.isMainThread() ? ScriptType.CLIENT : null;
    }

    // Separate class so dedicated servers never load client code
    private static final class Client {
        static boolean isMainThread() {
            Minecraft minecraft = Minecraft.getInstance();
            return minecraft != null && minecraft.isSameThread();
        }
    }
}
