package com.thecoberto.slotmachine;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/**
 * Slot Machine: a block that opens the Mystical Slots menu. Picking a bet runs
 * that bet's function (data/coberto/function/slots_*_bet.mcfunction), which
 * checks the player's Money, spins and pays out. The functions work on their
 * own too, e.g. from a command block. Java port of the Bedrock add-on, using
 * the same block id (coberto:slot_machine).
 */
public class SlotMachine implements ModInitializer {
	private static final Identifier ID = Identifier.fromNamespaceAndPath("coberto", "slot_machine");
	private static final ResourceKey<CreativeModeTab> FUNCTIONAL_BLOCKS =
			ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("functional_blocks"));

	public static final Block SLOT_MACHINE = new SlotMachineBlock(BlockBehaviour.Properties.of()
			.setId(ResourceKey.create(Registries.BLOCK, ID))
			.mapColor(MapColor.COLOR_RED)
			.strength(1.5f, 6.0f)
			.sound(SoundType.METAL)
			.lightLevel(state -> 6));

	/** Bets picked in the menu, run at the end of the tick (not in the middle of handling the click). */
	private static final List<Runnable> pending = new ArrayList<>();

	@Override
	public void onInitialize() {
		Registry.register(BuiltInRegistries.BLOCK, ID, SLOT_MACHINE);
		Item item = Registry.register(BuiltInRegistries.ITEM, ID, new BlockItem(SLOT_MACHINE,
				new Item.Properties().setId(ResourceKey.create(Registries.ITEM, ID)).useBlockDescriptionPrefix()));
		CreativeModeTabEvents.modifyOutputEvent(FUNCTIONAL_BLOCKS).register(output -> output.accept(item));

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			List<Runnable> tasks = new ArrayList<>(pending);
			pending.clear();
			tasks.forEach(Runnable::run);
		});
	}

	/** Closes the player's menu and runs a bet's function as them. */
	static void placeBet(ServerPlayer player, SlotsMenu.Bet bet) {
		pending.add(() -> {
			if (player.isRemoved()) return;
			if (!(player.containerMenu instanceof SlotsMenu)) return; // closed it already, or a double click
			player.closeContainer();
			// Functions need operator-level permission, which the menu grants
			// for this one function. Silent, so there's no "Running function" message.
			var source = player.createCommandSourceStack().withPermission(PermissionSet.ALL_PERMISSIONS).withSuppressedOutput();
			player.level().getServer().getCommands().performPrefixedCommand(source, "function coberto:" + bet.function());
		});
	}
}
