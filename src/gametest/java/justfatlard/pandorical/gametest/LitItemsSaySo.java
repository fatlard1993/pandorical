package justfatlard.pandorical.gametest;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.block.RedstoneLampBlock;

/** An item whose own block state shines where its kind does not says so under its name; no other does. */
public final class LitItemsSaySo implements FabricClientGameTest {
	private static final String LINE = "Gives off light";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (var world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			context.runOnClient(client -> {
				ItemStack lit = new ItemStack(Items.REDSTONE_LAMP);
				lit.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(RedstoneLampBlock.LIT, true));
				List<String> said = Screen.getTooltipFromItem(client, lit).stream().map(line -> line.getString()).toList();
				if (said.indexOf(LINE) != 1 || said.lastIndexOf(LINE) != 1) throw new AssertionError("a lit lamp says " + said);
				ItemStack out = new ItemStack(Items.REDSTONE_LAMP);
				out.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(RedstoneLampBlock.LIT, false));
				for (ItemStack other : List.of(out, new ItemStack(Items.REDSTONE_LAMP), new ItemStack(Items.TORCH), new ItemStack(Items.LIGHT), new ItemStack(Items.STICK))) {
					if (Screen.getTooltipFromItem(client, other).stream().anyMatch(line -> line.getString().equals(LINE))) throw new AssertionError(other + " says it gives off light");
				}
			});
		}
		System.out.println("[pandorical test] PASSED LitItemsSaySo");
	}
}
