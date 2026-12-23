package com.mikoalopex.createfirefightingadd.content.equipment.handheld;

import com.mikoalopex.createfirefightingadd.CreateFireFightingAdd;
import com.mikoalopex.createfirefightingadd.content.fluids.nozzle.VariableNozzleMenu;

import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

@EventBusSubscriber(modid = CreateFireFightingAdd.MODID)
public record OpenVariableNozzlePacket() implements CustomPacketPayload {
	private static final Type<OpenVariableNozzlePacket> TYPE =
		new Type<>(CreateFireFightingAdd.path("open_variable_nozzle"));

	@SubscribeEvent
	static void register(RegisterPayloadHandlersEvent event) {
		event.registrar(CreateFireFightingAdd.MODID)
			.playToServer(TYPE, StreamCodec.unit(new OpenVariableNozzlePacket()), OpenVariableNozzlePacket::handle);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	private static void handle(OpenVariableNozzlePacket packet, IPayloadContext context) {
		if (!(context.player() instanceof ServerPlayer player) || !player.mayBuild()
			|| player.containerMenu != player.inventoryMenu) return;
		var cabinet = HandheldNozzleSprayHandler.variableCabinet(player);
		if (cabinet == null) return;
		HandheldNozzleSprayHandler.setSpraying(player, false);
		player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new VariableNozzleMenu(id, inventory, cabinet),
			CreateFireFightingAdd.VARIABLE_NOZZLE.get().getName()), cabinet.getBlockPos());
	}
}
