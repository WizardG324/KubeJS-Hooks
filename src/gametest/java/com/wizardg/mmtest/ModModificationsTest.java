package com.wizardg.mmtest;

import appeng.api.config.Actionable;
import appeng.api.config.CondenserOutput;
import appeng.api.config.Settings;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.blockentity.misc.CondenserBlockEntity;
import com.mojang.authlib.GameProfile;
import com.wizardg.modmodifications.core.Hooks;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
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
    public static void fieldsAndData(GameTestHelper helper) {
        Machine first = new Machine();
        Machine second = new Machine();
        String ran = first.tick() + " " + first.tick() + " " + second.tick() + " " + first.tick() + " " + first.tick();
        helper.assertTrue(ran.equals("1 3 1 5 5"), "each machine speeds up by itself and stops at 5, got " + ran);

        int firstStatic = Machine.staticTick();
        int secondStatic = Machine.staticTick();
        helper.assertTrue(firstStatic == 311 && secondStatic == 322, "values kept on a class, got " + firstStatic + " and " + secondStatic);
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
        contains(helper, method, "fixed values: 0 [replace], 1000 [replace]");
        contains(helper, run(helper, "find com.wizardg.mmtest.Machine#tick"), "reads fields: progress (x2), globalSpeed");
        contains(helper, run(helper, "find com.wizardg.mmtest.Machine#tick"), "writes fields: progress\n");
        contains(helper, run(helper, "find com.wizardg.mmtest.Machine"), "fields: static globalSpeed: int, progress: int");
        contains(helper, run(helper, "find com.wizardg.mmtest.Machine#tick"), "tick(): int [before] [after]");
        contains(helper, run(helper, "find com.wizardg.mmtest.Secrets#<init>"), "<init>(): void\n");

        contains(helper, copied(helper, "find com.wizardg.mmtest.Machine"), "event.access(event.self).get('progress')");
        contains(helper, copied(helper, "find com.wizardg.mmtest.Machine"),
                "event.access(Java.loadClass('com.wizardg.mmtest.Machine')).get('globalSpeed')");
        contains(helper, copied(helper, "find com.wizardg.mmtest.Machine#tick"), """
                // In kubejs/mod_modifications, needs a restart
                ModModifications.modify('com.wizardg.mmtest.Machine', cls => {
                    cls.method('tick').writeField('progress', 'Machine_tick_write_progress')
                })

                // In kubejs/server_scripts
                ModModifications.on('Machine_tick_write_progress', event => {
                    // event.result is int
                })
                """);
        String fill = copied(helper, "find CondenserBlockEntity$FluidHandler#fill");
        contains(helper, fill, ".call('addPower', 'CondenserBlockEntity_FluidHandler_fill_call_addPower')");
        contains(helper, fill, "// event.args[0] is double");
        contains(helper, fill, ".afterCall('addPower', ");
        contains(helper, fill, ".constant(1000, 'CondenserBlockEntity_FluidHandler_fill_constant_1000')");
        contains(helper, fill, "cls.method('fill').replace(1000, 1000)");
        contains(helper, status, "NETHER_STAR new enum value (ae2_new_mode.js): applied");
        contains(helper, run(helper, "find CondenserOutput"), "enum values: TRASH, MATTER_BALLS, SINGULARITY");
        contains(helper, run(helper, "find NoSuchThing"), "No mod class matches");
        contains(helper, run(helper, "find CondenserBlockEntity#NoSuchThing"), "No method matches 'NoSuchThing'");

        // Every method has to be on one of the pages
        String stack = "find net.minecraft.world.item.ItemStack";
        String first = run(helper, stack);
        contains(helper, first, "Page 1 of ");
        contains(helper, first, " [next]");
        int pages = Integer.parseInt(first.replaceAll("(?s).*Page 1 of (\\d+).*", "$1"));
        StringBuilder all = new StringBuilder(first);
        for (int page = 2; page <= pages; page++) all.append(run(helper, stack + " " + page));

        for (Method declared : ItemStack.class.getDeclaredMethods()) {
            // Methods with a $ are added by mixins, which find doesn't show
            if (!declared.isBridge() && !declared.getName().contains("$")) contains(helper, all.toString(), "  " + declared.getName() + "(");
        }

        contains(helper, run(helper, stack + " 9999"), "Page " + pages + " of " + pages + " [previous] or");
        contains(helper, run(helper, stack + "#DAMAGE"), "getDamageValue(): int");
        contains(helper, run(helper, stack + "#e 2"), " or type more of the name");
        contains(helper, run(helper, "find blockentity 2"), "Page 2 of ");
        helper.succeed();
    }

    private static String run(GameTestHelper helper, String command) {
        return run(helper, command, message -> message.getString() + "\n");
    }

    @GameTest(template = "empty")
    public static void unbreakableTools(GameTestHelper helper) {
        for (Item tool : List.of(Items.DIAMOND_PICKAXE, Items.IRON_SWORD, Items.BOW, Items.SHEARS)) {
            helper.assertTrue(damageTaken(helper, tool) == 0, tool + " should be unbreakable");
        }

        helper.assertTrue(damageTaken(helper, Items.IRON_CHESTPLATE) == 5, "armor isn't a tool, so it should still take damage");
        helper.succeed();
    }

    private static int damageTaken(GameTestHelper helper, Item item) {
        ItemStack stack = new ItemStack(item);
        stack.hurtAndBreak(5, helper.getLevel(), null, broken -> {});
        return stack.getDamageValue();
    }

    @SuppressWarnings("unchecked")
    @GameTest(template = "empty")
    public static void warnings(GameTestHelper helper) throws ReflectiveOperationException {
        String warnings = run(helper, "warnings");
        contains(helper, warnings, "write method('describe').before('test:no_type')");
        contains(helper, warnings, "method('describe') does nothing without a hook");
        contains(helper, warnings, "some.missing.Mod doesn't exist");
        contains(helper, run(helper, "status"), "describe after 'test:still_works' (test.js)");

        // KubeJS stops test players from joining, so this one only records its chat
        StringBuilder chat = new StringBuilder();
        MinecraftServer server = helper.getLevel().getServer();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "chat-tester");

        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), profile, ClientInformation.createDefault()) {
            @Override
            public void sendSystemMessage(Component message) {
                chat.append(message.getString()).append('\n');
            }
        };

        Field playerList = PlayerList.class.getDeclaredField("players");
        playerList.setAccessible(true);
        List<ServerPlayer> online = (List<ServerPlayer>) playerList.get(server.getPlayerList());
        Method loggedIn = Class.forName("com.wizardg.modmodifications.WarningChat").getDeclaredMethod("loggedIn", PlayerEvent.PlayerLoggedInEvent.class);
        loggedIn.setAccessible(true);
        online.add(player);

        try {
            loggedIn.invoke(null, new PlayerEvent.PlayerLoggedInEvent(player));
            Hooks.warnOnce("not an operator");
            helper.assertTrue(chat.isEmpty(), "only operators should see warnings");

            server.getPlayerList().getOps().add(new ServerOpListEntry(profile, 4, false));
            loggedIn.invoke(null, new PlayerEvent.PlayerLoggedInEvent(player));
            Hooks.warnOnce("found while playing");
        } finally {
            online.remove(player);
            server.getPlayerList().getOps().remove(profile);
        }

        LOGGER.info("Chat for an operator:\n{}", chat);
        contains(helper, chat.toString(), " warnings, click to show");
        contains(helper, chat.toString(), "[KubeJS Hooks] found while playing");
        contains(helper, run(helper, "warnings"), "found while playing");
        helper.succeed();
    }

    // Everything the command's output copies when clicked
    private static String copied(GameTestHelper helper, String command) {
        return run(helper, command, message -> {
            StringBuilder scripts = new StringBuilder();

            for (Component part : message.toFlatList()) {
                ClickEvent click = part.getStyle().getClickEvent();
                if (click != null && click.getAction() == ClickEvent.Action.COPY_TO_CLIPBOARD) scripts.append(click.getValue()).append('\n');
            }

            return scripts.toString();
        });
    }

    private static String run(GameTestHelper helper, String command, Function<Component, String> reader) {
        StringBuilder output = new StringBuilder();
        MinecraftServer server = helper.getLevel().getServer();

        CommandSourceStack source = server.createCommandSourceStack().withPermission(2).withSource(new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                output.append(reader.apply(message));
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
