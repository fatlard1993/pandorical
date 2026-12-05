package justfatlard.pandorical.client.contextmodel;

import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * A context model baked once and turned as it is drawn must land where a blockstate's y rotation
 * would have put it, and the registrar must hand back one key, one bake, for a model asked for at
 * every facing.
 */
class TurnedTest {
	private static final float EPSILON = 1.0E-6F;

	@Test
	void aQuarterTurnsNorthToEastAsABlockstateDoes() {
		// The middle of the north face, a quarter turn on, is the middle of the east face.
		assertArrayEquals(new float[] {1.0F, 0.5F}, Turned.turnPoint(0.5F, 0.0F, 1), EPSILON);
		// A corner goes round the block clockwise seen from above: north-west, north-east, south-east.
		assertArrayEquals(new float[] {1.0F, 0.0F}, Turned.turnPoint(0.0F, 0.0F, 1), EPSILON);
		assertArrayEquals(new float[] {1.0F, 1.0F}, Turned.turnPoint(0.0F, 0.0F, 2), EPSILON);
		// The generator's turn, which the shipped models were checked against: x' = 16 - z, z' = x.
		assertArrayEquals(new float[] {1.0F - 0.25F, 0.125F}, Turned.turnPoint(0.125F, 0.25F, 1), EPSILON);
	}

	@Test
	void normalsAndFacesTurnWithTheGeometry() {
		assertArrayEquals(new float[] {1.0F, 0.0F}, Turned.turnVector(0.0F, -1.0F, 1), EPSILON);
		assertArrayEquals(new float[] {0.0F, 1.0F}, Turned.turnVector(0.0F, -1.0F, 2), EPSILON);
		assertEquals(Direction.EAST, Turned.turn(Direction.NORTH, 1));
		assertEquals(Direction.WEST, Turned.turn(Direction.NORTH, 3));
		assertEquals(Direction.UP, Turned.turn(Direction.UP, 1));
		assertEquals(null, Turned.turn(null, 2));
	}

	@Test
	void fourQuartersComeBackRound() {
		assertArrayEquals(new float[] {0.3F, 0.7F}, Turned.turnPoint(0.3F, 0.7F, 4), EPSILON);
		assertEquals(Direction.SOUTH, Turned.turn(Direction.SOUTH, 4));
	}

	@Test
	void oneModelAskedForAtEveryFacingIsOneBake() {
		ContextModels.Collecting registrar = new ContextModels.Collecting();
		Identifier model = Identifier.fromNamespaceAndPath("moredoor-justfatlard", "block/oak_door_mega_bottom_left_x");
		var first = registrar.add(model);
		for (int facing = 1; facing < 4; facing++) assertSame(first, registrar.add(model));
		assertSame(first, registrar.add(model, BlockModelRotation.IDENTITY));
		assertEquals(1, registrar.wanted.size(), "a model asked for again was baked again");

		var other = registrar.add(Identifier.fromNamespaceAndPath("moredoor-justfatlard", "block/oak_door_mega_top_left_x"));
		assertNotSame(first, other);
		assertEquals(2, registrar.wanted.size());
	}
}
