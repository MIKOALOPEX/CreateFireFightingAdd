package com.mikoalopex.createfirefightingadd.content.fluids.nozzle;

import com.mikoalopex.createfirefightingadd.CreateFireFightingAdd;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class VariableNozzleBlock extends ConeNozzleBlock {
	public VariableNozzleBlock(Properties properties) {
		super(properties);
	}

	@Override
	public BlockEntityType<? extends ConeNozzleBlockEntity> getBlockEntityType() {
		return CreateFireFightingAdd.VARIABLE_NOZZLE_BE.get();
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!player.getMainHandItem().isEmpty() || !player.mayBuild())
			return InteractionResult.PASS;
		if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof VariableNozzleBlockEntity nozzle)
			server.openMenu(new SimpleMenuProvider((id, inventory, p) -> new VariableNozzleMenu(id, inventory, nozzle),
				Component.translatable(getDescriptionId())), pos);
		return InteractionResult.sidedSuccess(level.isClientSide);
	}
}
