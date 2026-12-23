package com.mikoalopex.createfirefightingadd.content.fluids.nozzle;

import com.mikoalopex.createfirefightingadd.CreateFireFightingAdd;
import com.mikoalopex.createfirefightingadd.content.equipment.handheld.FireHydrantCabinetBlockEntity;
import com.mikoalopex.createfirefightingadd.content.equipment.handheld.HandheldNozzleSprayHandler;
import com.simibubi.create.foundation.gui.menu.GhostItemMenu;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

public class VariableNozzleMenu extends GhostItemMenu<BlockPos> {
	static final int VALUE_STRIDE = 10_000;
	static final int INVENTORY_X = 52;
	static final int INVENTORY_Y = 161;

	VariableNozzleControls nozzle;
	private BlockEntity host;

	public VariableNozzleMenu(int id, Inventory inventory, RegistryFriendlyByteBuf data) {
		super(CreateFireFightingAdd.VARIABLE_NOZZLE_MENU.get(), id, inventory, data);
	}

	public VariableNozzleMenu(int id, Inventory inventory, BlockEntity nozzle) {
		super(CreateFireFightingAdd.VARIABLE_NOZZLE_MENU.get(), id, inventory, nozzle.getBlockPos());
	}

	@Override protected BlockPos createOnClient(RegistryFriendlyByteBuf data) {
		return data.readBlockPos();
	}

	@Override protected ItemStackHandler createGhostInventory() { return new ItemStackHandler(VariableNozzleControls.CHANNEL_SLOTS); }
	@Override protected boolean allowRepeats() { return true; }

	@Override
	protected void initAndReadInventory(BlockPos pos) {
		super.initAndReadInventory(pos);
		host = player.level().getBlockEntity(pos);
		if (host instanceof VariableNozzleBlockEntity be) nozzle = be.controls;
		else if (host instanceof FireHydrantCabinetBlockEntity cabinet) nozzle = cabinet.variableControls();
		if (nozzle != null)
			for (int i = 0; i < VariableNozzleControls.CHANNEL_SLOTS; i++) ghostInventory.setStackInSlot(i, nozzle.channel(i));
	}

	static int slotX(int column) { return 192 + column * 18 + (column / 2) * 10; }
	static int rowY(int row) { return 26 + row * 37; }

	@Override
	protected void addSlots() {
		addPlayerSlots(INVENTORY_X + 8, INVENTORY_Y + 3);
		for (int i = 0; i < VariableNozzleControls.CHANNEL_SLOTS; i++)
			addSlot(new SlotItemHandler(ghostInventory, i, slotX(i % 4), rowY(i / 4)));
	}

	@Override
	public boolean stillValid(Player player) {
		if (nozzle == null || host.isRemoved() || player.level() != host.getLevel() || !player.mayBuild()) return false;
		if (host instanceof FireHydrantCabinetBlockEntity cabinet)
			return !(player instanceof ServerPlayer server)
				|| (HandheldNozzleSprayHandler.variableCabinet(server) == cabinet && cabinet.variableControls() == nozzle);
		return player.canInteractWithBlock(host.getBlockPos(), 4);
	}

	@Override
	public boolean clickMenuButton(Player player, int id) {
		int field = id / VALUE_STRIDE;
		if (id < 0 || field >= VariableNozzleControls.FIELD_COUNT || !stillValid(player)) return false;
		nozzle.setValue(field, id % VALUE_STRIDE);
		return true;
	}

	@Override
	protected void saveData(BlockPos pos) {
		if (!player.level().isClientSide && stillValid(player)) nozzle.configure(ghostInventory);
	}
}
