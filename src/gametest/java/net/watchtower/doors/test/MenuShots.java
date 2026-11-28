package net.watchtower.doors.test;

import net.fabricmc.fabric.api.client.creativetab.v1.FabricCreativeModeInventoryScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;

/**
 * Pictures of how the doors show in the game's menus: each creative tab, and the stonecutter
 * with an iron door in it. Runs only with GD_MENUS set; the pictures land in
 * build/run/clientGameTest/screenshots.
 */
public class MenuShots implements FabricClientGameTest {
	private static final String[] TABS = {"wood", "glass", "styles", "stone_metal", "fences"};

	@Override
	public void runTest(ClientGameTestContext context) {
		if (System.getenv("GD_MENUS") == null) {
			return;
		}
		context.getInput().resizeWindow(1280, 720);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getServer().runCommand("gamemode creative @a");
			context.waitTicks(40);
			for (String name : TABS) {
				var tab = BuiltInRegistries.CREATIVE_MODE_TAB.getValue(Identifier.fromNamespaceAndPath("granddoors", name));
				context.runOnClient(client -> {
					var screen = new CreativeModeInventoryScreen(client.player, client.player.connection.enabledFeatures(), false);
					client.setScreenAndShow(screen);
					((FabricCreativeModeInventoryScreen) screen).setSelectedTab(tab);
				});
				context.waitTicks(10);
				context.takeScreenshot(TestScreenshotOptions.of("menu-tab-" + name).disableCounterPrefix());
			}
			context.setScreen(() -> null);
			world.getServer().runOnServer(server -> {
				var player = server.getPlayerList().getPlayers().get(0);
				// The menu closes at once unless a stonecutter stands where it says it is.
				BlockPos pos = player.blockPosition().below(3);
				player.level().setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.STONECUTTER.defaultBlockState());
				player.openMenu(new SimpleMenuProvider((id, inventory, p) -> {
					var menu = new StonecutterMenu(id, inventory, ContainerLevelAccess.create(p.level(), pos));
					return menu;
				}, Component.translatable("container.stonecutter")));
				var item = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("granddoors", "iron_split_door_3x3"));
				player.containerMenu.getSlot(0).set(new ItemStack(item));
				player.containerMenu.slotsChanged(player.containerMenu.getSlot(0).container);
				player.containerMenu.broadcastChanges();
			});
			context.waitTicks(20);
			context.takeScreenshot(TestScreenshotOptions.of("menu-stonecutter").disableCounterPrefix());
		}
	}
}
