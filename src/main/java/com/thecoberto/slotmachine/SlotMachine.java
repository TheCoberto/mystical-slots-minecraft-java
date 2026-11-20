package com.thecoberto.slotmachine;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;

/**
 * Slot Machine: a block that opens the Mystical Slots menu. Picking a bet runs
 * that bet's function (data/coberto/function/slots_*_bet.mcfunction), which
 * checks the player's Money, spins and pays out. The functions work on their
 * own too, e.g. from a command block. Java port of the Bedrock add-on, using
 * the same block id (coberto:slot_machine).
 */
public class SlotMachine implements ModInitializer {
	public static final Block SLOT_MACHINE = new SlotMachineBlock(AbstractBlock.Settings.create()
			.mapColor(MapColor.RED)
			.strength(1.5f, 6.0f)
			.sounds(BlockSoundGroup.METAL)
			.luminance(state -> 6));

	/** Bets picked in the menu, run at the end of the tick (not in the middle of handling the click). */
	private static final List<Runnable> pending = new ArrayList<>();

	@Override
	public void onInitialize() {
		Identifier id = Identifier.of("coberto", "slot_machine");
		Registry.register(Registries.BLOCK, id, SLOT_MACHINE);
		Item item = Registry.register(Registries.ITEM, id, new BlockItem(SLOT_MACHINE, new Item.Settings()));
		ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(entries -> entries.add(item));

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			List<Runnable> tasks = new ArrayList<>(pending);
			pending.clear();
			tasks.forEach(Runnable::run);
		});
	}

	/** Closes the player's menu and runs a bet's function as them. */
	static void placeBet(ServerPlayerEntity player, SlotsMenu.Bet bet) {
		pending.add(() -> {
			if (player.isRemoved()) return;
			if (!(player.currentScreenHandler instanceof SlotsMenu)) return; // closed it already, or a double click
			player.closeHandledScreen();
			// Functions need operator-level permission, which the menu grants
			// for this one function. Silent, so there's no "Running function" message.
			var source = player.getCommandSource().withLevel(2).withSilent();
			player.server.getCommandManager().executeWithPrefix(source, "function coberto:" + bet.function());
		});
	}
}
