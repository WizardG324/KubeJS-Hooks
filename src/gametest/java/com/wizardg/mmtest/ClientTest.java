package com.wizardg.mmtest;

import appeng.api.config.CondenserOutput;
import appeng.blockentity.misc.CondenserBlockEntity;
import appeng.client.gui.implementations.CondenserScreen;
import appeng.client.gui.widgets.SettingToggleButton;
import appeng.menu.MenuOpener;
import appeng.menu.implementations.CondenserMenu;
import appeng.menu.locator.MenuLocators;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// gradlew runClientTest: opens a real condenser screen, clicks through its modes, then closes the game
@EventBusSubscriber(modid = "mmtest", value = Dist.CLIENT)
public final class ClientTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("mmtest");
    private static final boolean ENABLED = Boolean.getBoolean("mmtest.client");
    // The mode the scripts add, and part of its tooltip
    private static final String MODE = System.getProperty("mmtest.mode", "NETHER_STAR");
    private static final String TOOLTIP = System.getProperty("mmtest.tooltip", "Nether Stars");
    private static final List<String> seen = new ArrayList<>();
    private static int step;
    private static int wait;
    private static int ticks;
    private static BlockPos pos;

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;

        try {
            if (++ticks > 20 * 90) throw new AssertionError("timed out at step " + step + ", modes " + seen);
            if (--wait <= 0) run(Minecraft.getInstance());
        } catch (Throwable e) {
            LOGGER.error("CLIENT TEST FAILED", e);
            Runtime.getRuntime().halt(1);
        }
    }

    private static void run(Minecraft minecraft) {
        if (step == 0 && minecraft.screen instanceof TitleScreen) {
            step = 1;
            minecraft.createWorldOpenFlows().createFreshLevel("mmtest",
                    new LevelSettings("mmtest", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(1, false, false),
                    registries -> registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                    minecraft.screen);
        } else if (step == 1 && minecraft.player != null && minecraft.screen == null) {
            step = 2;
            pos = minecraft.player.blockPosition().above(3);
            minecraft.getSingleplayerServer().execute(() -> {
                ServerPlayer player = minecraft.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
                player.level().setBlockAndUpdate(pos, BuiltInRegistries.BLOCK.getValue(id("ae2:condenser")).defaultBlockState());
                condenser(player).getInternalInventory().setItemDirect(2, new ItemStack(BuiltInRegistries.ITEM.getValue(id("ae2:cell_component_16k"))));
            });
        } else if (step == 2 && minecraft.level.getBlockEntity(pos) instanceof CondenserBlockEntity) {
            // Only once the client knows about the block, or the screen can't open
            step = 3;
            minecraft.getSingleplayerServer().execute(() -> {
                ServerPlayer player = player(minecraft);
                MenuOpener.open(CondenserMenu.TYPE, player, MenuLocators.forBlockEntity(condenser(player)));
            });
        } else if (step == 3 && minecraft.screen instanceof CondenserScreen screen) {
            SettingToggleButton<?> button = screen.children().stream().filter(SettingToggleButton.class::isInstance)
                    .map(SettingToggleButton.class::cast).findFirst().orElseThrow();
            CondenserOutput mode = screen.getMenu().getOutput();
            String tooltip = button.getTooltipMessage().stream().map(Component::getString).toList().toString();
            LOGGER.info("Mode {}: {}", mode, tooltip);
            seen.add(mode.name());

            if (!mode.name().equals(MODE)) {
                check(!tooltip.contains(TOOLTIP), "other modes keep their tooltip");
                check(seen.size() <= CondenserOutput.values().length, "the button reaches the new mode, got " + seen);
                button.onPress(new KeyEvent(0, 0, 0));
                wait = 10;
                return;
            }

            check(tooltip.contains(TOOLTIP), "the new mode has its own tooltip, got " + tooltip);
            step = 4;
            wait = 20;
            minecraft.getSingleplayerServer().execute(() -> condenser(player(minecraft)).addPower(mode.requiredPower * 1.5));
        } else if (step == 4 && minecraft.screen instanceof CondenserScreen screen) {
            ItemStack made = screen.getMenu().getSlot(1).getItem();
            check(!made.isEmpty() && made.getCount() == 1, "the new mode makes its item, got " + made);
            check(screen.getMenu().getMaxProgress() == screen.getMenu().getOutput().requiredPower, "the progress bar uses the new cost");
            LOGGER.info("Made {}", made);
            step = 5;
            wait = 20;
            Screenshot.grab(minecraft.gameDirectory, "mmtest.png", minecraft.getMainRenderTarget(), 1, message -> { });
        } else if (step == 5) {
            LOGGER.info("CLIENT TEST PASSED, modes {}", seen);
            step = 6;
            minecraft.stop();
        }
    }

    private static ServerPlayer player(Minecraft minecraft) {
        return minecraft.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
    }

    private static CondenserBlockEntity condenser(ServerPlayer player) {
        return (CondenserBlockEntity) player.level().getBlockEntity(pos);
    }

    private static Identifier id(String id) {
        return Identifier.parse(id);
    }

    private static void check(boolean passed, String what) {
        if (!passed) throw new AssertionError(what);
    }
}
