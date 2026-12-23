package justfatlard.pandorical.program;

import java.util.ArrayList;
import java.util.UUID;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.WorkRightsApi;
import justfatlard.pandorical.api.Worker;
import justfatlard.pandorical.work.Containers;
import justfatlard.pandorical.work.Reach;
import justfatlard.pandorical.work.Tool;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.world.entity.Shearable;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.Items;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers.ContainerInteractionState;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers.TransportItemTarget;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/**
 * Runs a worker's {@link Program}: each step in turn, the worker finding its own way to where the
 * step acts, then round again. One runner per worker; the worker ({@link Worker}) is the body, the
 * runner the routine.
 *
 * <p>A step that cannot be done abandons the run: the worker puffs smoke, tells its {@link Worker#failed}
 * why, walks home and rests before trying from the top. It never improvises around a
 * step. A routine that fails visibly and the same way every time is one a player can trust and fix.
 *
 * <p>Every step goes through the worker's body ({@link Reach}) and its owner's rights
 * ({@link WorkRightsApi}): a program is never more than the body could do, nor more than its owner may.
 */
public final class Runner {
	/** How far a body looks for "nearest": smaller than sorting's reach, as it searches every block, not containers. */
	private static final int NEAREST_ACROSS = 16;
	private static final int NEAREST_UP = 8;
	private static final int WALK_GIVE_UP = 400;
	private static final int OPEN_TICKS = TransportItemsBetweenContainers.TARGET_INTERACTION_TIME;
	/** A breath between one run and the next. */
	private static final int BETWEEN_RUNS = 20;
	/** How long a body rests after a failed run before starting over. */
	private static final int AFTER_FAILING = 200;

	private enum Phase { FIND, GO, OPEN, BREAK, WAIT, REST, PUT_BACK, HOME, ASK, TRADE }

	private final Worker worker;

	private @Nullable Program running;
	private int index;
	/** The running program's control lines and where each goes ({@link Program#partners}). */
	private int[] partners = new int[0];
	/** How many more times each repeat runs its lines, by the repeat's index; set afresh each time it is reached. */
	private final java.util.Map<Integer, Integer> repeats = new java.util.HashMap<>();
	private Phase phase = Phase.FIND;
	private @Nullable BlockPos at;
	private int ticks;
	private float broken;
	private @Nullable TransportItemTarget opened;
	/** The container this run last took a stack from, for putting it back if the run fails. */
	private @Nullable BlockPos takenFrom;
	private @Nullable ContainerInteractionState showing;

	/** Whether this run has begun: a run waits on its trigger only before its first step. */
	private boolean started;
	/** Whether the trigger's block was powered last tick, or null before it was first looked at. */
	private @Nullable Boolean wasPowered;
	/** A {@code when powered} pulse not yet run. */
	private boolean pulsed;
	/** Where a {@code nearest} trigger was found, and when, as finding it searches thousands of blocks. */
	private @Nullable BlockPos triggerAt;
	private long triggerFound = Long.MIN_VALUE;
	private static final int REFIND_TRIGGER = 100;

	public Runner(Worker worker) {
		this.worker = worker;
	}

	private static WorkRightsApi rights() {
		return PandoricalApi.workRights();
	}

	/** The step it is on, or null between runs: for a worker carrying out one of its own ({@link #awaitsWorker}) to see which. */
	public @Nullable Step current() {
		return this.running != null && this.index < this.running.steps().size() ? this.running.steps().get(this.index) : null;
	}

	/** Whether the current step is one the worker carries out itself ({@link Worker#handles}), and it should now. */
	public boolean awaitsWorker() {
		return this.running != null && this.index < this.running.steps().size()
			&& this.worker.handles(this.running.steps().get(this.index)) && this.phase == Phase.FIND;
	}

	/** The step the worker carried out is done. */
	public void stepDone() {
		this.next();
	}

	/** The step the worker carried out could not be done. */
	public void stepFailed(ServerLevel level, String why) {
		this.fail(level, this.worker.body(), why);
	}

	/** Something else has the body for now. A voyage sails on without its program, which takes it up again after. */
	public void stop() {
		if (this.voyage != null) return;
		LivingEntity body = this.worker.body();
		this.closeLid(body);
		this.clearCracks(body);
		this.endAsking();
		this.clicker = null;
		this.phase = Phase.FIND;
		this.at = null;
	}

	/** The program is being taken away for good: as {@link #stop}, and a voyage it was on is ended too. */
	public void quit() {
		justfatlard.pandorical.api.SailingApi.Voyage sailing = this.voyage;
		this.voyage = null;
		if (sailing != null) sailing.abandon("its program was taken away");
		this.stop();
		Horns.deaf(this);
	}

	/** The voyage a {@code sail to} is waiting on. */
	private justfatlard.pandorical.api.SailingApi.@Nullable Voyage voyage;
	/** What this click's player paid it, until it is put away: a voyage's fare. */
	private ItemStack paid = ItemStack.EMPTY;
	/** Whether it has sailed, so its home may be over the sea and is not to be walked to. */
	private boolean sailed;
	private static final double WALK_HOME_WITHIN = 48;

	private void sail(ServerLevel level, LivingEntity body, String to) {
		if (this.voyage == null) {
			// Called over by somebody ashore, she comes empty, and anything they paid stays in the helmsman's hand.
			net.minecraft.server.level.ServerPlayer passenger = this.byHorn && this.clicker != null
				&& !PandoricalApi.sailing().aboard(this.worker, this.clicker) ? null : this.clicker;
			ItemStack fare = passenger != null && this.holdsPaid(body) ? body.getMainHandItem().copy() : ItemStack.EMPTY;
			if (!fare.isEmpty()) {
				body.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				this.paid = ItemStack.EMPTY;
			}
			if (!PandoricalApi.sailing().available()) {
				String why = "nothing here sails ships: it takes a mod such as Big Boats";
				if (passenger != null) {
					passenger.sendSystemMessage(net.minecraft.network.chat.Component.literal("No ship sails from here."));
					if (!fare.isEmpty()) passenger.getInventory().placeItemBackInInventory(fare, net.minecraft.util.Prediction.SERVER_ONLY);
				}
				this.refund(body);
				this.fail(level, body, why);
				return;
			}
			this.voyage = PandoricalApi.sailing().setOut(this.worker, to, passenger, fare);
		}
		switch (this.voyage.state()) {
			case UNDER_WAY -> {}
			case ARRIVED -> {
				this.voyage = null;
				this.sailed = true;
				this.next();
			}
			case FAILED -> {
				String why = this.voyage.why();
				this.voyage = null;
				this.sailed = true;
				this.refund(body);
				if (!this.paid.isEmpty() && this.clicker != null && !this.clicker.isRemoved()) {
					this.clicker.sendSystemMessage(net.minecraft.network.chat.Component.literal(
						"Your fare was put away before she sailed, so it cannot be handed back: ask whoever runs this ship."));
				}
				this.fail(level, body, why);
			}
		}
	}

	private boolean holdsPaid(LivingEntity body) {
		ItemStack held = body.getMainHandItem();
		return !this.paid.isEmpty() && ItemStack.isSameItemSameComponents(held, this.paid) && held.getCount() == this.paid.getCount();
	}

	/** She did not come for whoever called and paid from ashore: what they paid, still in hand, is theirs again. */
	private void refund(LivingEntity body) {
		if (this.clicker == null || this.clicker.isRemoved() || !this.holdsPaid(body)) return;
		ItemStack back = body.getMainHandItem().copy();
		body.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		this.paid = ItemStack.EMPTY;
		this.clicker.getInventory().placeItemBackInInventory(back, net.minecraft.util.Prediction.SERVER_ONLY);
	}

	private boolean homeIsOverseas(LivingEntity body) {
		return this.sailed && !body.blockPosition().closerThan(this.worker.home(), WALK_HOME_WITHIN);
	}

	// Clicks and horns: the lines under an on click or an on horn, run for the player who clicked or blew.

	/** Who clicked or blew the horn, while the lines that answer them run; null otherwise. */
	private net.minecraft.server.level.@Nullable ServerPlayer clicker;
	/** Whether it was a horn, so the clicker may be anywhere in earshot rather than at hand. */
	private boolean byHorn;

	/**
	 * A player right-clicked the worker: runs the first {@code on click} that matches what their hand
	 * holds, stopping the routine for it. False, and nothing done, when none matches, so the click is
	 * the game's own. True while already busy with another player's click: theirs is taken, not run.
	 */
	public boolean clicked(Program program, net.minecraft.server.level.ServerPlayer player) {
		int at = clickFor(program, player.getMainHandItem());
		if (at < 0) return false;
		if (this.engaged()) return true;
		if (program != this.running) this.adopt(program);
		this.answer(at, player, false);
		return true;
	}

	/**
	 * A player in earshot blew a horn: runs the first {@code on horn} that answers its instrument, as a
	 * click's lines are run. One blown while it answers somebody else, or is at sea, is not kept for after.
	 */
	void heard(net.minecraft.server.level.ServerPlayer blower, @Nullable String instrument) {
		if (this.running == null || this.engaged()) return;
		int at = hornFor(this.running, instrument);
		if (at >= 0) this.answer(at, blower, true);
	}

	LivingEntity body() {
		return this.worker.body();
	}

	/** Answering somebody, or on a voyage: nobody else may call it away. */
	private boolean engaged() {
		return this.clicker != null || this.voyage != null;
	}

	private void answer(int at, net.minecraft.server.level.ServerPlayer player, boolean byHorn) {
		this.stop();
		this.clicker = player;
		this.byHorn = byHorn;
		this.paid = ItemStack.EMPTY;
		this.started = true;
		this.jump(at + 1);
	}

	/** Where the {@code on horn} this instrument sets off is, the first that answers it; -1 for none. */
	static int hornFor(Program program, @Nullable String instrument) {
		for (int i = 0; i < program.steps().size(); i++) {
			if (program.steps().get(i) instanceof Step.OnHorn horn && horn.answers(instrument)) return i;
		}
		return -1;
	}

	private static boolean answersHorns(Program program) {
		for (Step step : program.steps()) if (step instanceof Step.OnHorn) return true;
		return false;
	}

	/** Where the {@code on click} a hand holding this runs is, the first that matches; -1 for none. */
	public static int clickFor(Program program, ItemStack held) {
		for (int i = 0; i < program.steps().size(); i++) {
			if (program.steps().get(i) instanceof Step.OnClick click && (click.with() == null || itemMatches(click.with(), held))) return i;
		}
		return -1;
	}

	/** Whether the program says what a click does: any {@code on click} at all. */
	public static boolean answersClicks(Program program) {
		for (Step step : program.steps()) if (step instanceof Step.OnClick) return true;
		return false;
	}

	/** The lines that answered somebody are over: back to the routine, from the top. */
	private void doneAnswering() {
		this.endAsking();
		this.clicker = null;
		this.jump(0);
		this.started = false;
	}

	/** Which ask the answer coming back is for: one walked away from, or overtaken, is not listened to. */
	private int asking;
	private static final int UNANSWERED = -2;
	private int answered = UNANSWERED;
	/** How long an ask waits for an answer, two minutes, and how far off its player may go and still be asked. */
	private static final int ASK_GIVE_UP = 2400;
	private static final double ASK_FAR = 8;

	/** Puts the question on the clicker's screen, then waits for the answer and goes on under the choice made. */
	private void ask(ServerLevel level, LivingEntity body, List<Step> steps, Step.Ask ask) {
		net.minecraft.server.level.ServerPlayer player = this.clicker;
		if (player == null || player.isRemoved()) {
			this.fail(level, body, "there was no one to ask: an ask goes under on click or on horn");
			return;
		}
		List<Integer> choices = new ArrayList<>();
		int end = this.partners[this.index];
		while (steps.get(end) instanceof Step.Choice) {
			choices.add(end);
			end = this.partners[end];
		}
		this.worker.stand();
		this.worker.lookAt(player);
		if (this.phase != Phase.ASK) {
			if (this.tooFarToAsk(level, body, player)) {
				this.jump(end + 1);
				return;
			}
			this.phase = Phase.ASK;
			this.ticks = 0;
			this.answered = UNANSWERED;
			int asked = ++this.asking;
			List<justfatlard.pandorical.api.DialogApi.Choice> buttons = new ArrayList<>();
			for (int at : choices) buttons.add(justfatlard.pandorical.api.DialogApi.Choice.of(((Step.Choice) steps.get(at)).label()));
			// Asked with nothing to choose, it is told: one button to say it was heard.
			if (buttons.isEmpty()) buttons.add(justfatlard.pandorical.api.DialogApi.Choice.of("OK"));
			PandoricalApi.dialogs().open(player, new justfatlard.pandorical.api.DialogApi.Dialog(body.getDisplayName().getString(), ask.text(), buttons),
				(who, index) -> {
					if (this.asking == asked) this.answered = index;
				});
			return;
		}
		if (this.answered == UNANSWERED) {
			if (++this.ticks > ASK_GIVE_UP || player.isRemoved() || player.level() != level || player.distanceTo(body) > ASK_FAR) {
				this.endAsking();
				this.jump(end + 1);
			}
			return;
		}
		int answer = this.answered;
		this.answered = UNANSWERED;
		this.asking++;
		this.jump(answer >= 0 && answer < choices.size() ? choices.get(answer) + 1 : end + 1);
	}

	/** As good as walked away already: a horn's blower across the water is not shown a screen to have it snatched back. */
	private boolean tooFarToAsk(ServerLevel level, LivingEntity body, net.minecraft.server.level.ServerPlayer player) {
		return player.level() != level || player.distanceTo(body) > ASK_FAR;
	}

	/**
	 * Opens a screen file for the clicker, then waits as an ask does: the choice naming the button pressed
	 * runs; a button no choice names, the screen closed or walked away from, goes on past the end.
	 */
	private void show(ServerLevel level, LivingEntity body, List<Step> steps, Step.Show show) {
		net.minecraft.server.level.ServerPlayer player = this.clicker;
		if (player == null || player.isRemoved()) {
			this.fail(level, body, "there was no one to show it to: a show goes under on click or on horn");
			return;
		}
		List<Integer> choices = new ArrayList<>();
		int end = this.partners[this.index];
		while (steps.get(end) instanceof Step.Choice) {
			choices.add(end);
			end = this.partners[end];
		}
		this.worker.stand();
		this.worker.lookAt(player);
		if (this.phase != Phase.ASK) {
			Identifier id = Identifier.parse(show.screen());
			if (!PandoricalApi.screenFiles().exists(id)) {
				this.fail(level, body, "no screen file is called " + id + ": it goes at data/" + id.getNamespace() + "/pandorical/screens/" + id.getPath() + ".json");
				return;
			}
			if (this.tooFarToAsk(level, body, player)) {
				this.jump(end + 1);
				return;
			}
			this.phase = Phase.ASK;
			this.ticks = 0;
			this.answered = UNANSWERED;
			this.pressed = null;
			int asked = ++this.asking;
			boolean shown = PandoricalApi.screenFiles().show(player, id, java.util.Map.of("worker", body.getDisplayName().getString()),
				(who, button) -> {
					if (this.asking != asked) return;
					this.pressed = button;
					this.answered = button == null ? justfatlard.pandorical.api.DialogApi.WALKED_AWAY : 0;
				});
			// A player whose client draws no screens is not shown one: the show is stepped over.
			if (!shown) {
				this.phase = Phase.FIND;
				this.asking++;
				this.jump(end + 1);
			}
			this.onScreenFile = shown;
			return;
		}
		if (this.answered == UNANSWERED) {
			if (++this.ticks > ASK_GIVE_UP || player.isRemoved() || player.level() != level || player.distanceTo(body) > ASK_FAR) {
				this.endAsking();
				this.jump(end + 1);
			}
			return;
		}
		String button = this.pressed;
		this.answered = UNANSWERED;
		this.pressed = null;
		this.asking++;
		this.onScreenFile = false;
		this.phase = Phase.FIND;
		int to = end + 1;
		if (button != null) {
			for (int at : choices) {
				if (((Step.Choice) steps.get(at)).label().equalsIgnoreCase(button)) {
					to = at + 1;
					break;
				}
			}
		}
		this.jump(to);
	}

	/** The button a shown screen's player pressed, and whether the wait in ASK is on a shown screen. */
	private @Nullable String pressed;
	private boolean onScreenFile;

	/** An ask still on its player's screen is taken off it, and its answer no longer listened for. */
	private void endAsking() {
		if (this.phase == Phase.TRADE) {
			this.trading++;
			this.traded = OPEN;
			this.phase = Phase.FIND;
			// Closed as refused: the provider gives back nothing it moved, and the callback puts the worker's own back.
			if (this.clicker != null) PandoricalApi.trades().close(this.clicker);
			return;
		}
		if (this.phase != Phase.ASK) return;
		this.asking++;
		this.answered = UNANSWERED;
		if (this.clicker != null) {
			if (this.onScreenFile) PandoricalApi.screenFiles().close(this.clicker);
			else PandoricalApi.dialogs().close(this.clicker);
		}
		this.onScreenFile = false;
	}

	/** What a step means by clicker: the player who clicked, near enough to hand things to. */
	private static final double HANDING = 3;

	/** Takes what the clicker holds into its own empty hand, or gives what it holds to them, once near enough. */
	private void withClicker(ServerLevel level, LivingEntity body, ItemMatch item, boolean taking, int count) {
		net.minecraft.server.level.ServerPlayer player = this.clicker;
		if (player == null || player.isRemoved() || player.level() != level) {
			this.fail(level, body, "there was no one who clicked to hand things to: clicker goes under on click or on horn");
			return;
		}
		if (this.phase == Phase.TRADE) {
			this.awaitTrade(level, body, player);
			return;
		}
		if (!this.reach(level, body, player)) return;
		this.worker.lookAt(player);
		body.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
		if (taking) {
			ItemStack held = player.getMainHandItem();
			if (!body.getMainHandItem().isEmpty()) {
				this.fail(level, body, "its hand was not empty to take with");
				return;
			}
			if (!this.matches(item, held)) {
				this.fail(level, body, "the player who clicked was not holding that");
				return;
			}
			if (held.getCount() < count) {
				this.fail(level, body, "the player who clicked was not holding " + count + " of that");
				return;
			}
			ItemStack taken = held.split(count == Step.Take.ALL ? held.getCount() : count);
			this.paid = taken.copy();
			this.worker.hold(taken);
		} else {
			ItemStack stack = body.getMainHandItem();
			if (stack.isEmpty() || !this.matches(item, stack)) {
				this.fail(level, body, "it was not holding what the step gives");
				return;
			}
			ItemStack given = stack.copy();
			body.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			// Where a trade screen is provided, offered there: the player sees what they are given and takes it.
			if (PandoricalApi.trades().available(player)) {
				int offered = this.beginTrade();
				PandoricalApi.trades().offer(player, body.getDisplayName(), List.of(given), accepted -> {
					if (!accepted) giveBack(body, given);
					if (this.trading == offered) this.traded = accepted ? TOOK : REFUSED;
				});
				return;
			}
			player.getInventory().placeItemBackInInventory(given, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		this.next();
	}

	/** Walks toward the player until near enough to hand things to: true once there. */
	private boolean reach(ServerLevel level, LivingEntity body, net.minecraft.server.level.ServerPlayer player) {
		if (body.distanceTo(player) <= HANDING) return true;
		if (this.phase != Phase.GO) {
			this.phase = Phase.GO;
			this.ticks = 0;
		}
		this.worker.walkToward(player);
		if (++this.ticks > WALK_GIVE_UP) this.fail(level, body, "it could not get to the player who clicked");
		return false;
	}

	/** Which offer or trade the outcome coming back is for: one walked away from is not listened to. */
	private int trading;
	private static final int OPEN = 0, TOOK = 1, REFUSED = 2;
	private int traded = OPEN;

	private int beginTrade() {
		this.phase = Phase.TRADE;
		this.ticks = 0;
		this.traded = OPEN;
		return ++this.trading;
	}

	/** Waits on the trade screen, as an ask waits on its dialog: taken goes on, refused or walked away from fails. */
	private void awaitTrade(ServerLevel level, LivingEntity body, net.minecraft.server.level.ServerPlayer player) {
		this.worker.stand();
		this.worker.lookAt(player);
		if (this.traded == OPEN) {
			if (++this.ticks > ASK_GIVE_UP || player.isRemoved() || player.level() != level || player.distanceTo(body) > ASK_FAR) {
				this.endAsking();
				this.fail(level, body, "the player who clicked walked away from the trade");
			}
			return;
		}
		boolean took = this.traded == TOOK;
		this.traded = OPEN;
		this.trading++;
		this.phase = Phase.FIND;
		if (took) this.next();
		else this.fail(level, body, "the player who clicked turned it down");
	}

	/** What a worker offered and was not given, back in its hand, or at its feet if the hand is full or it is gone. */
	private static void giveBack(LivingEntity body, ItemStack stack) {
		if (stack.isEmpty()) return;
		if (body.isAlive() && body.getMainHandItem().isEmpty()) body.setItemSlot(EquipmentSlot.MAINHAND, stack);
		else if (body.level() instanceof ServerLevel level) body.spawnAtLocation(level, stack);
	}

	/**
	 * Hands the clicker what it holds for a price: on a provided trade screen, where the player puts the
	 * price in and both accept; otherwise the price taken from the player's hand, as a shopkeeper's
	 * take and give would.
	 */
	private void trade(ServerLevel level, LivingEntity body, Step.Trade trade) {
		net.minecraft.server.level.ServerPlayer player = this.clicker;
		if (player == null || player.isRemoved() || player.level() != level) {
			this.fail(level, body, "there was no one who clicked to trade with: a trade goes under on click or on horn");
			return;
		}
		if (this.phase == Phase.TRADE) {
			this.awaitTrade(level, body, player);
			return;
		}
		if (!this.reach(level, body, player)) return;
		this.worker.lookAt(player);
		ItemStack stack = body.getMainHandItem();
		if (!this.matches(trade.gives(), stack)) {
			this.fail(level, body, "it was not holding what it trades");
			return;
		}
		ItemStack gives = stack.copy();
		if (PandoricalApi.trades().available(player)) {
			body.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			int offered = this.beginTrade();
			PandoricalApi.trades().trade(player, body.getDisplayName(), List.of(gives), price(trade),
				put -> paid(put, trade) >= trade.count(),
				put -> {
					if (put == null) giveBack(body, gives);
					else keep(body, player, put, trade);
					if (this.trading == offered) this.traded = put == null ? REFUSED : TOOK;
				});
			return;
		}
		ItemStack held = player.getMainHandItem();
		if (!this.matches(trade.wants(), held) || held.getCount() < trade.count()) {
			this.fail(level, body, "the player who clicked was not holding " + price(trade).getString());
			return;
		}
		body.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
		ItemStack price = held.split(trade.count());
		body.setItemSlot(EquipmentSlot.MAINHAND, price);
		player.getInventory().placeItemBackInInventory(gives, net.minecraft.util.Prediction.SERVER_ONLY);
		this.next();
	}

	/** How many of what the trade asks for are among what the player put in. */
	private static int paid(List<ItemStack> put, Step.Trade trade) {
		int count = 0;
		for (ItemStack stack : put) if (itemMatches(trade.wants(), stack)) count += stack.getCount();
		return count;
	}

	/** The price, kept in the worker's hand; anything put in past it handed back to the player. */
	private static void keep(LivingEntity body, net.minecraft.server.level.ServerPlayer player, List<ItemStack> put, Step.Trade trade) {
		int needed = trade.count();
		ItemStack kept = ItemStack.EMPTY;
		List<ItemStack> back = new ArrayList<>();
		for (ItemStack stack : put) {
			ItemStack rest = stack.copy();
			if (needed > 0 && itemMatches(trade.wants(), rest) && (kept.isEmpty() || ItemStack.isSameItemSameComponents(kept, rest))) {
				int take = Math.min(needed, rest.getCount());
				ItemStack taken = rest.split(take);
				if (kept.isEmpty()) kept = taken;
				else kept.grow(take);
				needed -= take;
			}
			if (!rest.isEmpty()) back.add(rest);
		}
		giveBack(body, kept);
		for (ItemStack stack : back) {
			if (!player.isRemoved()) player.getInventory().placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY);
			else giveBack(body, stack);
		}
	}

	/** What a trade asks for, as the player reads it. */
	private static net.minecraft.network.chat.Component price(Step.Trade trade) {
		net.minecraft.network.chat.MutableComponent out = net.minecraft.network.chat.Component.literal(trade.count() + " ");
		ItemMatch wants = trade.wants();
		Identifier id = wants.isAny() || wants.tag() ? null : Identifier.tryParse(wants.id());
		Optional<Item> item = id == null ? Optional.empty() : BuiltInRegistries.ITEM.getOptional(id);
		return item.isPresent() ? out.append(new ItemStack(item.get()).getHoverName()) : out.append(wants.toString());
	}

	/** Takes up a program as the one it runs, from its top. */
	private void adopt(Program program) {
		this.running = program;
		this.partners = Program.partners(program.steps());
		this.index = 0;
		this.started = false;
		this.wasPowered = null;
		this.pulsed = false;
		this.triggerAt = null;
		this.triggerFound = Long.MIN_VALUE;
		if (answersHorns(program)) Horns.listen(this);
		else Horns.deaf(this);
	}

	/** One tick of the program; while {@link #awaitsWorker()}, the worker's own. */
	public void tick(ServerLevel level, Program program) {
		LivingEntity body = this.worker.body();
		if (program != this.running) {
			this.quit();
			this.adopt(program);
		}
		boolean triggered = this.watch(level, body, program.trigger());
		if (this.phase == Phase.PUT_BACK) {
			this.putBack(level, body);
			return;
		}
		if (this.phase == Phase.HOME) {
			this.goHome(level, body);
			return;
		}
		if (this.index >= program.steps().size()) {
			this.index = 0;
			this.started = false;
			this.phase = Phase.REST;
			this.ticks = BETWEEN_RUNS;
		}
		if (this.phase == Phase.REST) {
			this.worker.stand();
			if (--this.ticks <= 0) this.phase = Phase.FIND;
			return;
		}
		if (!this.started) {
			if (!triggered) {
				this.worker.stand();
				return;
			}
			this.started = true;
			this.pulsed = false;
		}

		Step step = program.steps().get(this.index);
		if (this.worker.handles(step)) return;
		switch (step) {
			case Step.Wait wait -> this.waitFor(body, wait.ticks());
			case Step.Look look -> this.look(level, body, look.at());
			case Step.Say say -> {
				if (this.worker.say(say.text())) this.next();
				else this.fail(level, body, "it cannot speak");
			}
			case Step.Sort sort -> this.fail(level, body, "this worker does not sort");
			case Step.Statue statue -> this.fail(level, body, "this worker does not become a statue");
			case Step.Attack attack -> this.attack(level, body, attack.who());
			case Step.Take take when take.from() instanceof Target.Clicker -> this.withClicker(level, body, take.item(), true, take.count());
			case Step.Put put when put.into() instanceof Target.Clicker -> this.withClicker(level, body, put.item(), false, Step.Take.ALL);
			case Step.Sail sail -> this.sail(level, body, sail.to());
			case Step.Trade trade -> this.trade(level, body, trade);
			case Step.Take take -> this.atContainer(level, body, take.from(), take.item(), true);
			case Step.Put put -> this.atContainer(level, body, put.into(), put.item(), false);
			case Step.UseOn useOn -> this.useOn(level, body, useOn.who());
			case Step.Use use -> this.atBlock(level, body, use.at(), this::use);
			case Step.Place place -> this.atBlock(level, body, place.at(), this::place);
			case Step.Throw toss -> this.atBlock(level, body, toss.toward(), this::toss);
			case Step.PlaceOn on -> this.placeOn(level, body, on.on());
			case Step.PickUp pick -> this.pickUp(level, body, pick.item(), pick.near());
			case Step.Walk walk -> this.walk(level, body, walk.to());
			case Step.Break smash -> this.breaking(level, body, smash.at());
			case Step.Repeat repeat -> {
				this.repeats.put(this.index, repeat.times());
				this.next();
			}
			case Step.If check -> {
				// Not holding: on past the else, or past the end with none.
				if (this.holds(level, body, check.condition())) this.next();
				else this.jump(this.partners[this.index] + 1);
			}
			// Reached at the end of an if's lines that ran: past its end.
			case Step.Else otherwise -> this.jump(this.partners[this.index] + 1);
			// The routine steps over the lines that answer a player; an answer starts under them, never here.
			case Step.On on -> this.jump(this.partners[this.index] + 1);
			case Step.Ask ask -> this.ask(level, body, program.steps(), ask);
			case Step.Show show -> this.show(level, body, program.steps(), show);
			// Reached at the end of a chosen answer's lines: past the ask's end.
			case Step.Choice choice -> {
				int end = this.index;
				while (program.steps().get(end) instanceof Step.Choice) end = this.partners[end];
				this.jump(end + 1);
			}
			case Step.End end when program.steps().get(this.partners[this.index]) instanceof Step.On -> this.doneAnswering();
			case Step.End end -> {
				int opener = this.partners[this.index];
				int left = program.steps().get(opener) instanceof Step.Repeat ? this.repeats.merge(opener, -1, Integer::sum) : 0;
				if (left > 0) this.jump(opener + 1);
				else this.next();
			}
		}
	}

	private boolean holds(ServerLevel level, LivingEntity body, Condition condition) {
		return switch (condition) {
			case Condition.Not not -> !this.holds(level, body, not.inner());
			case Condition.Holding holding -> this.matches(holding.item(), body.getMainHandItem())
				&& body.getMainHandItem().getCount() >= holding.count();
			case Condition.ClickerHolding holding -> this.clicker != null && this.matches(holding.item(), this.clicker.getMainHandItem())
				&& this.clicker.getMainHandItem().getCount() >= holding.count();
			case Condition.Powered powered -> this.findWhere(level, body, powered.at(), pos -> poweredAt(level, pos)) != null;
			case Condition.Power power -> this.findWhere(level, body, power.at(), pos -> signal(level, pos) > power.above()) != null;
			case Condition.Has has -> this.find(level, body, has.at(), state -> true, (container, pos) ->
				this.mayLook(level, body, pos) && this.count(container, has.item()) >= has.count()) != null;
			case Condition.Is is -> {
				Predicate<BlockState> block = blockMatcher(is.block());
				yield block != null && this.findWhere(level, body, is.at(), pos -> block.test(level.getBlockState(pos))) != null;
			}
			case Condition.IsState state -> switch (state.state()) {
				case "grown" -> this.findWhere(level, body, state.at(), pos -> grown(level.getBlockState(pos))) != null;
				case "open" -> this.findWhere(level, body, state.at(), pos -> level.getBlockState(pos).hasProperty(BlockStateProperties.OPEN)
					&& level.getBlockState(pos).getValue(BlockStateProperties.OPEN)) != null;
				case "full" -> this.find(level, body, state.at(), any -> true, (container, pos) -> this.mayLook(level, body, pos) && full(container)) != null;
				default -> this.find(level, body, state.at(), any -> true, (container, pos) -> this.mayLook(level, body, pos) && container.isEmpty()) != null;
			};
			// Anything on the ground counts, to be picked up or not: a question of what is there.
			case Condition.ItemsNear items -> this.findWhere(level, body, items.at(), pos ->
				!level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(ITEMS_AROUND), ItemEntity::isAlive).isEmpty()) != null;
			case Condition.Near near -> this.someoneNear(level, body, near.who());
			case Condition.Word word -> switch (word.word()) {
				case "day" -> level.isBrightOutside();
				case "night" -> level.isDarkOutside();
				case "raining" -> level.isRaining();
				case "hurt" -> body.getHealth() < body.getMaxHealth();
				default -> this.worker.is(word.word());
			};
		};
	}

	/** Looking in a container is opening it, as far as whose it is goes. */
	private boolean mayLook(ServerLevel level, LivingEntity body, BlockPos pos) {
		return rights().mayOpenContainer(level, this.worker.owner(), pos, level.getBlockState(pos), level.getBlockEntity(pos));
	}

	private int count(Container container, ItemMatch item) {
		int count = 0;
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack stack = container.getItem(slot);
			if (this.matches(item, stack)) count += stack.getCount();
		}
		return count;
	}

	private static boolean full(Container container) {
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack stack = container.getItem(slot);
			if (stack.isEmpty() || stack.getCount() < Math.min(stack.getMaxStackSize(), container.getMaxStackSize())) return false;
		}
		return true;
	}

	/** A crop, berry bush, wart or the like at the last of its ages. A block with no age is never grown. */
	private static boolean grown(BlockState state) {
		for (Property<?> property : state.getProperties()) {
			if (property instanceof IntegerProperty age && property.getName().equals("age")) {
				return state.getValue(age).equals(age.getPossibleValues().stream().max(Integer::compare).orElse(0));
			}
		}
		return false;
	}

	/** What a comparator puts out, a wire carries, or a comparator would read off the block; else the power reaching it. */
	private static int signal(ServerLevel level, BlockPos pos) {
		if (!level.isLoaded(pos)) return 0;
		BlockState state = level.getBlockState(pos);
		if (level.getBlockEntity(pos) instanceof ComparatorBlockEntity comparator) return comparator.getOutputSignal();
		if (state.hasProperty(BlockStateProperties.POWER)) return state.getValue(BlockStateProperties.POWER);
		if (state.hasAnalogOutputSignal()) return state.getAnalogOutputSignal(level, pos, Direction.UP);
		return level.getBestNeighborSignal(pos);
	}

	/** {@code player}: any player; a mob's id or #tag: one of those; anything else: the player by that name. */
	private boolean someoneNear(ServerLevel level, LivingEntity body, String who) {
		return !level.getEntitiesOfClass(Entity.class, body.getBoundingBox().inflate(NEAR), whoMatches(body, who)).isEmpty();
	}

	/** Who a word means: any player, a mob's id or tag, or else a player of that name. */
	private static java.util.function.Predicate<Entity> whoMatches(LivingEntity body, String who) {
		if (who.contains(",")) {
			java.util.function.Predicate<Entity> any = entity -> false;
			for (String one : who.split(",")) any = any.or(whoMatches(body, one));
			return any;
		}
		if (who.equals("player")) return entity -> entity instanceof Player player && !player.isSpectator();
		// Any hostile mob, which no one tag of the game's names: zombies, skeletons, spiders, creepers, slimes and the rest.
		if (who.equals("monster")) return entity -> entity != body && entity instanceof net.minecraft.world.entity.monster.Enemy;
		boolean tag = who.startsWith("#");
		Identifier id = Identifier.tryParse(tag ? who.substring(1) : who.contains(":") ? who : "minecraft:" + who);
		if (id != null && tag) {
			TagKey<EntityType<?>> kind = TagKey.create(Registries.ENTITY_TYPE, id);
			return entity -> entity != body && entity.typeHolder().is(kind);
		}
		Optional<EntityType<?>> type = id == null ? Optional.empty() : BuiltInRegistries.ENTITY_TYPE.getOptional(id);
		if (type.isPresent()) return entity -> entity != body && entity.getType() == type.get();
		return entity -> entity instanceof Player player && player.getGameProfile().name().equalsIgnoreCase(who);
	}

	private void waitFor(LivingEntity body, int total) {
		if (this.phase != Phase.WAIT) {
			this.phase = Phase.WAIT;
			this.ticks = total;
		}
		this.worker.stand();
		if (--this.ticks <= 0) this.next();
	}

	// Blocks acted on in one go: use, place, throw.

	private interface Act {
		boolean apply(ServerLevel level, LivingEntity body, BlockPos pos, BlockState state);
	}

	private void atBlock(ServerLevel level, LivingEntity body, Target target, Act act) {
		BlockPos pos = this.arrive(level, body, target, state -> true);
		if (pos == null) return;
		BlockState state = level.getBlockState(pos);
		body.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
		if (act.apply(level, body, pos, state)) this.next();
		else this.fail(level, body, "that block is not one this step works");
	}

	/** What a hand's use does to the block: a button already down stays down, as it does for a player. */
	private boolean use(ServerLevel level, LivingEntity body, BlockPos pos, BlockState state) {
		return switch (state.getBlock()) {
			case ButtonBlock button -> {
				if (!state.getValue(ButtonBlock.POWERED)) button.press(state, level, pos, null);
				yield true;
			}
			case LeverBlock lever -> {
				lever.pull(state, level, pos, null);
				yield true;
			}
			// Opened and shut as a hand does, so a program can open the way to what it works and shut it after. Iron
			// ones answer redstone only, for a body as for anyone; a door locked against its owner it may shut, not open.
			case net.minecraft.world.level.block.DoorBlock door -> (state.getValue(net.minecraft.world.level.block.DoorBlock.OPEN)
				|| rights().mayOpenDoor(level, this.worker.owner(), pos, state)) && byHand(level, body, pos, state);
			case net.minecraft.world.level.block.FenceGateBlock gate -> byHand(level, body, pos, state);
			case net.minecraft.world.level.block.TrapDoorBlock trapdoor -> byHand(level, body, pos, state);
			default -> !body.getMainHandItem().isEmpty() && this.withTool(level, body, player ->
				player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
					new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false))).consumesAction());
		};
	}

	/** The block's own answer to an empty hand, from a stand-in player where the body stands, facing as it faces. */
	private static boolean byHand(ServerLevel level, LivingEntity body, BlockPos pos, BlockState state) {
		FakePlayer player = FakePlayer.get(level);
		player.snapTo(body.getX(), body.getY(), body.getZ(), body.getYRot(), body.getXRot());
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		return state.useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)).consumesAction();
	}

	/**
	 * Uses what the body holds through a stand-in player at the body, as the game's own items and mobs
	 * only answer a player: it goes into that player's hand, and back to the body's however it came out,
	 * worn, used up or turned into something else (a bucket filled with milk).
	 */
	private boolean withTool(ServerLevel level, LivingEntity body, java.util.function.Predicate<Player> act) {
		FakePlayer player = FakePlayer.get(level);
		player.snapTo(body.getX(), body.getY(), body.getZ(), body.getYRot(), body.getXRot());
		player.setItemInHand(InteractionHand.MAIN_HAND, body.getMainHandItem());
		boolean done;
		try {
			done = act.test(player);
		} finally {
			body.setItemSlot(EquipmentSlot.MAINHAND, player.getMainHandItem());
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		}
		body.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
		return done;
	}

	/** How close it comes to a creature to use its tool on it. */
	private static final double TOUCH = 1.8;

	/** Walks to the nearest matching creature what it holds would do something to, and uses it on it. */
	private void useOn(ServerLevel level, LivingEntity body, String who) {
		ItemStack tool = body.getMainHandItem();
		if (tool.isEmpty()) {
			this.fail(level, body, "it was holding nothing to use");
			return;
		}
		java.util.function.Predicate<Entity> kind = whoMatches(body, who);
		Entity target = level.getEntitiesOfClass(Entity.class, body.getBoundingBox().inflate(NEAREST_ACROSS, NEAREST_UP, NEAREST_ACROSS), entity -> kind.test(entity)
				&& !(entity instanceof Player) && !(entity instanceof Shearable shearable && tool.is(Items.SHEARS) && !shearable.readyForShearing()))
			.stream().min(java.util.Comparator.comparingDouble(entity -> body.distanceToSqr(entity))).orElse(null);
		// None to use it on, every sheep shorn, is a farm waiting, not a fault: on, as pick up goes on with nothing lying.
		if (target == null) {
			this.next();
			return;
		}
		if (body.distanceTo(target) > TOUCH) {
			if (this.phase != Phase.GO) {
				this.phase = Phase.GO;
				this.ticks = 0;
			}
			// Right up to it: close enough by blocks, a block beside its block, can still be farther than a touch,
			// and the walk would stop there for good.
			this.worker.walkToward(target);
			if (++this.ticks > WALK_GIVE_UP) this.fail(level, body, "it could not get to the " + who);
			return;
		}
		this.phase = Phase.FIND;
		if (this.withTool(level, body, player -> player.interactOn(target, InteractionHand.MAIN_HAND, new Vec3(0, target.getBbHeight() / 2, 0)).consumesAction())) this.next();
		else this.fail(level, body, "what it holds did nothing to the " + who);
	}

	/** What it is fighting, kept from the step's start until it is dead or gone. */
	private @Nullable LivingEntity fighting;
	/** Ticks to the next swing: a sword's own pace, about a swing every 0.6 seconds. */
	private int swingIn;
	private static final int SWING_EVERY = 12;

	/**
	 * Picks the nearest of a kind as the step starts and fights it: walks to it, follows it, and hits it
	 * with what it holds each time a swing comes round, until it is dead or out of range. With none near,
	 * it goes on, as a step with nothing to do does.
	 */
	private void attack(ServerLevel level, LivingEntity body, String who) {
		if (this.phase == Phase.FIND) {
			java.util.function.Predicate<Entity> kind = whoMatches(body, who);
			this.fighting = level.getEntitiesOfClass(LivingEntity.class, body.getBoundingBox().inflate(NEAREST_ACROSS, NEAREST_UP, NEAREST_ACROSS),
					entity -> kind.test(entity) && fightable(body, entity))
				.stream().min(java.util.Comparator.comparingDouble(entity -> body.distanceToSqr(entity))).orElse(null);
			if (this.fighting == null) {
				this.next();
				return;
			}
			this.phase = Phase.GO;
			this.ticks = 0;
			this.swingIn = 0;
		}
		LivingEntity target = this.fighting;
		if (target == null || !target.isAlive() || target.level() != level
				|| Math.abs(target.getX() - body.getX()) > NEAREST_ACROSS || Math.abs(target.getZ() - body.getZ()) > NEAREST_ACROSS
				|| Math.abs(target.getY() - body.getY()) > NEAREST_UP) {
			this.next();
			return;
		}
		this.worker.lookAt(target);
		if (--this.swingIn > 0 && body.distanceTo(target) <= TOUCH) return;
		if (body.distanceTo(target) > TOUCH) {
			this.worker.walkToward(target);
			if (++this.ticks > WALK_GIVE_UP) this.fail(level, body, "it could not get to the " + who);
			return;
		}
		this.ticks = 0;
		this.worker.stand();
		this.swingIn = SWING_EVERY;
		this.withTool(level, body, player -> strike(player, target));
		// Hit, it turns on what hit it, which a stand-in player is not there to be.
		if (target.isAlive() && target instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() == null && mob.canAttack(body)) mob.setTarget(body);
	}

	/** Not a player, not the worker, and nobody's pet: a program fights mobs that belong to no one. */
	private static boolean fightable(LivingEntity body, LivingEntity entity) {
		return entity != body && entity.isAlive() && !(entity instanceof Player) && entity.isAttackable() && !entity.isInvulnerable()
			&& !(entity instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getOwnerReference() != null);
	}

	/**
	 * The game's own swing, from the stand-in player holding what the body holds: the weapon's damage and
	 * enchantments, its wear, and the protections of whatever is hit, as for a player. A stand-in never
	 * ticks, so its swing is charged and the weapon's damage put on it by hand, and taken off after. It is
	 * never on the ground, so its swing never sweeps into whoever stands beside.
	 */
	private static boolean strike(Player player, LivingEntity target) {
		ItemStack weapon = player.getMainHandItem();
		List<net.minecraft.world.entity.ai.attributes.AttributeInstance> touched = new ArrayList<>();
		List<Identifier> added = new ArrayList<>();
		weapon.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			net.minecraft.world.entity.ai.attributes.AttributeInstance instance = player.getAttribute(attribute);
			if (instance != null && !instance.hasModifier(modifier.id())) {
				instance.addTransientModifier(modifier);
				touched.add(instance);
				added.add(modifier.id());
			}
		});
		player.setOnGround(false);
		((justfatlard.pandorical.mixin.AttackChargeAccessor) player).pandorical$setAttackStrengthTicker(1000);
		try {
			player.attack(target);
		} finally {
			for (int i = 0; i < touched.size(); i++) touched.get(i).removeModifier(added.get(i));
		}
		return true;
	}

	private boolean place(ServerLevel level, LivingEntity body, BlockPos pos, BlockState state) {
		return Tool.place(level, body.getMainHandItem(), pos, body.getBoundingBox());
	}

	/**
	 * The empty space on top of a block, found once as the step starts: the block it names, or the nearest
	 * of its kind, with room above it. Then placed into as {@code place} places.
	 */
	private void placeOn(ServerLevel level, LivingEntity body, Target on) {
		if (this.phase == Phase.FIND) {
			// Not where it stands, for a block it would be inside; a seed or a sapling, nothing to stand in, may go
			// there: it has often just walked onto that farmland for the seeds lying on it.
			boolean solid = body.getMainHandItem().getItem() instanceof net.minecraft.world.item.BlockItem item
				&& !item.getBlock().defaultBlockState().getCollisionShape(level, body.blockPosition()).isEmpty();
			BlockPos ground = this.findWhere(level, body, on, pos -> !level.getBlockState(pos).isAir()
				&& level.getBlockState(pos.above()).canBeReplaced() && !(solid && body.getBoundingBox().intersects(new AABB(pos.above()))));
			BlockPos spot = ground == null ? null : ground.above();
			if (spot == null || !Reach.canGetTo(level, this.worker, spot, level.getBlockState(spot))) {
				this.fail(level, body, "it found no open top of that block, or no way to one");
				return;
			}
			this.at = spot;
			this.phase = Phase.GO;
			this.ticks = 0;
		}
		BlockPos pos = this.at;
		BlockState state = level.getBlockState(pos);
		if (Reach.canWork(level, body, pos, state)) {
			body.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
			if (this.place(level, body, pos, state)) this.next();
			else this.fail(level, body, "what it holds will not go there");
			return;
		}
		this.worker.walkToward(pos);
		if (++this.ticks > WALK_GIVE_UP) this.fail(level, body, "it could not get to where the step works");
	}

	private @Nullable ItemEntity goingFor;

	/** How far around a place {@code pick up} and {@code items near} look for items on the ground. */
	private static final double ITEMS_AROUND = 3;

	/**
	 * Items on the ground around a place that match, those just dropped included: wool off a sheep a moment
	 * ago may not be picked up for half a second, and is still what the step is there for. Ones never to be
	 * picked up, whose delay is all but forever, are left alone.
	 */
	private List<ItemEntity> lying(ServerLevel level, BlockPos pos, ItemMatch item) {
		return this.lying(level, new AABB(pos).inflate(ITEMS_AROUND), item);
	}

	private List<ItemEntity> lying(ServerLevel level, AABB around, ItemMatch item) {
		return level.getEntitiesOfClass(ItemEntity.class, around,
			lying -> lying.isAlive() && ((justfatlard.pandorical.mixin.ItemEntityAccessor) lying).pandorical$pickupDelay() <= SETTLING
				&& this.matches(item, lying.getItem()));
	}

	/** Longer than this, an item's pick-up delay is not one of just being dropped. */
	private static final int SETTLING = 40;

	/**
	 * Walks to each matching item around the place, nearest first, and takes it into its hand, until none
	 * is left or the hand takes no more. Nothing there is nothing to do: the step is done, so a loop can
	 * gather whatever happens to have fallen.
	 */
	private void pickUp(ServerLevel level, LivingEntity body, ItemMatch item, @Nullable Target near) {
		if (this.phase == Phase.FIND) {
			BlockPos around = near == null ? body.blockPosition() : this.findWhere(level, body, near, pos -> !this.lying(level, pos, item).isEmpty());
			if (around == null) {
				this.next();
				return;
			}
			this.at = around;
			this.phase = Phase.GO;
			this.ticks = 0;
		}
		ItemStack held = body.getMainHandItem();
		// With no place, as far as nearest looks, around where it stood when the step began.
		AABB box = near == null ? new AABB(this.at).inflate(NEAREST_ACROSS, NEAREST_UP, NEAREST_ACROSS) : new AABB(this.at).inflate(ITEMS_AROUND);
		List<ItemEntity> fits = this.lying(level, box, item).stream()
			.filter(lying -> held.isEmpty() || ItemStack.isSameItemSameComponents(held, lying.getItem()) && held.getCount() < held.getMaxStackSize())
			.toList();
		// The one it is going for, while it is still there to have; else the nearest it can get to, looked for afresh.
		ItemEntity nearest = this.goingFor != null && fits.contains(this.goingFor) ? this.goingFor : fits.stream()
			.sorted(java.util.Comparator.comparingDouble(lying -> body.distanceToSqr(lying))).limit(MOST_TRIED)
			.filter(lying -> Reach.canGetTo(level, this.worker, lying.blockPosition(), level.getBlockState(lying.blockPosition())))
			.findFirst().orElse(null);
		this.goingFor = nearest;
		if (nearest == null) {
			this.next();
			return;
		}
		// A mob's own reach for items, a block out from its body: one lying under a sheep is still in reach beside it.
		if (body.getBoundingBox().inflate(1.0, 0.5, 1.0).intersects(nearest.getBoundingBox())) {
			if (nearest.hasPickUpDelay()) {
				// Beside it, until it settles.
				this.worker.stand();
				if (++this.ticks > WALK_GIVE_UP) this.fail(level, body, "it could not get to the items");
				return;
			}
			ItemStack lying = nearest.getItem();
			int before = lying.getCount();
			ItemStack left = Reach.intoHand(this.worker, lying.copy());
			body.take(nearest, before - left.getCount());
			if (left.isEmpty()) nearest.discard();
			else nearest.setItem(left);
			this.ticks = 0;
			return;
		}
		this.worker.walkToward(nearest.blockPosition());
		if (++this.ticks > WALK_GIVE_UP) this.fail(level, body, "it could not get to the items");
	}

	/** An empty hand throws nothing and is done, as the drop key with nothing held does nothing. */
	private boolean toss(ServerLevel level, LivingEntity body, BlockPos pos, BlockState state) {
		Reach.toss(level, body, body.getMainHandItem(), pos);
		body.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		return true;
	}

	// Breaking, over as many ticks as a copper pickaxe takes.

	private void breaking(ServerLevel level, LivingEntity body, Target target) {
		if (this.phase != Phase.BREAK) {
			BlockPos pos = this.arrive(level, body, target, state -> !state.isAir());
			if (pos == null) return;
			BlockState state = level.getBlockState(pos);
			if (!Tool.canBreak(state, level, pos) || !rights().mayBreak(level, this.worker.owner(), pos, state)) {
				this.fail(level, body, "it may not break that block");
				return;
			}
			this.phase = Phase.BREAK;
			this.broken = 0F;
			this.ticks = 0;
		}
		BlockPos pos = this.at;
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			// Somebody else broke it first: what the step wanted is done.
			this.clearCracks(body);
			this.next();
			return;
		}
		if (!Reach.canWork(level, body, pos, state)) {
			this.fail(level, body, "it could no longer reach the block it was breaking");
			return;
		}
		this.worker.lookAt(pos);
		this.worker.stand();
		if (this.ticks++ % 5 == 0) body.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);

		this.broken += Tool.progressPerTick(level, pos, state, body.getMainHandItem()) * Tool.haste(body);
		if (this.broken < 1F) {
			level.destroyBlockProgress(body.getId(), pos, (int) (this.broken * 10F));
			return;
		}
		this.phase = Phase.FIND;
		// Into its hand, where they go with what is there; beside the block, held by a tool or anything else.
		for (ItemStack drop : Tool.breakBlock(level, pos, body, body.getMainHandItem(), body)) {
			ItemStack left = Reach.intoHand(this.worker, drop);
			if (!left.isEmpty()) Block.popResource(level, pos, left);
		}
		this.next();
	}

	private void clearCracks(LivingEntity body) {
		if (this.phase == Phase.BREAK && this.at != null && body.level() instanceof ServerLevel level) {
			level.destroyBlockProgress(body.getId(), this.at, -1);
		}
	}

	// Containers: take and put, with vanilla's lid and animations.

	private void atContainer(ServerLevel level, LivingEntity body, Target target, ItemMatch item, boolean taking) {
		if (this.phase != Phase.OPEN) {
			if (taking && !body.getMainHandItem().isEmpty()) {
				this.fail(level, body, "its hand was not empty to take with");
				return;
			}
			if (!taking && (body.getMainHandItem().isEmpty() || !this.matches(item, body.getMainHandItem()))) {
				this.fail(level, body, "it was not holding what the step puts");
				return;
			}
			Predicate<ItemStack> wanted = stack -> this.matches(item, stack);
			BlockPos pos = this.arrive(level, body, target, state -> true, (container, there) ->
				rights().mayOpenContainer(level, this.worker.owner(), there, level.getBlockState(there), level.getBlockEntity(there))
					&& (taking ? Containers.firstSlot(container, wanted) >= 0 : hasRoomFor(container, body.getMainHandItem())));
			if (pos == null) return;
			BlockEntity blockEntity = level.getBlockEntity(pos);
			TransportItemTarget opened = blockEntity == null ? null : TransportItemTarget.tryCreatePossibleTarget(blockEntity, level);
			if (opened == null || !rights().mayOpenContainer(level, this.worker.owner(), pos, opened.state(), blockEntity)) {
				this.fail(level, body, "it may not open that container");
				return;
			}
			this.opened = opened;
			this.phase = Phase.OPEN;
			this.ticks = 1;
			boolean willDo = taking ? Containers.firstSlot(opened.getBlockEntityContainer(level), wanted) >= 0 : hasRoomFor(opened.getBlockEntityContainer(level), body.getMainHandItem());
			this.showing = taking
				? willDo ? ContainerInteractionState.PICKUP_ITEM : ContainerInteractionState.PICKUP_NO_ITEM
				: willDo ? ContainerInteractionState.PLACE_ITEM : ContainerInteractionState.PLACE_NO_ITEM;
		}

		TransportItemTarget opened = this.opened;
		if (!Reach.inReach(level, opened.pos(), opened.state(), body.getBoundingBox().inflate(1.0))) {
			this.fail(level, body, "it was moved away from the container");
			return;
		}
		this.worker.lookAt(opened.pos());
		this.worker.stand();
		if (this.showing != null) this.worker.showOpen(opened, this.showing, this.ticks);
		if (this.ticks++ < OPEN_TICKS) return;

		Container container = opened.getBlockEntityContainer(level);
		boolean done;
		if (taking) {
			int slot = Containers.firstSlot(container, stack -> this.matches(item, stack));
			done = slot >= 0;
			if (done) {
				this.worker.hold(Containers.takeWhole(container, slot));
				this.takenFrom = opened.pos();
			}
		} else {
			ItemStack left = Containers.insert(container, body.getMainHandItem());
			body.setItemSlot(EquipmentSlot.MAINHAND, left);
			done = left.isEmpty();
		}
		this.closeLid(body);
		if (done) this.next();
		else this.fail(level, body, "the container did not have it, or had no room");
	}

	private static boolean hasRoomFor(Container container, ItemStack stack) {
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack there = container.getItem(slot);
			if (!container.canPlaceItem(slot, stack)) continue;
			if (there.isEmpty()) return true;
			if (ItemStack.isSameItemSameComponents(there, stack) && there.getCount() < Containers.limit(container, there)) return true;
		}
		return false;
	}

	private void closeLid(LivingEntity body) {
		TransportItemTarget opened = this.opened;
		if (opened != null && body instanceof net.minecraft.world.entity.ContainerUser user
			&& opened.getBlockEntityContainer(body.level()).getEntitiesWithContainerOpen().contains(user)) opened.getBlockEntityContainer(body.level()).stopOpen(user);
		this.worker.closed();
		this.opened = null;
		this.showing = null;
	}

	// Walking.

	private void walk(ServerLevel level, LivingEntity body, Target target) {
		if (this.phase == Phase.FIND) {
			BlockPos pos = this.find(level, body, target, state -> true, null);
			if (pos == null) {
				this.fail(level, body, "there was nowhere to walk to");
				return;
			}
			this.at = pos;
			this.phase = Phase.GO;
			this.ticks = 0;
		}
		BlockPos pos = this.at;
		if (this.standsAt(level, body, pos)) {
			this.next();
			return;
		}
		this.worker.walkToward(pos);
		if (++this.ticks > WALK_GIVE_UP) this.fail(level, body, "it could not walk there");
	}

	/** At a block with nothing to stand on, such as a pressure plate, it stands in it; at a solid one, beside it. */
	private boolean standsAt(ServerLevel level, LivingEntity body, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getCollisionShape(level, pos).isEmpty()) return body.blockPosition().equals(pos);
		return Reach.inReach(level, pos, state, body.getBoundingBox());
	}

	// Finding and reaching where a step acts.

	private @Nullable BlockPos arrive(ServerLevel level, LivingEntity body, Target target, Predicate<BlockState> usable) {
		return this.arrive(level, body, target, usable, null);
	}

	private interface ContainerCheck {
		boolean test(Container container, BlockPos pos);
	}

	/**
	 * Walks the worker to where it can work the step's block. Returns the block once it can, or null
	 * while it is still on its way (or after failing the run).
	 */
	private @Nullable BlockPos arrive(ServerLevel level, LivingEntity body, Target target, Predicate<BlockState> usable,
			@Nullable ContainerCheck container) {
		if (this.phase == Phase.FIND) {
			BlockPos pos = this.find(level, body, target, usable, container);
			if (pos == null || !Reach.canGetTo(level, this.worker, pos, level.getBlockState(pos))) {
				this.fail(level, body, "it found nothing to work, or no way to it");
				return null;
			}
			this.at = pos;
			this.phase = Phase.GO;
			this.ticks = 0;
		}
		BlockPos pos = this.at;
		BlockState state = level.getBlockState(pos);
		if (Reach.canWork(level, body, pos, state)) return pos;
		this.worker.walkToward(pos);
		if (++this.ticks > WALK_GIVE_UP) this.fail(level, body, "it could not get to where the step works");
		return null;
	}

	/** The block a target means: the one it names, or the nearest that matches and will do. */
	private @Nullable BlockPos find(ServerLevel level, LivingEntity body, Target target, Predicate<BlockState> usable,
			@Nullable ContainerCheck container) {
		Predicate<BlockPos> fits = pos -> {
			BlockState state = level.getBlockState(pos);
			if (!usable.test(state)) return false;
			if (container == null) return true;
			BlockEntity blockEntity = level.getBlockEntity(pos);
			TransportItemTarget opened = blockEntity == null ? null : TransportItemTarget.tryCreatePossibleTarget(blockEntity, level);
			return opened != null && container.test(opened.getBlockEntityContainer(level), pos);
		};
		return this.findWhere(level, body, target, fits, true);
	}

	private @Nullable BlockPos findWhere(ServerLevel level, LivingEntity body, Target target, Predicate<BlockPos> fits) {
		return this.findWhere(level, body, target, fits, true);
	}

	/** How many of the nearest of a kind are tried for a way to them, nearest first, before none counts. */
	private static final int MOST_TRIED = 12;

	/**
	 * The block a target names that passes {@code fits}: the one at a position, or the nearest of its kind
	 * in range. With {@code reachable}, the nearest it can get to: one behind a shut gate is not there for
	 * it, so a gate opened or shut says what a program may get at.
	 */
	private @Nullable BlockPos findWhere(ServerLevel level, LivingEntity body, Target target, Predicate<BlockPos> fits, boolean reachable) {
		return switch (target) {
			case Target.At at -> {
				BlockPos pos = new BlockPos(at.x(), at.y(), at.z());
				yield level.isLoaded(pos) && fits.test(pos) ? pos : null;
			}
			case Target.Home home -> {
				BlockPos pos = this.worker.home();
				yield level.isLoaded(pos) && fits.test(pos) ? pos : null;
			}
			case Target.Clicker who -> {
				BlockPos pos = this.clicker == null || this.clicker.level() != level ? null : this.clicker.blockPosition();
				yield pos != null && fits.test(pos) ? pos : null;
			}
			case Target.Nearest nearest -> {
				Predicate<BlockState> matcher = blockMatcher(nearest.block());
				if (matcher == null) yield null;
				Predicate<BlockState> block = nearest.grown() ? matcher.and(Runner::grown) : matcher;
				BlockPos center = body.blockPosition();
				List<BlockPos> found = new ArrayList<>();
				for (BlockPos pos : BlockPos.betweenClosed(center.offset(-NEAREST_ACROSS, -NEAREST_UP, -NEAREST_ACROSS),
						center.offset(NEAREST_ACROSS, NEAREST_UP, NEAREST_ACROSS))) {
					if (block.test(level.getBlockState(pos))) found.add(pos.immutable());
				}
				found.sort(java.util.Comparator.comparingDouble(pos -> pos.distSqr(center)));
				int tried = 0;
				BlockPos best = null;
				for (BlockPos pos : found) {
					if (!fits.test(pos)) continue;
					if (!reachable) {
						best = pos;
						break;
					}
					if (Reach.canGetTo(level, this.worker, pos, level.getBlockState(pos))) {
						best = pos;
						break;
					}
					if (++tried >= MOST_TRIED) break;
				}
				yield best;
			}
		};
	}

	/** Faces what it names, at once, and goes on; with nothing of the kind near, it goes on all the same. */
	private void look(ServerLevel level, LivingEntity body, Target at) {
		if (at instanceof Target.Clicker) {
			if (this.clicker != null) this.worker.lookAt(this.clicker);
		} else if (at instanceof Target.Nearest nearest && !nearest.grown() && namesCreature(nearest.block())) {
			BlockMatch match = nearest.block();
			String who = match.tag() ? "#" + match.id() : match.id().equals("minecraft:player") ? "player"
				: match.id().equals("minecraft:monster") ? "monster" : match.id();
			java.util.function.Predicate<Entity> kind = whoMatches(body, who);
			level.getEntitiesOfClass(Entity.class, body.getBoundingBox().inflate(NEAREST_ACROSS, NEAREST_UP, NEAREST_ACROSS),
					entity -> entity != body && kind.test(entity))
				.stream().min(java.util.Comparator.comparingDouble(entity -> body.distanceToSqr(entity)))
				.ifPresent(this.worker::lookAt);
		} else {
			BlockPos pos = this.findWhere(level, body, at, candidate -> true, false);
			if (pos != null) this.worker.lookAt(pos);
		}
		this.next();
	}

	/**
	 * Whether {@code nearest <name>} means a creature: {@code player}, or an entity's id or tag that no
	 * block goes by. A block wins a name both share, tnt, as every other step reads it as a block.
	 */
	private static boolean namesCreature(BlockMatch match) {
		if (!match.tag() && (match.id().equals("minecraft:player") || match.id().equals("minecraft:monster"))) return true;
		Identifier id = Identifier.tryParse(match.id());
		if (id == null) return false;
		if (match.tag()) {
			if (BuiltInRegistries.BLOCK.get(TagKey.create(Registries.BLOCK, id)).isPresent()) return false;
			return BuiltInRegistries.ENTITY_TYPE.get(TagKey.create(Registries.ENTITY_TYPE, id)).isPresent();
		}
		return !BuiltInRegistries.BLOCK.containsKey(id) && BuiltInRegistries.ENTITY_TYPE.containsKey(id);
	}

	private static @Nullable Predicate<BlockState> blockMatcher(BlockMatch match) {
		Identifier id = Identifier.tryParse(match.id());
		if (id == null) return null;
		if (match.tag()) {
			TagKey<Block> tag = TagKey.create(Registries.BLOCK, id);
			return state -> state.is(tag);
		}
		Optional<Block> block = BuiltInRegistries.BLOCK.getOptional(id);
		return block.<Predicate<BlockState>>map(b -> state -> state.is(b)).orElse(null);
	}

	private boolean matches(ItemMatch match, ItemStack stack) {
		return itemMatches(match, stack);
	}

	private static boolean itemMatches(ItemMatch match, ItemStack stack) {
		if (stack.isEmpty()) return false;
		if (match.isAny()) return true;
		Identifier id = Identifier.tryParse(match.id());
		if (id == null) return false;
		if (match.tag()) return stack.is(TagKey.create(Registries.ITEM, id));
		Optional<Item> item = BuiltInRegistries.ITEM.getOptional(id);
		return item.isPresent() && stack.is(item.get());
	}

	// Moving on, and failing.

	/**
	 * Looks at the trigger's block every tick, so a pulse is seen even while a run is going, and says
	 * whether a run may start now.
	 */
	private boolean watch(ServerLevel level, LivingEntity body, Trigger trigger) {
		Target target = switch (trigger) {
			case Trigger.Always always -> null;
			case Trigger.WhenPowered when -> when.at();
			case Trigger.WhilePowered held -> held.at();
		};
		if (target == null) return true;
		boolean powered = this.powered(level, body, target);
		if (Boolean.FALSE.equals(this.wasPowered) && powered) this.pulsed = true;
		this.wasPowered = powered;
		return trigger instanceof Trigger.WhilePowered ? powered : this.pulsed;
	}

	/**
	 * Whether the block is powered: a lever, button or plate by its own state, which is the power it
	 * gives out; anything else by the power reaching it, as a lamp or a door would take it.
	 */
	private boolean powered(ServerLevel level, LivingEntity body, Target target) {
		BlockPos pos = switch (target) {
			case Target.At at -> new BlockPos(at.x(), at.y(), at.z());
			case Target.Home home -> this.worker.home();
			case Target.Clicker who -> this.clicker == null ? null : this.clicker.blockPosition();
			case Target.Nearest nearest -> {
				if (level.getGameTime() >= this.triggerFound + REFIND_TRIGGER) {
					// Watched, not walked to: a sensor up on a roof sets a program off as well as a lever at hand.
					this.triggerAt = this.findWhere(level, body, target, any -> true, false);
					this.triggerFound = level.getGameTime();
				}
				yield this.triggerAt;
			}
		};
		return pos != null && poweredAt(level, pos);
	}

	/** How far from the body {@code near} looks, in blocks. */
	private static final double NEAR = 8;

	private static boolean poweredAt(ServerLevel level, BlockPos pos) {
		if (!level.isLoaded(pos)) return false;
		BlockState state = level.getBlockState(pos);
		if (state.hasProperty(BlockStateProperties.POWERED)) return state.getValue(BlockStateProperties.POWERED);
		if (state.hasProperty(BlockStateProperties.POWER)) return state.getValue(BlockStateProperties.POWER) > 0;
		return level.hasNeighborSignal(pos);
	}

	private void next() {
		this.jump(this.index + 1);
	}

	private void jump(int to) {
		this.phase = Phase.FIND;
		this.at = null;
		this.goingFor = null;
		this.fighting = null;
		this.ticks = 0;
		this.index = to;
	}

	/** Abandons the run, saying why and at which step, for {@code /body program} to tell its owner. */
	private void fail(ServerLevel level, LivingEntity body, String why) {
		Step step = this.running == null || this.index >= this.running.steps().size() ? null : this.running.steps().get(this.index);
		this.worker.failed(step == null ? why : "step " + (this.index + 1) + " (" + step + "): " + why);
		this.closeLid(body);
		this.clearCracks(body);
		// A failed click is over: its player is let go, and the routine starts again after the rest.
		this.endAsking();
		this.clicker = null;
		level.sendParticles(ParticleTypes.SMOKE, body.getX(), body.getY() + body.getBbHeight(), body.getZ(), 8, 0.2, 0.1, 0.2, 0.01);
		this.index = 0;
		this.started = false;
		this.at = null;
		this.ticks = 0;
		// A failed run must not leave the worker holding something, or every run after jams on it.
		this.phase = body.getMainHandItem().isEmpty() ? Phase.HOME : Phase.PUT_BACK;
	}

	/**
	 * After a failed run, what it holds goes back to the container it came from. With nowhere to put
	 * it, it is set down at home, where its owner will see it rather than the worker carrying it forever.
	 */
	private void putBack(ServerLevel level, LivingEntity body) {
		boolean overseas = this.homeIsOverseas(body);
		BlockPos from = overseas ? null : this.takenFrom;
		BlockEntity blockEntity = from == null ? null : level.getBlockEntity(from);
		TransportItemTarget target = blockEntity == null ? null : TransportItemTarget.tryCreatePossibleTarget(blockEntity, level);
		boolean canPut = target != null && rights().mayOpenContainer(level, this.worker.owner(), from, target.state(), blockEntity)
			&& hasRoomFor(target.getBlockEntityContainer(level), body.getMainHandItem());
		if (canPut && Reach.canWork(level, body, from, target.state())) {
			body.setItemSlot(EquipmentSlot.MAINHAND, Containers.insert(target.getBlockEntityContainer(level), body.getMainHandItem()));
		} else if (canPut && this.ticks++ < WALK_GIVE_UP) {
			this.worker.walkToward(from);
			return;
		}
		if (!body.getMainHandItem().isEmpty()) {
			Block.popResource(level, overseas ? body.blockPosition() : this.worker.home(), body.getMainHandItem().copy());
			body.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
		this.takenFrom = null;
		this.ticks = 0;
		this.phase = Phase.HOME;
	}

	private void goHome(ServerLevel level, LivingEntity body) {
		BlockPos home = this.worker.home();
		if (body.blockPosition().closerThan(home, 1.5) || this.homeIsOverseas(body) || ++this.ticks > WALK_GIVE_UP) {
			if (this.worker.rest(AFTER_FAILING)) {
				this.phase = Phase.FIND;
				this.ticks = 0;
			} else {
				this.phase = Phase.REST;
				this.ticks = AFTER_FAILING;
			}
			return;
		}
		this.worker.walkToward(home);
	}
}
