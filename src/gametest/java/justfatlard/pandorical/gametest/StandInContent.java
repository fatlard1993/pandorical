package justfatlard.pandorical.gametest;

import justfatlard.pandorical.client.content.DynamicBlock;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.List;

/**
 * A real stand-in, built as a client without a mod builds one. A test game has every mod, so no
 * block in it is ever a stand-in by itself.
 */
public final class StandInContent implements ClientModInitializer {
	static Block standIn;

	@Override
	public void onInitializeClient() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("pandorical-gametest", "stand_in"));
		standIn = Registry.register(BuiltInRegistries.BLOCK, key, DynamicBlock.create(BlockBehaviour.Properties.of().noOcclusion().setId(key), List.of()));
	}
}
