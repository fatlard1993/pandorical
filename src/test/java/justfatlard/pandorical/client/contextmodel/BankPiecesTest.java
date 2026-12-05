package justfatlard.pandorical.client.contextmodel;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A mega door or trapdoor is put together from a few pieces per block, chosen by where the block
 * stands in its bank and cut to keep only the frame on the bank's edges. Moredoor's generator
 * checked the pieces, chosen this way, against the whole models they replaced, face for face; these
 * hold the choosing to it.
 */
class BankPiecesTest {
	private static final float EPSILON = 1.0E-6F;
	private static final DoubleBlockHalf LOWER = DoubleBlockHalf.LOWER;
	private static final DoubleBlockHalf UPPER = DoubleBlockHalf.UPPER;
	private static final DoorHingeSide LEFT = DoorHingeSide.LEFT;
	private static final DoorHingeSide RIGHT = DoorHingeSide.RIGHT;

	// leaf(half, hinge, open, sliding, hingeOuter, swingOuter, bottomRow, topRow)

	@Test
	void aShutLeftHungPairKeepsTheHingeStileOnOneLeafAndTheHandleOnTheOther() {
		DoorBanks.Leaf hinge = DoorBanks.leaf(LOWER, LEFT, false, false, true, false, true, true);
		assertEquals("bottom_left_edge", hinge.body());
		// An unflipped sheet hangs its hinge at the model's low-z end.
		assertTrue(hinge.keepLow(), "the hinge leaf lost its hinge stile");
		assertFalse(hinge.keepHigh(), "the hinge leaf kept a stile where its partner joins it");
		assertNull(hinge.handle(), "the hinge leaf drew a handle");

		DoorBanks.Leaf swing = DoorBanks.leaf(LOWER, LEFT, false, false, false, true, true, true);
		assertFalse(swing.keepLow());
		assertTrue(swing.keepHigh());
		assertEquals("bottom_left_handle", swing.handle());
	}

	@Test
	void aRightHingeOrAnOpenLeafReadsTheSheetMirroredWithItsHingeAtTheHighEnd() {
		DoorBanks.Leaf right = DoorBanks.leaf(LOWER, RIGHT, false, false, true, false, true, true);
		assertEquals("bottom_right_edge", right.body());
		assertFalse(right.keepLow());
		assertTrue(right.keepHigh(), "a right hinge's stile belongs at the model's high-z end");

		DoorBanks.Leaf openLeft = DoorBanks.leaf(LOWER, LEFT, true, false, true, false, true, true);
		assertEquals("bottom_right_edge", openLeft.body(), "vanilla flips an open left leaf's sheet");
		assertTrue(openLeft.keepHigh());

		// Flipped twice, an open right leaf reads the sheet as painted.
		DoorBanks.Leaf openRight = DoorBanks.leaf(LOWER, RIGHT, true, false, false, true, true, true);
		assertEquals("bottom_left_edge", openRight.body());
		assertTrue(openRight.keepHigh(), "the swinging stile of an unflipped sheet is at the high end");
		assertEquals("bottom_left_handle", openRight.handle());
	}

	@Test
	void onlyTheEdgeRowsKeepTheirRailsAndOnlyTheBottomRowTheHandle() {
		// The middle row of a three-high bank, at the swinging end.
		DoorBanks.Leaf middleBottom = DoorBanks.leaf(LOWER, LEFT, false, false, false, true, false, false);
		assertEquals("bottom_left", middleBottom.body(), "a leaf off the bottom row drew the bottom rail");
		assertNull(middleBottom.handle(), "a handle on a row above the bottom");
		DoorBanks.Leaf middleTop = DoorBanks.leaf(UPPER, LEFT, false, false, false, true, false, false);
		assertEquals("top_left", middleTop.body(), "a leaf off the top row drew the top rail");

		// A one-high bank: its top half is the top row, and it never carries the handle.
		DoorBanks.Leaf top = DoorBanks.leaf(UPPER, LEFT, false, false, false, true, true, true);
		assertEquals("top_left_edge", top.body());
		assertNull(top.handle());
	}

	@Test
	void aSlidingBankHasNoHandle() {
		assertNull(DoorBanks.leaf(LOWER, LEFT, false, true, false, true, true, true).handle());
	}

	// tile(state, l, r, t, b)

	@Test
	void aHatchCornerKeepsItsTwoOuterSidesAndTakesTheRimsCutForThem() {
		// The north-west tile of a flat two-by-two: u runs east along x, v south along z.
		TrapdoorBanks.Tile tile = TrapdoorBanks.tile("bottom", true, false, true, false);
		assertEquals("bottom", tile.sheet());
		assertEquals(Direction.Axis.X, tile.across().axis());
		assertTrue(tile.across().keepLow());
		assertFalse(tile.across().keepHigh());
		assertEquals(Direction.Axis.Z, tile.down().axis());
		assertTrue(tile.down().keepLow(), "the north tile lost its north frame");
		assertFalse(tile.down().keepHigh());
		assertEquals("bottom_rims_u_l", tile.rimsU());
		assertEquals("bottom_rims_v_t", tile.rimsV());
	}

	@Test
	void anOpenTileOnTheTopRowKeepsTheModelsHighY() {
		// Standing open, v runs down from the top, so the t side is the model's high y.
		TrapdoorBanks.Tile top = TrapdoorBanks.tile("open", false, false, true, false);
		assertEquals(Direction.Axis.Y, top.down().axis());
		assertTrue(top.down().keepHigh(), "the top row of a shutter lost its top frame");
		assertFalse(top.down().keepLow(), "the top row of a shutter kept a bottom frame");
		assertEquals("open_rims_v_t", top.rimsV());
	}

	@Test
	void aTileInTheMiddleKeepsNoFrame() {
		TrapdoorBanks.Tile middle = TrapdoorBanks.tile("top", false, false, false, false);
		assertFalse(middle.across().keepLow() || middle.across().keepHigh()
			|| middle.down().keepLow() || middle.down().keepHigh());
		assertEquals("top_rims_u_x", middle.rimsU());
		assertEquals("top_rims_v_x", middle.rimsV());
		TrapdoorBanks.Tile both = TrapdoorBanks.tile("top", true, true, true, true);
		assertEquals("top_rims_u_lr", both.rimsU());
		assertEquals("top_rims_v_tb", both.rimsV());
	}

	// Sliced.Cut, a door's stiles at 3 and 13 of 16.

	@Test
	void aQuadInThePlaneOfACutGoesWithTheFrame() {
		Sliced.Cut cut = new Sliced.Cut(Direction.Axis.Z, 3 / 16F, 13 / 16F, false, false);
		// A stile's inner face, and a rail's end against the stile, lie in the plane z = 3.
		assertEquals(-1, cut.part(3 / 16F));
		assertEquals(1, cut.part(13 / 16F));
		assertEquals(-1, cut.part(1.5F / 16F));
		assertEquals(0, cut.part(8 / 16F));
		assertFalse(cut.keeps(-1));
		assertTrue(cut.keeps(0));
	}

	@Test
	void theMiddleStretchesOverTheFrameALeafDoesNotKeep() {
		Sliced.Cut neither = new Sliced.Cut(Direction.Axis.Z, 3 / 16F, 13 / 16F, false, false);
		assertEquals(0.0F, neither.stretch(3 / 16F), EPSILON);
		assertEquals(1.0F, neither.stretch(13 / 16F), EPSILON);
		assertEquals(0.5F, neither.stretch(8 / 16F), EPSILON);

		Sliced.Cut both = new Sliced.Cut(Direction.Axis.Z, 3 / 16F, 13 / 16F, true, true);
		assertEquals(5 / 16F, both.stretch(5 / 16F), EPSILON);

		Sliced.Cut low = new Sliced.Cut(Direction.Axis.Z, 3 / 16F, 13 / 16F, true, false);
		assertEquals(3 / 16F, low.stretch(3 / 16F), EPSILON);
		assertEquals(1.0F, low.stretch(13 / 16F), EPSILON);
	}
}
