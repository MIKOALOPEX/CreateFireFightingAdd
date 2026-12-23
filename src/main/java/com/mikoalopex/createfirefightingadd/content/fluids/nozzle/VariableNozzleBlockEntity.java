package com.mikoalopex.createfirefightingadd.content.fluids.nozzle;

import com.mikoalopex.createfirefightingadd.Config;
import com.mikoalopex.createfirefightingadd.CreateFireFightingAdd;
import com.mikoalopex.createfirefightingadd.integration.sable.SableStructureCompat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class VariableNozzleBlockEntity extends ConeNozzleBlockEntity {
	final VariableNozzleControls controls = new VariableNozzleControls(this, () -> {
		setChanged();
		sendData();
	});
	private final int[] settings = controls.settings;

	public VariableNozzleBlockEntity(BlockPos pos, BlockState state) {
		super(CreateFireFightingAdd.VARIABLE_NOZZLE_BE.get(), pos, state);
	}

	@Override
	public void invalidate() {
		controls.disconnect();
		super.invalidate();
	}

	@Override
	public void tick() {
		super.tick();
		controls.tick(hasSprayStream());
	}

	@Override
	protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
		super.write(tag, registries, clientPacket);
		controls.write(tag, registries, clientPacket);
	}

	@Override
	protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
		super.read(tag, registries, clientPacket);
		controls.read(tag, registries, clientPacket);
	}

	static double reach(int[] values) { return 25 - values[2] / 20.0; }

	static double speed(int[] values) {
		// The last collision sample precedes expiration at tick 20.
		double f = Config.coneNozzleFriction;
		return reach(values) * (1 - f) / (f * (1 - Math.pow(f, 19)));
	}

	@Override protected int getMaxRange() { return Mth.ceil(reach(settings)); }
	@Override protected double getProjectileSpeed() { return speed(settings); }
	@Override protected int getProjectileLifetime() { return 20; }

	static SprayShape shape(int[] values, Vec3 width) {
		return new FanSprayShape(Mth.ceil(reach(values)), values[1] / 100.0, values[0] / 100.0, width, reach(values));
	}

	@Override protected SprayShape getProjectileSprayShape() {
		return shape(settings, FanSprayShape.nozzleWidth(getFacing()));
	}

	@Override protected SprayShape getWorldProjectileSprayShape() {
		return shape(settings, SableStructureCompat.transformNormalToWorld(this, FanSprayShape.nozzleWidth(getFacing())));
	}

	@Override protected SprayShape getSprayShape() { return getWorldProjectileSprayShape(); }
	@Override protected SprayShape getStreamCrossSection() { return getWorldProjectileSprayShape(); }
}
