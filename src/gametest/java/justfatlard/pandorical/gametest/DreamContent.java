package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.DreamApi;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Dreams for {@code DreamsCome}: four in one flat world of a single stone layer: a meadow whose
 * emeralds come back, a fog weighed three times as heavy, one switched off until an op says, and one
 * with nowhere ever to land; and one in the waking world, off, that sends its dreamer ten blocks up. Dreams are off on every server until an op turns them on, so the tests
 * that do not ask for them never see them.
 */
public final class DreamContent implements ModInitializer {
	static final ResourceKey<Level> DREAM = ResourceKey.create(Registries.DIMENSION, id("dream"));
	static final Identifier MEADOW = id("meadow");
	static final Identifier FOG = id("fog");
	static final Identifier SHUT = id("shut");
	static final Identifier NOWHERE = id("nowhere");
	static final Identifier WANDER = id("wander");
	/** Who is wandering, and where they lay down. */
	static final java.util.Map<java.util.UUID, Vec3> wandering = new java.util.concurrent.ConcurrentHashMap<>();

	/** What the meadow's hooks heard, in order. */
	static final List<String> heard = new CopyOnWriteArrayList<>();

	@Override
	public void onInitialize() {
		DreamApi dreams = PandoricalApi.dreams();
		dreams.register(new DreamApi.Dream(MEADOW, Component.literal("The test meadow"), DREAM, true, 25,
			(player, level) -> new Vec3(0.5, level.getMinY() + 1, 0.5), stack -> stack.is(Items.EMERALD),
			DreamApi.Rules.DEFAULT.nightVision(true), new DreamApi.Hooks() {
				@Override public Component arrived(ServerPlayer player, boolean rejoined, Component said) {
					heard.add("arrived");
					return said;
				}

				@Override public Component woke(ServerPlayer player, DreamApi.Waking why, List<ItemStack> kept, Component said) {
					heard.add("woke " + why + " " + kept.stream().mapToInt(ItemStack::getCount).sum());
					return said;
				}
			}));
		dreams.register(new DreamApi.Dream(FOG, Component.literal("The test fog"), DREAM, true, 75,
			(player, level) -> new Vec3(4.5, level.getMinY() + 1, 4.5), null, DreamApi.Rules.DEFAULT.keepEffects(false), null));
		dreams.register(new DreamApi.Dream(SHUT, Component.literal("The test shut dream"), DREAM, false, 100,
			(player, level) -> new Vec3(8.5, level.getMinY() + 1, 8.5), null, null, null));
		dreams.register(new DreamApi.Dream(NOWHERE, Component.literal("The test dream with nowhere to land"), DREAM, true, 100,
			(player, level) -> null, null, null, null));
		dreams.register(DreamApi.Dream.roaming(WANDER, Component.literal("The test wander"), false, 100, new DreamApi.Roaming() {
			@Override public boolean ready(ServerPlayer player) { return true; }

			@Override public boolean enter(ServerPlayer player, net.minecraft.core.BlockPos bed) {
				wandering.put(player.getUUID(), player.position());
				player.setNoGravity(true);
				player.teleportTo(player.getX(), player.getY() + 10, player.getZ());
				return true;
			}

			@Override public boolean holds(ServerPlayer player) { return wandering.containsKey(player.getUUID()); }

			@Override public boolean leave(ServerPlayer player, DreamApi.Waking why) {
				Vec3 lay = wandering.remove(player.getUUID());
				heard.add("left " + why);
				player.setNoGravity(false);
				player.teleportTo(lay.x, lay.y, lay.z);
				return true;
			}
		}, null));
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("pandorical-gametest", path);
	}
}
