package com.wizardg.mmtest;

import appeng.api.config.Actionable;
import appeng.api.config.CondenserOutput;
import appeng.api.config.Settings;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.blockentity.misc.CondenserBlockEntity;
import com.wizardg.modmodifications.core.Hooks;
import java.io.File;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod("mmtest")
@GameTestHolder("mmtest")
@PrefixGameTestTemplate(false)
public final class ModModificationsTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("mmtest");

    @GameTest(template = "empty")
    public static void condenserValues(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2:condenser")));
        CondenserBlockEntity condenser = helper.getBlockEntity(pos);
        ServerLevel level = helper.getLevel();
        IItemHandler items = level.getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(pos), null);
        IFluidHandler fluids = level.getCapability(Capabilities.FluidHandler.BLOCK, helper.absolutePos(pos), null);

        items.insertItem(0, new ItemStack(Items.DIRT, 5), false);
        expect(helper, condenser, 5, "dirt keeps its normal value");
        items.insertItem(0, new ItemStack(Items.DIAMOND, 2), true);
        expect(helper, condenser, 5, "simulated inserts add nothing");
        items.insertItem(0, new ItemStack(Items.DIAMOND, 2), false);
        expect(helper, condenser, 23, "diamonds are worth 9");
        fluids.fill(new FluidStack(Fluids.LAVA, 500), FluidAction.EXECUTE);
        expect(helper, condenser, 27, "lava is worth double, but afterCall makes it cost twice as much");
        int filled = fluids.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
        helper.assertTrue(filled == 500, "replace(1000, 500) halves the fill limit, got " + filled);
        expect(helper, condenser, 31, "water keeps its normal value");
        condenser.getMEStorage().insert(AEItemKey.of(Items.DIAMOND), 1, Actionable.MODULATE, IActionSource.empty());
        expect(helper, condenser, 40, "ME inserts use the same values");
        condenser.addPower(13);
        expect(helper, condenser, 40, "event.cancel() skips the method");
        condenser.addPower(14);
        expect(helper, condenser, 141, "event.access() changes private fields and calls private methods");
        condenser.addPower(5000);
        expect(helper, condenser, 1000, "event.result replaces the return value");

        Item component = BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:cell_component_1k"));
        condenser.getInternalInventory().setItemDirect(2, new ItemStack(component));
        helper.assertTrue(condenser.getStorage() == 1024, "constant hook changes 8 to 1, got " + condenser.getStorage());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void scriptsCannotBreakOut(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2:condenser")));
        CondenserBlockEntity condenser = helper.getBlockEntity(pos);
        condenser.addPower(15);
        expect(helper, condenser, 200, "every break-out attempt in test.js is blocked");
        helper.assertTrue(Secrets.describe(new File("a")).equals("a"), "hooks never hand scripts a file");
        helper.assertTrue(!Hooks.declared().containsKey("dev.latvian.mods.kubejs.plugin.ClassFilter"),
                "hooks can't target KubeJS itself");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void newCondenserMode(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2:condenser")));
        CondenserBlockEntity condenser = helper.getBlockEntity(pos);
        CondenserOutput mode = CondenserOutput.valueOf("NETHER_STAR");
        Item component = BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:cell_component_16k"));
        condenser.getInternalInventory().setItemDirect(2, new ItemStack(component));

        condenser.getConfigManager().putSetting(Settings.CONDENSER_OUTPUT, CondenserOutput.MATTER_BALLS);
        condenser.addPower(256);
        helper.assertTrue(!condenser.getInternalInventory().getStackInSlot(1).is(Items.NETHER_STAR), "other modes stay the same");
        condenser.getInternalInventory().setItemDirect(1, ItemStack.EMPTY);

        condenser.getConfigManager().putSetting(Settings.CONDENSER_OUTPUT, mode);
        helper.assertTrue(condenser.getRequiredPower() == 4096, "the startup script sets the cost");
        condenser.addPower(4095);
        helper.assertTrue(condenser.getInternalInventory().getStackInSlot(1).isEmpty(), "nothing comes out early");
        condenser.addPower(1);
        helper.assertTrue(condenser.getInternalInventory().getStackInSlot(1).is(Items.NETHER_STAR), "the new mode makes nether stars");
        expect(helper, condenser, 0, "making one uses up the power");

        CompoundTag saved = condenser.saveWithoutMetadata(helper.getLevel().registryAccess());
        condenser.getConfigManager().putSetting(Settings.CONDENSER_OUTPUT, CondenserOutput.TRASH);
        condenser.loadWithComponents(saved, helper.getLevel().registryAccess());
        helper.assertTrue(condenser.getConfigManager().getSetting(Settings.CONDENSER_OUTPUT) == mode, "the new mode is saved");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void commands(GameTestHelper helper) {
        // Makes sure the classes have loaded, whichever test runs first
        helper.setBlock(new BlockPos(1, 1, 1), BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2:condenser")));

        String status = run(helper, "status");
        contains(helper, status, "constant 8 'test:bytes' (test.js): applied");
        contains(helper, status, "replace 1000 with 500 at 1 (test.js): applied");
        contains(helper, status, "'test:unheard' (test.js): applied, but no script listens for it");
        contains(helper, status, "constant 12345 'test:nothing' (test.js): skipped: the method doesn't contain that");
        contains(helper, status, "'test:missing' (test.js): skipped: the class doesn't exist");

        contains(helper, run(helper, "find condenserblock"), "classes match, click one:");
        contains(helper, run(helper, "find CondenserBlockEntity"), "addPower(double): void");
        String method = run(helper, "find CondenserBlockEntity$FluidHandler#fill");
        contains(helper, method, "addPower");
        contains(helper, method, "fixed values: 0, 1000");
        contains(helper, status, "NETHER_STAR new enum value (ae2_new_mode.js): applied");
        contains(helper, run(helper, "find CondenserOutput"), "enum values: TRASH, MATTER_BALLS, SINGULARITY");
        contains(helper, run(helper, "find NoSuchThing"), "No mod class matches");
        helper.succeed();
    }

    private static String run(GameTestHelper helper, String command) {
        StringBuilder output = new StringBuilder();
        MinecraftServer server = helper.getLevel().getServer();

        CommandSourceStack source = server.createCommandSourceStack().withPermission(2).withSource(new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                output.append(message.getString()).append('\n');
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        });
        server.getCommands().performPrefixedCommand(source, "modmodifications " + command);
        LOGGER.info("/modmodifications {}\n{}", command, output);
        return output.toString();
    }

    private static void contains(GameTestHelper helper, String output, String expected) {
        helper.assertTrue(output.contains(expected), "missing \"" + expected + "\" in: " + output);
    }

    private static void expect(GameTestHelper helper, CondenserBlockEntity condenser, double power, String what) {
        helper.assertTrue(condenser.getStoredPower() == power,
                what + ": expected " + power + ", got " + condenser.getStoredPower());
    }
}
