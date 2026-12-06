package com.mikoalopex.createfirefightingadd.integration.burnt;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import com.mikoalopex.createfirefightingadd.CreateFireFightingAdd;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Single-block cooling and delayed ignition suppression for optional Burnt installations. */
@EventBusSubscriber(modid = CreateFireFightingAdd.MODID)
public final class BurntCompat {
	private static final String MOD_ID = "burnt";
	private static final String EXTINGUISH_PROCEDURE = "net.pixelbank.burnt.procedures.ExtinguishProcedure";
	// Burnt queues ignition up to 200 ticks after contact with fire.
	private static final int WET_TICKS = 220;
	private static final Map<ServerLevel, Map<BlockPos, WetBlock>> WET_BLOCKS = new HashMap<>();
	private static final TagKey<Block> FIRE = tag("fire");
	private static final TagKey<Block> ACTIVE_FIRE = tag("active_fire");
	private static final TagKey<Block> ON_FIRE = tag("on_fire");
	private static final TagKey<Block> WOOD_FIRE = tag("wood_fire");
	private static final TagKey<Block> COPPER_FIRE = tag("copper_fire");
	private static final TagKey<Block> TALL_FLAMES = tag("tall_flames");
	private static final TagKey<Block> SMOLDERING_LEAVES = tag("smoldering_leaves");
	private static final TagKey<Block> SMOLDERING_LOGS = tag("smoldering_logs");
	private static final TagKey<Block> SMOLDERING_PLANKS = tag("smoldering_planks");
	private static final TagKey<Block> BURNING_LOGS = tag("burning_logs");
	private static final TagKey<Block> BURNING_WOOD = tag("burning_wood");
	private static final TagKey<Block> BURNING_STRIPPED_LOGS = tag("burning_stripped_logs");
	private static final TagKey<Block> BURNING_STRIPPED_WOOD = tag("burning_stripped_wood");
	private static final TagKey<Block> BURNING_PLANKS = tag("burning_planks");
	private static final TagKey<Block> BURNING_STAIRS = tag("burning_stairs");
	private static final TagKey<Block> BURNING_SLABS = tag("burning_slabs");
	private static final TagKey<Block> BURNING_FENCES = tag("burning_fences");
	private static final TagKey<Block> BURNING_FENCE_GATES = tag("burning_fence_gates");

	private static final TagKey<Block> SOOTY = tag("sooty");
	private static final TagKey<Block> WILL_BURN = tag("will_burn");
	private static final TagKey<Block> WILL_BURN_COMPAT = tag("will_burn_compat");
	private static boolean checked;
	private static Method extinguishAt;

	private BurntCompat() {}

	public static boolean mightHandle(BlockState state) {
		if (!isLoaded())
			return false;
		ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		boolean burnt = MOD_ID.equals(id.getNamespace());
		boolean tagged = state.is(FIRE) || state.is(ACTIVE_FIRE) || state.is(ON_FIRE)
			|| state.is(WOOD_FIRE) || state.is(COPPER_FIRE) || state.is(TALL_FLAMES)
			|| state.is(SOOTY) || state.is(SMOLDERING_LEAVES) || state.is(SMOLDERING_LOGS)
			|| state.is(SMOLDERING_PLANKS) || state.is(BURNING_LOGS) || state.is(BURNING_WOOD)
			|| state.is(BURNING_STRIPPED_LOGS) || state.is(BURNING_STRIPPED_WOOD)
			|| state.is(BURNING_PLANKS) || state.is(BURNING_STAIRS) || state.is(BURNING_SLABS)
			|| state.is(BURNING_FENCES) || state.is(BURNING_FENCE_GATES);
		if (!burnt && !tagged)
			return false;
		Property<?> hot = state.getBlock().getStateDefinition().getProperty("hot");
		Property<?> stage = state.getBlock().getStateDefinition().getProperty("stage");
		if (hot instanceof BooleanProperty || stage instanceof IntegerProperty)
			return hot instanceof BooleanProperty flag && state.getValue(flag)
				|| stage instanceof IntegerProperty value && state.getValue(value) > 0;
		if (state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT))
			return state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT);
		String path = id.getPath();
		return tagged || burnt && (path.startsWith("smoldering_") || path.startsWith("blazing_")
			|| path.startsWith("ember_") || path.equals("fire_barrel_active"));
	}

	public static boolean canDouse(BlockState state) {
		return isLoaded() && (mightHandle(state) || state.is(WILL_BURN) || state.is(WILL_BURN_COMPAT)
			|| state.is(net.minecraft.tags.BlockTags.LOGS_THAT_BURN)
			|| state.is(net.minecraft.tags.BlockTags.PLANKS) || state.is(Blocks.COAL_BLOCK));
	}

	public static boolean extinguishAt(LevelAccessor accessor, BlockPos pos, BlockState ignored) {
		if (!(accessor instanceof ServerLevel level) || !isLoaded() || !level.hasChunkAt(pos))
			return false;
		BlockState before = level.getBlockState(pos);
		boolean changed = douse(level, pos);
		// Flames can cover a separate hot substrate or a block with pending ignition.
		if (before.getBlock() instanceof BaseFireBlock || before.is(FIRE)) {
			for (Direction direction : Direction.values()) {
				BlockPos adjacent = pos.relative(direction);
				if (level.hasChunkAt(adjacent))
					changed |= douse(level, adjacent);
			}
		}
		return changed;
	}

	private static boolean douse(ServerLevel level, BlockPos pos) {
		BlockState before = level.getBlockState(pos);
		if (!canDouse(before))
			return false;
		if (mightHandle(before)) {
			BlockState cooled = replacement(before);
			if (cooled != before) {
				level.setBlock(pos, cooled, 3);
			} else if (init()) {
				try {
					extinguishAt.invoke(null, level, (double) pos.getX(), (double) pos.getY(), (double) pos.getZ());
				} catch (ReflectiveOperationException | RuntimeException e) {
					LogUtils.getLogger().warn("Burnt single-block extinguish failed", e);
					extinguishAt = null;
				}
			}
			BlockState current = level.getBlockState(pos);
			BlockState cold = coolProperties(current);
			if (cold != current)
				level.setBlock(pos, cold, 3);
		}
		BlockState after = level.getBlockState(pos);
		if (mightHandle(after))
			return false;
		WET_BLOCKS.computeIfAbsent(level, key -> new HashMap<>())
			.put(pos.immutable(), new WetBlock(after, level.getGameTime() + WET_TICKS));
		return after != before;
	}

	private static BlockState replacement(BlockState state) {
		ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		if (!MOD_ID.equals(id.getNamespace()))
			return state;
		String path = id.getPath();
		if (path.equals("smoldering_coal"))
			return Blocks.COAL_BLOCK.defaultBlockState();
		if (path.equals("smoldering_cobweb"))
			return Blocks.AIR.defaultBlockState();
		String target = switch (path) {
			case "fire_barrel_active" -> "fire_barrel";
			case "smoldering_wheat", "smoldering_carrots", "smoldering_potatoes", "smoldering_beetroot" -> "burnt_crops";
			default -> path.startsWith("smoldering_") ? "burnt_" + path.substring(11)
				: path.startsWith("ember_") ? "burnt_" + path.substring(6) : "";
		};
		if (target.isEmpty())
			return state;
		ResourceLocation targetId = ResourceLocation.fromNamespaceAndPath(MOD_ID, target);
		if (!BuiltInRegistries.BLOCK.containsKey(targetId))
			return state;
		BlockState result = BuiltInRegistries.BLOCK.get(targetId).defaultBlockState();
		for (Property<?> property : state.getProperties())
			result = copyProperty(state, result, property);
		return coolProperties(result);
	}

	private static <T extends Comparable<T>> BlockState copyProperty(BlockState from, BlockState to, Property<T> property) {
		Property<?> target = to.getBlock().getStateDefinition().getProperty(property.getName());
		return target == null ? to : copyValue(to, target, property.getName(from.getValue(property)));
	}

	private static <T extends Comparable<T>> BlockState copyValue(BlockState state, Property<T> property, String value) {
		return property.getValue(value).map(parsed -> state.setValue(property, parsed)).orElse(state);
	}

	private static BlockState coolProperties(BlockState state) {
		if (!MOD_ID.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace()))
			return state;
		for (String name : new String[] { "hot", "lit" }) {
			if (state.getBlock().getStateDefinition().getProperty(name) instanceof BooleanProperty flag)
				state = state.setValue(flag, false);
		}
		if (state.getBlock().getStateDefinition().getProperty("stage") instanceof IntegerProperty stage
			&& stage.getPossibleValues().contains(0))
			state = state.setValue(stage, 0);
		return state;
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onServerTick(ServerTickEvent.Post event) {
		for (var world : WET_BLOCKS.entrySet()) {
			ServerLevel level = world.getKey();
			var iterator = world.getValue().entrySet().iterator();
			while (iterator.hasNext()) {
				var entry = iterator.next();
				BlockPos pos = entry.getKey();
				WetBlock wet = entry.getValue();
				if (level.getGameTime() > wet.expiresAt()) {
					iterator.remove();
					continue;
				}
				if (!level.hasChunkAt(pos))
					continue;
				BlockState current = level.getBlockState(pos);
				if (current == wet.state())
					continue;
				if (mightHandle(current) || current.getBlock() instanceof BaseFireBlock)
					level.setBlock(pos, wet.state(), 3);
				else
					iterator.remove();
			}
		}
	}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload event) {
		WET_BLOCKS.remove(event.getLevel());
	}

	@SubscribeEvent
	public static void onStop(ServerStoppedEvent event) {
		WET_BLOCKS.clear();
	}

	private record WetBlock(BlockState state, long expiresAt) {}

	private static boolean isLoaded() {
		return ModList.get().isLoaded(MOD_ID);
	}

	private static boolean init() {
		if (!checked) {
			checked = true;
			try {
				Class<?> procedure = Class.forName(EXTINGUISH_PROCEDURE);
				extinguishAt = procedure.getMethod("execute", LevelAccessor.class, double.class, double.class, double.class);
			} catch (ReflectiveOperationException | RuntimeException e) {
				LogUtils.getLogger().warn("Burnt single-block extinguish procedure is unavailable", e);
			}
		}
		return extinguishAt != null;
	}

	private static TagKey<Block> tag(String path) {
		return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(MOD_ID, path));
	}
}
