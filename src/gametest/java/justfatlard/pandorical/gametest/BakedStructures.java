package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import justfatlard.pandorical.client.structure.StructureManager;
import justfatlard.pandorical.client.structure.StructureManager.ClientStructure;
import justfatlard.pandorical.client.structure.StructureMesh;
import justfatlard.pandorical.client.structure.StructureMeshRenderer;
import justfatlard.pandorical.client.structure.StructureMeshes;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A structure on screen is drawn from one baked mesh, each check paired with the way it could go
 * wrong: placed and fogged where the pose stack would put each block (fog measured from the
 * structure's origin instead of the camera), the faces between its own blocks culled (a cube drawn
 * block by block has 156 faces, not 54), each layer in its own place, the mesh actually drawn and
 * not only made, left alone while nothing changes, baked again when a block changes and when the
 * world's light where it stands does, not baked again and again as it sails with its own lamp
 * lit the way big-boats lights a ship, and the GPU buffers of every mesh it leaves behind freed:
 * replaced, respawned and despawned.
 */
public final class BakedStructures implements FabricClientGameTest {
	private static final String ID = "pandorical-gametest:baked";
	/** Bakes allowed in {@link #SAIL_TICKS} of sailing with its lamp lit; baked again for every hop of the light, it is ten or more. */
	private static final int SAIL_BAKES = 2;
	private static final int SAIL_TICKS = 100;

	/** A 3x3x3 stone cube and, apart from it, red stained glass, plain glass and a copper grate. */
	private static List<BlockEntry> blocks() {
		List<BlockEntry> blocks = new ArrayList<>();
		for (int x = 0; x < 3; x++) for (int y = 0; y < 3; y++) for (int z = 0; z < 3; z++) {
			blocks.add(new BlockEntry(new RelPos(x, y, z), Blocks.STONE.defaultBlockState()));
		}
		blocks.add(new BlockEntry(new RelPos(6, 0, 0), Blocks.STAINED_GLASS.red().defaultBlockState()));
		blocks.add(new BlockEntry(new RelPos(6, 0, 2), Blocks.GLASS.defaultBlockState()));
		blocks.add(new BlockEntry(new RelPos(6, 0, 4), Blocks.COPPER_GRATE.weathering().pick(WeatheringCopper.WeatherState.UNAFFECTED).defaultBlockState()));
		return blocks;
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("time set 6000");
			server.runCommand("weather clear");
			check(context.computeOnClient(client -> StructureMeshes.active()), "structure meshes are not in use on a plain client");
			checkTransform();

			// In the air east of the player, who faces it: a mesh is baked only for what is on screen.
			BlockPos spawn = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
			BlockPos at = spawn.east(8).above(2);
			server.runCommand("tp @a %d %d %d -90 0".formatted(spawn.getX(), spawn.getY(), spawn.getZ()));
			spawn(server, at);
			context.waitFor(client -> baked() != null && baked().mesh() != null);

			StructureMesh first = context.computeOnClient(client -> baked().mesh());
			check(first.solidQuads() == 54, "the stone cube's mesh has " + first.solidQuads() + " solid quads, not its 54 outer faces");
			check(first.cutoutQuads() == 6, "the copper grate has " + first.cutoutQuads() + " cutout quads, not 6");
			// Plain glass as well as stained: 26.3's glass model marks its texture force_translucent.
			check(first.translucentQuads() == 12, "the two glass blocks have " + first.translucentQuads() + " translucent quads, not 12");
			check(first.gpuBytes() > 0, "the mesh holds nothing on the GPU");

			long drawn = context.computeOnClient(client -> StructureMeshRenderer.draws());
			context.waitTicks(5);
			check(context.computeOnClient(client -> StructureMeshRenderer.draws()) > drawn, "the mesh was made and never drawn");

			// Nothing changes, nothing is baked: still, in steady light, it keeps its mesh.
			context.waitTicks(20);
			check(context.computeOnClient(client -> baked().mesh()) == first, "a structure nothing changed was baked again");

			// The top's middle block taken off: its top face goes, the middle block's top and the four sides round the hole show.
			server.runOnServer(s -> PandoricalApi.structures().updateBlocks(ID, List.of(), List.of(new RelPos(1, 2, 1)), Map.of()));
			context.waitFor(client -> baked().mesh() != null && baked().mesh() != first);
			StructureMesh changed = context.computeOnClient(client -> baked().mesh());
			check(changed.solidQuads() == 58, "with its top's middle gone the cube has " + changed.solidQuads() + " solid quads, not 58");
			check(context.computeOnClient(client -> first.isClosed()), "the mesh replaced by a change was not freed");

			// A light set beside it in the world: the light where its blocks stand changes, and it is baked again.
			server.runOnServer(s -> s.overworld().setBlockAndUpdate(at.west(), Blocks.GLOWSTONE.defaultBlockState()));
			context.waitFor(client -> baked().mesh() != null && baked().mesh() != changed);
			check(context.computeOnClient(client -> changed.isClosed()), "the mesh replaced by a change of light was not freed");
			// The glowstone stays: taken away, the light would change again under the checks below.

			// Spawned again under the same id: the old structure's mesh is freed with it.
			ClientStructure before = context.computeOnClient(client -> baked());
			StructureMesh beforeRespawn = context.computeOnClient(client -> before.mesh());
			spawn(server, at);
			context.waitFor(client -> baked() != null && baked() != before && baked().mesh() != null);
			check(context.computeOnClient(client -> beforeRespawn.isClosed() && before.mesh() == null),
				"a structure spawned over another left the old one's mesh unfreed");

			// Under way with a lamp aboard, lit in the world as big-boats lights a ship: a light block
			// where the lamp stands, moved once the lamp has crossed a block, the old one taken one move late.
			server.runOnServer(s -> s.overworld().setBlockAndUpdate(at.west(), Blocks.AIR.defaultBlockState()));
			// The respawn put the cube's top back whole: its middle becomes the lamp.
			server.runOnServer(s -> PandoricalApi.structures().updateBlocks(ID,
				List.of(), List.of(), Map.of(new RelPos(1, 2, 1), Blocks.GLOWSTONE.defaultBlockState())));
			context.waitTicks(40);
			long bakesBefore = context.computeOnClient(client -> StructureMeshes.bakes());
			BlockPos[] lit = new BlockPos[2];
			for (int tick = 0; tick < SAIL_TICKS; tick++) {
				double x = at.getX() + tick * 0.25;
				float yaw = tick * 0.5F;
				server.runOnServer(s -> {
					PandoricalApi.structures().updatePose(ID, new StructurePose(x, at.getY(), at.getZ(), yaw));
					double radians = Math.toRadians(yaw);
					double lampX = 1.5 * Math.cos(radians) - 1.5 * Math.sin(radians), lampZ = 1.5 * Math.sin(radians) + 1.5 * Math.cos(radians);
					BlockPos lamp = BlockPos.containing(x + lampX, at.getY() + 2.5, at.getZ() + lampZ);
					if (lamp.equals(lit[0])) return;
					if (lit[1] != null) s.overworld().setBlockAndUpdate(lit[1], Blocks.AIR.defaultBlockState());
					s.overworld().setBlockAndUpdate(lamp, Blocks.LIGHT.defaultBlockState());
					lit[1] = lit[0];
					lit[0] = lamp;
				});
				context.waitTick();
			}
			long sailBakes = context.computeOnClient(client -> StructureMeshes.bakes()) - bakesBefore;
			check(sailBakes <= SAIL_BAKES, "sailing " + SAIL_TICKS + " ticks with its own lamp lit, it was baked " + sailBakes
				+ " times, not " + SAIL_BAKES + " or fewer");
			server.runOnServer(s -> {
				for (BlockPos light : lit) if (light != null) s.overworld().setBlockAndUpdate(light, Blocks.AIR.defaultBlockState());
			});

			// Despawned: gone, and its mesh freed.
			StructureMesh last = context.computeOnClient(client -> baked().mesh());
			server.runOnServer(s -> PandoricalApi.structures().despawn(ID));
			context.waitFor(client -> baked() == null);
			check(context.computeOnClient(client -> last.isClosed()), "a despawned structure's mesh was not freed");
		}
	}

	/**
	 * A mesh vertex placed by the model-view and offset {@link StructureMeshRenderer#transform}
	 * gives lands where the pose stack would put it, and the shader's fog distances, spherical
	 * {@code |vertex + offset|} and cylindrical, are its distances from the camera.
	 */
	private static void checkTransform() {
		Matrix4f view = new Matrix4f().rotateX(0.4F).rotateY(2.1F);
		Vector3f[] vertices = {new Vector3f(0, 0, 0), new Vector3f(3, 1, 0), new Vector3f(-2.5F, 4, 7)};
		for (float yaw : new float[] {0, 37, 90, -135, 200}) {
			Vector3f fromCamera = new Vector3f(40, -3, -25);
			PoseStack poseStack = new PoseStack();
			poseStack.translate(fromCamera.x(), fromCamera.y(), fromCamera.z());
			poseStack.rotateDegrees(Axis.YP, -yaw);
			Matrix4f modelView = new Matrix4f();
			Vector3f offset = new Vector3f();
			StructureMeshRenderer.transform(view, fromCamera, yaw, modelView, offset);
			for (Vector3f vertex : vertices) {
				Vector3f placed = poseStack.last().pose().transformPosition(vertex, new Vector3f());
				Vector3f fogged = new Vector3f(vertex).add(offset);
				Vector3f expected = view.transformPosition(placed, new Vector3f());
				Vector3f drawn = modelView.transformPosition(fogged, new Vector3f());
				check(drawn.distance(expected) < 1.0E-3F, "a mesh vertex turned " + yaw + " is drawn at " + drawn + ", not " + expected);
				check(Math.abs(fogged.length() - placed.length()) < 1.0E-3F,
					"a mesh vertex turned " + yaw + " is fogged " + fogged.length() + " from the camera, not " + placed.length());
				float cylinder = Math.max((float) Math.hypot(fogged.x(), fogged.z()), Math.abs(fogged.y()));
				float cylinderPlaced = Math.max((float) Math.hypot(placed.x(), placed.z()), Math.abs(placed.y()));
				check(Math.abs(cylinder - cylinderPlaced) < 1.0E-3F, "a mesh vertex turned " + yaw + " is fogged " + cylinder
					+ " from the camera in a cylinder, not " + cylinderPlaced);
			}
		}
	}

	private static void spawn(TestServerContext server, BlockPos at) {
		server.runOnServer(s -> {
			List<ArmorStand> anchors = s.overworld().getEntitiesOfClass(ArmorStand.class, new AABB(at).inflate(1));
			ArmorStand anchor;
			if (anchors.isEmpty()) {
				anchor = new ArmorStand(EntityTypes.ARMOR_STAND, s.overworld());
				anchor.setPos(at.getX(), at.getY(), at.getZ());
				anchor.setNoGravity(true);
				anchor.setInvisible(true);
				s.overworld().addFreshEntity(anchor);
			} else {
				anchor = anchors.get(0);
			}
			PandoricalApi.structures().spawn(anchor, ID, blocks(), new StructurePose(at.getX(), at.getY(), at.getZ(), 0));
		});
	}

	private static ClientStructure baked() {
		return StructureManager.byId().get(ID);
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
