package com.mikoalopex.createfirefightingadd.content.fluids.nozzle;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;

import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.ItemStackHandler;

public final class VariableNozzleControls {
	static final int ROWS = 3;
	static final int FIELD_COUNT = ROWS * 2;
	static final int CHANNEL_SLOTS = ROWS * 4;
	private static final float COG_DEGREES_PER_TICK = 18;

	// V, H and extension, followed by their step sizes, in hundredths of a degree or pixel.
	private static final int[] DEFAULTS = {2250, 2250, 200, 250, 250, 10};
	private static final int[] MIN = {2250, 2250, 0, 1, 1, 1};
	private static final int[] MAX = {8000, 8000, 200, 5750, 5750, 200};
	private static final int STEP_INTERVAL = 4;

	private final BlockEntity host;
	private final Runnable changed;
	private boolean connected;
	private float angle, previousAngle;
	final int[] settings = DEFAULTS.clone();
	private final ItemStackHandler channels = new ItemStackHandler(CHANNEL_SLOTS);
	private final Receiver[] receivers = new Receiver[ROWS * 2];
	private final int[] cooldown = new int[ROWS];
	private final float[] displayed = {22.5f, 22.5f, 2};
	private final float[] previous = displayed.clone();
	private boolean ready;

	public VariableNozzleControls(BlockEntity host, Runnable changed) {
		this.host = host;
		this.changed = changed;
	}

	static int clamp(int field, int value) {
		return Mth.clamp(value, MIN[field], MAX[field]);
	}

	static int fromFraction(int row, double fraction) {
		return (int) Math.round(Mth.lerp(Mth.clamp(fraction, 0, 1), MIN[row], MAX[row]));
	}

	static double fraction(int row, int value) {
		return (double) (clamp(row, value) - MIN[row]) / (MAX[row] - MIN[row]);
	}

	int value(int field) { return settings[field]; }
	ItemStack channel(int slot) { return channels.getStackInSlot(slot).copy(); }

	void setValue(int field, int value) {
		int next = clamp(field, value);
		if (settings[field] == next) return;
		settings[field] = next;
		changed.run();
	}

	void configure(ItemStackHandler inventory) {
		for (int i = 0; i < CHANNEL_SLOTS; i++) {
			if (ItemStack.matches(inventory.getStackInSlot(i), channels.getStackInSlot(i))) continue;
			disconnect();
			for (int slot = 0; slot < CHANNEL_SLOTS; slot++)
				channels.setStackInSlot(slot, inventory.getStackInSlot(slot).copyWithCount(1));
			connect();
			changed.run();
			return;
		}
	}

	private void connect() {
		var level = host.getLevel();
		connected = true;
		for (int i = 0; i < receivers.length; i++) {
			ItemStack first = channels.getStackInSlot(i * 2);
			ItemStack second = channels.getStackInSlot(i * 2 + 1);
			if (first.isEmpty() && second.isEmpty()) continue;
			Receiver receiver = new Receiver(Couple.create(Frequency.of(first), Frequency.of(second)));
			receivers[i] = receiver;
			var network = Create.REDSTONE_LINK_NETWORK_HANDLER;
			network.addToNetwork(level, receiver);
			// Create skips the newly added listener when dispatching its own network update.
			receiver.powered = network.getNetworkOf(level, receiver).stream().anyMatch(link ->
				link.isAlive() && link.getTransmittedStrength() > 0 && RedstoneLinkNetworkHandler.withinRange(receiver, link));
		}
	}

	public void disconnect() {
		var level = host.getLevel();
		connected = false;
		for (int i = 0; i < receivers.length; i++) {
			if (receivers[i] == null) continue;
			Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(level, receivers[i]);
			receivers[i] = null;
		}
	}

	private class Receiver implements IRedstoneLinkable {
		private final Couple<Frequency> key;
		private boolean powered;
		Receiver(Couple<Frequency> key) { this.key = key; }
		@Override public int getTransmittedStrength() { return 0; }
		@Override public void setReceivedStrength(int power) { powered = power > 0; }
		@Override public boolean isListening() { return true; }
		@Override public boolean isAlive() { return !host.isRemoved(); }
		@Override public Couple<Frequency> getNetworkKey() { return key; }
		@Override public BlockPos getLocation() { return host.getBlockPos(); }
	}

	private int signal(int index) {
		return receivers[index] != null && receivers[index].powered ? 1 : 0;
	}

	public void tick(boolean flowing) {
		boolean client = host.getLevel().isClientSide;
		if (!client && !connected) connect();
		if (client) {
			previousAngle = angle;
			if (flowing) angle = (angle + COG_DEGREES_PER_TICK) % 360;
		}
		for (int i = 0; i < ROWS; i++) {
			if (client) {
				float target = settings[i] / 100f;
				previous[i] = displayed[i];
				displayed[i] = Mth.approach(displayed[i], target, Math.max(.01f, Math.abs(target - displayed[i]) * .55f));
			} else {
				int sign = signal(i * 2) - signal(i * 2 + 1);
				if (sign == 0) cooldown[i] = 0;
				else if (cooldown[i]-- <= 0) {
					setValue(i, settings[i] + sign * settings[i + ROWS]);
					cooldown[i] = STEP_INTERVAL - 1;
				}
			}
		}
	}

	float interpolated(int row, float partial) {
		return Mth.lerp(partial, previous[row], displayed[row]);
	}

	float cogAngle(float partial) {
		return Mth.rotLerp(partial, previousAngle, angle);
	}

	static int[] readSettings(CompoundTag tag) {
		int[] values = tag.getIntArray("NozzleSettings");
		if (values.length != DEFAULTS.length) return DEFAULTS.clone();
		for (int i = 0; i < values.length; i++) values[i] = clamp(i, values[i]);
		return values;
	}

	public void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
		tag.putIntArray("NozzleSettings", settings.clone());
		if (!clientPacket) tag.put("NozzleChannels", channels.serializeNBT(registries));
	}

	public void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
		System.arraycopy(readSettings(tag), 0, settings, 0, settings.length);
		if (!clientPacket && tag.contains("NozzleChannels"))
			channels.deserializeNBT(registries, tag.getCompound("NozzleChannels"));
		if (!ready) {
			for (int i = 0; i < ROWS; i++) previous[i] = displayed[i] = settings[i] / 100f;
			ready = true;
		}
	}
}
