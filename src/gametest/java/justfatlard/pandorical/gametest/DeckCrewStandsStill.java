package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import justfatlard.pandorical.client.structure.StructureManager;
import justfatlard.pandorical.client.structure.StructureManager.ClientStructure;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A crew of mobs the server carries on a sailing deck, as a ship's mod carries everything standing
 * on hers, stand still on it: drawn on their spots and with their legs at rest every tick, however
 * the deck speeds up, slows and turns under them. One the server does not carry is drawn where it
 * was left. Each is drawn from position updates the server sends every few ticks, the
 * deck from a pose sent every tick, and a leg that twitches is a tick where the two fell out of step.
 */
public final class DeckCrewStandsStill implements FabricClientGameTest {
	private static final String ID = "pandorical-gametest:crew-deck";
	/** A walk animation this slow is legs at rest; walking is several times it. */
	private static final float STILL = 0.05f;
	/**
	 * The deck sails round a circle this wide, turning half a degree to two a tick, so up to about
	 * 0.8 blocks a tick: a big-boats ship's top speed and turn. Round a circle it stays among loaded chunks however long it sails.
	 */
	private static final double RADIUS = 22;
	private static final int TICKS = 300;
	/** Ticks for the crew to come up to the deck's pace before their legs are judged. */
	private static final int SETTLE = 20;
	/** Where each stands on the deck, out of the player's way at its middle. */
	private static final double[][] SPOTS = {{-2.5, -2.5}, {2.5, -2.5}, {-2.5, 2.5}, {2.5, 2.5}, {3.5, 0.5}, {-3.5, 0.5}};
	/** Where the one the server does not carry stands, and the last tick it is looked for, the deck long gone. */
	private static final double[] STRAGGLER = {0.5, -3.5};
	private static final int LEFT_BEHIND = 60;
	private static final List<EntityType<? extends Mob>> KINDS = List.of(
		EntityTypes.PIG, EntityTypes.COW, EntityTypes.SHEEP, EntityTypes.PIG, EntityTypes.WOLF, EntityTypes.VILLAGER);

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			server.runCommand("gamemode creative @a");
			server.runCommand("gamerule advance_time false");
			server.runCommand("time set noon");

			BlockPos spawn = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
			Vec3 origin = new Vec3(spawn.getX(), spawn.getY() + 30, spawn.getZ());

			server.runOnServer(s -> {
				var anchor = new net.minecraft.world.entity.decoration.ArmorStand(EntityTypes.ARMOR_STAND, s.overworld());
				anchor.setPos(origin);
				anchor.setNoGravity(true);
				anchor.setInvisible(true);
				s.overworld().addFreshEntity(anchor);

				List<BlockEntry> deck = new ArrayList<>();
				for (int x = -4; x <= 4; x++) {
					for (int z = -4; z <= 4; z++) {
						deck.add(new BlockEntry(new RelPos(x, 0, z), Blocks.OAK_PLANKS.defaultBlockState()));
					}
				}
				PandoricalApi.structures().spawn(anchor, ID, deck, new StructurePose(origin.x, origin.y, origin.z, 0));
				PandoricalApi.structures().setWalkable(ID, true);
			});
			context.waitFor(client -> deck() != null && deck().walkable);

			server.runCommand("tp @a " + (origin.x + 0.5) + " " + (origin.y + 1) + " " + (origin.z + 0.5));
			context.waitTicks(10);

			int[] crew = server.computeOnServer(s -> {
				int[] ids = new int[SPOTS.length];
				for (int i = 0; i < SPOTS.length; i++) {
					Mob mob = KINDS.get(i).create(s.overworld(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
					mob.setNoAi(true);
					mob.setNoGravity(true);
					mob.setPersistenceRequired();
					mob.setPos(onDeck(origin, 0, 0, SPOTS[i]));
					s.overworld().addFreshEntity(mob);
					ids[i] = mob.getId();
				}
				return ids;
			});
			// One the server leaves where it stood when the deck sails: drawn where it was left.
			int straggler = server.computeOnServer(s -> {
				Mob mob = EntityTypes.PIG.create(s.overworld(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
				mob.setNoAi(true);
				mob.setNoGravity(true);
				mob.setPersistenceRequired();
				mob.setPos(onDeck(origin, 0, 0, STRAGGLER));
				s.overworld().addFreshEntity(mob);
				return mob.getId();
			});
			// A step across the deck before it sails, so it is drawn as standing on it.
			context.waitTicks(5);
			server.runOnServer(s -> s.overworld().getEntity(straggler).setPos(onDeck(origin, 0.25, 0, STRAGGLER)));
			context.waitTicks(10);

			// Round a circle, the deck turning to face along it, at a speed that rises and falls.
			double angle = 0;
			List<String> twitches = new ArrayList<>();
			for (int tick = 1; tick <= TICKS; tick++) {
				double step = Math.toRadians(1.25 + 0.75 * Math.sin(tick / 15.0));
				angle += step;
				double a = angle;
				double dx = RADIUS * Math.sin(a);
				double dz = RADIUS * (1 - Math.cos(a));
				float yaw = (float) Math.toDegrees(a);
				server.runOnServer(s -> {
					PandoricalApi.structures().updatePose(ID, new StructurePose(origin.x + dx, origin.y, origin.z + dz, yaw));
					for (int i = 0; i < crew.length; i++) {
						s.overworld().getEntity(crew[i]).setPos(onDeck(origin, dx, dz, yaw, SPOTS[i]));
					}
				});
				context.waitTick();
				if (tick > SETTLE && tick <= LEFT_BEHIND) {
					Vec3 left = server.computeOnServer(s -> s.overworld().getEntity(straggler).position());
					Vec3 drawn = context.computeOnClient(client -> client.level.getEntity(straggler).position());
					check(drawn.distanceTo(left) < 0.05,
						"tick " + tick + ": the pig left behind is drawn at " + drawn + ", not where it stands, " + left);
				}
				if (tick <= SETTLE) continue;
				int t = tick;
				List<String> found = context.computeOnClient(client -> {
					List<String> out = new ArrayList<>();
					for (int i = 0; i < crew.length; i++) {
						int id = crew[i];
						double[] spot = SPOTS[i];
						LivingEntity mob = (LivingEntity) client.level.getEntity(id);
						if (mob == null) {
							out.add("tick " + t + ": entity " + id + " is not on the client");
							continue;
						}
						Vec3 at = justfatlard.pandorical.client.structure.StructureDecks.toLocal(mob.position(), deck().thisTick());
						if (Math.hypot(at.x - spot[0], at.z - spot[1]) > 0.1 || Math.abs(at.y - 1) > 0.05) {
							out.add("tick " + t + ": the " + name(mob) + " carried on the deck is drawn at " + at
								+ " on it, not its spot " + spot[0] + ", " + spot[1]);
						}
						float legs = mob.walkAnimation.speed();
						if (legs >= STILL) {
							out.add("tick " + t + ": the " + name(mob) + " carried on the deck walks at " + legs + diagnosis(mob));
						}
					}
					return out;
				});
				twitches.addAll(found);
			}
			server.runOnServer(s -> PandoricalApi.structures().despawn(ID));
			if (!twitches.isEmpty()) {
				throw new AssertionError(twitches.size() + " faults over " + (TICKS - SETTLE) + " ticks of "
					+ crew.length + " mobs; first: " + String.join("; ", twitches.subList(0, Math.min(8, twitches.size()))));
			}
		}
	}

	private static String name(LivingEntity mob) {
		return mob.getType().builtInRegistryHolder().key().identifier().getPath();
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}

	/** How far it moved this tick, and how much of that the deck under it was drawn moving. */
	private static String diagnosis(LivingEntity mob) {
		Vec3 moved = mob.position().subtract(mob.xo, mob.yo, mob.zo);
		Vec3 step = justfatlard.pandorical.client.structure.StructureDecks.deckStep(mob);
		return String.format(" (moved %.3f, deck %s, off by %s)", moved.horizontalDistance(),
			step == null ? "none under it" : String.format("%.3f", step.horizontalDistance()),
			step == null ? "-" : String.format("%.3f", moved.subtract(step).horizontalDistance()));
	}

	private static Vec3 onDeck(Vec3 origin, double dx, double dz, double[] spot) {
		return onDeck(origin, dx, dz, 0, spot);
	}

	/** This spot on the deck, at this pose. */
	private static Vec3 onDeck(Vec3 origin, double dx, double dz, float yaw, double[] spot) {
		double r = Math.toRadians(yaw);
		return new Vec3(origin.x + dx + spot[0] * Math.cos(r) - spot[1] * Math.sin(r), origin.y + 1,
			origin.z + dz + spot[0] * Math.sin(r) + spot[1] * Math.cos(r));
	}

	private static ClientStructure deck() {
		for (ClientStructure structure : StructureManager.getActive()) {
			if (structure.blocks.size() == 81) return structure;
		}
		return null;
	}
}
