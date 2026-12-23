package com.mikoalopex.createfirefightingadd.content.equipment.handheld;

import java.util.HashMap;
import java.util.Map;

import com.mikoalopex.createfirefightingadd.CreateFireFightingAdd;
import com.mikoalopex.createfirefightingadd.content.fluids.nozzle.HandheldNozzleClientSprayVisuals;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

public final class HandheldNozzleClientHandler {
	public static final KeyMapping CONFIGURE = new KeyMapping("key.createfirefightingadd.variable_nozzle",
		KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_TAB, "key.categories.createfirefightingadd");
	private static final int REMOTE_SPRAYING_TTL = 40;
	private static final int USE_SWING_SUPPRESS_TICKS = 8;
	private static final Map<Integer, Long> REMOTE_SPRAYING = new HashMap<>();
	private static final Map<Integer, SyncedControllerState> REMOTE_CONTROLLERS = new HashMap<>();
	private static boolean lastSentSpraying;
	private static boolean attackHeld;
	private static boolean waitForFreshAttack;
	private static int useSwingSuppressTicks;
	private static float previousSprayProgress;
	private static float sprayProgress;
	private static long lastMissingMessageAt;
	private static String lastBindingKey = "";

	private HandheldNozzleClientHandler() {
	}

	public static void clientTick() {
		Minecraft mc = Minecraft.getInstance();
		cleanupRemoteSpraying(mc);
		boolean configure = false;
		while (CONFIGURE.consumeClick()) configure = true;
		previousSprayProgress = sprayProgress;
		if (mc.level == null || mc.player == null) {
			attackHeld = false;
			setSpraying(false);
			updateProgress(false);
			HandheldNozzleClientSprayVisuals.clearAll();
			return;
		}
		if (useSwingSuppressTicks > 0)
			useSwingSuppressTicks--;
		if (mc.screen != null) {
			attackHeld = false;
			setSpraying(false);
			updateProgress(false);
			HandheldNozzleClientSprayVisuals.tick(mc.player, ItemStack.EMPTY, false);
			tickRemoteSprayVisuals(mc);
			return;
		}

		ItemStack stack = activeController(mc.player.getMainHandItem(), mc.player.getOffhandItem());
		boolean holdingController = !stack.isEmpty();
		if (configure && holdingController && HandheldNozzleControllerItem.readBinding(stack)
			.filter(binding -> binding.nozzleType() == HandheldNozzleType.VARIABLE).isPresent()) {
			if (CONFIGURE.getKey().equals(mc.options.keyPlayerList.getKey()))
				mc.options.keyPlayerList.setDown(false);
			attackHeld = false;
			waitForFreshAttack = true;
			setSpraying(false);
			PacketDistributor.sendToServer(new OpenVariableNozzlePacket());
		}
		String bindingKey = bindingKey(stack);
		if (!bindingKey.equals(lastBindingKey)) {
			lastBindingKey = bindingKey;
			waitForFreshAttack = !bindingKey.isEmpty();
			if (!bindingKey.isEmpty())
				useSwingSuppressTicks = Math.max(useSwingSuppressTicks, USE_SWING_SUPPRESS_TICKS);
			setSpraying(false);
		}

		boolean attacking = attackHeld || mc.options.keyAttack.isDown();
		if (!attacking)
			waitForFreshAttack = false;
		boolean shouldSpray = holdingController && attacking && !waitForFreshAttack
			&& HandheldNozzleControllerItem.isBound(stack);

		if (holdingController)
			mc.options.keyAttack.setDown(false);
		if (holdingController && attacking) {
			if (!HandheldNozzleControllerItem.isBound(stack)
				&& mc.level != null && mc.level.getGameTime() - lastMissingMessageAt > 20) {
				lastMissingMessageAt = mc.level.getGameTime();
				mc.player.displayClientMessage(
					Component.translatable("createfirefightingadd.handheld_nozzle.missing_nozzle"), true);
			}
		}

		setSpraying(shouldSpray);
		updateProgress(shouldSpray);
		HandheldNozzleClientSprayVisuals.tick(mc.player, stack, shouldSpray);
		tickRemoteSprayVisuals(mc);
	}

	public static boolean isSpraying() {
		return lastSentSpraying;
	}

	public static boolean isSyncedSpraying(LivingEntity entity) {
		Minecraft mc = Minecraft.getInstance();
		if (entity == mc.player)
			return isSpraying();
		return REMOTE_SPRAYING.containsKey(entity.getId());
	}

	public static void updateSyncedSpraying(int entityId, boolean spraying) {
		Minecraft mc = Minecraft.getInstance();
		if (!spraying) {
			REMOTE_SPRAYING.remove(entityId);
			return;
		}
		long now = mc.level == null ? 0 : mc.level.getGameTime();
		REMOTE_SPRAYING.put(entityId, now + REMOTE_SPRAYING_TTL);
	}

	public static void updateSyncedControllerState(int entityId, SyncedControllerState state) {
		if (!state.present()) {
			REMOTE_CONTROLLERS.remove(entityId);
			return;
		}
		REMOTE_CONTROLLERS.put(entityId, state);
	}

	public static SyncedControllerState getSyncedControllerState(LivingEntity entity) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null)
			return null;
		SyncedControllerState state = REMOTE_CONTROLLERS.get(entity.getId());
		if (state == null)
			return null;
		if (mc.level.getGameTime() > state.expiresAt()) {
			REMOTE_CONTROLLERS.remove(entity.getId());
			return null;
		}
		return state;
	}

	public static void onMouseButton(int button, int action) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.keyAttack.matchesMouse(button))
			attackHeld = action != GLFW.GLFW_RELEASE;
		if (mc.options.keyUse.matchesMouse(button)
			&& action == GLFW.GLFW_PRESS
			&& shouldSuppressControllerUseAnimation())
			suppressUseSwing();
	}

	public static void onKey(int key, int scanCode, int action) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.keyAttack.matches(key, scanCode))
			attackHeld = action != GLFW.GLFW_RELEASE;
		if (mc.options.keyUse.matches(key, scanCode)
			&& action == GLFW.GLFW_PRESS
			&& shouldSuppressControllerUseAnimation())
			suppressUseSwing();
	}

	public static boolean shouldCancelAttackInput() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.screen != null)
			return false;
		return !activeController(mc.player.getMainHandItem(), mc.player.getOffhandItem()).isEmpty();
	}

	public static boolean shouldSuppressUseSwing() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.screen != null)
			return false;
		return useSwingSuppressTicks > 0
			&& !activeController(mc.player.getMainHandItem(), mc.player.getOffhandItem()).isEmpty();
	}

	public static boolean shouldSuppressControllerUseAnimation() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.screen != null)
			return false;
		if (!mc.player.isShiftKeyDown())
			return false;
		ItemStack stack = activeController(mc.player.getMainHandItem(), mc.player.getOffhandItem());
		if (stack.isEmpty())
			return false;
		return HandheldNozzleControllerItem.isBound(stack) || isBindingUseTarget();
	}

	public static void suppressUseSwing() {
		useSwingSuppressTicks = Math.max(useSwingSuppressTicks, USE_SWING_SUPPRESS_TICKS);
	}

	public static float getSprayProgress(float partialTick) {
		return Mth.lerp(partialTick, previousSprayProgress, sprayProgress);
	}

	private static boolean isBindingUseTarget() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.hitResult == null)
			return false;
		if (mc.hitResult.getType() != HitResult.Type.BLOCK)
			return false;
		BlockHitResult hit = (BlockHitResult) mc.hitResult;
		return mc.level.getBlockEntity(hit.getBlockPos()) instanceof FireHydrantCabinetBlockEntity;
	}

	private static void setSpraying(boolean spraying) {
		if (lastSentSpraying == spraying)
			return;
		lastSentSpraying = spraying;
		PacketDistributor.sendToServer(new HandheldNozzleSprayPacket(spraying));
	}

	private static void updateProgress(boolean spraying) {
		float target = spraying ? 1.0f : 0.0f;
		float speed = spraying ? 0.35f : 0.25f;
		sprayProgress += (target - sprayProgress) * speed;
		if (Math.abs(sprayProgress - target) < 0.01f)
			sprayProgress = target;
	}

	private static ItemStack activeController(ItemStack main, ItemStack offhand) {
		if (main.is(CreateFireFightingAdd.HANDHELD_NOZZLE_CONTROLLER_ITEM.get())) {
			if (!HandheldNozzleControllerItem.isBound(main)
				&& offhand.is(CreateFireFightingAdd.HANDHELD_NOZZLE_CONTROLLER_ITEM.get())
				&& HandheldNozzleControllerItem.isBound(offhand)) return offhand;
			return main;
		}
		if (offhand.is(CreateFireFightingAdd.HANDHELD_NOZZLE_CONTROLLER_ITEM.get()))
			return offhand;
		return ItemStack.EMPTY;
	}

	private static String bindingKey(ItemStack stack) {
		return HandheldNozzleControllerItem.readBinding(stack)
			.map(binding -> binding.dimension().location() + "|" + binding.pos().asLong()
				+ "|" + binding.hydrantId() + "|" + binding.nozzleType())
			.orElse("");
	}

	private static void tickRemoteSprayVisuals(Minecraft mc) {
		if (mc.level == null || mc.player == null)
			return;
		for (Player player : mc.level.players()) {
			if (player == mc.player)
				continue;
			SyncedControllerState state = getSyncedControllerState(player);
			if (state == null || !state.present() || state.binding() == null) {
				HandheldNozzleClientSprayVisuals.clear(player.getId());
				continue;
			}
			HandheldNozzleClientSprayVisuals.tick(player, state.binding(), isSyncedSpraying(player));
		}
	}

	private static void cleanupRemoteSpraying(Minecraft mc) {
		if (mc.level == null) {
			REMOTE_SPRAYING.clear();
			REMOTE_CONTROLLERS.clear();
			return;
		}
		long now = mc.level.getGameTime();
		REMOTE_SPRAYING.entrySet().removeIf(entry -> now > entry.getValue());
		REMOTE_CONTROLLERS.entrySet().removeIf(entry -> now > entry.getValue().expiresAt());
	}

	public record SyncedControllerState(boolean present, boolean stowed, boolean leftHand,
			HandheldNozzleControllerItem.Binding binding, long expiresAt) {
	}
}
