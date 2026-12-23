package com.mikoalopex.createfirefightingadd.content.fluids.nozzle;

import com.mikoalopex.createfirefightingadd.CreateFireFightingAdd;
import com.mikoalopex.createfirefightingadd.content.equipment.handheld.FireHydrantCabinetBlockEntity;
import com.mikoalopex.createfirefightingadd.content.equipment.handheld.HandheldNozzleControllerItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;

import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ModelEvent;

public class VariableNozzleRenderer implements BlockEntityRenderer<VariableNozzleBlockEntity> {
	private static final PartialModel BASE = part("base");
	private static final PartialModel[] PARTS = {
		part("horizontal_right"), part("horizontal_left"), part("vertical_front"), part("vertical_back"),
		part("move"), part("cogwheel")
	};

	private static PartialModel part(String name) {
		return PartialModel.of(ResourceLocation.fromNamespaceAndPath(CreateFireFightingAdd.MODID, "block/variable_nozzle/" + name));
	}

	public static void registerModels(ModelEvent.RegisterAdditional event) {
		event.register(ModelResourceLocation.standalone(BASE.modelLocation()));
		for (PartialModel part : PARTS)
			event.register(ModelResourceLocation.standalone(part.modelLocation()));
	}

	@Override
	public void render(VariableNozzleBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers,
			int light, int overlay) {
		Direction facing = be.getFacing();
		pose.pushPose();
		pose.translate(.5, .5, .5);
		if (facing.getAxis().isHorizontal()) {
			pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
			pose.mulPose(Axis.XP.rotationDegrees(-90));
		} else if (facing == Direction.DOWN) {
			pose.mulPose(Axis.XP.rotationDegrees(180));
		}
		pose.translate(-.5, -.5, -.5);
		renderParts(be.controls, partial, pose, buffers, light, overlay);
		pose.popPose();
	}

	public static void renderHeld(HandheldNozzleControllerItem.Binding binding, float partial, PoseStack pose,
			MultiBufferSource buffers, int light, int overlay) {
		var level = Minecraft.getInstance().level;
		VariableNozzleControls controls = null;
		if (binding != null && level != null && level.dimension().equals(binding.dimension())
			&& level.getBlockEntity(binding.pos()) instanceof FireHydrantCabinetBlockEntity cabinet
			&& cabinet.getHydrantId().equals(binding.hydrantId()))
			controls = cabinet.variableControls();
		pose.pushPose();
		pose.translate(.5, 8.5 / 16, 4.5 / 16);
		pose.mulPose(Axis.XP.rotationDegrees(-90));
		pose.scale(.5f, .5f, .5f);
		pose.translate(-.5, 0, -.5);
		renderAssembly(controls, partial, pose, buffers, light, overlay);
		pose.popPose();
	}

	public static void renderAssembly(VariableNozzleControls controls, float partial, PoseStack pose,
			MultiBufferSource buffers, int light, int overlay) {
		CachedBuffers.partial(BASE, CreateFireFightingAdd.VARIABLE_NOZZLE.get().defaultBlockState())
			.light(light).overlay(overlay).renderInto(pose, buffers.getBuffer(RenderType.cutoutMipped()));
		renderParts(controls, partial, pose, buffers, light, overlay);
	}

	private static void renderParts(VariableNozzleControls controls, float partial, PoseStack pose,
			MultiBufferSource buffers, int light, int overlay) {
		float v = controls == null ? 0 : controls.interpolated(0, partial) - 22.5f;
		float h = controls == null ? 0 : controls.interpolated(1, partial) - 22.5f;
		float travel = controls == null ? 0 : 2 - controls.interpolated(2, partial);
		for (int i = 0; i < PARTS.length; i++) {
			pose.pushPose();
			if (i < 4) {
				boolean horizontal = i < 2;
				float x = (i == 0 ? 9 : i == 1 ? 7 : 8) / 16f;
				float z = (i == 2 ? 7 : i == 3 ? 9 : 8) / 16f;
				pose.translate(x, 9 / 16f, z);
				// The baked blades already include their signed 22.5 degree rest angle.
				pose.mulPose((horizontal ? Axis.ZP : Axis.XP).rotationDegrees((i % 2 == 0 ? -1 : 1) * (horizontal ? h : v)));
				pose.translate(-x, -9 / 16f, -z);
			} else if (i == 4) {
				pose.translate(0, -travel / 16, 0);
			} else {
				pose.translate(.5, .5, .5);
				pose.mulPose(Axis.YP.rotationDegrees(travel * 90 + h + v + (controls == null ? 0 : controls.cogAngle(partial))));
				pose.translate(-.5, -.5, -.5);
			}
			CachedBuffers.partial(PARTS[i], CreateFireFightingAdd.VARIABLE_NOZZLE.get().defaultBlockState()).light(light).overlay(overlay)
				.renderInto(pose, buffers.getBuffer(RenderType.cutoutMipped()));
			pose.popPose();
		}
	}
}
