package justfatlard.pandorical.gametest;

import justfatlard.pandorical.client.render.DynamicLights;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.block.LightBlock;

/**
 * What a dynamic light source gives: items off the table and off their block, a stored block state
 * read from the item, flames put out by water, a swelling creeper, and a torch in the player's hand.
 */
public final class DynamicLightsSources implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			context.runOnClient(client -> {
				expect("glow berries", 14, DynamicLights.levelOf(new ItemStack(Items.GLOW_BERRIES)));
				expect("a torch", 14, DynamicLights.levelOf(new ItemStack(Items.TORCH)));
				expect("a soul torch", 10, DynamicLights.levelOf(new ItemStack(Items.SOUL_TORCH)));
				expect("a lava bucket", 15, DynamicLights.levelOf(new ItemStack(Items.LAVA_BUCKET)));
				expect("a stick", 0, DynamicLights.levelOf(new ItemStack(Items.STICK)));

				expect("a torch underwater", 0, DynamicLights.levelOf(new ItemStack(Items.TORCH), true));
				expect("a lava bucket underwater", 0, DynamicLights.levelOf(new ItemStack(Items.LAVA_BUCKET), true));
				expect("glow berries underwater", 14, DynamicLights.levelOf(new ItemStack(Items.GLOW_BERRIES), true));
				expect("a lantern underwater", 15, DynamicLights.levelOf(new ItemStack(Items.LANTERN), true));

				expect("a light block item", 15, DynamicLights.levelOf(new ItemStack(Items.LIGHT)));
				ItemStack dim = new ItemStack(Items.LIGHT);
				dim.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(LightBlock.LEVEL, 7));
				expect("a level 7 light block item", 7, DynamicLights.levelOf(dim));

				expect("a calm creeper", 0, DynamicLights.creeperLevel(0.0F, "simple"));
				expect("a swelling creeper, simple", DynamicLights.CREEPER_LEVEL, DynamicLights.creeperLevel(0.3F, "simple"));
				expect("a half swollen creeper, fancy", 5, DynamicLights.creeperLevel(0.5F, "fancy"));
				expect("a swelling creeper, off", 0, DynamicLights.creeperLevel(0.9F, "off"));
				expect("TNT, off", 0, DynamicLights.tntLevel(40, "off"));
				expect("TNT half burnt, fancy", 5, DynamicLights.tntLevel(40, "fancy"));
			});

			// The pure function above, reached through a real holder.
			session.onServer(server -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "item replace entity @a weapon.mainhand with minecraft:torch"));
			session.waitTicks(5);
			int held = context.computeOnClient(client -> DynamicLights.levelOf(client.player));
			session.onServer(server -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "item replace entity @a weapon.mainhand with minecraft:air"));
			expect("the player holding a torch", 14, held);

			System.out.println("[pandorical-test] dynamic lights sources passed");
		});
	}

	private static void expect(String what, int wanted, int got) {
		if (got != wanted) throw new AssertionError(what + " gives light " + got + ", not " + wanted);
	}
}
