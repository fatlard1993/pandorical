package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.BlockRegistration;
import justfatlard.pandorical.api.EntityRegistration;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MobCategory;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import java.util.Optional;

/**
 * One synced block: with no content, joining a world skips the configuration-phase sync. One
 * entity with its own body, for {@code EntityBodies}. And one added inventory slot, for
 * {@code PacksComeBack} to see a pack put aside with what another mod's slot holds.
 */
public final class GateContent implements ModInitializer {
	static final String BLOCK_ID = "pandorical-gametest:gate_block";
	/** Drawn as nothing by its own model. */
	static final String HOLLOW_ID = "pandorical-gametest:hollow_block";
	/** Sounds of wool when soft and copper when not, standing in as oak planks: for {@code StandInsSoundTrue}. */
	static final String MUFFLED_ID = "pandorical-gametest:muffled_block";
	/** A whole block by its outline that lets the sky down through it: for {@code StandInsLetTheSkyIn}. */
	static final String CLEAR_ID = "pandorical-gametest:clear_block";
	/** Whether the hollow block lets the sky through whole, as a stair does, or takes a level of it, as leaves do. */
	static final BooleanProperty CLEAR = BooleanProperty.create("clear");
	static final BooleanProperty SOFT = BooleanProperty.create("soft");
	static final Identifier POCKET = Identifier.fromNamespaceAndPath("pandorical-gametest", "pocket");
	static final Identifier BLOB_ID = Identifier.fromNamespaceAndPath("pandorical-gametest", "blob");
	/** Items swung in a style of their own: a netherite hoe. */
	static final Identifier HEAVY_SWINGS = Identifier.fromNamespaceAndPath("pandorical-gametest", "heavy_swings");

	public static final EntityType<Blob> BLOB = FabricEntityType.Builder.createMob(Blob::new, MobCategory.CREATURE,
			mob -> mob.defaultAttributes(Blob::createAttributes))
		.sized(0.8F, 0.6F)
		.build(ResourceKey.create(Registries.ENTITY_TYPE, BLOB_ID));

	@Override
	public void onInitialize() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Identifier.parse(BLOCK_ID));
		Registry.register(BuiltInRegistries.BLOCK, key, new Block(BlockBehaviour.Properties.of().setId(key)));
		PandoricalApi.content().registerBlock(BLOCK_ID, new BlockRegistration());

		ResourceKey<Block> hollow = ResourceKey.create(Registries.BLOCK, Identifier.parse(HOLLOW_ID));
		Registry.register(BuiltInRegistries.BLOCK, hollow, new HollowBlock(BlockBehaviour.Properties.of().noOcclusion().setId(hollow)));
		PandoricalApi.content().registerBlock(HOLLOW_ID, new BlockRegistration());

		ResourceKey<Block> muffled = ResourceKey.create(Registries.BLOCK, Identifier.parse(MUFFLED_ID));
		Registry.register(BuiltInRegistries.BLOCK, muffled, new MuffledBlock(BlockBehaviour.Properties.of()
			.sound(BlockSoundSets.COPPER).setId(muffled)));
		PandoricalApi.content().registerBlock(MUFFLED_ID, new BlockRegistration().baseBlock("minecraft:oak_planks"));

		ResourceKey<Block> clear = ResourceKey.create(Registries.BLOCK, Identifier.parse(CLEAR_ID));
		Registry.register(BuiltInRegistries.BLOCK, clear, new ClearBlock(BlockBehaviour.Properties.of().noOcclusion().setId(clear)));
		PandoricalApi.content().registerBlock(CLEAR_ID, new BlockRegistration());

		Registry.register(BuiltInRegistries.ENTITY_TYPE, BLOB_ID, BLOB);
		// A cow cannot read a blob's own values, so vanilla clients are not shown one after all.
		PandoricalApi.content().registerEntity(BLOB, new EntityRegistration()
			.model(BLOB_ID)
			.vanillaFallback(EntityTypes.COW));

		PandoricalApi.playerInventory().registerSlots(POCKET, java.util.List.of(
			new justfatlard.pandorical.api.PlayerInventoryApi.SlotEntry(0, 77, 44, stack -> true, null)));

		// For SwingStylesDrawn: an enchantment and a tag nothing else in a test run swings.
		PandoricalApi.swings().style(net.minecraft.world.item.enchantment.Enchantments.BANE_OF_ARTHROPODS,
			justfatlard.pandorical.api.SwingStyle.HEAVY);
		PandoricalApi.swings().style(net.minecraft.tags.TagKey.create(Registries.ITEM, HEAVY_SWINGS),
			new justfatlard.pandorical.api.SwingStyle(0.2F, 0.1F, 0.3F, 60F));
	}

	static final class ClearBlock extends Block {
		ClearBlock(BlockBehaviour.Properties properties) {
			super(properties);
		}

		@Override
		protected boolean propagatesSkylightDown(BlockState state) {
			return true;
		}
	}

	/** A block whose sound is per state, as a mixed slab's is its top half's. */
	static final class MuffledBlock extends Block {
		MuffledBlock(BlockBehaviour.Properties properties) {
			super(properties);
			registerDefaultState(stateDefinition.any().setValue(SOFT, false));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(SOFT);
		}

		@Override
		protected Optional<ResourceKey<BlockSoundSet>> getSounds(BlockState state) {
			return state.getValue(SOFT) ? Optional.of(BlockSoundSets.WOOL) : super.getSounds(state);
		}
	}

	private static final class HollowBlock extends Block {
		HollowBlock(Properties properties) {
			super(properties);
			registerDefaultState(stateDefinition.any().setValue(CLEAR, false));
		}

		@Override
		protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(CLEAR);
		}

		@Override
		protected boolean propagatesSkylightDown(BlockState state) {
			return state.getValue(CLEAR);
		}
	}
}
