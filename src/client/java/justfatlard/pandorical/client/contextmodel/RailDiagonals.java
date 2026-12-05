package justfatlard.pandorical.client.contextmodel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.math.OctahedralGroup;
import com.mojang.math.Quadrant;
import justfatlard.pandorical.Pandorical;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jspecify.annotations.Nullable;

import java.io.Reader;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Draws a run of alternating curves as a straight diagonal, on the floor, a wall or a ceiling. A
 * curve joined on either side by its own bend turned half round draws the chord between its
 * connected faces; a lone curve between straights keeps its bend, and so do two curves making a
 * U-turn. Where a run meets a straight, a slope or the bend off the face, they share one bend:
 * that block draws its half, and the run's last chord draws the rest.
 *
 * <p>Models, beside a rail's own, with {@code _on} before {@code _diagonal} when powered:
 * {@code <rail>_diagonal_<se|sw|nw|ne>} is the chord; a trailing {@code _<n|e|s|w>} is the last
 * chord eased toward a straight beyond that face; {@code <rail>_diagonal_end_<ne|nw>} is the
 * straight's half, modelled for a diagonal arriving through its south face and turned for the
 * others; {@code <rail>_diagonal_<rise|fall>_<ne|nw>} is a slope's half, for a diagonal arriving
 * at its foot or its top, modelled and turned the same way; {@code <rail>_diagonal_<piece>_<0|1>_<ne|nw>}
 * is a bend's half, in the bend's own model frame, for a diagonal arriving at its first or
 * second end. All are drawn on the floor and turned onto the face the track lies on. A rail
 * without them keeps its bends.
 *
 * <p>A block whose {@code shape} property holds rail shapes is a floor rail, and its models sit
 * under its own name. Any other block is track if {@code pandorical/rails/<block>.json} in its
 * namespace says how each of its states lies: {@code diagonals}, the model name its diagonal
 * models sit under; {@code keys}, the properties that pick a state; and {@code states}, from
 * {@code key=value,...} to either {@code up}, {@code exits} and, on a slope, {@code rising} (the
 * exit going up the incline), all world directions, or {@code bend} ({@code x} and {@code y}
 * turns, as a blockstate gives them), {@code piece} (the name its pieces go by, {@code bend} if
 * not given) and {@code ends}, each an {@code exit} and the {@code up} there.
 */
@Environment(EnvType.CLIENT)
public final class RailDiagonals implements ContextModels.Provider {

	/** How one block of track lies. */
	private sealed interface Track permits Lie, Bend {}

	/** Track lying on one face: the way that face looks, the two ways it leaves, and on a slope the one going up. */
	private record Lie(Direction up, Direction a, Direction b, @Nullable Direction rising) implements Track {
		boolean curve() {
			return rising == null && a.getAxis() != b.getAxis();
		}

		boolean straight() {
			return rising == null && a == b.getOpposite();
		}

		boolean has(Direction d) {
			return a == d || b == d;
		}

		Direction other(Direction d) {
			return a == d ? b : a;
		}
	}

	private record BendEnd(Direction exit, Direction up) {}

	/** Track bending off one face onto another, drawn turned by {@code turn}, its pieces named {@code piece}. */
	private record Bend(OctahedralGroup turn, String piece, List<BendEnd> ends) implements Track {}

	private record State(Identifier models, boolean powered, Track track) {}

	private record PieceKey(Identifier models, boolean powered, String piece, OctahedralGroup turn) {}

	private record Baked(Identifier model, OctahedralGroup turn) {}

	private static final Map<BlockState, State> STATES = new HashMap<>();
	private static final Map<PieceKey, ExtraModelKey<BlockStateModel>> PIECES = new HashMap<>();
	private static final Set<Block> COVERED = new HashSet<>();
	/** Rails with a slope's half, and with a bend's half, to draw. */
	private static final Set<Identifier> SLOPED = new HashSet<>();
	private static final Set<Identifier> BENT = new HashSet<>();

	/** The quarter turn that carries the south-face models to each face, on the floor. */
	private static final Map<Direction, Quadrant> TURNS = Map.of(
		Direction.SOUTH, Quadrant.R0, Direction.WEST, Quadrant.R90, Direction.NORTH, Quadrant.R180, Direction.EAST, Quadrant.R270);
	private static final String[] CURVES = {"se", "sw", "nw", "ne"};
	private static final String[] HANDS = {"ne", "nw"};

	/**
	 * Whether a group turns a model's faces as {@link OctahedralGroup#rotate} says, or the other
	 * way: a model turned a quarter about y carries its north face to the east.
	 */
	private static final boolean FORWARD =
		Quadrant.fromXYAngles(Quadrant.R0, Quadrant.R90).rotate(Direction.NORTH) == Direction.EAST;

	@Override
	public void scan(ResourceManager resources, ContextModels.Registrar add) {
		STATES.clear();
		PIECES.clear();
		COVERED.clear();
		SLOPED.clear();
		BENT.clear();
		Map<Baked, ExtraModelKey<BlockStateModel>> baked = new HashMap<>();
		Map<Identifier, Set<OctahedralGroup>> frames = new HashMap<>();
		Map<Identifier, Set<Bend>> bends = new HashMap<>();
		Map<Identifier, Set<Boolean>> powers = new HashMap<>();
		Map<Identifier, List<Block>> blocksByModels = new HashMap<>();

		for (Block block : BuiltInRegistries.BLOCK) {
			Identifier id = BuiltInRegistries.BLOCK.getKey(block);
			Identifier models;
			Map<BlockState, Track> tracks = new HashMap<>();
			Property<?> shape = block.getStateDefinition().getProperty("shape");
			if (shape != null && shape.getPossibleValues().stream().allMatch(v -> floorLie(valueName(shape, v)) != null)) {
				models = Identifier.fromNamespaceAndPath(id.getNamespace(), "block/" + id.getPath());
				for (BlockState state : block.getStateDefinition().getPossibleStates()) {
					tracks.put(state, floorLie(valueName(shape, state.getValue(shape))));
				}
			} else {
				Optional<Resource> described = resources.getResource(
					Identifier.fromNamespaceAndPath(id.getNamespace(), "pandorical/rails/" + id.getPath() + ".json"));
				if (described.isEmpty()) continue;
				try (Reader reader = described.get().openAsReader()) {
					JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
					models = Identifier.parse(json.get("diagonals").getAsString());
					List<String> keys = new ArrayList<>();
					json.getAsJsonArray("keys").forEach(key -> keys.add(key.getAsString()));
					JsonObject states = json.getAsJsonObject("states");
					for (BlockState state : block.getStateDefinition().getPossibleStates()) {
						JsonElement lies = states.get(stateKey(state, keys));
						if (lies != null) tracks.put(state, describedTrack(lies.getAsJsonObject()));
					}
				} catch (Exception e) {
					Pandorical.LOGGER.warn("Rail diagonals: could not read how {} lies", id, e);
					continue;
				}
			}
			Property<?> power = block.getStateDefinition().getProperty("powered");
			for (var entry : tracks.entrySet()) {
				boolean powered = power != null && "true".equals(valueName(power, entry.getKey().getValue(power)));
				STATES.put(entry.getKey(), new State(models, powered, entry.getValue()));
				powers.computeIfAbsent(models, m -> new HashSet<>()).add(powered);
				if (entry.getValue() instanceof Lie lie) {
					frames.computeIfAbsent(models, m -> new HashSet<>()).add(frame(lie.up()));
				} else if (entry.getValue() instanceof Bend bend) {
					bends.computeIfAbsent(models, m -> new HashSet<>()).add(bend);
				}
			}
			if (!tracks.isEmpty()) blocksByModels.computeIfAbsent(models, m -> new ArrayList<>()).add(block);
		}

		for (var entry : powers.entrySet()) {
			Identifier models = entry.getKey();
			for (boolean powered : entry.getValue()) {
				for (OctahedralGroup frame : frames.getOrDefault(models, Set.of())) {
					for (String curve : CURVES) {
						register(resources, add, baked, models, powered, curve, frame);
						for (Direction open : connected(curve)) {
							register(resources, add, baked, models, powered, curve + "_" + open.getSerializedName().charAt(0), frame);
						}
					}
					for (String hand : HANDS) {
						for (Quadrant turn : TURNS.values()) {
							OctahedralGroup turned = compose(frame, Quadrant.fromXYAngles(Quadrant.R0, turn));
							register(resources, add, baked, models, powered, "end_" + hand, turned);
							if (register(resources, add, baked, models, powered, "rise_" + hand, turned)
								| register(resources, add, baked, models, powered, "fall_" + hand, turned)) {
								SLOPED.add(models);
							}
						}
					}
				}
				for (Bend bend : bends.getOrDefault(models, Set.of())) {
					for (int end = 0; end < bend.ends().size(); end++) {
						for (String hand : HANDS) {
							if (register(resources, add, baked, models, powered, bend.piece() + "_" + end + "_" + hand, bend.turn())) {
								BENT.add(models);
							}
						}
					}
				}
			}
		}
		for (PieceKey key : PIECES.keySet()) {
			COVERED.addAll(blocksByModels.getOrDefault(key.models(), List.of()));
		}
	}

	/** Register one piece turned one way, if the rail has it; whether it does. */
	private static boolean register(ResourceManager resources, ContextModels.Registrar add, Map<Baked, ExtraModelKey<BlockStateModel>> baked,
			Identifier models, boolean powered, String piece, OctahedralGroup turn) {
		Identifier model = models.withPath(models.getPath() + (powered ? "_on" : "") + "_diagonal_" + piece);
		Identifier file = model.withPath("models/" + model.getPath() + ".json");
		if (resources.getResource(file).isEmpty()) return false;
		ExtraModelKey<BlockStateModel> key = baked.computeIfAbsent(new Baked(model, turn),
			b -> add.add(model, BlockModelRotation.get(turn)));
		PIECES.put(new PieceKey(models, powered, piece, turn), key);
		return true;
	}

	@Override
	public boolean covers(Block block) {
		return COVERED.contains(block);
	}

	@Override
	public BlockStateModel pick(BlockState state, BlockAndTintGetter level, BlockPos pos, ContextModels.Lookup models) {
		State here = STATES.get(state);
		if (here == null) return null;
		if (here.track() instanceof Bend bend) {
			for (int end = 0; end < bend.ends().size(); end++) {
				BendEnd at = bend.ends().get(end);
				String hand = handOf(level, pos.relative(at.exit()), at.exit(), at.up());
				if (hand == null) continue;
				BlockStateModel model = piece(models, here, bend.piece() + "_" + end + "_" + hand, bend.turn());
				if (model != null) return model;
			}
			return null;
		}
		Lie lie = (Lie) here.track();
		OctahedralGroup frame = frame(lie.up());

		if (lie.curve()) {
			boolean first = stepsOn(level, pos, lie, lie.a());
			boolean second = stepsOn(level, pos, lie, lie.b());
			if (!first && !second) return null;
			String curve = curveName(floorOf(frame, lie.a()), floorOf(frame, lie.b()));
			if (first != second) {
				Direction open = first ? lie.b() : lie.a();
				if (sharesBend(level, pos, lie.up(), open)) {
					BlockStateModel end = piece(models, here, curve + "_" + floorOf(frame, open).getSerializedName().charAt(0), frame);
					if (end != null) return end;
				}
			}
			return piece(models, here, curve, frame);
		}

		if (lie.rising() != null) {
			// A diagonal arriving at the foot comes from the block beside it, one arriving at the
			// top from the block beside the one above it
			for (boolean rise : new boolean[] {true, false}) {
				Direction through = rise ? lie.rising().getOpposite() : lie.rising();
				BlockPos beyond = (rise ? pos : pos.relative(lie.up())).relative(through);
				String hand = handOf(level, beyond, through, lie.up());
				if (hand == null) continue;
				BlockStateModel model = piece(models, here, (rise ? "rise_" : "fall_") + hand, turned(frame, through));
				if (model != null) return model;
			}
			return null;
		}

		if (!lie.straight()) return null;
		for (Direction through : new Direction[] {lie.a(), lie.b()}) {
			String hand = handOf(level, pos.relative(through), through, lie.up());
			if (hand == null) continue;
			BlockStateModel model = piece(models, here, "end_" + hand, turned(frame, through));
			if (model != null) return model;
		}
		return null;
	}

	private static @Nullable BlockStateModel piece(ContextModels.Lookup models, State state, String piece, OctahedralGroup turn) {
		ExtraModelKey<BlockStateModel> key = PIECES.get(new PieceKey(state.models(), state.powered(), piece, turn));
		return key == null ? null : models.get(key);
	}

	/** The frame turned so the south-face models face {@code through}. */
	private static OctahedralGroup turned(OctahedralGroup frame, Direction through) {
		return compose(frame, Quadrant.fromXYAngles(Quadrant.R0, TURNS.get(floorOf(frame, through))));
	}

	private static @Nullable Lie lieAt(BlockAndTintGetter level, BlockPos pos) {
		State state = STATES.get(level.getBlockState(pos));
		return state != null && state.track() instanceof Lie lie ? lie : null;
	}

	/**
	 * Whether the rail beyond {@code side} is the next step of a diagonal: a curve on the same
	 * face turned half round, which joins this one and carries on the way it was going. A curve
	 * that joins and bends back the way this one came is a U-turn, and both keep their bends.
	 */
	private static boolean stepsOn(BlockAndTintGetter level, BlockPos pos, Lie curve, Direction side) {
		Lie next = lieAt(level, pos.relative(side));
		return next != null && next.up() == curve.up() && next.curve()
			&& next.has(curve.a().getOpposite()) && next.has(curve.b().getOpposite());
	}

	private static boolean stepped(BlockAndTintGetter level, BlockPos pos, Lie curve) {
		return stepsOn(level, pos, curve, curve.a()) || stepsOn(level, pos, curve, curve.b());
	}

	/**
	 * Which hand the diagonal at {@code beyond} arrives through {@code through} with, on the face
	 * looking {@code up}, or null if no diagonal does: the curve there must join through that face
	 * and be a step of a run. The curve's other side gives the hand: clockwise of the entry face,
	 * seen from above the face, is "ne" on the south-face models.
	 */
	private static @Nullable String handOf(BlockAndTintGetter level, BlockPos beyond, Direction through, Direction up) {
		Lie curve = lieAt(level, beyond);
		if (curve == null || curve.up() != up || !curve.curve() || !curve.has(through.getOpposite())) return null;
		if (!stepped(level, beyond, curve)) return null;
		return curve.other(through.getOpposite()) == clockwise(through, up) ? "ne" : "nw";
	}

	/**
	 * Whether the track beyond {@code open} runs on straight from it, so the two share a bend: a
	 * straight along it on the same face, a slope climbing away from it, a slope coming up to it
	 * from below, or the bend off the face. A slope or a bend counts only if it has its half of
	 * the bend to draw.
	 */
	private static boolean sharesBend(BlockAndTintGetter level, BlockPos pos, Direction up, Direction open) {
		BlockPos beside = pos.relative(open);
		State there = STATES.get(level.getBlockState(beside));
		if (there != null && there.track() instanceof Lie lie && lie.up() == up) {
			if (lie.straight() && lie.has(open)) return true;
			if (lie.rising() == open && SLOPED.contains(there.models())) return true;
		}
		if (there != null && there.track() instanceof Bend bend && BENT.contains(there.models())) {
			for (BendEnd end : bend.ends()) {
				if (end.exit() == open.getOpposite() && end.up() == up) return true;
			}
		}
		State below = STATES.get(level.getBlockState(beside.relative(up.getOpposite())));
		return below != null && below.track() instanceof Lie lie && lie.up() == up
			&& lie.rising() == open.getOpposite() && SLOPED.contains(below.models());
	}

	/** {@code d} turned a quarter clockwise as seen looking down onto a face that looks {@code up}. */
	private static Direction clockwise(Direction d, Direction up) {
		Vec3i turned = d.getUnitVec3i().cross(up.getUnitVec3i());
		return Direction.getApproximateNearest(turned.getX(), turned.getY(), turned.getZ());
	}

	// ---- Frames: the turn that lays the floor's models on a face ----

	private static Direction apply(OctahedralGroup group, Direction d) {
		return FORWARD ? group.rotate(d) : group.inverse().rotate(d);
	}

	/** The turn that lays a floor model on the face that looks {@code up}; none for the floor. */
	private static OctahedralGroup frame(Direction up) {
		if (up == Direction.UP) return OctahedralGroup.IDENTITY;
		for (OctahedralGroup group : OctahedralGroup.values()) {
			if (group.transformation().determinant() > 0 && apply(group, Direction.UP) == up) return group;
		}
		throw new IllegalStateException("no turn lays the floor on " + up);
	}

	/** {@code second} applied to a model first, then {@code first}. */
	private static OctahedralGroup compose(OctahedralGroup first, OctahedralGroup second) {
		Direction north = apply(first, apply(second, Direction.NORTH));
		Direction up = apply(first, apply(second, Direction.UP));
		for (OctahedralGroup group : OctahedralGroup.values()) {
			if (group.transformation().determinant() > 0 && apply(group, Direction.NORTH) == north && apply(group, Direction.UP) == up) {
				return group;
			}
		}
		throw new IllegalStateException("no turn composes " + first + " after " + second);
	}

	/** The floor direction a frame lays on world direction {@code d}. */
	private static Direction floorOf(OctahedralGroup frame, Direction d) {
		for (Direction floor : Direction.values()) {
			if (apply(frame, floor) == d) return floor;
		}
		throw new IllegalStateException();
	}

	// ---- Reading how track lies ----

	private static final Map<String, Lie> FLOOR = Map.of(
		"north_south", new Lie(Direction.UP, Direction.SOUTH, Direction.NORTH, null),
		"east_west", new Lie(Direction.UP, Direction.WEST, Direction.EAST, null),
		"ascending_north", new Lie(Direction.UP, Direction.SOUTH, Direction.NORTH, Direction.NORTH),
		"ascending_south", new Lie(Direction.UP, Direction.SOUTH, Direction.NORTH, Direction.SOUTH),
		"ascending_east", new Lie(Direction.UP, Direction.WEST, Direction.EAST, Direction.EAST),
		"ascending_west", new Lie(Direction.UP, Direction.WEST, Direction.EAST, Direction.WEST),
		"south_east", new Lie(Direction.UP, Direction.SOUTH, Direction.EAST, null),
		"south_west", new Lie(Direction.UP, Direction.SOUTH, Direction.WEST, null),
		"north_west", new Lie(Direction.UP, Direction.NORTH, Direction.WEST, null),
		"north_east", new Lie(Direction.UP, Direction.NORTH, Direction.EAST, null));

	private static @Nullable Lie floorLie(String shape) {
		return FLOOR.get(shape);
	}

	private static Track describedTrack(JsonObject json) {
		if (json.has("bend")) {
			JsonObject turn = json.getAsJsonObject("bend");
			Quadrant x = Quadrant.parseJson(turn.has("x") ? turn.get("x").getAsInt() : 0);
			Quadrant y = Quadrant.parseJson(turn.has("y") ? turn.get("y").getAsInt() : 0);
			List<BendEnd> ends = new ArrayList<>();
			json.getAsJsonArray("ends").forEach(end -> ends.add(new BendEnd(
				direction(end.getAsJsonObject().get("exit")), direction(end.getAsJsonObject().get("up")))));
			String piece = json.has("piece") ? json.get("piece").getAsString() : "bend";
			return new Bend(Quadrant.fromXYAngles(x, y), piece, List.copyOf(ends));
		}
		var exits = json.getAsJsonArray("exits");
		return new Lie(direction(json.get("up")), direction(exits.get(0)), direction(exits.get(1)),
			json.has("rising") ? direction(json.get("rising")) : null);
	}

	private static Direction direction(JsonElement name) {
		Direction d = Direction.byName(name.getAsString());
		if (d == null) throw new IllegalArgumentException("not a direction: " + name);
		return d;
	}

	private static String stateKey(BlockState state, List<String> keys) {
		StringBuilder out = new StringBuilder();
		for (String key : keys) {
			Property<?> property = state.getBlock().getStateDefinition().getProperty(key);
			if (property == null) return "";
			if (!out.isEmpty()) out.append(',');
			out.append(key).append('=').append(valueName(property, state.getValue(property)));
		}
		return out.toString();
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static String valueName(Property property, Comparable value) {
		return property.getName(value);
	}

	private static String curveName(Direction a, Direction b) {
		Set<Direction> sides = EnumSet.of(a, b);
		if (sides.contains(Direction.SOUTH)) return sides.contains(Direction.EAST) ? "se" : "sw";
		return sides.contains(Direction.WEST) ? "nw" : "ne";
	}

	private static Direction[] connected(String curve) {
		return switch (curve) {
			case "se" -> new Direction[] {Direction.SOUTH, Direction.EAST};
			case "sw" -> new Direction[] {Direction.SOUTH, Direction.WEST};
			case "nw" -> new Direction[] {Direction.NORTH, Direction.WEST};
			default -> new Direction[] {Direction.NORTH, Direction.EAST};
		};
	}
}
