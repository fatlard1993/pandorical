package justfatlard.pandorical.program;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class ProgramTest {

	@Test
	void everyStepReadsAndPrintsBackTheSame() {
		String text = """
			take #logs from nearest chest
			put any into 10 64 -3
			throw toward nearest hopper
			pick up #saplings near nearest #logs
			use on nearest sheep
			use on nearest #skeletons
			place on nearest grass_block
			use nearest #buttons
			use 1 2 3
			break nearest stone
			place -4 70 12
			walk to nearest lodestone
			look at nearest player
			look at 4 64 2
			say Welcome to the Market, friend!
			wait 40
			sort
			""";
		Program.Parsed parsed = Program.parse(text);
		assertTrue(parsed.ok(), parsed.problems().toString());
		assertEquals(17, parsed.program().steps().size());
		assertEquals(text, parsed.program().print());
		assertEquals(parsed.program(), Program.parse(parsed.program().print()).program());
	}

	@Test
	void whatIsSaidKeepsItsCaseAndItsLength() {
		Program.Parsed parsed = Program.parse("SAY Mind The Stalls; say   two  spaces; Say");
		assertEquals(List.of(new Program.Problem(1, "say <words>")), parsed.problems());
		parsed = Program.parse("SAY Mind The Stalls; say   two  spaces");
		assertTrue(parsed.ok(), parsed.problems().toString());
		assertEquals(new Step.Say("Mind The Stalls"), parsed.program().steps().get(0));
		assertEquals(new Step.Say("two  spaces"), parsed.program().steps().get(1));
		assertFalse(Program.parse("say " + "a".repeat(Program.LONGEST_SAID + 1)).ok());
		assertTrue(Program.parse("say " + "a".repeat(Program.LONGEST_SAID)).ok());
		// "sayings" is not say: it is no step at all.
		assertFalse(Program.parse("sayings").ok());
	}

	@Test
	void lookNamesAPlaceOrAKindLikeEveryOtherStep() {
		assertEquals(new Step.Look(new Target.Nearest(new BlockMatch("minecraft:player", false))), Program.parse("look at nearest player").program().steps().get(0));
		assertEquals(new Step.Look(new Target.Nearest(new BlockMatch("minecraft:raiders", true))), Program.parse("look at nearest #raiders").program().steps().get(0));
		assertFalse(Program.parse("look nearest player").ok());
		assertFalse(Program.parse("look at").ok());
	}

	@Test
	void doorsOpenAndNamesInAList() {
		Program.Parsed parsed = Program.parse(String.join("\n", "if nearest #doors is open", "end", "if Alice near", "end",
			"if Alice, Bob near", "end", "if not zombie,#skeletons,Steve_2 near", "end", "if alex near", "end"));
		assertTrue(parsed.ok(), parsed.problems().toString());
		assertEquals(new Condition.IsState(new Target.Nearest(new BlockMatch("minecraft:doors", true)), "open"), ((Step.If) parsed.program().steps().get(0)).condition());
		assertEquals(new Condition.Near("alice,bob"), ((Step.If) parsed.program().steps().get(4)).condition());
		// Names are read whatever their case, as the game matches them.
		assertEquals(String.join("\n", "if nearest #doors is open", "end", "if alice near", "end", "if alice,bob near", "end",
			"if not zombie,#skeletons,steve_2 near", "end", "if alex near", "end", ""), parsed.program().print());
		for (String bad : new String[] {"if Alice,,Bob near", "if ,Bob near", "if Alice Bob near", "if Alice, near"}) {
			assertFalse(Program.parse(bad + "\nend").ok(), bad);
		}
	}

	@Test
	void attackHomeAndStatueRead() {
		Program.Parsed parsed = Program.parse(String.join("\n", "if monster near", "attack nearest monster", "else", "walk to home", "end",
			"attack nearest #skeletons", "look at nearest monster", "statue"));
		assertTrue(parsed.ok(), parsed.problems().toString());
		assertEquals(new Step.Attack("monster"), parsed.program().steps().get(1));
		assertEquals(new Step.Walk(new Target.Home()), parsed.program().steps().get(3));
		assertEquals(new Step.Attack("#skeletons"), parsed.program().steps().get(5));
		assertEquals(new Step.Statue(), parsed.program().steps().get(7));
		assertEquals(String.join("\n", "if monster near", "  attack nearest monster", "else", "  walk to home", "end",
			"attack nearest #skeletons", "look at nearest monster", "statue", ""), parsed.program().print());
		for (String bad : new String[] {"attack nearest player", "attack monster", "attack nearest", "statue now", "walk to homes"}) {
			assertFalse(Program.parse(bad).ok(), bad);
		}
	}

	@Test
	void clicksAndAsksRead() {
		String text = String.join("\n",
			"walk to home",
			"on click with emerald",
			"look at clicker",
			"ask Trade an Emerald for my Sword?",
			"choice Yes, please",
			"take emerald from clicker",
			"choice No",
			"say Suit yourself.",
			"end",
			"end",
			"on click",
			"if clicker holding 3 #logs",
			"say Nice Logs!",
			"end",
			"end");
		Program.Parsed parsed = Program.parse(text);
		assertTrue(parsed.ok(), parsed.problems().toString());
		List<Step> steps = parsed.program().steps();
		assertEquals(new Step.OnClick(new ItemMatch("minecraft:emerald", false)), steps.get(1));
		assertEquals(new Step.Look(new Target.Clicker()), steps.get(2));
		// What it asks and offers keeps its case, as say does.
		assertEquals(new Step.Ask("Trade an Emerald for my Sword?"), steps.get(3));
		assertEquals(new Step.Choice("Yes, please"), steps.get(4));
		assertEquals(new Step.Take(new ItemMatch("minecraft:emerald", false), new Target.Clicker()), steps.get(5));
		assertEquals(new Step.OnClick(null), steps.get(10));
		assertEquals(new Step.If(new Condition.ClickerHolding(3, new ItemMatch("minecraft:logs", true))), steps.get(11));
		assertEquals(String.join("\n",
			"walk to home",
			"on click with emerald",
			"  look at clicker",
			"  ask Trade an Emerald for my Sword?",
			"  choice Yes, please",
			"    take emerald from clicker",
			"  choice No",
			"    say Suit yourself.",
			"  end",
			"end",
			"on click",
			"  if clicker holding 3 #logs",
			"    say Nice Logs!",
			"  end",
			"end", ""), parsed.program().print());
		assertEquals(parsed.program(), Program.parse(parsed.program().print()).program());

		int[] partner = Program.partners(steps);
		assertEquals(9, partner[1], "on click to its end");
		assertEquals(4, partner[3], "ask to its first choice");
		assertEquals(6, partner[4], "a choice to the next");
		assertEquals(8, partner[6], "the last choice to the end");
		assertEquals(1, partner[9], "the end back to its on click");

		// Both wordings hand over to the player who clicked; it prints as give.
		Step given = new Step.Put(new ItemMatch("minecraft:diamond", false), new Target.Clicker());
		assertEquals(given, Program.parse("give diamond to clicker").program().steps().get(0));
		assertEquals(given, Program.parse("put diamond into clicker").program().steps().get(0));
		assertEquals("give diamond to clicker\n", Program.parse("put diamond into clicker").program().print());
		assertEquals(new Draft.Shape("give", List.of("to"), List.of("diamond", "clicker")), Draft.shape("give diamond to clicker"));

		// A show opens a screen file, and its choices name the screen's buttons, as an ask's do.
		Program shown = Program.parse("on click\nshow mymod:forge\nchoice mend\nsay Done.\nchoice leave\nend\nend").program();
		assertEquals(new Step.Show("mymod:forge"), shown.steps().get(1));
		assertEquals(new Step.Choice("mend"), shown.steps().get(2));
		assertEquals("on click\n  show mymod:forge\n  choice mend\n    say Done.\n  choice leave\n  end\nend\n", shown.print());
		assertFalse(Program.parse("show Not An Id").ok());
		assertFalse(Program.parse("show mymod:forge").ok(), "a show needs its end");

		// A trade: what it holds, for a price, one when no count is said.
		assertEquals(new Step.Trade(new ItemMatch("minecraft:diamond", false), 1, new ItemMatch("minecraft:emerald", false)),
			Program.parse("trade diamond for emerald").program().steps().get(0));
		assertEquals("trade diamond for 3 emerald\n", Program.parse("trade diamond for 3 emerald").program().print());
		assertEquals(new Draft.Shape("trade", List.of("for"), List.of("diamond", "3 emerald")), Draft.shape("trade diamond for 3 emerald"));

		for (String bad : new String[] {
			"trade diamond",
			"trade diamond for 0 emerald",
			"trade for emerald",
			"give diamond to nearest chest",
			"give diamond",
			"on click\nwait 1",
			"repeat 2\non click\nend\nend",
			"on click\non click\nend\nend",
			"choice Yes",
			"if day\nchoice Yes\nend",
			"ask\nend",
			"ask Well?",
			"on tap",
			"on click with",
			"if clicker holding",
			"walk to clickers"}) {
			assertFalse(Program.parse(bad).ok(), bad);
		}
	}

	@Test
	void hornsRead() {
		Program program = Program.parse("on horn ponder\nsail to Harbour Town\nend\non click\nwait 1\nend\non horn\nlook at clicker\nend\nwait 20").program();
		assertEquals("on horn ponder\n  sail to Harbour Town\nend\non click\n  wait 1\nend\non horn\n  look at clicker\nend\nwait 20\n", program.print());
		assertEquals(program, Program.parse(program.print()).program());
		assertEquals(2, Program.partners(program.steps())[0], "on horn to its end");

		// The first that answers, a named call before the bare one after it, and never a click's.
		assertEquals(0, Runner.hornFor(program, "minecraft:ponder_goat_horn"));
		assertEquals(6, Runner.hornFor(program, "minecraft:sing_goat_horn"));
		assertEquals(6, Runner.hornFor(program, null), "an instrument with no id is still a horn");
		assertEquals(-1, Runner.hornFor(Program.parse("on click\nend\non horn sing\nend").program(), "minecraft:ponder_goat_horn"));

		for (String call : Step.OnHorn.CALLS) {
			assertEquals(new Step.OnHorn(call), Program.parse("on horn " + call + "\nend").program().steps().get(0));
			assertEquals("on horn " + call + "\nend\n", Program.parse("ON HORN minecraft:" + call + "_goat_horn\nend").program().print());
		}
		// Another's goes by its whole id, one under the game's name too, which would not read back bare.
		for (String whole : new String[] {"mypack:bugle", "mypack:ponder_goat_horn", "minecraft:bugle"}) {
			Program other = Program.parse("on horn " + whole + "\nend").program();
			assertEquals("on horn " + whole + "\nend\n", other.print());
			assertEquals(0, Runner.hornFor(other, whole));
			assertEquals(-1, Runner.hornFor(other, "minecraft:ponder_goat_horn"));
		}
		assertEquals("line 1: no horn 'pondr': ponder, sing, seek, feel, admire, call, yearn, dream",
			Program.parse("on horn pondr\nend").problems().getFirst().toString());
		assertEquals("line 2: on horn goes on its own, outside every repeat, if and other on",
			Program.parse("on click\non horn\nend\nend").problems().getFirst().toString());
		assertEquals("line 1: on horn with no end", Program.parse("on horn\nwait 1").problems().getFirst().toString());
		for (String bad : new String[] {"on horn ponder sing\nend", "on horn my pack:bugle\nend", "repeat 2\non horn\nend\nend", "on horn\non click\nend\nend"}) {
			assertFalse(Program.parse(bad).ok(), bad);
		}
	}

	@Test
	void pickUpNeedsNoPlace() {
		Program.Parsed parsed = Program.parse("pick up #wool\npick up any near nearest chest");
		assertTrue(parsed.ok(), parsed.problems().toString());
		assertEquals(new Step.PickUp(new ItemMatch("minecraft:wool", true), null), parsed.program().steps().get(0));
		assertEquals("pick up #wool\npick up any near nearest chest\n", parsed.program().print());
		for (String bad : new String[] {"pick up", "pick up #wool near", "pick #wool"}) assertFalse(Program.parse(bad).ok(), bad);
	}

	@Test
	void aNearestPlaceCanAskForAGrownCrop() {
		Program.Parsed parsed = Program.parse("break nearest grown wheat\nif nearest grown #crops is wheat\nend\nput any into nearest chest");
		assertTrue(parsed.ok(), parsed.problems().toString());
		assertEquals(new Step.Break(new Target.Nearest(new BlockMatch("minecraft:wheat", false), true)), parsed.program().steps().get(0));
		assertEquals(new Target.Nearest(new BlockMatch("minecraft:chest", false), false), ((Step.Put) parsed.program().steps().get(3)).into());
		assertEquals("break nearest grown wheat\nif nearest grown #crops is wheat\nend\nput any into nearest chest\n", parsed.program().print());
		for (String bad : new String[] {"break nearest ripe wheat", "break nearest grown", "break grown wheat", "use on nearest grown sheep"}) {
			assertFalse(Program.parse(bad).ok(), bad);
		}
	}

	@Test
	void pressAndFlipStillReadAsUse() {
		assertEquals("use nearest #buttons\nuse 1 2 3\n", Program.parse("press nearest #buttons\nflip 1 2 3").program().print());
	}

	@Test
	void repeatsAndIfsReadAndPrintIndented() {
		String text = """
			repeat 3
			  take cobblestone from nearest chest
			  if nearest barrel has cobblestone
			    put any into nearest barrel
			  else
			    throw toward 1 2 3
			  end
			  if not holding any
			    wait 5
			  end
			  if powered nearest lever
			    sort
			  end
			end
			""";
		Program.Parsed parsed = Program.parse(text);
		assertTrue(parsed.ok(), parsed.problems().toString());
		assertEquals(text, parsed.program().print());
		assertEquals(new Step.If(new Condition.Has(new Target.Nearest(new BlockMatch("minecraft:barrel", false)), 1, new ItemMatch("minecraft:cobblestone", false))),
			parsed.program().steps().get(2));
	}

	@Test
	void everyObservationReadsAndPrintsBackTheSame() {
		String[] conditions = {
			"powered nearest lever", "power 1 2 3 above 7", "power nearest chest above 0",
			"holding any", "holding 16 cobblestone", "holding #logs",
			"nearest chest has diamond", "1 2 3 has 32 #logs",
			"1 2 3 is air", "nearest farmland is #crops", "nearest wheat is grown", "1 2 3 is full", "nearest barrel is empty",
			"player near", "zombie near", "#raiders near", "some_mod:robot near", "steve near",
			"items near 1 2 3", "items near nearest hopper",
			"day", "night", "raining", "hurt", "exposed", "weathered", "oxidized",
			"not raining", "not nearest chest is full",
		};
		for (String condition : conditions) {
			String text = "if " + condition + "\n  sort\nend\n";
			Program.Parsed parsed = Program.parse(text);
			assertTrue(parsed.ok(), condition + ": " + parsed.problems());
			assertEquals(text, parsed.program().print(), condition);
		}
	}

	@Test
	void badObservationsSayWhy() {
		for (String condition : new String[] {"if glowing", "if holding 0 dirt", "if power 1 2 3 above 15", "if power 1 2 3", "if 1 2 is air",
				"if items 1 2 3", "if nearest chest is", "if not not day", "if nearest chest has 0 dirt", "if 1 2 3 is grown red"}) {
			assertFalse(Program.parse(condition + "\nend").ok(), condition);
		}
	}

	@Test
	void eachControlLineKnowsWhereItGoes() {
		List<Step> steps = Program.parse("repeat 2\nif holding any\nsort\nelse\nwait 5\nend\nend").program().steps();
		// repeat→its end; if→its else; else→the end; that end→the if; the outer end→the repeat.
		assertArrayEquals(new int[] {6, 3, -1, 5, -1, 1, 0}, Program.partners(steps));
	}

	@Test
	void repeatsRunOneToAThousandTimes() {
		assertTrue(Program.parse("repeat 1\nend").ok());
		assertTrue(Program.parse("repeat 1000\nend").ok());
		assertFalse(Program.parse("repeat 1001\nend").ok());
		assertFalse(Program.parse("repeat\nend").ok());
	}

	@Test
	void deepNestingMatchesEachEndToItsOwnOpener() {
		StringBuilder text = new StringBuilder();
		for (int i = 0; i < 6; i++) text.append(i % 2 == 0 ? "repeat 2\n" : "if holding any\n");
		text.append("sort\n");
		for (int i = 0; i < 6; i++) text.append("end\n");
		Program.Parsed parsed = Program.parse(text.toString());
		assertTrue(parsed.ok(), parsed.problems().toString());
		int[] partner = Program.partners(parsed.program().steps());
		for (int i = 0; i < 6; i++) {
			assertEquals(12 - i, partner[i], "opener " + i);
			assertEquals(i, partner[12 - i], "end " + (12 - i));
		}
		assertEquals(text.toString().lines().count(), parsed.program().print().lines().count());
	}

	@Test
	void unmatchedControlLinesAreProblemsOnTheirLines() {
		Program.Parsed parsed = Program.parse("end\nrepeat 2\nsort\nelse\nif holding any\nrepeat 0\nif glowing");
		assertEquals(List.of(1, 2, 4, 5, 6, 7), parsed.problems().stream().map(Program.Problem::line).toList(), parsed.problems().toString());
	}

	@Test
	void bareNamesAreMinecraftsAndCaseDoesNotMatter() {
		Program program = Program.parse("Take Cobblestone from NEAREST minecraft:chest").program();
		assertEquals("take cobblestone from nearest chest\n", program.print());
		assertEquals(Program.parse("take minecraft:cobblestone from nearest chest").program(), program);
		assertEquals("put #c:ingots into nearest some_mod:crate\n", Program.parse("put #c:ingots into nearest some_mod:crate").program().print());
	}

	@Test
	void semicolonsSplitStepsAndCommentsAreDropped() {
		Program program = Program.parse("wait 5; sort // file it\n// a whole line\n\nuse 0 0 0").program();
		assertEquals(List.of(new Step.Wait(5), new Step.Sort(), new Step.Use(new Target.At(0, 0, 0))), program.steps());
	}

	@Test
	void everyBadLineIsReportedWithItsNumber() {
		Program.Parsed parsed = Program.parse("dance\ntake from chest\nwait 0\nput any into 1 2\nbreak nearest Not An Id\nthrow 1 2 3\npick #saplings near 1 2 3\npick up dirt 1 2 3");
		assertFalse(parsed.ok());
		assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8), parsed.problems().stream().map(Program.Problem::line).toList());
		assertTrue(parsed.program().steps().isEmpty());
	}

	@Test
	void tooManyStepsIsAProblem() {
		assertFalse(Program.parse("wait 1;".repeat(Program.MOST_STEPS + 1)).ok());
	}

	@Test
	void aTriggerLinePrintsFirstWhereverItWasWritten() {
		Program program = Program.parse("take any from 1 2 3\nWhen Powered nearest #buttons").program();
		assertEquals(new Trigger.WhenPowered(new Target.Nearest(new BlockMatch("minecraft:buttons", true))), program.trigger());
		assertEquals("when powered nearest #buttons\ntake any from 1 2 3\n", program.print());
		assertEquals(new Trigger.WhilePowered(new Target.At(4, 5, 6)), Program.parse("while powered 4 5 6; sort").program().trigger());
		assertEquals(new Trigger.Always(), Program.parse("sort").program().trigger());
	}

	@Test
	void onlyOneTrigger() {
		Program.Parsed parsed = Program.parse("when powered 1 2 3\nsort\nwhile powered 1 2 3");
		assertEquals(List.of(3), parsed.problems().stream().map(Program.Problem::line).toList());
		assertFalse(Program.parse("when 1 2 3").ok());
	}

	@Test
	void aFerryReadsAsWritten() {
		String ferry = "on click\n  ask Where to?\n  choice Harbour Town\n    take 1 emerald from clicker\n    sail to Harbour Town\n  choice Lighthouse\n    take emerald from clicker\n    sail to Lighthouse\n  end\nend\n";
		Program.Parsed parsed = Program.parse(ferry);
		assertTrue(parsed.ok(), parsed.problems().toString());
		assertEquals(ferry, parsed.program().print());
		assertEquals(new Step.Sail("Harbour Town"), parsed.program().steps().get(4));
		assertEquals(new Step.Take(new ItemMatch("minecraft:emerald", false), new Target.Clicker(), 1), parsed.program().steps().get(3));
		assertTrue(!Program.parse("sail").ok());
		assertTrue(!Program.parse("sail to").ok());
		assertTrue(!Program.parse("take 1 emerald from nearest chest").ok());
	}
}
