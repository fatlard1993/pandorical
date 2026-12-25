package justfatlard.pandorical.npc;

import com.mojang.serialization.Codec;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.mixin.MannequinAccess;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.program.Program;
import justfatlard.pandorical.program.Runner;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A non-player character: the game's mannequin, made to walk, turn, talk and answer a click, and
 * worn in any skin and, on Pandorical clients, any model.
 *
 * <p>It runs the mannequin's code and adds no synced data, so Pandorical clients run a mannequin in
 * its place and vanilla clients are sent a plain one; both draw it from its profile, which is how
 * its skin reaches them. It is not a mob: it never despawns, picks no fights, and moves only when
 * told to, by the {@link Task}s queued on it.
 *
 * <p>It shrugs off every hurt but the ones nothing shrugs off ({@code /kill}, the void), and cannot
 * be shoved: an NPC stays where its script puts it. Its queue of tasks lives in memory and is
 * empty again after a restart; its look, its name, its owner and its program are saved.
 *
 * <p>A click goes to {@link Npcs#INTERACT}'s listeners, then to its program. Anything else a click
 * should do, such as the lines and commands an op gives one with npcd, is a listener's.
 */
public class Npc extends Mannequin {
	/** A player walking, in the movement speed attribute's terms. */
	public static final double WALK_SPEED = 0.1;
	public static final double RUN_SPEED = 0.13;

	private static final double SAY_RADIUS = 32.0;
	private static final double LOOK_RADIUS = 8.0;
	private static final int CLICK_COOLDOWN = 10;
	private static final int STUCK_CHECK = 20;
	private static final int STUCK_LIMIT = 3;
	private static final int REPATH_LIMIT = 3;

	private String handle = "";
	private @Nullable UUID owner;
	private Skin skin = Skin.DEFAULT;
	private @Nullable Identifier model;
	private @Nullable Identifier modelTexture;
	private float modelScale = 1F;
	private @Nullable EntityType<?> disguise;
	private boolean lookAtPlayers = true;
	/**
	 * What an NPC saved by npcd before its NPCs were Pandorical's kept that is npcd's to read now:
	 * its clicks and errands, raw, held and saved back until npcd takes them.
	 */
	private final Map<String, List<CompoundTag>> legacy = new HashMap<>();

	private boolean loaded;
	private final Deque<Task> queue = new ArrayDeque<>();
	private @Nullable Task current;
	private final Map<UUID, Long> lastClick = new HashMap<>();

	private @Nullable String programText;
	private @Nullable Program program;
	private @Nullable Runner runner;
	private @Nullable BlockPos programHome;
	private @Nullable String programFailure;
	private boolean programPaused;

	private @Nullable List<BlockPos> route;
	private int routeIndex;
	private @Nullable BlockPos walkGoal;
	private double walkSpeed = WALK_SPEED;
	private Task.Status walkResult = Task.Status.DONE;
	private Vec3 lastCheckedAt = Vec3.ZERO;
	private int stuckChecks;
	private int repaths;

	public Npc(EntityType<Mannequin> type, Level level) {
		super(type, level);
		((MannequinAccess) this).pandorical$setHideDescription(true);
	}

	// ---- Who it is ----

	/** The name scripts and commands know it by: lower case, unique on the server. */
	public String getHandle() {
		return handle;
	}

	void setHandle(String handle) {
		this.handle = handle;
	}

	/** The player who made it, or null for one made by a mod, the console or a function. */
	public @Nullable UUID getOwner() {
		return owner;
	}

	void setOwner(@Nullable UUID owner) {
		this.owner = owner;
	}

	/** The name shown over its head, which need not be its handle. */
	public void setShownName(Component name) {
		setCustomName(name);
		setCustomNameVisible(true);
	}

	// ---- How it looks ----

	public Skin getSkin() {
		return skin;
	}

	public void setSkin(Skin skin) {
		this.skin = skin;
		applyLook();
	}

	/**
	 * Draw it, on Pandorical clients, with a model any mod ships: see Pandorical's
	 * {@code EntityModelApi}. A model with the player's part names keeps the walk and the arm swing;
	 * one without is drawn standing still. Vanilla clients keep seeing the skin.
	 *
	 * @param texture a texture id, or null for the model's own; {@link Skin.Image#texture()} wears
	 *                the NPC's own skin image
	 * @param scale   multiplies the drawn size, not the hitbox
	 */
	public void setModel(Identifier model, @Nullable Identifier texture, float scale) {
		if (!(scale > 0F)) throw new IllegalArgumentException("scale must be above nought: " + scale);
		this.model = model;
		this.modelTexture = texture;
		this.modelScale = scale;
		applyLook();
	}

	public void clearModel() {
		this.model = null;
		this.modelTexture = null;
		this.modelScale = 1F;
		applyLook();
	}

	public @Nullable Identifier getModel() {
		return model;
	}

	/**
	 * Draw it, on Pandorical clients, as another kind of mob: a pillager, a villager, a skeleton, the
	 * game's own body walking and swinging as the NPC does, holding what it holds, at the mob's own
	 * size. Over a model, the disguise is drawn. Vanilla clients keep seeing the skin.
	 *
	 * @throws IllegalArgumentException for a kind that is not a mob (a boat, an arrow, a player)
	 */
	public void setDisguise(EntityType<?> as) {
		if (!disguisable(level(), as)) throw new IllegalArgumentException(EntityType.getKey(as) + " is not a mob an NPC can be drawn as");
		this.disguise = as;
		applyLook();
	}

	public void clearDisguise() {
		this.disguise = null;
		applyLook();
	}

	public @Nullable EntityType<?> getDisguise() {
		return disguise;
	}

	/** A living kind the game can make on its own: a player or a mannequin cannot stand in for another. */
	public static boolean disguisable(net.minecraft.world.level.Level level, EntityType<?> as) {
		if (as == net.minecraft.world.entity.EntityTypes.PLAYER || as == net.minecraft.world.entity.EntityTypes.MANNEQUIN) return false;
		Entity made = as.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
		if (made == null) return false;
		boolean living = made instanceof net.minecraft.world.entity.LivingEntity;
		made.discard();
		return living;
	}

	/** Pushes the look to clients. Pandorical forgets per-entity models on unload, so this runs on every load. */
	void applyLook() {
		if (!loaded || !(level() instanceof ServerLevel level)) return;
		// The image first: a client looks a profile's skin up once, when the profile arrives.
		if (skin instanceof Skin.Image image) NpcSkins.send(level.getServer(), image);
		entityData.set(DATA_PROFILE, skin.profile());
		if (model != null) PandoricalApi.entityModels().set(this, model, modelTexture, modelScale);
		else PandoricalApi.entityModels().clear(this);
		if (disguise != null) PandoricalApi.disguises().set(this, disguise);
		else PandoricalApi.disguises().clear(this);
	}

	void setLoaded(boolean loaded) {
		this.loaded = loaded;
		if (loaded) applyLook();
	}

	/** Whether, with nothing to do, it turns to watch the nearest player. On by default. */
	public void setLookAtPlayers(boolean lookAtPlayers) {
		this.lookAtPlayers = lookAtPlayers;
	}

	public boolean looksAtPlayers() {
		return lookAtPlayers;
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 at) {
		if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer clicker)) return InteractionResult.PASS;
		long now = level().getGameTime();
		Long last = lastClick.get(clicker.getUUID());
		if (last != null && now - last < CLICK_COOLDOWN) return InteractionResult.CONSUME;
		lastClick.put(clicker.getUUID(), now);

		InteractionResult answered = Npcs.INTERACT.invoker().interact(this, clicker);
		if (answered != InteractionResult.PASS) return answered;
		return answerWithProgram(clicker) ? InteractionResult.SUCCESS : InteractionResult.PASS;
	}

	/**
	 * Its program's on click, when it has one for what the player holds. Asked after every
	 * {@link Npcs#INTERACT} listener has passed; a listener with answers that should come after the
	 * program's asks this itself first.
	 */
	public boolean answerWithProgram(ServerPlayer clicker) {
		return program != null && runner != null && runner.clicked(program, clicker);
	}

	/** Says a line to one player, in its own name, the way {@link #say} says it to everyone near. */
	public void tell(ServerPlayer player, Component message) {
		player.sendSystemMessage(spoken(message));
	}

	/**
	 * What npcd saved on this NPC under a key before its NPCs were Pandorical's, handed over once:
	 * later calls, and saves after this one, have none.
	 */
	public List<CompoundTag> takeLegacy(String key) {
		List<CompoundTag> taken = legacy.remove(key);
		return taken == null ? List.of() : taken;
	}

	// ---- What it does ----

	/** Drop everything queued and do this now. */
	public CompletableFuture<Boolean> now(Task task) {
		stop();
		return then(task);
	}

	/** Do this after everything already queued. */
	public CompletableFuture<Boolean> then(Task task) {
		queue.add(task);
		return task.done();
	}

	/** Drop the current task and everything queued, and stand still. */
	public void stop() {
		if (current != null) {
			current.stop(this);
			current.drop();
			current = null;
		}
		for (Task task : queue) task.drop();
		queue.clear();
		halt();
	}

	/** Whether it has nothing to do. */
	public boolean isIdle() {
		return current == null && queue.isEmpty();
	}

	public void say(Component message) {
		if (!(level() instanceof ServerLevel level)) return;
		Component line = spoken(message);
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(this) <= SAY_RADIUS * SAY_RADIUS) player.sendSystemMessage(line);
		}
	}

	private Component spoken(Component message) {
		return Component.translatable("chat.type.text", getDisplayName(), message);
	}

	/** Turns body and head to a point. */
	public void face(Vec3 at) {
		Vec3 eyes = getEyePosition();
		double dx = at.x - eyes.x, dy = at.y - eyes.y, dz = at.z - eyes.z;
		float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90F;
		float pitch = (float) -(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG);
		setYRot(yaw);
		setYHeadRot(yaw);
		setXRot(Math.clamp(pitch, -90F, 90F));
	}

	/** Runs a command from where the NPC stands, as {@code executor}, with {@code permissions}. */
	public void runCommand(String command, PermissionSet permissions, Entity executor) {
		if (!(level() instanceof ServerLevel level)) return;
		CommandSourceStack source = level.getServer().createCommandSourceStack()
			.withEntity(executor)
			.withLevel(level)
			.withPosition(position())
			.withRotation(getRotationVector())
			.withPermission(permissions)
			.withSuppressedOutput();
		level.getServer().getCommands().performPrefixedCommand(source, command);
	}

	// ---- Programs ----

	/**
	 * Run a program, the same language copper golems run, round and round, or none. Tasks still come
	 * first: while any are queued the program waits, and picks up where it was when they are done.
	 * Where it was given the program is its home, where it goes back to after a failed run.
	 */
	public void runProgram(@Nullable Program program) {
		if (runner != null) runner.quit();
		halt();
		this.program = program;
		this.programText = program == null ? null : program.print();
		this.programHome = program == null ? null : blockPosition();
		this.programFailure = null;
		this.runner = program == null ? null : new Runner(new NpcWorker(this));
	}

	/** Parses and runs a program; the problems, and nothing run, if it does not parse. */
	public Program.Parsed runProgram(String text) {
		Program.Parsed parsed = Program.parse(text);
		if (parsed.ok()) runProgram(parsed.program());
		return parsed;
	}

	public @Nullable Program getProgram() {
		return program;
	}

	/** Why its last run failed, which step and what was wrong, or null if none has since it was given the program. */
	public @Nullable String getProgramFailure() {
		return programFailure;
	}

	BlockPos programHome() {
		return programHome != null ? programHome : blockPosition();
	}

	void programFailed(String why) {
		programFailure = why;
	}

	private void runProgramTick() {
		if (program == null || runner == null || !(level() instanceof ServerLevel level)) return;
		if (!isIdle()) {
			// A task took over: let go of any lid or half-broken block, and pick the program up after.
			if (!programPaused) runner.stop();
			programPaused = true;
			return;
		}
		programPaused = false;
		runner.tick(level, program);
	}

	// ---- Walking ----

	/** Sets off for a block. Walking tasks call this; {@link #walking()} says how it is going. */
	void walkTo(BlockPos goal, double speed) {
		this.walkGoal = goal;
		this.walkSpeed = speed;
		this.repaths = 0;
		plan();
	}

	/** Stops walking where it stands. */
	void halt() {
		route = null;
		walkGoal = null;
		zza = 0F;
		setJumping(false);
		setSpeed(0F);
	}

	Task.Status walking() {
		return route != null ? Task.Status.RUNNING : walkResult;
	}

	private void plan() {
		if (walkGoal == null) return;
		List<BlockPos> found = Pathing.find(level(), blockPosition(), walkGoal);
		stuckChecks = 0;
		lastCheckedAt = position();
		if (found == null) {
			arrive(Task.Status.FAILED);
			return;
		}
		route = found;
		routeIndex = Math.min(1, found.size() - 1);
		walkResult = Task.Status.RUNNING;
	}

	private void arrive(Task.Status result) {
		halt();
		walkResult = result;
	}

	/** How far Speed, Slowness and the like have moved the attribute from its base, which the walk itself does not go by. */
	private double quickened() {
		return getAttributeValue(Attributes.MOVEMENT_SPEED) / getAttributeBaseValue(Attributes.MOVEMENT_SPEED);
	}

	private void steer() {
		if (route == null) return;
		BlockPos node = route.get(routeIndex);
		boolean last = routeIndex == route.size() - 1;
		double dx = node.getX() + 0.5 - getX();
		double dz = node.getZ() + 0.5 - getZ();
		double flat = Math.sqrt(dx * dx + dz * dz);
		if (flat < (last ? 0.3 : 0.5) && Math.abs(node.getY() - getY()) < 1.0) {
			if (last) {
				arrive(Task.Status.DONE);
				return;
			}
			routeIndex++;
			steer();
			return;
		}

		float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90F;
		setYRot(Mth.approachDegrees(getYRot(), yaw, 40F));
		setYHeadRot(getYRot());
		setXRot(0F);
		setSpeed((float) (walkSpeed * quickened()));
		zza = 1F;
		setJumping(node.getY() > getY() + 0.5 && flat < 1.5);

		if (tickCount % STUCK_CHECK == 0) {
			if (position().distanceToSqr(lastCheckedAt) < 0.15 * 0.15) {
				if (++stuckChecks >= STUCK_LIMIT) {
					if (++repaths > REPATH_LIMIT) arrive(Task.Status.FAILED);
					else plan();
				}
			} else {
				stuckChecks = 0;
			}
			lastCheckedAt = position();
		}
	}

	// ---- Ticking ----

	@Override
	protected void serverAiStep() {
		super.serverAiStep();
		runTasks();
		runProgramTick();
		steer();
		if (lookAtPlayers && isIdle() && program == null && route == null && tickCount % 5 == 0) watchNearest();
	}

	private void runTasks() {
		if (current == null) {
			current = queue.poll();
			if (current == null) return;
			current.start(this);
		}
		Task running = current;
		if (running == null) return;
		Task.Status status;
		try {
			status = running.tick(this);
		} catch (RuntimeException e) {
			Pandorical.LOGGER.error("[{}] A task on NPC {} threw", Pandorical.MOD_ID, handle, e);
			status = Task.Status.FAILED;
		}
		boolean droppedItself = current != running;
		if (status == Task.Status.RUNNING || droppedItself) return;
		current = null;
		running.finish(status == Task.Status.DONE);
	}

	private void watchNearest() {
		Player nearest = level().getNearestPlayer(this, LOOK_RADIUS);
		if (nearest != null && !nearest.isSpectator()) face(nearest.getEyePosition());
	}

	@Override
	protected boolean isImmobile() {
		return isDeadOrDying();
	}

	@Override
	public boolean isEffectiveAi() {
		return !level().isClientSide();
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public void push(double x, double y, double z) {}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && super.hurtServer(level, source, amount);
	}

	// ---- Saving ----

	/** Saved under this child; NPCs npcd saved before them are read from {@link #LEGACY_CHILD}. */
	private static final String CHILD = "pandorical_npc";
	private static final String LEGACY_CHILD = "npcd";
	private static final Codec<List<CompoundTag>> RAW = CompoundTag.CODEC.listOf();

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		ValueOutput npc = output.child(CHILD);
		npc.putString("handle", handle);
		npc.storeNullable("owner", UUIDUtil.CODEC, owner);
		npc.putString("skin", skin.kind());
		npc.putString("skin_value", skin.value());
		npc.putBoolean("skin_slim", skin instanceof Skin.Image image && image.slim());
		npc.storeNullable("model", Identifier.CODEC, model);
		npc.storeNullable("model_texture", Identifier.CODEC, modelTexture);
		npc.putFloat("model_scale", modelScale);
		npc.storeNullable("disguise", Identifier.CODEC, disguise == null ? null : EntityType.getKey(disguise));
		npc.putBoolean("look_at_players", lookAtPlayers);
		npc.storeNullable("program", Codec.STRING, programText);
		npc.storeNullable("program_home", BlockPos.CODEC, programHome);
		if (!legacy.isEmpty()) {
			ValueOutput kept = npc.child("legacy");
			legacy.forEach((key, tags) -> kept.store(key, RAW, tags));
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		// The mannequin reads its own flag back, which would put the line under the name back.
		((MannequinAccess) this).pandorical$setHideDescription(true);
		boolean fromNpcd = input.child(CHILD).isEmpty();
		ValueInput npc = fromNpcd ? input.childOrEmpty(LEGACY_CHILD) : input.childOrEmpty(CHILD);
		handle = npc.getStringOr("handle", "");
		owner = npc.read("owner", UUIDUtil.CODEC).orElse(null);
		skin = Skin.of(npc.getStringOr("skin", "default"), npc.getStringOr("skin_value", ""),
			npc.getBooleanOr("skin_slim", false));
		model = npc.read("model", Identifier.CODEC).orElse(null);
		modelTexture = npc.read("model_texture", Identifier.CODEC).orElse(null);
		modelScale = npc.getFloatOr("model_scale", 1F);
		if (!(modelScale > 0F)) modelScale = 1F;
		disguise = npc.read("disguise", Identifier.CODEC).flatMap(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE::getOptional).orElse(null);
		lookAtPlayers = npc.getBooleanOr("look_at_players", true);
		legacy.clear();
		ValueInput kept = fromNpcd ? npc : npc.childOrEmpty("legacy");
		for (String key : LEGACY_KEYS) {
			kept.read(key, RAW).filter(tags -> !tags.isEmpty()).ifPresent(tags -> legacy.put(key, List.copyOf(tags)));
		}
		BlockPos home = npc.read("program_home", BlockPos.CODEC).orElse(null);
		npc.read("program", Codec.STRING).ifPresent(text -> {
			Program.Parsed parsed = Program.parse(text);
			if (parsed.ok()) runProgram(parsed.program());
			else Pandorical.LOGGER.warn("[{}] NPC {} kept a program that no longer reads: {}", Pandorical.MOD_ID, handle, parsed.problems());
		});
		if (home != null && program != null) programHome = home;
		applyLook();
	}

	/** What npcd kept on its NPCs that is its own: what a click does, and the errands they offer. */
	private static final List<String> LEGACY_KEYS = List.of("clicks", "errands");
}
