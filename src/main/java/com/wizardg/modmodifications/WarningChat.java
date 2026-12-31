package com.wizardg.modmodifications;

import com.wizardg.modmodifications.core.Hooks;
import dev.latvian.mods.kubejs.CommonProperties;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

// Tells operators about script mistakes, like KubeJS does for its own scripts
final class WarningChat {
    private WarningChat() {
    }

    static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        int count = Hooks.warnings().size();
        if (count == 0 || !(event.getEntity() instanceof ServerPlayer player) || !canSee(player)) return;

        player.sendSystemMessage(Component.literal("KubeJS Hooks has " + count + (count == 1 ? " warning" : " warnings") + ", click to show")
                .withStyle(style -> style.withColor(ChatFormatting.YELLOW)
                        .withClickEvent(new ClickEvent.RunCommand("/modmodifications warnings"))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal("/modmodifications warnings")))));
    }

    // No player means everyone, which is what /reload does
    static void synced(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) Hooks.scriptsReloaded();
    }

    static void tell(String message) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;

        // Classes can load on any thread
        server.execute(() -> {
            // Still starting, so players hear about it when they join
            if (server.getPlayerList() == null) return;

            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (canSee(player)) player.sendSystemMessage(Component.literal("[KubeJS Hooks] " + message).withStyle(ChatFormatting.YELLOW));
            }
        });
    }

    private static boolean canSee(ServerPlayer player) {
        return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER) && !CommonProperties.get().hideServerScriptErrors;
    }
}
