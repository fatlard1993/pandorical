package justfatlard.pandorical.api;

import java.util.UUID;
import justfatlard.pandorical.program.Step;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers.ContainerInteractionState;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers.TransportItemTarget;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A body that runs programs: what {@link justfatlard.pandorical.program.Runner} asks of whatever it
 * drives, a copper golem or an NPC, so that one runner and one program language serve both.
 *
 * <p>The runner decides what to do and where; the worker says how its body gets there and what it
 * looks like doing it. Everything it does with blocks and containers goes through
 * {@link WorkRightsApi} by {@link #owner()}: a program is never more than its owner may do.
 */
public interface Worker {

	/** The body that does the work: whose hand holds, whose box reaches, whose eyes see. */
	LivingEntity body();

	/** Whose rights it works by, or null for nobody's, which opens only what is open to everyone. */
	@Nullable UUID owner();

	/** Where it walks back to after a failed run. */
	BlockPos home();

	/** Keep walking toward the block; asked every tick it should. */
	void walkToward(BlockPos pos);

	/** Keep walking toward the entity; asked every tick it should. */
	void walkToward(Entity target);

	void lookAt(BlockPos pos);

	/** Stop dead where it stands. */
	void stand();

	/** Where a walk toward {@code pos} would end, or null if it would get nowhere near. */
	@Nullable BlockPos pathEnd(BlockPos pos);

	/** A run failed, saying which step and why, for its owner to ask about. */
	void failed(String why);

	/** Put a stack in its main hand. */
	default void hold(ItemStack stack) {
		body().setItemSlot(EquipmentSlot.MAINHAND, stack);
	}

	/**
	 * After a failed run it rests before starting over. Return true to rest in a way of its own (a
	 * golem's brain idles), in which case the runner is not ticked meanwhile and starts afresh after;
	 * false, and the runner stands it still for {@code ticks} itself.
	 */
	default boolean rest(int ticks) {
		return false;
	}

	/** Whether a condition word only this kind of body knows holds of it: a golem's {@code exposed}. */
	default boolean is(String word) {
		return false;
	}

	/**
	 * Whether it carries out this step itself, rather than the runner: a golem's {@code sort}. While
	 * such a step is current the runner does nothing with it; the worker calls
	 * {@link justfatlard.pandorical.program.Runner#stepDone} or {@code stepFailed} when it is over.
	 */
	default boolean handles(Step step) {
		return false;
	}

	/** A container it has open, each tick it is open: for a lid or an animation. */
	default void showOpen(TransportItemTarget opened, ContainerInteractionState state, int ticks) {}

	/** The container it had open is shut. */
	default void closed() {}

	/** Turns to face a creature; by default, the block it stands in. */
	default void lookAt(Entity target) {
		lookAt(target.blockPosition());
	}

	/** Says a line to those near, as itself; false for a worker that cannot speak, which fails the step. */
	default boolean say(String text) {
		return false;
	}
}
