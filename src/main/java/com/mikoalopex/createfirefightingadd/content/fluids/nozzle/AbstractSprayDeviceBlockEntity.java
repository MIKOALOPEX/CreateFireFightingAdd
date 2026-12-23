package com.mikoalopex.createfirefightingadd.content.fluids.nozzle;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

import com.mikoalopex.createfirefightingadd.Config;
import com.mikoalopex.createfirefightingadd.integration.dragonsplus.DragonsPlusCompat;
import com.mikoalopex.createfirefightingadd.api.nozzle.NozzleSprayFluidType;
import com.mikoalopex.createfirefightingadd.api.nozzle.NozzleSprayHitContext;
import com.mikoalopex.createfirefightingadd.api.nozzle.NozzleSprayInteractionRegistry;
import com.mikoalopex.createfirefightingadd.content.fluids.SafeFluidStacks;
import com.mikoalopex.createfirefightingadd.content.items.firefighter.FirefighterRecordStore;
import com.mikoalopex.createfirefightingadd.integration.sable.SableStructureClientCompat;
import com.mikoalopex.createfirefightingadd.integration.sable.SableStructureCompat;
import com.simibubi.create.api.registry.CreateBuiltInRegistries;
import com.simibubi.create.AllFluids;
import com.simibubi.create.api.contraption.storage.item.MountedItemStorage;
import com.simibubi.create.content.kinetics.fan.processing.FanProcessingType;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.logistics.depot.DepotBlockEntity;
import com.simibubi.create.content.logistics.depot.storage.DepotMountedStorage;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.fluid.SmartFluidTankBehaviour;
import com.simibubi.create.infrastructure.config.AllConfigs;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import org.joml.Vector3f;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;

import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

// Projectile spray handling is inspired by CDG's ChemicalTurretBlockEntity (MIT License).
public abstract class AbstractSprayDeviceBlockEntity extends SmartBlockEntity
{

	protected static final Vector3f BLUE = new Vector3f(0.3f, 0.55f, 1.0f);
	protected static final Vector3f LIGHT_BLUE = new Vector3f(0.6f, 0.8f, 1.0f);
	protected static final Vector3f WHITE = new Vector3f(1.0f, 1.0f, 1.0f);
	protected static final double RAY_STEP = 0.5;
	private static final int MAX_PATH_SWEEP_STEPS_PER_PROJECTILE = 6;
	private static final int MAX_PATH_SWEEP_CENTERS_PER_TICK = 14;
	private static final int MAX_PATH_BLOCK_CHECKS_PER_TICK = 4096;
	private static final int MAX_PATH_EFFECTS_PER_TICK = 96;
	private static final double MAX_PATH_SWEEP_DISTANCE_PER_TICK = 4.0;
	private static final int PATH_SWEEP_RADIUS = 4;

	private static final Vector3f LAVA_RED = new Vector3f(1.0f, 0.2f, 0.05f);
	private static final Vector3f LAVA_ORANGE = new Vector3f(1.0f, 0.5f, 0.1f);
	private static final Vector3f LAVA_YELLOW = new Vector3f(0.95f, 0.7f, 0.15f);
	private static final Vector3f DRAGON_PURPLE = new Vector3f(0.62f, 0.25f, 1.0f);
	private static final Vector3f DRAGON_PINK = new Vector3f(1.0f, 0.42f, 0.88f);
	private static final Vector3f DRAGON_PALE = new Vector3f(0.86f, 0.72f, 1.0f);
	private static final Vector3f DRAGON_WHITE = new Vector3f(1.0f, 0.92f, 1.0f);

	protected static final double PUSH_STREAM_SPEED = 0.20;

	private static final TagKey<Fluid> MILK_TAG =
		TagKey.create(Registries.FLUID, ResourceLocation.fromNamespaceAndPath("c", "milk"));
	private static final TagKey<Fluid> DRAGON_BREATH_TAG =
		TagKey.create(Registries.FLUID, ResourceLocation.fromNamespaceAndPath("c", "dragon_breath"));

	enum FluidBehavior {
		WATER, LAVA, MILK, POTION, DRAGON_BREATH, FLAMMABLE, CUSTOM, UNSUPPORTED, DYE
	}

	private static boolean tfcAvailable;
	private static boolean tfcChecked;
	private static Method tfcDouseMethod;

	private static boolean wildfireAvailable;
	private static boolean wildfireChecked;
	private static Class<?> smolderTrackerClass;
	private static Method smolderGetMethod;
	private static Field smolderStrengthField;
	private static Field smolderExpireField;

	private static Method fireGetStateMethod;
	private static boolean fireGetStateReady;

	// CDG integration
	private static boolean cdgAvailable;
	private static boolean cdgChecked;
	private static java.lang.reflect.Field cdgFuelTypeKeyField;
	private static Method cdgGetTypeForMethod;
	private static Method cdgNormalMethod;
	private static Method cdgSpeedMethod;

	private static final Vector3f FUEL_AMBER = new Vector3f(0.95f, 0.65f, 0.15f);
	private static final Vector3f FUEL_DARK = new Vector3f(0.4f, 0.25f, 0.1f);
	private static final Vector3f FUEL_LIGHT = new Vector3f(0.9f, 0.75f, 0.3f);

	private static final Vector3f[] BIODIESEL_COLORS = {
		new Vector3f(161f/255f, 101f/255f, 87f/255f),
		new Vector3f(193f/255f, 132f/255f, 86f/255f),
		new Vector3f(214f/255f, 171f/255f, 93f/255f)
	};
	private static final Vector3f[] DIESEL_COLORS = {
		new Vector3f(155f/255f, 115f/255f, 84f/255f),
		new Vector3f(180f/255f, 142f/255f, 84f/255f),
		new Vector3f(214f/255f, 201f/255f, 94f/255f)
	};
	private static final Vector3f[] GASOLINE_COLORS = {
		new Vector3f(164f/255f, 136f/255f, 119f/255f),
		new Vector3f(180f/255f, 154f/255f, 124f/255f),
		new Vector3f(217f/255f, 210f/255f, 140f/255f)
	};
	private static final Vector3f[] PLANT_OIL_COLORS = {
		new Vector3f(129f/255f, 121f/255f, 81f/255f),
		new Vector3f(105f/255f, 101f/255f, 77f/255f),
		new Vector3f(173f/255f, 163f/255f, 103f/255f)
	};
	private static final Vector3f[] ETHANOL_COLORS = {
		new Vector3f(179f/255f, 183f/255f, 164f/255f),
		new Vector3f(163f/255f, 160f/255f, 145f/255f),
		new Vector3f(181f/255f, 189f/255f, 172f/255f)
	};
	private static final Vector3f[] CRUDE_OIL_COLORS = {
		new Vector3f(0.08f, 0.08f, 0.08f),
		new Vector3f(0.15f, 0.15f, 0.15f),
		new Vector3f(0.25f, 0.25f, 0.25f),
		new Vector3f(0.35f, 0.35f, 0.35f),
		new Vector3f(0.45f, 0.45f, 0.45f)
	};

	protected static boolean tryTfcDouse(Level level, BlockPos pos) {
		if (!tfcChecked) {
			tfcChecked = true;
			try {
				Class<?> clazz = Class.forName("net.dries007.tfc.util.events.DouseFireEvent");
				tfcDouseMethod = clazz.getMethod("douse", Level.class, BlockPos.class, Player.class);
				tfcAvailable = true;
			} catch (Exception e) {
				tfcAvailable = false;
			}
		}
		if (!tfcAvailable)
			return false;
		try {
			return (boolean) tfcDouseMethod.invoke(null, level, pos, null);
		} catch (Exception e) {
			return false;
		}
	}

	private static void initWildfireReflection() {
		if (wildfireChecked) return;
		wildfireChecked = true;
		try {
			smolderTrackerClass = Class.forName("com.tfcwildfire.wildfire.SmolderTracker");
			smolderGetMethod = smolderTrackerClass.getMethod("get", net.minecraft.server.level.ServerLevel.class);
			smolderStrengthField = smolderTrackerClass.getDeclaredField("strengthByPos");
			smolderStrengthField.setAccessible(true);
			smolderExpireField = smolderTrackerClass.getDeclaredField("expireByPos");
			smolderExpireField.setAccessible(true);
			wildfireAvailable = true;
		} catch (Exception e) {
			wildfireAvailable = false;
		}
	}

	protected static void clearWildfireHeat(Level level, BlockPos pos) {
		initWildfireReflection();
		if (!wildfireAvailable || !(level instanceof net.minecraft.server.level.ServerLevel serverLevel))
			return;
		try {
			Object tracker = smolderGetMethod.invoke(null, serverLevel);
			if (tracker == null) return;
			long key = pos.asLong();
			((it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap) smolderStrengthField.get(tracker)).remove(key);
			((it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap) smolderExpireField.get(tracker)).remove(key);
		} catch (Exception ignored) {
		}
	}

	private static final FireBlock FIRE_BLOCK = (FireBlock) Blocks.FIRE;
	private static Method canBurnMethod;
	private static boolean canBurnMethodReady;

	protected static boolean canBurn(BlockState state) {
		if (!canBurnMethodReady) {
			canBurnMethodReady = true;
			Class<?> clazz = FireBlock.class;
			while (clazz != null) {
				try {
					canBurnMethod = clazz.getDeclaredMethod("canBurn", BlockState.class);
					canBurnMethod.setAccessible(true);
					break;
				} catch (NoSuchMethodException e) {
					clazz = clazz.getSuperclass();
				}
			}
		}
		if (canBurnMethod == null)
			return false;
		try {
			return (boolean) canBurnMethod.invoke(FIRE_BLOCK, state);
		} catch (Exception e) {
			return false;
		}
	}

	private static BlockState getFireState(Level level, BlockPos pos) {
		if (!fireGetStateReady) {
			fireGetStateReady = true;
			try {
				fireGetStateMethod = BaseFireBlock.class.getDeclaredMethod("getState", LevelReader.class, BlockPos.class);
				fireGetStateMethod.setAccessible(true);
			} catch (NoSuchMethodException ignored) {
			}
		}
		if (fireGetStateMethod == null)
			return Blocks.FIRE.defaultBlockState();
		try {
			return (BlockState) fireGetStateMethod.invoke(null, level, pos);
		} catch (Exception e) {
			return Blocks.FIRE.defaultBlockState();
		}
	}

	private static void initCdgReflection() {
		if (cdgChecked) return;
		cdgChecked = true;
		try {
			Class<?> regClass = Class.forName("com.jesz.createdieselgenerators.CDGRegistries");
			cdgFuelTypeKeyField = regClass.getField("FUEL_TYPE");

			Class<?> ftClass = Class.forName("com.jesz.createdieselgenerators.fuel_type.FuelType");
			for (Method m : ftClass.getDeclaredMethods()) {
				if (m.getName().equals("getTypeFor") && m.getParameterCount() == 2
					&& m.getReturnType() == ftClass) {
					cdgGetTypeForMethod = m;
					break;
				}
			}
			cdgNormalMethod = ftClass.getMethod("normal");
			Class<?> generatedClass = cdgNormalMethod.getReturnType();
			cdgSpeedMethod = generatedClass.getMethod("speed");
			cdgAvailable = true;
		} catch (Exception e) {
			cdgAvailable = false;
		}
	}

	private boolean isCdgFlammable(Fluid fluid) {
		return isCdgFlammable(level, fluid);
	}

	private static boolean isCdgFlammable(Level level, Fluid fluid) {
		if (!Config.cdgIgnitionEnabled) return false;
		initCdgReflection();
		if (!cdgAvailable || level == null) return false;
		try {
			Object key = cdgFuelTypeKeyField.get(null);
			Object registry = level.registryAccess().lookupOrThrow((net.minecraft.resources.ResourceKey) key);
			Object fuelType = cdgGetTypeForMethod.invoke(null, registry, fluid);
			if (fuelType == null) return false;
			Object normal = cdgNormalMethod.invoke(fuelType);
			double speed = ((Number) cdgSpeedMethod.invoke(normal)).doubleValue();
			return speed != 0;
		} catch (Exception e) {
			return false;
		}
	}

	/**
	 * Fallback check that allows CDG fluids through the tank validator before the block entity has a level.
	 */
	private static boolean isCdgFluidByNamespace(Fluid fluid) {
		initCdgReflection();
		if (!cdgAvailable) return false;
		net.minecraft.resources.ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(fluid);
		return id != null && id.getNamespace().equals("createdieselgenerators");
	}

	/** Returns the per-fuel color palette from a cached fluid path, falling back to amber. */
	private static Vector3f[] getFuelColorsByPath(String path) {
		return switch (path) {
			case "biodiesel" -> BIODIESEL_COLORS;
			case "diesel" -> DIESEL_COLORS;
			case "gasoline" -> GASOLINE_COLORS;
			case "plant_oil" -> PLANT_OIL_COLORS;
			case "ethanol" -> ETHANOL_COLORS;
			case "crude_oil" -> CRUDE_OIL_COLORS;
			default -> new Vector3f[]{FUEL_AMBER, FUEL_DARK, FUEL_LIGHT};
		};
	}

	/** Returns the per-fuel color palette for a CDG fluid, falling back to amber. */
	private static Vector3f[] getCdgFuelColors(Fluid fluid) {
		net.minecraft.resources.ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(fluid);
		if (id == null || !id.getNamespace().equals("createdieselgenerators"))
			return new Vector3f[]{FUEL_AMBER};
		return getFuelColorsByPath(id.getPath());
	}

	private static final int EXTINGUISH_SOUND_COOLDOWN = 5;

	protected SmartFluidTankBehaviour tank;
	private int tickCounter;
	private int fullSweepCounter;
	private int ticksSinceLastExtinguishSound = 100;
	protected FluidBehavior currentFluid = FluidBehavior.UNSUPPORTED;
	private FluidStack activeDyeFluid = FluidStack.EMPTY;
	protected Vector3f potionColor = WHITE;
	protected PotionContents currentPotionContents = PotionContents.EMPTY;
	protected NozzleSprayRuleSet customSprayRules = NozzleSprayRuleSet.EMPTY;
	protected @Nullable NozzleSprayRule currentCustomRule;
	protected double currentSprayRange;
	private long sprayStartedAt = -1;
	private Random projectileRandom;
	private FluidBehavior lastSprayFluid = FluidBehavior.UNSUPPORTED;
	private boolean sprayIgnited;
	private String sprayedFuelPath = "";
	private FluidStack cachedFluidStack = FluidStack.EMPTY;
	private int stuckTicks;
	private Fluid stuckFluidType;
	private int stuckFluidAmount;
	private final Map<DepotKey, ProcessingProgress> depotProcessing = new HashMap<>();
	private final Map<MovingDepotKey, ProcessingProgress> movingDepotProcessing = new HashMap<>();

	// Cached thrust (computed once per game tick, applied every physics substep)
	private Vector3d cachedThrustDir;
	private double cachedThrustMagnitude;

	// Lightweight projectile lists (server: collision + effects, client: visual only)
	private final List<LightweightProjectile> serverProjectiles = new ArrayList<>();
	private final List<LightweightProjectile> clientProjectiles = new ArrayList<>();
	private final Map<Long, PathSweepSample> pendingPathSweepSamples = new HashMap<>();

	private record ProcessingProgress(ResourceLocation type, ItemStack stack, int time) {}
	private record DepotKey(@Nullable UUID subLevelId, BlockPos pos) {}
	private record MovingDepotKey(int entityId, BlockPos localPos) {}
	private record PathSweepSample(Vec3 position, FluidBehavior fluidBehavior, boolean ignited) {}

	protected AbstractSprayDeviceBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	// Required hooks

	protected abstract SprayShape getSprayShape();
	protected abstract int getTankCapacity();
	protected abstract int getFluidConsumptionPerTick();
	protected abstract Direction getFacing();
	protected abstract int getMaxRange();

	/** Relative thrust strength. Override per nozzle type. 1.0 = baseline. */
	protected double getThrustCoefficient() {
		return 1.0;
	}

	protected int getScanInterval() {
		return 1;
	}

	/** Override to true in nozzle subclasses to use projectile-based spray instead of sync block scanning. */
	protected boolean useProjectileSpray() {
		return false;
	}

	protected int getEffectiveRange() {
		return (int) Math.ceil(currentSprayRange);
	}

	protected double getParticleRange() {
		return Math.max(1.0, currentSprayRange);
	}

	private String spraySoundKey() {
		return NozzleSpraySounds.blockKey(worldPosition);
	}

	/** Iterate entities within the spray cone/fan. Calls action with (entity, axialDistance). */
	protected void forEachEntityInSpray(BiConsumer<Entity, Double> action) {
	}

	// Optional hooks

	protected void spawnClientParticles() {}

	// Projectile spray

	protected int getProjectileLifetime() {
		double f = getProjectileFriction();
		double v = getProjectileSpeed();
		double d = Math.min(getMaxRange(), v / (1.0 - f));
		double target = 1.0 - d * (1.0 - f) / v;
		if (target <= 0) target = 0.001;
		int ticks = (int) (Math.log(target) / Math.log(f));
		return Math.max(20, ticks);
	}

	/** Muzzle velocity in blocks per tick. Lower = shorter, steeper trajectory. Override per nozzle type. */
	protected double getProjectileSpeed() {
		return 1.8;
	}

	/** Downward acceleration per tick. Lower = flatter arc. Override per nozzle type. */
	protected double getProjectileGravity() {
		return 0.015;
	}

	/** Trail particles spawned per projectile per tick. Override per nozzle type to balance visual density. */
	protected int getTrailParticlesPerTick() {
		return 2;
	}

	/** Projectile air friction per tick (0.0-1.0). Higher = less drag, longer arcs. */
	protected double getProjectileFriction() {
		return 0.97;
	}

	/** Computes gravity vector, transformed into sub-level local coordinates when on a contraption. */
	Vec3 getGravityVector() {
		double g = getProjectileGravity();
		Vec3 worldGravity = new Vec3(0, -g, 0);
		return SableStructureCompat.transformNormalToLocal(this, worldGravity);
	}

	/** Spray shape used for projectile direction randomization. Override to tighten visual spread. */
	protected SprayShape getProjectileSprayShape() {
		return getSprayShape();
	}

	/** World-space counterpart for effect sampling; projectiles remain in the block's local space. */
	protected SprayShape getWorldProjectileSprayShape() {
		return getProjectileSprayShape();
	}

	/** Creates projectiles using a seeded Random for server-client deterministic sync without network packets. */
	protected void spawnSprayProjectiles(FluidStack fluidForProjectile) {
		long perfStart = SprayPerformanceDebug.start();
		int before = serverProjectiles.size();
		Vec3 spawnPos = Vec3.atCenterOf(worldPosition).relative(getFacing(), 0.6);
		Vec3 baseDir = Vec3.atLowerCornerOf(getFacing().getNormal());
		SprayShape shape = getProjectileSprayShape();
		int lifetime = getProjectileLifetime();
		int projectilesToSpawn = SprayProjectileBudget.requestServerProjectiles(
			this, serverProjectiles.size(), Config.serverProjectilesPerTick);
		for (int i = 0; i < projectilesToSpawn; i++) {
			Vec3 dir = shape.randomSprayDirection(baseDir, projectileRandom);
			Vec3 velocity = dir.scale(getProjectileSpeed());
			LightweightProjectile proj = new LightweightProjectile(spawnPos, velocity, lifetime,
				currentFluid, (float) PUSH_STREAM_SPEED, getGravityVector(), getProjectileFriction());
			if (currentFluid == FluidBehavior.DYE)
				proj.dyeFluid = fluidForProjectile.copyWithAmount(1);
			serverProjectiles.add(proj);
		}
		int spawned = serverProjectiles.size() - before;
		SprayPerformanceDebug.record(level, "spawn_projectiles", worldPosition, perfStart, serverProjectiles.size(),
			() -> "requested=" + Config.serverProjectilesPerTick
				+ ", allowed=" + projectilesToSpawn
				+ ", spawned=" + spawned
				+ ", before=" + before
				+ ", fluid=" + currentFluid);
	}

	// Block entity behaviour

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
		tank = SmartFluidTankBehaviour.single(this, getTankCapacity());
		tank.getPrimaryHandler().setValidator(stack -> {
			return isFluidSupportedForSpray(level, stack, customSprayRules);
		});
		tank.allowInsertion();
		tank.forbidExtraction();
		tank.whenFluidUpdates(() -> {
			notifyUpdate();
		});
		behaviours.add(tank);
	}


    @Override
    public void initialize() {
        super.initialize();
        if (level != null && !level.isClientSide
                && (getBlockState().getBlock() instanceof ConeNozzleBlock || getBlockState().getBlock() instanceof FlatNozzleBlock))
            level.scheduleTick(worldPosition, getBlockState().getBlock(), 1, net.minecraft.world.ticks.TickPriority.HIGH);
    }

	@Override
	public void tick() {
		super.tick();
		if (level == null)
			return;

		if (isSpraying()) {
			Direction facing = getFacing();
			cachedThrustDir = new Vector3d(
				facing.getOpposite().getNormal().getX(),
				facing.getOpposite().getNormal().getY(),
				facing.getOpposite().getNormal().getZ()
			);
			double rangeRatio = currentSprayRange / Math.max(1, getMaxRange());
			double massFactor = switch (currentFluid) {
				case LAVA -> 3.0;
				case MILK, POTION, WATER, DRAGON_BREATH, FLAMMABLE, CUSTOM -> 1.0;
				default -> 0.0;
			};
			cachedThrustMagnitude = Config.nozzleThrustMultiplier
				* getThrustCoefficient()
				* massFactor
				* rangeRatio;

			if (tickCounter == 0 && level instanceof ServerLevel) {
				SableStructureCompat.notifyBlockChanged(this);
			}
		} else {
			cachedThrustMagnitude = 0;
		}

		long perfStart = level.isClientSide ? 0L : SprayPerformanceDebug.start();
		boolean projectileSpray = useProjectileSpray();
		if (projectileSpray)
			nozzleSprayTick();
		else
			baseSprayTick();
		if (perfStart != 0L) {
			if (projectileSpray) {
				SprayPerformanceDebug.recordStandalone(level, "block_projectile_spray_total",
					worldPosition, perfStart, serverProjectiles.size(),
					() -> "fluid=" + currentFluid
						+ ", spraying=" + isSpraying()
						+ ", range=" + currentSprayRange
						+ ", pendingPathSamples=" + pendingPathSweepSamples.size());
			} else {
				SprayPerformanceDebug.record(level, "block_scan_spray", worldPosition, perfStart, -1,
					() -> "fluid=" + currentFluid
						+ ", spraying=" + isSpraying()
						+ ", range=" + currentSprayRange);
			}
		}
	}

	private void nozzleSprayTick() {
		IFluidHandler handler = tank.getPrimaryHandler();
		FluidStack fluid = handler.getFluidInTank(0);
		currentFluid = classifyFluid(fluid);
		boolean sprayingNow = isSpraying();

		if (!level.isClientSide()) {
			boolean fluidChanged = sprayingNow && currentFluid != lastSprayFluid;
			boolean sprayStarting = sprayStartedAt < 0 && sprayingNow;
			boolean sprayStopping = sprayStartedAt >= 0 && !sprayingNow;

			if (sprayStarting || fluidChanged) {
				sprayStartedAt = level.getGameTime();
				projectileRandom = new Random(sprayStartedAt * 31);
				serverProjectiles.clear();
				SprayProjectileBudget.clearServerProjectiles(this);
				pendingPathSweepSamples.clear();
				if (isCurrentSprayFlammable() && !fluid.isEmpty())
					sprayedFuelPath = net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(fluid.getFluid()).getPath();
				else
					sprayedFuelPath = "";
				sendData();
			} else if (sprayStopping) {
				sprayStartedAt = -1;
				sprayIgnited = false;
				serverProjectiles.clear();
				SprayProjectileBudget.clearServerProjectiles(this);
				pendingPathSweepSamples.clear();
				NozzleSpraySounds.stop(level, spraySoundKey(), getWorldSprayOrigin(), SoundSource.BLOCKS);
				sendData();
			}

			if (sprayingNow && sprayStartedAt >= 0) {
				long elapsed = level.getGameTime() - sprayStartedAt;
				if (elapsed >= Config.nozzleSprayBuildupTicks)
					currentSprayRange = getMaxRange();
				else {
					double t = (double) elapsed / Config.nozzleSprayBuildupTicks;
					currentSprayRange = getMaxRange() * t * t;
				}
			} else {
				currentSprayRange = 0;
			}
			if (sprayingNow)
				lastSprayFluid = currentFluid;

			tickServerProjectiles();
		} else {
			if (sprayStartedAt >= 0) {
				long elapsed = level.getGameTime() - sprayStartedAt;
				if (elapsed >= Config.nozzleSprayBuildupTicks)
					currentSprayRange = getMaxRange();
				else {
					double t = (double) elapsed / Config.nozzleSprayBuildupTicks;
					currentSprayRange = getMaxRange() * t * t;
				}
				currentFluid = lastSprayFluid;
				cachedFluidStack = tank.getPrimaryHandler().getFluidInTank(0);
			} else {
				currentSprayRange = 0;
			}

			tickClientProjectiles();
			return;
		}

		if (fluid.isEmpty()) {
			NozzleSpraySounds.stop(level, spraySoundKey(), getWorldSprayOrigin(), SoundSource.BLOCKS);
			return;
		}
		if (currentFluid == FluidBehavior.UNSUPPORTED) {
			NozzleSpraySounds.stop(level, spraySoundKey(), getWorldSprayOrigin(), SoundSource.BLOCKS);
			return;
		}

		if (fluid.getAmount() < getFluidConsumptionPerTick()) {
			NozzleSpraySounds.stop(level, spraySoundKey(), getWorldSprayOrigin(), SoundSource.BLOCKS);
			Fluid fluidType = fluid.getFluid();
			if (stuckFluidType == fluidType && stuckFluidAmount == fluid.getAmount()) {
				stuckTicks++;
				if (stuckTicks >= 20) {
					handler.drain(fluid.getAmount(), IFluidHandler.FluidAction.EXECUTE);
					stuckTicks = 0;
					stuckFluidType = null;
					stuckFluidAmount = 0;
				}
			} else {
				stuckTicks = 0;
				stuckFluidType = fluidType;
				stuckFluidAmount = fluid.getAmount();
			}
			return;
		} else {
			stuckTicks = 0;
			stuckFluidType = null;
			stuckFluidAmount = 0;
		}

		FluidStack fluidForProjectile = fluid.copy();
		if (currentFluid == FluidBehavior.POTION) {
			currentPotionContents = fluidForProjectile.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
		}
		handler.drain(getFluidConsumptionPerTick(), IFluidHandler.FluidAction.EXECUTE);
		NozzleSpraySounds.tick(level, spraySoundKey(), getWorldSprayOrigin(), SoundSource.BLOCKS);

		tickCounter++;
		boolean igniteNow = isCurrentSprayFlammable() && !sprayIgnited && scanForIgnitionSource();
		spawnSprayProjectiles(fluidForProjectile);
		if (tickCounter % getScanInterval() == 0 && usesWaterExtinguishRules())
			scanProjectileSprayContacts();
		if (igniteNow) {
			sprayIgnited = true;
			for (LightweightProjectile proj : serverProjectiles) {
				if (isFlammableProjectile(proj) && !proj.ignited) {
					proj.ignited = true;
					proj.ignitedAtAge = proj.age;
				}
			}
		}
		if (sprayingNow)
			applyEntityScan();
		fullSweepCounter++;
		if (sprayingNow && shouldRunFullSweep() && fullSweepCounter % Config.fullSweepInterval == 0)
			doFullSweep();
	}

	protected void baseSprayTick() {
		IFluidHandler handler = tank.getPrimaryHandler();
		FluidStack fluid = handler.getFluidInTank(0);
		currentFluid = classifyFluid(fluid);
		boolean sprayingNow = isSpraying();

		if (!level.isClientSide()) {
			boolean fluidChanged = sprayingNow && currentFluid != lastSprayFluid;
			if ((sprayStartedAt < 0 && sprayingNow) || fluidChanged) {
				sprayStartedAt = level.getGameTime();
				projectileRandom = new Random(sprayStartedAt * 31);
				if (isCurrentSprayFlammable() && !fluid.isEmpty())
					sprayedFuelPath = net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(fluid.getFluid()).getPath();
				else
					sprayedFuelPath = "";
				sendData();
			} else if (sprayStartedAt >= 0 && !sprayingNow) {
				sprayStartedAt = -1;
				sprayIgnited = false;
				NozzleSpraySounds.stop(level, spraySoundKey(), getWorldSprayOrigin(), SoundSource.BLOCKS);
				sendData();
			}

			if (sprayingNow && sprayStartedAt >= 0) {
				long elapsed = level.getGameTime() - sprayStartedAt;
				if (elapsed >= Config.nozzleSprayBuildupTicks)
					currentSprayRange = getMaxRange();
				else {
					double t = (double) elapsed / Config.nozzleSprayBuildupTicks;
					currentSprayRange = getMaxRange() * t * t;
				}
			} else {
				currentSprayRange = 0;
			}
			if (sprayingNow)
				lastSprayFluid = currentFluid;
		} else {
			if (sprayStartedAt >= 0) {
				long elapsed = level.getGameTime() - sprayStartedAt;
				if (elapsed >= Config.nozzleSprayBuildupTicks)
					currentSprayRange = getMaxRange();
				else {
					double t = (double) elapsed / Config.nozzleSprayBuildupTicks;
					currentSprayRange = getMaxRange() * t * t;
				}
				currentFluid = lastSprayFluid;
				cachedFluidStack = tank.getPrimaryHandler().getFluidInTank(0);
			} else {
				currentSprayRange = 0;
			}
			if (sprayStartedAt >= 0)
				spawnClientParticles();
			return;
		}

		if (!sprayingNow) {
			NozzleSpraySounds.stop(level, spraySoundKey(), getWorldSprayOrigin(), SoundSource.BLOCKS);
			return;
		}

		if (fluid.isEmpty() || fluid.getAmount() < getFluidConsumptionPerTick()) {
			NozzleSpraySounds.stop(level, spraySoundKey(), getWorldSprayOrigin(), SoundSource.BLOCKS);
			return;
		}
		if (currentFluid == FluidBehavior.UNSUPPORTED) {
			NozzleSpraySounds.stop(level, spraySoundKey(), getWorldSprayOrigin(), SoundSource.BLOCKS);
			return;
		}

		handler.drain(getFluidConsumptionPerTick(), IFluidHandler.FluidAction.EXECUTE);
		NozzleSpraySounds.tick(level, spraySoundKey(), getWorldSprayOrigin(), SoundSource.BLOCKS);

		tickCounter++;
		switch (currentFluid) {
			case WATER, DYE -> {
				if (tickCounter % getScanInterval() == 0)
					waterBehavior();
				fullSweepCounter++;
				if (isSpraying() && fullSweepCounter % Config.fullSweepInterval == 0)
					doFullSweep();
			}
			case LAVA -> {
				if (tickCounter % getScanInterval() == 0)
					lavaBehavior();
			}
			case FLAMMABLE -> {
				if (sprayIgnited && tickCounter % getScanInterval() == 0)
					lavaBehavior();
			}
			case MILK -> {
				if (tickCounter % getScanInterval() == 0)
					milkBehavior();
				fullSweepCounter++;
				if (isSpraying() && fullSweepCounter % Config.fullSweepInterval == 0)
					doFullSweep();
			}
			case POTION -> {
				if (tickCounter % getScanInterval() == 0)
					potionBehavior();
				fullSweepCounter++;
				if (isSpraying() && fullSweepCounter % Config.fullSweepInterval == 0)
					doFullSweep();
			}
			case DRAGON_BREATH -> {
				if (tickCounter % getScanInterval() == 0)
					dragonBreathBehavior();
			}
			case CUSTOM -> {
				if (tickCounter % getScanInterval() == 0)
					customBehavior();
				fullSweepCounter++;
				if (isSpraying() && shouldRunFullSweep() && fullSweepCounter % Config.fullSweepInterval == 0)
					doFullSweep();
			}
		}
	}

	// Server projectile processing

	private void tickServerProjectiles() {
		long perfStart = SprayPerformanceDebug.start();
		int before = serverProjectiles.size();
		int removed = 0;
		int blockHits = 0;
		int effectiveLifetime = getProjectileLifetime();
		Iterator<LightweightProjectile> it = serverProjectiles.iterator();
		while (it.hasNext()) {
			LightweightProjectile proj = it.next();
			proj.gravity = getGravityVector();
			proj.tick();

			if (proj.age >= effectiveLifetime) {
				it.remove();
				removed++;
				continue;
			}

			if (proj.hasLostForwardMomentum()) {
				it.remove();
				removed++;
				continue;
			}

			if (proj.isExpired()) {
				it.remove();
				removed++;
				continue;
			}

			BlockHitResult blockHit = rayTraceBlock(proj.prevPosition, proj.position);
			sampleBlocksAlongPath(proj, blockHit);
			if (blockHit.getType() != HitResult.Type.MISS) {
				applyBlockEffect(proj, blockHit);
				it.remove();
				removed++;
				blockHits++;
			}
		}

		processPathSweepSamples();

		if (Config.cdgIgnitionEnabled && !serverProjectiles.isEmpty()) {
			List<LightweightProjectile> ignitedList = new ArrayList<>();
			for (LightweightProjectile proj : serverProjectiles) {
				if (isFlammableProjectile(proj) && proj.ignited)
					ignitedList.add(proj);
			}
			if (!ignitedList.isEmpty()) {
				double radius = Config.flamePropagationRadius;
				for (LightweightProjectile proj : serverProjectiles) {
					if (isFlammableProjectile(proj) && !proj.ignited) {
						for (LightweightProjectile ignited : ignitedList) {
							if (proj.position.distanceToSqr(ignited.position) < radius * radius) {
								proj.ignited = true;
								proj.ignitedAtAge = proj.age;
								break;
							}
						}
					}
				}
			}
		}

		boolean anyIgnited = false;
		for (LightweightProjectile proj : serverProjectiles) {
			if (isFlammableProjectile(proj) && proj.ignited) {
				anyIgnited = true;
				break;
			}
		}
		if (sprayIgnited != anyIgnited) {
			sprayIgnited = anyIgnited;
			sendData();
		}
		SprayProjectileBudget.updateServerProjectiles(this, serverProjectiles.size());
		int after = serverProjectiles.size();
		int pending = pendingPathSweepSamples.size();
		int finalRemoved = removed;
		int finalBlockHits = blockHits;
		SprayPerformanceDebug.recordStandalone(level, "tick_server_projectiles_total", worldPosition, perfStart, after,
			() -> "before=" + before
				+ ", after=" + after
				+ ", removed=" + finalRemoved
				+ ", blockHits=" + finalBlockHits
				+ ", pendingPathSamples=" + pending
				+ ", fluid=" + currentFluid);
	}

	private boolean usesWaterExtinguishRules() {
		return currentFluid == FluidBehavior.WATER
			|| currentFluid == FluidBehavior.DYE
			|| currentFluid == FluidBehavior.MILK
			|| currentFluid == FluidBehavior.POTION
			|| (currentFluid == FluidBehavior.CUSTOM && customRuleExtinguishesBlocks(sprayIgnited));
	}

	private boolean shouldRunFullSweep() {
		return usesWaterExtinguishRules();
	}

	private boolean isCurrentSprayFlammable() {
		return currentFluid == FluidBehavior.FLAMMABLE
			|| (currentFluid == FluidBehavior.CUSTOM
				&& currentCustomRule != null
				&& currentCustomRule.flammable());
	}

	private boolean isCurrentSprayIgniting() {
		return currentFluid == FluidBehavior.LAVA
			|| currentFluid == FluidBehavior.FLAMMABLE && sprayIgnited
			|| (currentFluid == FluidBehavior.CUSTOM
				&& currentCustomRule != null
				&& (currentCustomRule.igniting() || currentCustomRule.flammable() && sprayIgnited));
	}

	private boolean isFlammableProjectile(LightweightProjectile projectile) {
		return projectile.fluidBehavior == FluidBehavior.FLAMMABLE
			|| projectile.fluidBehavior == FluidBehavior.CUSTOM
				&& currentCustomRule != null
				&& currentCustomRule.flammable();
	}

	private boolean customRuleIgnitesBlocks(boolean ignited) {
		return currentCustomRule != null
			&& (currentCustomRule.igniting() || currentCustomRule.flammable() && ignited);
	}

	private boolean customRuleExtinguishesBlocks(boolean ignited) {
		return currentCustomRule != null
			&& currentCustomRule.extinguishing()
			&& !customRuleIgnitesBlocks(ignited);
	}

	private void scanProjectileSprayContacts() {
		long perfStart = SprayPerformanceDebug.start();
		int range = Math.max(1, (int) Math.ceil(currentSprayRange));
		Vec3 origin = getWorldSprayOrigin();
		Vec3 direction = getWorldSprayDirection();
		int rays = this instanceof FlatNozzleBlockEntity ? 9 : 8;
		long tick = level.getGameTime();
		long seed = tick * 37L + worldPosition.asLong();
		int[] visited = {0};
		int[] notified = {0};
		int[] effects = {0};
		NozzleSprayEffects.BlockEffectOptions options = waterLikeSprayBlockOptions();
		SprayEffectSampler.traceRays(level, origin, direction, getWorldProjectileSprayShape(), range,
			rays, tick, seed, 0.5,
			(pos, state, samplePos, rayDirection, distance) -> {
				visited[0]++;
				NozzleSprayHitContext context =
					sprayHitContext(pos, state, currentFluid, sprayIgnited, origin, samplePos, rayDirection, distance);
				boolean applied;
				if (currentFluid == FluidBehavior.CUSTOM && currentCustomRule != null) {
					applied = customRuleExtinguishesBlocks(sprayIgnited)
						&& NozzleSprayEffects.applyBlockSample(context, FluidBehavior.WATER, false, options);
					if (customRuleIgnitesBlocks(sprayIgnited))
						applied |= NozzleSprayEffects.applyBlockSample(context, FluidBehavior.LAVA, true, options);
				} else {
					applied = NozzleSprayEffects.applyBlockSample(context, currentFluid, sprayIgnited, options);
				}
				notified[0]++;
				if (applied)
					effects[0]++;
			});
		SprayPerformanceDebug.record(level, "projectile_contact_scan", worldPosition, perfStart,
			serverProjectiles.size(),
			() -> "range=" + range
				+ ", rays=" + rays
				+ ", visited=" + visited[0]
				+ ", notified=" + notified[0]
				+ ", effects=" + effects[0]
				+ ", fluid=" + currentFluid);
	}

	/** Scans the full spray cone for any fire, lava, or lit campfire. */
	private boolean scanForIgnitionSource() {
		if (!Config.cdgIgnitionEnabled) return false;
		boolean[] found = {false};
		forEachBlockInSpray((pos, state) -> {
			if (found[0]) return;
			if (state.getBlock() instanceof net.minecraft.world.level.block.BaseFireBlock) found[0] = true;
			else if (state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) found[0] = true;
			else if (state.getBlock() instanceof net.minecraft.world.level.block.CampfireBlock
				&& state.getValue(net.minecraft.world.level.block.CampfireBlock.LIT)) found[0] = true;
		});
		return found[0];
	}

	private boolean detectIgnitionSource(Vec3 samplePos) {
		if (!Config.cdgIgnitionEnabled) return false;
		BlockPos pos = BlockPos.containing(samplePos);
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				for (int dz = -1; dz <= 1; dz++) {
					BlockPos checkPos = pos.offset(dx, dy, dz);
					BlockState state = level.getBlockState(checkPos);
					if (state.getBlock() instanceof BaseFireBlock) return true;
					if (state.getFluidState().is(FluidTags.LAVA)) return true;
					if (state.getBlock() instanceof CampfireBlock && state.getValue(CampfireBlock.LIT)) return true;
				}
			}
		}
		AABB aabb = new AABB(pos).inflate(2.0);
		for (Entity entity : level.getEntities(null, aabb)) {
			if (entity instanceof ItemEntity itemEntity) {
				if (itemEntity.getItem().getItem().getClass().getName()
						.equals("com.jesz.createdieselgenerators.content.tools.lighter.LighterItem")) {
					try {
						var stack = itemEntity.getItem();
						var components = stack.getClass().getMethod("getComponents").invoke(stack);
						if (components.toString().toLowerCase().contains("ignited"))
							return true;
					} catch (Exception ignored2) {}
				}
			}
			if (entity.getClass().getName()
					.equals("com.jesz.createdieselgenerators.content.tools.ChemicalSprayerProjectileEntity")) {
				try {
					var fireField = entity.getClass().getDeclaredField("fire");
					fireField.setAccessible(true);
					if (fireField.getBoolean(entity)) return true;
				} catch (Exception ignored) {}
			}
		}
		return false;
	}

	public boolean tryIgniteWithItem(Player player, InteractionHand hand) {
		if (level == null || level.isClientSide) return false;
		if (!isCurrentSprayFlammable()) return false;
		if (!isSpraying()) return false;
		if (sprayIgnited) return false;

		ItemStack held = player.getItemInHand(hand);
		if (!held.is(Items.FLINT_AND_STEEL) && !held.is(Items.FIRE_CHARGE))
			return false;

		sprayIgnited = true;
		for (LightweightProjectile proj : serverProjectiles) {
			if (isFlammableProjectile(proj) && !proj.ignited) {
				proj.ignited = true;
				proj.ignitedAtAge = proj.age;
			}
		}
		sendData();

		if (held.is(Items.FLINT_AND_STEEL)) {
			held.setDamageValue(held.getDamageValue() + 1);
			if (held.getDamageValue() >= held.getMaxDamage())
				held.shrink(1);
		} else {
			held.shrink(1);
		}

		return true;
	}

	private void sampleBlocksAlongPath(LightweightProjectile proj, BlockHitResult blockHit) {
		// Dye changes only traced contacts, not the neighboring fire-extinguishing sweep.
		if (proj.fluidBehavior == FluidBehavior.DYE)
			return;
		Vec3 start = proj.prevPosition;
		Vec3 end = blockHit.getType() == HitResult.Type.MISS ? proj.position : blockHit.getLocation();
		double totalDist = start.distanceTo(end);
		if (totalDist < 0.01) return;
		if (totalDist > MAX_PATH_SWEEP_DISTANCE_PER_TICK)
			end = start.add(end.subtract(start).normalize().scale(MAX_PATH_SWEEP_DISTANCE_PER_TICK));

		Vec3 dir = end.subtract(start).normalize();
		double cappedDist = start.distanceTo(end);
		int steps = Math.max(1, Math.min(MAX_PATH_SWEEP_STEPS_PER_PROJECTILE, (int) Math.ceil(cappedDist / RAY_STEP)));

		for (int i = 0; i <= steps; i++) {
			Vec3 sample = start.add(dir.scale(cappedDist * i / steps));
			BlockPos center = BlockPos.containing(sample);
			if (!level.isLoaded(center))
				continue;
			long key = pathSweepKey(center, proj.fluidBehavior, proj.ignited);
			pendingPathSweepSamples.putIfAbsent(key, new PathSweepSample(sample, proj.fluidBehavior, proj.ignited));

			if (isFlammableProjectile(proj) && !proj.ignited && detectIgnitionSource(sample)) {
				proj.ignited = true;
				proj.ignitedAtAge = proj.age;
			}
		}
	}

	private void processPathSweepSamples() {
		if (pendingPathSweepSamples.isEmpty())
			return;

		long perfStart = SprayPerformanceDebug.start();
		int initialPending = pendingPathSweepSamples.size();
		int centers = 0;
		int checked = 0;
		int effects = 0;
		String stopReason = "complete";
		Set<Long> visitedBlocks = new HashSet<>();
		Iterator<PathSweepSample> samples = pendingPathSweepSamples.values().iterator();

		try {
			while (samples.hasNext()) {
				if (centers >= MAX_PATH_SWEEP_CENTERS_PER_TICK) {
					stopReason = "center_cap";
					break;
				}
				PathSweepSample sample = samples.next();
				samples.remove();
				centers++;

				BlockPos center = BlockPos.containing(sample.position());
				for (int dx = -PATH_SWEEP_RADIUS; dx <= PATH_SWEEP_RADIUS; dx++) {
					for (int dy = -PATH_SWEEP_RADIUS; dy <= PATH_SWEEP_RADIUS; dy++) {
						for (int dz = -PATH_SWEEP_RADIUS; dz <= PATH_SWEEP_RADIUS; dz++) {
							if (dx * dx + dy * dy + dz * dz > PATH_SWEEP_RADIUS * PATH_SWEEP_RADIUS)
								continue;
							BlockPos pos = center.offset(dx, dy, dz);
							if (!visitedBlocks.add(pos.asLong()))
								continue;
							if (++checked > MAX_PATH_BLOCK_CHECKS_PER_TICK) {
								stopReason = "block_cap";
								return;
							}
							if (!level.isLoaded(pos))
								continue;

							BlockState state = level.getBlockState(pos);
							if (!canPathSweepAffect(sample, pos, state))
								continue;
							if (!hasBlockEffectLineOfSight(sample.position(), pos))
								continue;

							if (applyPathSweepEffect(sample, pos, state) && ++effects >= MAX_PATH_EFFECTS_PER_TICK) {
								stopReason = "effect_cap";
								return;
							}
						}
					}
				}
			}
		} finally {
			int finalCenters = centers;
			int finalChecked = checked;
			int finalEffects = effects;
			int remaining = pendingPathSweepSamples.size();
			String finalStopReason = stopReason;
			SprayPerformanceDebug.record(level, "path_sweep_samples", worldPosition, perfStart,
				serverProjectiles.size(),
				() -> "initialPending=" + initialPending
					+ ", remaining=" + remaining
					+ ", centers=" + finalCenters
					+ ", checked=" + finalChecked
					+ ", effects=" + finalEffects
					+ ", stop=" + finalStopReason
					+ ", fluid=" + currentFluid);
		}
	}

	private boolean canPathSweepAffect(PathSweepSample sample, BlockPos pos, BlockState state) {
		NozzleSprayHitContext context = sprayHitContext(pos, state, sample.fluidBehavior(), sample.ignited(),
			sample.position(), Vec3.atCenterOf(pos), null, 0);
		if (sample.fluidBehavior() == FluidBehavior.CUSTOM && currentCustomRule != null) {
			if (customRuleExtinguishesBlocks(sample.ignited())
				&& NozzleSprayEffects.canAffectBlock(context, FluidBehavior.WATER, false,
					NozzleSprayEffects.BlockEffectOptions.projectilePath(NozzleSprayEffects.NO_EXTINGUISH_SOUND)))
				return true;
			return customRuleIgnitesBlocks(sample.ignited())
				&& NozzleSprayEffects.canAffectBlock(context, FluidBehavior.LAVA, true,
					NozzleSprayEffects.BlockEffectOptions.projectilePath(NozzleSprayEffects.NO_EXTINGUISH_SOUND));
		}
		return NozzleSprayEffects.canAffectBlock(context, sample.fluidBehavior(), sample.ignited(),
			NozzleSprayEffects.BlockEffectOptions.projectilePath(NozzleSprayEffects.NO_EXTINGUISH_SOUND));
	}

	private boolean applyPathSweepEffect(PathSweepSample sample, BlockPos pos, BlockState state) {
		NozzleSprayHitContext context = sprayHitContext(pos, state, sample.fluidBehavior(), sample.ignited(),
			sample.position(), Vec3.atCenterOf(pos), null, 0);
		if (sample.fluidBehavior() == FluidBehavior.CUSTOM && currentCustomRule != null) {
			boolean applied = customRuleExtinguishesBlocks(sample.ignited())
				&& NozzleSprayEffects.applyBlockSample(context, FluidBehavior.WATER, false,
					NozzleSprayEffects.BlockEffectOptions.projectilePath(NozzleSprayEffects.NO_EXTINGUISH_SOUND));
			if (customRuleIgnitesBlocks(sample.ignited()))
				applied |= NozzleSprayEffects.applyBlockSample(context, FluidBehavior.LAVA, true,
					NozzleSprayEffects.BlockEffectOptions.projectilePath(NozzleSprayEffects.NO_EXTINGUISH_SOUND));
			return applied;
		}
		return NozzleSprayEffects.applyBlockSample(context, sample.fluidBehavior(), sample.ignited(),
			NozzleSprayEffects.BlockEffectOptions.projectilePath(NozzleSprayEffects.NO_EXTINGUISH_SOUND));
	}

	private static long pathSweepKey(BlockPos pos, FluidBehavior behavior, boolean ignited) {
		return pos.asLong() ^ ((long) behavior.ordinal() << 56) ^ (ignited ? 1L << 55 : 0);
	}

	private BlockHitResult rayTraceBlock(Vec3 from, Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, CollisionContext.empty()));
	}


	private void applyBlockEffect(LightweightProjectile proj, BlockHitResult hit) {
		if (level.isClientSide) return;
		if (proj.fluidBehavior == FluidBehavior.CUSTOM) {
			applyCustomProjectileBlockEffect(proj, hit);
			return;
		}

		if (proj.fluidBehavior == FluidBehavior.DYE) {
			BlockPos pos = hit.getBlockPos();
			if (level.isLoaded(pos))
				NozzleSprayEffects.applyBlockSample(
					projectileHitContext(proj, pos, level.getBlockState(pos), hit.getLocation()),
					FluidBehavior.DYE, false,
					NozzleSprayEffects.BlockEffectOptions.projectilePath(this::playExtinguishSoundIfReady));
			return;
		}

		BlockPos facePos = hit.getBlockPos().relative(hit.getDirection());

		switch (proj.fluidBehavior) {
			case WATER, MILK, POTION -> {
				int radius = 5;
				BlockPos center = facePos;
				boolean[] soundPlayed = {false};
				NozzleSprayEffects.BlockEffectOptions options =
					NozzleSprayEffects.BlockEffectOptions.projectilePath((soundLevel, soundPos) -> {
						if (soundPlayed[0])
							return;
						soundLevel.playSound(null, soundPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 1.2f);
						soundPlayed[0] = true;
					});
				BlockPos impactPos = hit.getBlockPos();
				if (level.isLoaded(impactPos)) {
					BlockState impactState = level.getBlockState(impactPos);
					boolean applied = NozzleSprayEffects.applyBlockSample(
						sprayHitContext(impactPos, impactState, proj.fluidBehavior, proj.ignited,
							proj.prevPosition, hit.getLocation(), proj.velocity.normalize(),
							proj.prevPosition.distanceTo(hit.getLocation())),
						proj.fluidBehavior, proj.ignited, options);
					if (applied && impactState.isCollisionShapeFullBlock(level, impactPos))
						return;
				}
				for (int dx = -radius; dx <= radius; dx++) {
					for (int dy = -radius; dy <= radius; dy++) {
						for (int dz = -radius; dz <= radius; dz++) {
							if (dx * dx + dy * dy + dz * dz > radius * radius) continue;
							BlockPos pos = center.offset(dx, dy, dz);
							if (!level.isLoaded(pos))
								continue;
							if (!isOnImpactSide(hit, pos) || !hasBlockEffectLineOfSight(hit.getLocation(), pos))
								continue;
							BlockState st = level.getBlockState(pos);
							NozzleSprayEffects.applyBlockSample(
								sprayHitContext(pos, st, proj.fluidBehavior, proj.ignited,
									proj.prevPosition, Vec3.atCenterOf(pos), proj.velocity.normalize(),
									proj.prevPosition.distanceTo(Vec3.atCenterOf(pos))),
								proj.fluidBehavior, proj.ignited, options);
						}
					}
				}
			}
			case LAVA, FLAMMABLE -> {
				if (proj.fluidBehavior == FluidBehavior.FLAMMABLE && !proj.ignited) break;
				BlockState faceState = level.getBlockState(facePos);
				if (level.getRandom().nextDouble() < Config.nozzleIgnitionChance / 100.0
						&& !(faceState.getBlock() instanceof BaseFireBlock)
						&& faceState.canBeReplaced()
						&& level.getFluidState(facePos).isEmpty()
						&& BaseFireBlock.canBePlacedAt(level, facePos, hit.getDirection())) {
					level.setBlockAndUpdate(facePos, BaseFireBlock.getState(level, facePos));
				}
					int meltRadius = 2;
				BlockPos center = facePos;
				for (int dx = -meltRadius; dx <= meltRadius; dx++) {
					for (int dy = -meltRadius; dy <= meltRadius; dy++) {
						for (int dz = -meltRadius; dz <= meltRadius; dz++) {
							if (dx * dx + dy * dy + dz * dz > meltRadius * meltRadius) continue;
							BlockPos pos2 = center.offset(dx, dy, dz);
							BlockState st2 = level.getBlockState(pos2);
							if (st2.is(Blocks.ICE) || st2.is(Blocks.FROSTED_ICE) || st2.is(Blocks.PACKED_ICE))
								level.setBlock(pos2, Blocks.WATER.defaultBlockState(), 3);
							else if (st2.is(Blocks.SNOW) || st2.is(Blocks.SNOW_BLOCK))
								level.removeBlock(pos2, false);
						}
					}
				}
		}
			case DRAGON_BREATH -> {
			}
	}
	}

	private void applyCustomProjectileBlockEffect(LightweightProjectile proj, BlockHitResult hit) {
		if (currentCustomRule == null)
			return;
		BlockPos impactPos = hit.getBlockPos();
		BlockState impactState = level.getBlockState(impactPos);
		NozzleSprayHitContext context = sprayHitContext(impactPos, impactState, FluidBehavior.CUSTOM, proj.ignited,
			proj.prevPosition, hit.getLocation(), proj.velocity.normalize(),
			proj.prevPosition.distanceTo(hit.getLocation()));
		if (customRuleExtinguishesBlocks(proj.ignited)) {
			NozzleSprayEffects.applyBlockSample(context, FluidBehavior.WATER, false,
				NozzleSprayEffects.BlockEffectOptions.projectilePath(NozzleSprayEffects.NO_EXTINGUISH_SOUND));
		}
		if (customRuleIgnitesBlocks(proj.ignited)
			&& level.getRandom().nextDouble() < Config.nozzleIgnitionChance / 100.0) {
			BlockPos facePos = hit.getBlockPos().relative(hit.getDirection());
			BlockState faceState = level.getBlockState(facePos);
			if (!(faceState.getBlock() instanceof BaseFireBlock)
				&& faceState.canBeReplaced()
				&& level.getFluidState(facePos).isEmpty()
				&& BaseFireBlock.canBePlacedAt(level, facePos, hit.getDirection()))
				level.setBlockAndUpdate(facePos, BaseFireBlock.getState(level, facePos));
		}
	}

	// Client projectile processing

	private void tickClientProjectiles() {
		if (sprayStartedAt >= 0 && currentFluid != FluidBehavior.UNSUPPORTED) {
			long elapsed = level.getGameTime() - sprayStartedAt;
			int lifetime = getProjectileLifetime();
			Vec3 spawnPos = Vec3.atCenterOf(worldPosition).relative(getFacing(), 0.6);
			Vec3 baseDir = Vec3.atLowerCornerOf(getFacing().getNormal());
			SprayShape shape = getProjectileSprayShape();

			for (int i = 0; i < Config.serverProjectilesPerTick; i++) {
				Vec3 dir = shape.randomSprayDirection(baseDir, projectileRandom);
				Vec3 velocity = dir.scale(getProjectileSpeed());
				LightweightProjectile proj = new LightweightProjectile(spawnPos, velocity, lifetime,
					currentFluid, (float) PUSH_STREAM_SPEED, getGravityVector(), getProjectileFriction());
				if (sprayIgnited && isCurrentSprayFlammable()) {
					proj.ignited = true;
					proj.ignitedAtAge = 0;
				}
				clientProjectiles.add(proj);
			}
		}

		for (LightweightProjectile proj : clientProjectiles)
			proj.gravity = getGravityVector();
		SprayProjectileVisuals.tickClientProjectiles(level, clientProjectiles, currentFluid,
			sprayedFuelPath, potionColor,
			currentFluid == FluidBehavior.CUSTOM && currentCustomRule != null ? currentCustomRule.particles() : null,
			getTrailParticlesPerTick(),
			pos -> SableStructureClientCompat.renderPositionToWorld(this, pos));
	}

	private static Vector3f getFluidDustColor(FluidStack stack) {
		try {
			net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions ext =
				net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions.of(stack.getFluid().getFluidType());
			int tint = ext.getTintColor(stack);
			if (tint != -1) {
				float r = ((tint >> 16) & 0xFF) / 255f;
				float g = ((tint >> 8) & 0xFF) / 255f;
				float b = (tint & 0xFF) / 255f;
				return new Vector3f(r, g, b);
			}
		} catch (Exception ignored) {}
		return FUEL_AMBER;
	}

	private void spawnTrailParticles(LightweightProjectile proj) {
		if (currentFluid == FluidBehavior.UNSUPPORTED || currentFluid == null)
			return;

		double progress = (double) proj.age / proj.maxLifetime;
		double timeMist = Math.clamp((progress - Config.mistTransitionStart) / Math.max(0.01, 1.0 - Config.mistTransitionStart), 0.0, 1.0);

		boolean momentumSpent = proj.hasLostForwardMomentum();
		double mistFactor = momentumSpent ? 1.0 : timeMist;

		var player = net.minecraft.client.Minecraft.getInstance().player;
		double dist = player != null ? player.position().distanceTo(proj.position) : 0;
		double distFactor = 0;

		int baseCount = getTrailParticlesPerTick();
		double countScale = 1.0 + mistFactor * 2.0;
		int count = Math.max(1, (int) (baseCount * countScale * (1.0 - 0.75 * distFactor)));

		float streamSize = 2.6f + (float) distFactor * 1.2f;
		float mistSize = 5.0f + (float) distFactor * 1.5f;
		float baseSize = streamSize + (float) mistFactor * (mistSize - streamSize);

		double streamSpread = 0.2;
		double mistSpread = Config.mistSpreadRadius;
		double spreadRadius = streamSpread + mistFactor * (mistSpread - streamSpread);

		for (int i = 0; i < count; i++) {
			double t = level.random.nextDouble();
			double baseX = proj.prevPosition.x + (proj.position.x - proj.prevPosition.x) * t;
			double baseY = proj.prevPosition.y + (proj.position.y - proj.prevPosition.y) * t;
			double baseZ = proj.prevPosition.z + (proj.position.z - proj.prevPosition.z) * t;

			double px, py, pz;
			if (mistFactor < 0.01) {
				px = baseX + (level.random.nextDouble() - 0.5) * spreadRadius * 2.0;
				py = baseY + (level.random.nextDouble() - 0.5) * spreadRadius * 0.6;
				pz = baseZ + (level.random.nextDouble() - 0.5) * spreadRadius * 2.0;
			} else if (mistFactor < 0.5) {
				double blend = mistFactor / 0.5;
				double bx = baseX + (level.random.nextDouble() - 0.5) * spreadRadius * 2.0;
				double by = baseY + (level.random.nextDouble() - 0.5) * spreadRadius * 0.6;
				double bz = baseZ + (level.random.nextDouble() - 0.5) * spreadRadius * 2.0;
				double theta = level.random.nextDouble() * 2.0 * Math.PI;
				double phi = Math.acos(1.0 - 2.0 * level.random.nextDouble());
				double r = Math.cbrt(level.random.nextDouble()) * spreadRadius;
				double sx = baseX + r * Math.sin(phi) * Math.cos(theta);
				double sy = baseY + r * Math.sin(phi) * Math.sin(theta);
				double sz = baseZ + r * Math.cos(phi);
				px = bx + (sx - bx) * blend;
				py = by + (sy - by) * blend;
				pz = bz + (sz - bz) * blend;
			} else {
				double theta = level.random.nextDouble() * 2.0 * Math.PI;
				double phi = Math.acos(1.0 - 2.0 * level.random.nextDouble());
				double r = Math.cbrt(level.random.nextDouble()) * spreadRadius;
				px = baseX + r * Math.sin(phi) * Math.cos(theta);
				py = baseY + r * Math.sin(phi) * Math.sin(theta);
				pz = baseZ + r * Math.cos(phi);
			}

			Vec3 worldPos = SableStructureClientCompat.renderPositionToWorld(this, new Vec3(px, py, pz));
			px = worldPos.x; py = worldPos.y; pz = worldPos.z;

			float size = baseSize + level.random.nextFloat() * 0.8f;

			double velX, velY, velZ;
			double streamWeight = 1.0 - mistFactor;
			velX = proj.velocity.x * 0.1 * streamWeight + (level.random.nextDouble() - 0.5) * 0.04 * mistFactor;
			velY = proj.velocity.y * 0.1 * streamWeight - 0.03 * mistFactor + (level.random.nextDouble() - 0.5) * 0.02 * mistFactor;
			velZ = proj.velocity.z * 0.1 * streamWeight + (level.random.nextDouble() - 0.5) * 0.04 * mistFactor;

			if (currentFluid == FluidBehavior.LAVA) {
				Vector3f lavaColor = level.random.nextFloat() < 0.5f
					? new Vector3f(1.0f, 0.4f, 0.0f)
					: new Vector3f(1.0f, 0.7f, 0.1f);
				level.addParticle(new SprayParticleOptions(lavaColor, size),
					px, py, pz, velX, velY, velZ);
			} else if (currentFluid == FluidBehavior.DRAGON_BREATH) {
				Vector3f color = pickDragonBreathColor(level.random);
				level.addParticle(new SprayParticleOptions(color, size * 1.1f),
					px, py, pz, velX * 0.6, velY * 0.6 + 0.01, velZ * 0.6);
				if (level.random.nextFloat() < 0.08f)
					level.addParticle(net.minecraft.core.particles.ParticleTypes.END_ROD,
						px, py, pz, velX * 0.2, velY * 0.2 + 0.01, velZ * 0.2);
			} else {
				if (isCurrentSprayFlammable()) {
					double particleAge = proj.age - 1 + t;
					if (proj.ignited && proj.ignitedAtAge >= 0 && particleAge >= proj.ignitedAtAge) {
						if (level.random.nextBoolean())
							level.addParticle(net.minecraft.core.particles.ParticleTypes.LAVA,
								px, py, pz, velX, velY, velZ);
					} else {
						Vector3f[] fuelColors = getFuelColorsByPath(sprayedFuelPath);
						Vector3f fuelColor = fuelColors[level.random.nextInt(fuelColors.length)];
						level.addParticle(new SprayParticleOptions(fuelColor, size),
							px, py, pz, velX, velY, velZ);
					}
				} else {
					Vector3f color;
					if (currentFluid == FluidBehavior.MILK) {
						color = new Vector3f(1.0f, 1.0f, 1.0f);
					} else if (currentFluid == FluidBehavior.POTION || currentFluid == FluidBehavior.DYE || currentFluid == FluidBehavior.CUSTOM) {
						color = potionColor;
					} else {
						if (level.random.nextFloat() < 0.6f * progress) {
							color = new Vector3f(1.0f, 1.0f, 1.0f);
						} else {
							color = level.random.nextFloat() < 0.5f
								? new Vector3f(0.6f, 0.8f, 1.0f)
								: new Vector3f(0.3f, 0.55f, 1.0f);
						}
					}
					level.addParticle(new SprayParticleOptions(color, size),
						px, py, pz, velX, velY, velZ);
				}
			}
		}
	}

	// Network sync

		@Override
		protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
			super.write(tag, registries, clientPacket);
			if (!customSprayRules.isEmpty())
				tag.put(NozzleSprayRuleSet.TAG, customSprayRules.write(registries));
			if (clientPacket) {
				tag.putLong("SprayStartedAt", sprayStartedAt);
				tag.putString("LastSprayFluid", lastSprayFluid.name());
				tag.putBoolean("SprayIgnited", sprayIgnited);
				tag.putFloat("PotionColorR", potionColor.x);
				tag.putFloat("PotionColorG", potionColor.y);
				tag.putFloat("PotionColorB", potionColor.z);
				tag.putString("SprayedFuelPath", sprayedFuelPath);
			}
		}

		@Override
		protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
			super.read(tag, registries, clientPacket);
			if (tag.contains(NozzleSprayRuleSet.TAG))
				customSprayRules = NozzleSprayRuleSet.read(registries, tag.getCompound(NozzleSprayRuleSet.TAG));
			else if (!clientPacket)
				customSprayRules = NozzleSprayRuleSet.EMPTY;
			if (clientPacket) {
				if (tag.contains("SprayStartedAt")) {
					long newSprayStartedAt = tag.getLong("SprayStartedAt");
					if (sprayStartedAt != newSprayStartedAt) {
						sprayStartedAt = newSprayStartedAt;
						if (sprayStartedAt >= 0)
							projectileRandom = new Random(sprayStartedAt * 31);
					}
				}
				if (tag.contains("LastSprayFluid"))
					lastSprayFluid = FluidBehavior.valueOf(tag.getString("LastSprayFluid"));
				if (tag.contains("SprayIgnited"))
					sprayIgnited = tag.getBoolean("SprayIgnited");
				if (tag.contains("PotionColorR"))
					potionColor = new Vector3f(tag.getFloat("PotionColorR"), tag.getFloat("PotionColorG"), tag.getFloat("PotionColorB"));
				if (tag.contains("SprayedFuelPath"))
					sprayedFuelPath = tag.getString("SprayedFuelPath");
			}
		}

	// Fluid classification

	protected FluidBehavior classifyFluid(FluidStack stack) {
		currentCustomRule = null;
		var global = NozzleGlobalSprayRules.findGlobalRule(stack);
		if (global.isPresent()) {
			currentCustomRule = global.get();
			currentPotionContents = PotionContents.EMPTY;
			potionColor = currentCustomRule.particles().primaryVector();
			return FluidBehavior.CUSTOM;
		}
		FluidBehavior behavior = classifyBuiltInFluidForSpray(level, stack);
		if (behavior == FluidBehavior.DYE) {
			currentPotionContents = PotionContents.EMPTY;
			potionColor = DragonsPlusCompat.tintVector(stack);
			activeDyeFluid = stack.copyWithAmount(1);
		}
		if (behavior == FluidBehavior.POTION) {
			currentPotionContents = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
			int rgb = currentPotionContents.getColor();
			potionColor = new Vector3f(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f);
			return behavior;
		}
		if (behavior != FluidBehavior.UNSUPPORTED)
			return behavior;
		var custom = customSprayRules.findForSpray(stack);
		if (custom.isPresent()) {
			currentCustomRule = custom.get();
			currentPotionContents = PotionContents.EMPTY;
			potionColor = currentCustomRule.particles().primaryVector();
			return FluidBehavior.CUSTOM;
		}
		return behavior;
	}

	static FluidBehavior classifyFluidForSpray(Level level, FluidStack stack) {
		return classifyFluidForSpray(level, stack, NozzleSprayRuleSet.EMPTY);
	}

	static FluidBehavior classifyFluidForSpray(Level level, FluidStack stack, NozzleSprayRuleSet rules) {
		if (stack.isEmpty())
			return FluidBehavior.UNSUPPORTED;
		if (NozzleGlobalSprayRules.findGlobalRule(stack).isPresent())
			return FluidBehavior.CUSTOM;
		FluidBehavior builtIn = classifyBuiltInFluidForSpray(level, stack);
		if (builtIn != FluidBehavior.UNSUPPORTED)
			return builtIn;
		if (rules != null && rules.findForSpray(stack).isPresent())
			return FluidBehavior.CUSTOM;
		return FluidBehavior.UNSUPPORTED;
	}

	static FluidBehavior classifyBuiltInFluidForSpray(Level level, FluidStack stack) {
		if (stack.isEmpty())
			return FluidBehavior.UNSUPPORTED;
		Fluid fluid = stack.getFluid();
		if (DragonsPlusCompat.color(stack) != null)
			return FluidBehavior.DYE;
		if (fluid.is(FluidTags.WATER))
			return FluidBehavior.WATER;
		if (fluid.is(FluidTags.LAVA))
			return FluidBehavior.LAVA;
		if (isDragonBreath(fluid))
			return FluidBehavior.DRAGON_BREATH;
		if (AllFluids.POTION != null && fluid.isSame(AllFluids.POTION.get()))
			return FluidBehavior.POTION;
		if (fluid.is(MILK_TAG))
			return FluidBehavior.MILK;
		if (isCdgFlammable(level, fluid) || isCdgFluidByNamespace(fluid))
			return FluidBehavior.FLAMMABLE;
		return FluidBehavior.UNSUPPORTED;
	}

	public static boolean isFluidSupportedForSpray(Level level, FluidStack stack) {
		return classifyFluidForSpray(level, stack) != FluidBehavior.UNSUPPORTED;
	}

	public static boolean isFluidSupportedForSpray(Level level, FluidStack stack, NozzleSprayRuleSet rules) {
		return classifyFluidForSpray(level, stack, rules) != FluidBehavior.UNSUPPORTED;
	}

	public NozzleSprayRuleSet getCustomSprayRules() {
		return customSprayRules;
	}

	public void setCustomSprayRules(NozzleSprayRuleSet rules) {
		customSprayRules = rules == null ? NozzleSprayRuleSet.EMPTY : rules;
		if (level != null)
			notifyUpdate();
	}

	private static NozzleSprayFluidType apiFluidType(FluidBehavior behavior) {
		return switch (behavior) {
			case WATER -> NozzleSprayFluidType.WATER;
			case DYE -> NozzleSprayFluidType.DYE;
			case LAVA -> NozzleSprayFluidType.LAVA;
			case MILK -> NozzleSprayFluidType.MILK;
			case POTION -> NozzleSprayFluidType.POTION;
			case DRAGON_BREATH -> NozzleSprayFluidType.DRAGON_BREATH;
			case FLAMMABLE, CUSTOM -> NozzleSprayFluidType.FLAMMABLE;
			case UNSUPPORTED -> NozzleSprayFluidType.UNSUPPORTED;
		};
	}

	private FluidStack currentSprayFluidStack() {
		if (currentFluid == FluidBehavior.DYE)
			return activeDyeFluid.copy();
		return tank == null ? FluidStack.EMPTY : SafeFluidStacks.copy(tank.getPrimaryHandler().getFluidInTank(0));
	}

	private NozzleSprayHitContext sprayHitContext(BlockPos pos, BlockState state, FluidBehavior behavior,
			boolean ignited, @Nullable Vec3 origin, @Nullable Vec3 hitLocation,
			@Nullable Vec3 direction, double distance) {
		return new NozzleSprayHitContext(level, pos, state, currentSprayFluidStack(),
			apiFluidType(behavior), ignited, origin, hitLocation, direction, distance,
			FirefighterRecordStore.activeOwners(level, worldPosition));
	}

	private NozzleSprayHitContext projectileHitContext(LightweightProjectile projectile, BlockPos pos,
			BlockState state, Vec3 hit) {
		return new NozzleSprayHitContext(level, pos, state, projectile.dyeFluid.copy(),
			NozzleSprayFluidType.DYE, false, projectile.prevPosition, hit, projectile.velocity.normalize(),
			projectile.prevPosition.distanceTo(hit), FirefighterRecordStore.activeOwners(level, worldPosition));
	}

	private static boolean isDragonBreath(Fluid fluid) {
		if (fluid.is(DRAGON_BREATH_TAG))
			return true;
		ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(fluid);
		return id != null
			&& id.getNamespace().equals("create_dragons_plus")
			&& (id.getPath().equals("dragon_breath") || id.getPath().equals("flowing_dragon_breath"));
	}


	// Centerline sampling
	public record CenterlineSample(Vec3 position, Vec3 direction, double axialDist) {}

	/** Whether a world-space point lies within the spray stream cross-section at the given centerline sample.
	 *  ConeNozzle returns circular; FlatNozzle returns elliptical. Default returns false (sync scanners). */
	protected boolean isPointInStream(Vec3 point, Vec3 streamPos, Vec3 streamDir, double axialDist) {
		return false;
	}

	/** Optional oriented cross-section for scans projected into another structure's coordinates. */
	protected SprayShape getStreamCrossSection() {
		return null;
	}

	/** Traces a single reference projectile to map the curved stream path for entity scanning. */
	public List<CenterlineSample> computeStreamCenterline() {
		List<CenterlineSample> samples = new ArrayList<>();
		Vec3 position = getWorldSprayOrigin();
		Vec3 baseDir = getWorldSprayDirection();
		Vec3 velocity = baseDir.scale(getProjectileSpeed());
		Vec3 gravity = new Vec3(0, -getProjectileGravity(), 0);
		double friction = getProjectileFriction();
		double traveled = 0;
		int maxTicks = getProjectileLifetime();

		samples.add(new CenterlineSample(position, baseDir, 0));

		for (int tick = 0; tick < maxTicks; tick++) {
			Vec3 prevPos = position;
			velocity = velocity.add(gravity);
			velocity = velocity.scale(friction);
			position = position.add(velocity);
			traveled += position.distanceTo(prevPos);

			if (traveled > getEffectiveRange()) break;
			if (velocity.lengthSqr() < 0.0001) break;

			Vec3 dir = velocity.normalize();
			samples.add(new CenterlineSample(position, dir, traveled));
		}
		return samples;
	}

	/** Computes the local spray centerline used by the F3+B overlay. */
	public List<CenterlineSample> computeLocalCenterline() {
		List<CenterlineSample> samples = new ArrayList<>();
		Vec3 position = Vec3.atCenterOf(worldPosition).relative(getFacing(), 0.6);
		Vec3 baseDir = Vec3.atLowerCornerOf(getFacing().getNormal());
		Vec3 velocity = baseDir.scale(getProjectileSpeed());
		Vec3 gravity = getGravityVector();
		double friction = getProjectileFriction();
		double traveled = 0;
		int maxTicks = getProjectileLifetime();

		samples.add(new CenterlineSample(position, baseDir, 0));

		for (int tick = 0; tick < maxTicks; tick++) {
			Vec3 prevPos = position;
			velocity = velocity.add(gravity);
			velocity = velocity.scale(friction);
			position = position.add(velocity);
			traveled += position.distanceTo(prevPos);

			if (traveled > getEffectiveRange()) break;
			if (velocity.lengthSqr() < 0.0001) break;

			Vec3 dir = velocity.normalize();
			samples.add(new CenterlineSample(position, dir, traveled));
		}
		return samples;
	}

	private AABB computeCenterlineAABB(List<CenterlineSample> centerline) {
		double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
		double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
		for (CenterlineSample cs : centerline) {
			if (cs.position.x < minX) minX = cs.position.x;
			if (cs.position.y < minY) minY = cs.position.y;
			if (cs.position.z < minZ) minZ = cs.position.z;
			if (cs.position.x > maxX) maxX = cs.position.x;
			if (cs.position.y > maxY) maxY = cs.position.y;
			if (cs.position.z > maxZ) maxZ = cs.position.z;
		}
		double margin = FanSprayShape.scanMargin(getStreamCrossSection());
		return new AABB(minX - margin, minY - margin, minZ - margin,
			maxX + margin, maxY + margin, maxZ + margin);
	}

	/** Finds the centerline sample closest to the entity's AABB surface that lies within the stream tube. */
	private CenterlineSample findClosestSample(Entity entity, List<CenterlineSample> centerline) {
		SprayShape crossSection = FanSprayShape.transformWidth(getStreamCrossSection(),
			width -> SableStructureCompat.transformNormalToLocal(entity.level(), entity.blockPosition(), width));
		AABB aabb = entity.getBoundingBox();
		double cx = (aabb.minX + aabb.maxX) / 2.0;
		double cy = (aabb.minY + aabb.maxY) / 2.0;
		double cz = (aabb.minZ + aabb.maxZ) / 2.0;

		double[] sx = { cx, aabb.minX, aabb.maxX, cx, cx, cx, cx };
		double[] sy = { cy, cy, cy, aabb.minY, aabb.maxY, cy, cy };
		double[] sz = { cz, cz, cz, cz, cz, aabb.minZ, aabb.maxZ };

		CenterlineSample best = null;
		double bestScore = Double.MAX_VALUE;

		for (int i = 0; i < 7; i++) {
			Vec3 pt = new Vec3(sx[i], sy[i], sz[i]);
			for (CenterlineSample cs : centerline) {
				if (cs.axialDist <= 0 || cs.axialDist > getEffectiveRange())
					continue;
				if (crossSection == null ? isPointInStream(pt, cs.position, cs.direction, cs.axialDist)
						: crossSection.containsPoint(pt, cs.position, cs.direction, cs.axialDist)) {
					double score = pt.distanceToSqr(cs.position);
					if (score < bestScore) {
						bestScore = score;
						best = cs;
					}
				}
			}
		}
		return best;
	}

	private void forEachEntityOnCenterline(Level entityLevel, AABB scanArea, List<CenterlineSample> centerline,
			BiConsumer<Entity, CenterlineSample> action) {
		Set<Entity> processed = new HashSet<>();
		for (Entity entity : entityLevel.getEntities(null, scanArea)) {
			if (!processed.add(entity)) continue;
			CenterlineSample sample = findClosestSample(entity, centerline);
			if (sample == null)
				continue;
			action.accept(entity, sample);
		}
	}

	private void applyEntityScan() {
		long perfStart = SprayPerformanceDebug.start();
		int worldSamples = 0;
		int localSamples = 0;
		boolean projectedToWorld = false;
		Level entityLevel = SableStructureCompat.worldLevel(this);
		List<CenterlineSample> centerline = computeStreamCenterline();
		worldSamples = centerline.size();
		UUID ownerSubLevelId = entityLevel != level
			? SableStructureCompat.containingSubLevelId(level, worldPosition)
			: null;
		if (!centerline.isEmpty())
			applyEntityScanFor(entityLevel, centerline, centerline.get(0).position,
				true, true, true, null, ownerSubLevelId);

		if (entityLevel != level) {
			projectedToWorld = true;
			List<CenterlineSample> localCenterline = computeLocalCenterline();
			localSamples = localCenterline.size();
			if (!localCenterline.isEmpty())
				applyEntityScanFor(level, localCenterline, localCenterline.get(0).position,
					true, false, true, ownerSubLevelId, null);
		}
		int finalWorldSamples = worldSamples;
		int finalLocalSamples = localSamples;
		boolean finalProjectedToWorld = projectedToWorld;
		SprayPerformanceDebug.recordStandalone(level, "entity_scan_total", worldPosition, perfStart,
			serverProjectiles.size(),
			() -> "worldSamples=" + finalWorldSamples
				+ ", localSamples=" + finalLocalSamples
				+ ", projectedToWorld=" + finalProjectedToWorld
				+ ", fluid=" + currentFluid);
	}

	private void applyEntityScanFor(Level entityLevel, List<CenterlineSample> centerline, Vec3 origin,
			boolean checkWalls, boolean scanProjectedStructures, boolean processRecipes,
			@Nullable UUID depotSubLevelId, @Nullable UUID skippedProjectedSubLevelId) {
		AABB scanArea = computeCenterlineAABB(centerline);
		AABB processingArea = scanArea.inflate(4.0);

		FanProcessingType fanProcessingType = getNozzleFanProcessingType();
		boolean processAuxiliary = processRecipes
			&& fanProcessingType != null
			&& SprayAuxiliaryScheduler.shouldProcess(entityLevel, worldPosition, false);
		FanProcessingType entityProcessingType = processAuxiliary ? fanProcessingType : null;
		if (processAuxiliary) {
			processDepotsOnCenterline(entityLevel, centerline, processingArea, origin, depotSubLevelId, fanProcessingType);
			if (scanProjectedStructures) {
				if (SprayAuxiliaryScheduler.shouldProcess(entityLevel, worldPosition, true))
					processSableSubLevelDepots(centerline, fanProcessingType, skippedProjectedSubLevelId);
				processMovingContraptionDepots(entityLevel, centerline, processingArea, origin, fanProcessingType);
			}
		}

		if (currentFluid == FluidBehavior.DRAGON_BREATH && level.getGameTime() % 5 != 0)
			return;

		forEachEntityOnCenterline(entityLevel, scanArea, centerline, (entity, sample) -> {
			if (checkWalls && isEntityBlockedByWall(entityLevel, origin, entity))
				return;
			if (currentFluid == FluidBehavior.CUSTOM && currentCustomRule != null)
				NozzleSprayEffects.applyCustomEntityEffect(entityLevel, entity, sample, getEffectiveRange(),
					currentCustomRule, sprayIgnited, entityProcessingType, true);
			else
				NozzleSprayEffects.applyEntityEffect(entityLevel, entity, sample, getEffectiveRange(),
					currentFluid, sprayIgnited, currentPotionContents, entityProcessingType, true);
		});
	}

	private FanProcessingType getNozzleFanProcessingType() {
		if (currentFluid == FluidBehavior.CUSTOM)
			return NozzleSprayEffects.fanProcessingType(currentCustomRule, sprayIgnited);
		return NozzleSprayEffects.fanProcessingType(currentFluid, sprayIgnited);
	}

	private void processItemEntity(ItemEntity entity, FanProcessingType type) {
		NozzleSprayEffects.processItemEntity(entity, type);
	}

	private void processDepotsOnCenterline(Level depotLevel, List<CenterlineSample> centerline, AABB scanArea,
			Vec3 origin, @Nullable UUID subLevelId, FanProcessingType type) {
		long perfStart = SprayPerformanceDebug.start();
		SprayDepotScanner.Stats stats = new SprayDepotScanner.Stats();
		try {
			stats = SprayDepotScanner.scan(depotLevel, scanArea, origin, subLevelId, Config.sprayRecipeProcessingBudget, (depotPos, depot) -> {
				ItemStack stack = depot.getHeldItem();
				if (stack.isEmpty() || !type.canProcess(stack, depotLevel))
					return 0;
				Vec3 itemPos = Vec3.atCenterOf(depotPos).add(0, 0.55, 0);
				SprayShape crossSection = FanSprayShape.transformWidth(getStreamCrossSection(),
					width -> SableStructureCompat.transformNormalToLocal(depot, width));
				CenterlineSample sample = findClosestSample(itemPos, centerline, crossSection);
				if (sample == null || isPointBlockedByWall(depotLevel, origin, itemPos))
					return SprayDepotScanner.PROCESSABLE;
				DepotKey key = new DepotKey(subLevelId, depotPos);
				if (decrementDepotProcessingTime(key, stack, type) > 0)
					return SprayDepotScanner.PROCESSABLE;
				List<ItemStack> results = type.process(stack, depotLevel);
				if (results == null || results.isEmpty()) {
					markDepotProcessingBlocked(key, stack, type);
					return SprayDepotScanner.PROCESSABLE;
				}
				depot.setHeldItem(results.get(0).copy());
				for (int i = 1; i < results.size(); i++) {
					ItemStack extra = results.get(i);
					if (!extra.isEmpty())
						Block.popResource(depotLevel, depotPos.above(), extra.copy());
				}
				depot.notifyUpdate();
				return SprayDepotScanner.PROCESSABLE | SprayDepotScanner.PROCESSED;
			});
		} finally {
			SprayDepotScanner.Stats finalStats = stats;
			SprayPerformanceDebug.record(depotLevel, "depot_processing_scan", worldPosition, perfStart,
				serverProjectiles.size(),
				() -> "chunks=" + finalStats.loadedChunks
					+ ", blockEntities=" + finalStats.blockEntities
					+ ", inArea=" + finalStats.inArea
					+ ", depots=" + finalStats.depots
					+ ", testedDepots=" + finalStats.testedDepots
					+ ", processable=" + finalStats.processable
					+ ", processed=" + finalStats.processed
					+ ", budgetHit=" + finalStats.budgetHit
					+ ", centerline=" + centerline.size()
					+ ", type=" + type
					+ ", subLevel=" + (subLevelId != null));
		}
	}

	private void processSableSubLevelDepots(List<CenterlineSample> worldCenterline, FanProcessingType type,
			@Nullable UUID skippedSubLevelId) {
		if (type == null || worldCenterline.size() < 2)
			return;
		List<Vec3> positions = new ArrayList<>(worldCenterline.size());
		for (CenterlineSample sample : worldCenterline)
			positions.add(sample.position);
		for (SableStructureCompat.SubLevelProjection projection :
				SableStructureCompat.projectProcessingPositions(SableStructureCompat.worldLevel(this), positions, 8)) {
			if (skippedSubLevelId != null && skippedSubLevelId.equals(projection.id()))
				continue;
			List<CenterlineSample> localCenterline =
				rebuildProjectedCenterline(worldCenterline, projection.positions());
			if (localCenterline.size() < 2)
				continue;
			AABB scanArea = computeCenterlineAABB(localCenterline).inflate(4.0);
			processDepotsOnCenterline(projection.level(), localCenterline, scanArea,
				localCenterline.get(0).position, projection.id(), type);
		}
	}

	private void processMovingContraptionDepots(Level worldLevel, List<CenterlineSample> worldCenterline,
			AABB worldScanArea, Vec3 origin, FanProcessingType type) {
		if (type == null || worldCenterline.size() < 2)
			return;
		for (AbstractContraptionEntity contraptionEntity :
				worldLevel.getEntitiesOfClass(AbstractContraptionEntity.class, worldScanArea.inflate(2.0))) {
			if (contraptionEntity.getContraption() == null || contraptionEntity.getContraption().getStorage() == null)
				continue;
			Map<BlockPos, MountedItemStorage> itemStorages;
			try {
				itemStorages = contraptionEntity.getContraption().getStorage().getAllItemStorages();
			} catch (IllegalStateException ignored) {
				continue;
			}
			if (itemStorages.isEmpty())
				continue;

			List<CenterlineSample> localCenterline = projectCenterlineToContraption(contraptionEntity, worldCenterline);
			if (localCenterline.size() < 2)
				continue;
			AABB localScanArea = computeCenterlineAABB(localCenterline).inflate(4.0);

			Vec3 localZero = contraptionEntity.toLocalVector(Vec3.ZERO, 1.0f);
			SprayShape crossSection = FanSprayShape.transformWidth(getStreamCrossSection(),
				width -> contraptionEntity.toLocalVector(width, 1.0f).subtract(localZero));
			for (Map.Entry<BlockPos, MountedItemStorage> entry : itemStorages.entrySet()) {
				if (!(entry.getValue() instanceof DepotMountedStorage depotStorage))
					continue;
				BlockPos localPos = entry.getKey().immutable();
				Vec3 localItemPos = Vec3.atCenterOf(localPos).add(0, 0.55, 0);
				if (!localScanArea.contains(localItemPos))
					continue;
				ItemStack stack = depotStorage.getItem();
				if (stack.isEmpty() || !type.canProcess(stack, worldLevel))
					continue;
				CenterlineSample sample = findClosestSample(localItemPos, localCenterline, crossSection);
				if (sample == null)
					continue;
				Vec3 worldItemPos = contraptionEntity.toGlobalVector(localItemPos, 1.0f);
				if (isPointBlockedByWall(worldLevel, origin, worldItemPos))
					continue;
				MovingDepotKey key = new MovingDepotKey(contraptionEntity.getId(), localPos);
				if (decrementMovingDepotProcessingTime(key, stack, type) > 0)
					continue;
				List<ItemStack> results = type.process(stack, worldLevel);
				if (results == null || results.isEmpty()) {
					markMovingDepotProcessingBlocked(key, stack, type);
					continue;
				}
				depotStorage.setItem(results.get(0).copy());
				for (int i = 1; i < results.size(); i++) {
					ItemStack extra = results.get(i);
					if (!extra.isEmpty()) {
						ItemEntity extraEntity = new ItemEntity(worldLevel, worldItemPos.x, worldItemPos.y,
							worldItemPos.z, extra.copy());
						worldLevel.addFreshEntity(extraEntity);
					}
				}
			}
		}
	}

	private List<CenterlineSample> projectCenterlineToContraption(AbstractContraptionEntity contraptionEntity,
			List<CenterlineSample> worldCenterline) {
		List<Vec3> positions = new ArrayList<>(worldCenterline.size());
		for (CenterlineSample sample : worldCenterline)
			positions.add(contraptionEntity.toLocalVector(sample.position, 1.0f));
		return rebuildProjectedCenterline(worldCenterline, positions);
	}

	private List<CenterlineSample> rebuildProjectedCenterline(List<CenterlineSample> source, List<Vec3> positions) {
		List<CenterlineSample> rebuilt = new ArrayList<>(Math.min(source.size(), positions.size()));
		int count = Math.min(source.size(), positions.size());
		for (int i = 0; i < count; i++) {
			Vec3 direction = source.get(i).direction;
			if (i + 1 < count) {
				Vec3 delta = positions.get(i + 1).subtract(positions.get(i));
				if (delta.lengthSqr() > 0.0001)
					direction = delta.normalize();
			} else if (i > 0) {
				direction = rebuilt.get(i - 1).direction;
			}
			rebuilt.add(new CenterlineSample(positions.get(i), direction, source.get(i).axialDist));
		}
		return rebuilt;
	}

	private CenterlineSample findClosestSample(Vec3 point, List<CenterlineSample> centerline, SprayShape crossSection) {
		CenterlineSample best = null;
		double bestScore = Double.MAX_VALUE;
		for (CenterlineSample sample : centerline) {
			if (sample.axialDist <= 0 || sample.axialDist > getEffectiveRange())
				continue;
			if (!(crossSection == null ? isPointInStream(point, sample.position, sample.direction, sample.axialDist)
					: crossSection.containsPoint(point, sample.position, sample.direction, sample.axialDist)))
				continue;
			double score = point.distanceToSqr(sample.position);
			if (score < bestScore) {
				bestScore = score;
				best = sample;
			}
		}
		return best;
	}

	private int decrementDepotProcessingTime(DepotKey key, ItemStack stack, FanProcessingType type) {
		ResourceLocation typeId = CreateBuiltInRegistries.FAN_PROCESSING_TYPE.getKey(type);
		ProcessingProgress progress = depotProcessing.get(key);
		if (progress == null || !typeId.equals(progress.type()) || !ItemStack.matches(stack, progress.stack())) {
			progress = new ProcessingProgress(typeId, stack.copy(), processingTimeFor(stack));
		}
		if (progress.time() < 0)
			return progress.time();
		int time = progress.time() - 1;
		depotProcessing.put(key, new ProcessingProgress(typeId, stack.copy(), time));
		return time;
	}

	private void markDepotProcessingBlocked(DepotKey key, ItemStack stack, FanProcessingType type) {
		ResourceLocation typeId = CreateBuiltInRegistries.FAN_PROCESSING_TYPE.getKey(type);
		depotProcessing.put(key, new ProcessingProgress(typeId, stack.copy(), -1));
	}

	private int decrementMovingDepotProcessingTime(MovingDepotKey key, ItemStack stack, FanProcessingType type) {
		ResourceLocation typeId = CreateBuiltInRegistries.FAN_PROCESSING_TYPE.getKey(type);
		ProcessingProgress progress = movingDepotProcessing.get(key);
		if (progress == null || !typeId.equals(progress.type()) || !ItemStack.matches(stack, progress.stack()))
			progress = new ProcessingProgress(typeId, stack.copy(), processingTimeFor(stack));
		if (progress.time() < 0)
			return progress.time();
		int time = progress.time() - 1;
		movingDepotProcessing.put(key, new ProcessingProgress(typeId, stack.copy(), time));
		return time;
	}

	private void markMovingDepotProcessingBlocked(MovingDepotKey key, ItemStack stack, FanProcessingType type) {
		ResourceLocation typeId = CreateBuiltInRegistries.FAN_PROCESSING_TYPE.getKey(type);
		movingDepotProcessing.put(key, new ProcessingProgress(typeId, stack.copy(), -1));
	}

	private int processingTimeFor(ItemStack stack) {
		int timeModifierForStackSize = ((stack.getCount() - 1) / 16) + 1;
		return (int) (AllConfigs.server().kinetics.fanProcessingTime.get() * timeModifierForStackSize) + 1;
	}

	private boolean isPointBlockedByWall(Level targetLevel, Vec3 origin, Vec3 target) {
		double dist = origin.distanceTo(target);
		if (dist < 0.5)
			return false;
		BlockHitResult hit = targetLevel.clip(new ClipContext(
			origin, target, ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, CollisionContext.empty()));
		if (hit.getType() == HitResult.Type.MISS)
			return false;
		return hit.getLocation().distanceToSqr(origin) < (dist - 0.3) * (dist - 0.3);
	}

	// Shared block iteration

	protected void forEachBlockInSpray(BiConsumer<BlockPos, BlockState> action) {
		SprayShape shape = getSprayShape();
		Vec3 origin = getWorldSprayOrigin();
		Vec3 direction = getWorldSprayDirection();
		Set<Long> blockedDirections = new HashSet<>();

		shape.forEachPosition(origin, direction, (pos, dist, gridU, gridV) -> {
			long key = directionKey(gridU, gridV, dist);
			if (blockedDirections.contains(key))
				return;

			BlockState state = level.getBlockState(pos);

			if (state.isCollisionShapeFullBlock(level, pos) && !canBurn(state)) {
				action.accept(pos, state);
				blockedDirections.add(key);
				return;
			}

			if (isRayToPositionBlocked(origin, pos)) {
				blockedDirections.add(key);
				return;
			}

			action.accept(pos, state);
		});
	}
	// Fluid behaviours

	protected void waterBehavior() {
		NozzleSprayEffects.BlockEffectOptions options = waterLikeSprayBlockOptions();
		FluidBehavior behavior = currentFluid == FluidBehavior.DYE ? FluidBehavior.DYE : FluidBehavior.WATER;
		forEachBlockInSpray((pos, state) -> {
			NozzleSprayEffects.applyBlockSample(
				sprayHitContext(pos, state, behavior, false,
					getWorldSprayOrigin(), Vec3.atCenterOf(pos), getWorldSprayDirection(),
					getWorldSprayOrigin().distanceTo(Vec3.atCenterOf(pos))),
				behavior, false, options);
		});
		forEachEntityInSpray((entity, axialDist) -> {
			Vec3 direction = getWorldSprayDirection();
			double pushSpeed = PUSH_STREAM_SPEED * (1.0 - axialDist / getEffectiveRange());
			entity.push(
				direction.x * pushSpeed,
				direction.y * pushSpeed,
				direction.z * pushSpeed);
			if (entity instanceof ServerPlayer player) {
				player.connection.send(new ClientboundSetEntityMotionPacket(player));
			}
		});
	}


	protected void lavaBehavior() {
		RandomSource random = level.getRandom();
		forEachBlockInSpray((pos, state) -> {
			NozzleSprayInteractionRegistry.notifyHit(
				sprayHitContext(pos, state, currentFluid, sprayIgnited,
					getWorldSprayOrigin(), Vec3.atCenterOf(pos), getWorldSprayDirection(),
					getWorldSprayOrigin().distanceTo(Vec3.atCenterOf(pos))));
			if (random.nextDouble() < Config.nozzleIgnitionChance / 100.0 && level.getBlockState(pos).isAir()) {
				BlockState fireState = getFireState(level, pos);
				level.setBlock(pos, fireState, 3);
			}
		});
		forEachEntityInSpray((entity, axialDist) -> {
			if (entity.getRemainingFireTicks() < 100) {
				entity.setRemainingFireTicks(100);
			}
		});
	}

	protected void milkBehavior() {
		NozzleSprayEffects.BlockEffectOptions options = waterLikeSprayBlockOptions();
		forEachBlockInSpray((pos, state) -> {
			NozzleSprayEffects.applyBlockSample(
				sprayHitContext(pos, state, FluidBehavior.MILK, false,
					getWorldSprayOrigin(), Vec3.atCenterOf(pos), getWorldSprayDirection(),
					getWorldSprayOrigin().distanceTo(Vec3.atCenterOf(pos))),
				FluidBehavior.MILK, false, options);
		});
		forEachEntityInSpray((entity, axialDist) -> {
			if (entity instanceof LivingEntity living) {
				living.removeAllEffects();
			}
		});
	}

	protected void potionBehavior() {
		NozzleSprayEffects.BlockEffectOptions options = waterLikeSprayBlockOptions();
		forEachBlockInSpray((pos, state) -> {
			NozzleSprayEffects.applyBlockSample(
				sprayHitContext(pos, state, FluidBehavior.POTION, false,
					getWorldSprayOrigin(), Vec3.atCenterOf(pos), getWorldSprayDirection(),
					getWorldSprayOrigin().distanceTo(Vec3.atCenterOf(pos))),
				FluidBehavior.POTION, false, options);
		});

		FluidStack fluid = tank.getPrimaryHandler().getFluidInTank(0);
		PotionContents contents = fluid.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
		if (!contents.equals(PotionContents.EMPTY)) {
			forEachEntityInSpray((entity, axialDist) -> {
				if (entity instanceof LivingEntity living) {
					for (var effect : contents.getAllEffects()) {
						living.addEffect(new MobEffectInstance(effect));
					}
				}
			});
		}
	}

	protected void dragonBreathBehavior() {
		forEachEntityInSpray((entity, axialDist) -> {
			if (entity instanceof LivingEntity living)
				living.addEffect(new MobEffectInstance(MobEffects.HARM, 1, 1, false, false, false));
		});
	}

	protected void customBehavior() {
		if (currentCustomRule == null)
			return;
		NozzleSprayEffects.BlockEffectOptions options = waterLikeSprayBlockOptions();
		forEachBlockInSpray((pos, state) -> {
			NozzleSprayHitContext context = sprayHitContext(pos, state, FluidBehavior.CUSTOM, sprayIgnited,
				getWorldSprayOrigin(), Vec3.atCenterOf(pos), getWorldSprayDirection(),
				getWorldSprayOrigin().distanceTo(Vec3.atCenterOf(pos)));
			if (customRuleExtinguishesBlocks(sprayIgnited))
				NozzleSprayEffects.applyBlockSample(context, FluidBehavior.WATER, false, options);
			if (customRuleIgnitesBlocks(sprayIgnited))
				NozzleSprayEffects.applyBlockSample(context, FluidBehavior.LAVA, true, options);
		});
		FanProcessingType processingType = NozzleSprayEffects.fanProcessingType(currentCustomRule, sprayIgnited);
		forEachEntityInSpray((entity, axialDist) -> {
			Vec3 direction = getWorldSprayDirection();
			CenterlineSample sample = new CenterlineSample(entity.position(), direction, axialDist);
			NozzleSprayEffects.applyCustomEntityEffect(level, entity, sample, getEffectiveRange(),
				currentCustomRule, sprayIgnited, processingType, true);
		});
	}

	// Area sweep

	private void doFullSweep() {
		if (useProjectileSpray()) {
			doSampledFullSweep();
			return;
		}
		long perfStart = SprayPerformanceDebug.start();
		int[] visited = {0};
		int[] effects = {0};
		NozzleSprayEffects.BlockEffectOptions options = waterLikeSprayBlockOptions();
		forEachBlockInSpray((pos, state) -> {
			visited[0]++;
			NozzleSprayHitContext context = sprayHitContext(pos, state, currentFluid, sprayIgnited,
				getWorldSprayOrigin(), Vec3.atCenterOf(pos), getWorldSprayDirection(),
				getWorldSprayOrigin().distanceTo(Vec3.atCenterOf(pos)));
			boolean applied;
			if (currentFluid == FluidBehavior.CUSTOM && currentCustomRule != null) {
				applied = customRuleExtinguishesBlocks(sprayIgnited)
					&& NozzleSprayEffects.applyBlockSample(context, FluidBehavior.WATER, false, options);
				if (customRuleIgnitesBlocks(sprayIgnited))
					applied |= NozzleSprayEffects.applyBlockSample(context, FluidBehavior.LAVA, true, options);
			} else {
				applied = NozzleSprayEffects.applyBlockSample(context, currentFluid, sprayIgnited, options);
			}
			if (applied)
				effects[0]++;
		});
		SprayPerformanceDebug.record(level, "full_block_sweep", worldPosition, perfStart,
			serverProjectiles.size(),
			() -> "visited=" + visited[0]
				+ ", effects=" + effects[0]
				+ ", fluid=" + currentFluid
				+ ", range=" + getEffectiveRange());
	}

	private void doSampledFullSweep() {
		long perfStart = SprayPerformanceDebug.start();
		Vec3 origin = getWorldSprayOrigin();
		Vec3 direction = getWorldSprayDirection();
		int rays = this instanceof FlatNozzleBlockEntity ? 5 : 4;
		long tick = level.getGameTime();
		long seed = tick * 31L + worldPosition.asLong();
		int[] visited = {0};
		int[] notified = {0};
		int[] effects = {0};
		NozzleSprayEffects.BlockEffectOptions options = waterLikeSprayBlockOptions();
		SprayEffectSampler.traceRays(level, origin, direction, getWorldProjectileSprayShape(), getEffectiveRange(),
			rays, tick, seed, 0.75,
			(pos, state, samplePos, rayDirection, distance) -> {
				visited[0]++;
				boolean applied = NozzleSprayEffects.applyBlockSample(
					sprayHitContext(pos, state, currentFluid, sprayIgnited, origin, samplePos, rayDirection, distance),
					currentFluid, sprayIgnited, options);
				notified[0]++;
				if (applied)
					effects[0]++;
			});
		SprayPerformanceDebug.record(level, "sampled_full_sweep", worldPosition, perfStart,
			serverProjectiles.size(),
			() -> "range=" + getEffectiveRange()
				+ ", rays=" + rays
				+ ", visited=" + visited[0]
				+ ", notified=" + notified[0]
				+ ", effects=" + effects[0]
				+ ", fluid=" + currentFluid);
	}

	private static final int ANGLE_PRECISION = 1000;

	private static long directionKey(int gridU, int gridV, int dist) {
		int u = (int) Math.round((double) gridU * ANGLE_PRECISION / dist);
		int v = (int) Math.round((double) gridV * ANGLE_PRECISION / dist);
		return ((long) u << 32) | (v & 0xFFFFFFFFL);
	}

	private NozzleSprayEffects.BlockEffectOptions waterLikeSprayBlockOptions() {
		return NozzleSprayEffects.BlockEffectOptions.basic(true, this::playExtinguishSoundIfReady)
			.withClearNearbyWildfireHeat();
	}

	private void playExtinguishSoundIfReady(Level soundLevel, BlockPos pos) {
		if (ticksSinceLastExtinguishSound < EXTINGUISH_SOUND_COOLDOWN)
			return;
		soundLevel.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.0F, 1.0F);
		ticksSinceLastExtinguishSound = 0;
	}

	private boolean isRayToPositionBlocked(Vec3 origin, BlockPos targetPos) {
		Vec3 targetCenter = Vec3.atCenterOf(targetPos);
		BlockHitResult hit = level.clip(new ClipContext(
			origin, targetCenter,
			ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE,
			CollisionContext.empty()));
		return !targetPos.equals(hit.getBlockPos());
	}

	private boolean hasBlockEffectLineOfSight(Vec3 source, BlockPos targetPos) {
		if (!level.isLoaded(BlockPos.containing(source)) || !level.isLoaded(targetPos))
			return false;
		BlockHitResult hit = level.clip(new ClipContext(
			source, Vec3.atCenterOf(targetPos),
			ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE,
			CollisionContext.empty()));
		return hit.getType() == HitResult.Type.MISS || targetPos.equals(hit.getBlockPos());
	}

	private boolean isOnImpactSide(BlockHitResult hit, BlockPos targetPos) {
		Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
		Vec3 toTarget = Vec3.atCenterOf(targetPos).subtract(hit.getLocation());
		return toTarget.dot(normal) >= -0.01;
	}

	/** Checks whether a full block obstructs the straight line from spray origin to entity. */
	private boolean isEntityBlockedByWall(Level entityLevel, Vec3 origin, Entity entity) {
		Vec3 target = entity.getEyePosition();
		double dist = origin.distanceTo(target);
		if (dist < 0.5) return false;
		BlockHitResult hit = entityLevel.clip(new ClipContext(
			origin, target, ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, CollisionContext.empty()));
		if (hit.getType() == HitResult.Type.MISS) return false;
		return hit.getLocation().distanceToSqr(origin) < (dist - 0.3) * (dist - 0.3);
	}

	protected Vec3 getWorldSprayOrigin() {
		Direction facing = getFacing();
		Vec3 origin = Vec3.atCenterOf(worldPosition).relative(facing, 0.6);
		return SableStructureCompat.transformPositionToWorld(this, origin);
	}

	protected Vec3 getWorldSprayDirection() {
		Direction facing = getFacing();
		Vec3 direction = Vec3.atLowerCornerOf(facing.getNormal());
		return SableStructureCompat.transformNormalToWorld(this, direction);
	}

	public IFluidHandler getFluidHandler(Direction side) {
		if (side == getFacing().getOpposite())
			return tank.getCapability();
		return null;
	}


	// Particle colors

	protected Vector3f pickStreamColor(RandomSource random) {
		return switch (currentFluid) {
			case LAVA -> {
				float r = random.nextFloat();
				yield r < 0.4f ? LAVA_RED : (r < 0.75f ? LAVA_ORANGE : LAVA_YELLOW);
			}
			case MILK -> WHITE;
			case POTION, DYE -> potionColor;
			case CUSTOM -> currentCustomRule == null ? potionColor : currentCustomRule.particles().pickVector(random);
			case DRAGON_BREATH -> pickDragonBreathColor(random);
			case FLAMMABLE -> {
				Vector3f[] colors = getFuelColorsByPath(sprayedFuelPath);
				yield colors[random.nextInt(colors.length)];
			}
			default -> {
				float r = random.nextFloat();
				yield r < 0.5f ? WHITE : (r < 0.8f ? LIGHT_BLUE : BLUE);
			}
		};
	}

	protected Vector3f pickMistColor(RandomSource random) {
		return switch (currentFluid) {
			case LAVA -> {
				float r = random.nextFloat();
				yield r < 0.5f ? LAVA_ORANGE : (r < 0.8f ? LAVA_RED : LAVA_YELLOW);
			}
			case MILK -> WHITE;
			case POTION, DYE -> potionColor;
			case CUSTOM -> currentCustomRule == null ? potionColor : currentCustomRule.particles().pickVector(random);
			case DRAGON_BREATH -> pickDragonBreathColor(random);
			case FLAMMABLE -> {
				Vector3f[] colors = getFuelColorsByPath(sprayedFuelPath);
				yield colors[random.nextInt(colors.length)];
			}
			default -> {
				float r = random.nextFloat();
				yield r < 0.6f ? LIGHT_BLUE : (r < 0.9f ? BLUE : WHITE);
			}
		};
	}

	private static Vector3f pickDragonBreathColor(RandomSource random) {
		float r = random.nextFloat();
		if (r < 0.38f)
			return DRAGON_PURPLE;
		if (r < 0.68f)
			return DRAGON_PINK;
		if (r < 0.90f)
			return DRAGON_PALE;
		return DRAGON_WHITE;
	}

	protected boolean hasSprayStream() {
		return sprayStartedAt >= 0;
	}

	public boolean isSpraying() {
		IFluidHandler handler = tank.getPrimaryHandler();
		FluidStack fluid = handler.getFluidInTank(0);
		return !fluid.isEmpty()
			&& fluid.getAmount() >= getFluidConsumptionPerTick()
			&& currentFluid != FluidBehavior.UNSUPPORTED;
	}

	public int getMountedFluidCapacity() {
		return tank.getPrimaryHandler().getTankCapacity(0);
	}

	public FluidStack getMountedFluidStack() {
		return SafeFluidStacks.copy(tank.getPrimaryHandler().getFluidInTank(0));
	}

	public void setMountedFluidStack(FluidStack stack) {
		stack = SafeFluidStacks.normalize(stack);
		IFluidHandler handler = tank.getPrimaryHandler();
		handler.drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);
		if (!stack.isEmpty())
			handler.fill(SafeFluidStacks.copy(stack), IFluidHandler.FluidAction.EXECUTE);
	}

	public boolean hasStructureThrust() {
		return Config.nozzleThrustEnabled && cachedThrustMagnitude >= 1e-6;
	}

	public Vector3d getStructureThrustDirection() {
		return cachedThrustDir;
	}

	public double getStructureThrustMagnitude() {
		return cachedThrustMagnitude;
	}
}
