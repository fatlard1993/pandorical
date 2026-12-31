package justfatlard.pandorical.gametest;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.protocol.ActionMenusS2C;
import justfatlard.pandorical.protocol.CapturePartC2S;
import justfatlard.pandorical.protocol.CaptureRequestS2C;
import justfatlard.pandorical.protocol.AddToMenuS2C;
import justfatlard.pandorical.protocol.CameraHintS2C;
import justfatlard.pandorical.protocol.ChestOverlayS2C;
import justfatlard.pandorical.protocol.ClientModFilesC2S;
import justfatlard.pandorical.protocol.ClientModToggleS2C;
import justfatlard.pandorical.protocol.CloseScreenS2C;
import justfatlard.pandorical.protocol.ComponentDef;
import justfatlard.pandorical.protocol.ComponentUpdate;
import justfatlard.pandorical.protocol.ContentReadyC2S;
import justfatlard.pandorical.protocol.UseStructureC2S;
import justfatlard.pandorical.protocol.EntityModelS2C;
import justfatlard.pandorical.protocol.EntityOverlayS2C;
import justfatlard.pandorical.protocol.HelloC2S;
import justfatlard.pandorical.protocol.HelloS2C;
import justfatlard.pandorical.protocol.HideHudS2C;
import justfatlard.pandorical.protocol.KeyPressC2S;
import justfatlard.pandorical.protocol.KeybindDeclarationsS2C;
import justfatlard.pandorical.protocol.KeybindDefaultsS2C;
import justfatlard.pandorical.protocol.KeybindRebindS2C;
import justfatlard.pandorical.protocol.NotUnderstoodC2S;
import justfatlard.pandorical.protocol.OpenScreenS2C;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import justfatlard.pandorical.protocol.RequirementS2C;
import justfatlard.pandorical.protocol.ScreenActionC2S;
import justfatlard.pandorical.protocol.SetStructureDryS2C;
import justfatlard.pandorical.protocol.StructureRelPos;
import justfatlard.pandorical.protocol.SettingPreviewsC2S;
import justfatlard.pandorical.protocol.ShowHudS2C;
import justfatlard.pandorical.protocol.UpdateHudS2C;
import justfatlard.pandorical.protocol.UpdateScreenS2C;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.codec.StreamCodec;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The shape of the payloads already in players' hands, written down in bytes.
 *
 * <p>A client cannot be recalled. Whatever a released Pandorical reads, it reads forever, and
 * Minecraft disconnects a reader that finds bytes left over, so adding one field to a payload
 * already shipped kicks everyone running the old client. The rule is that a shipped layout never
 * changes and a changed word becomes a new channel beside the old one, but a rule nothing checks
 * is a rule somebody breaks on a Tuesday.
 *
 * <p>So this encodes one fixed value per frozen channel and compares it to the bytes recorded for
 * it. Which channels those are is not a list anybody keeps up to date: the test
 * finds every payload the mod defines and fails on one it has no sample for, because a freeze
 * that quietly covers a third of the protocol reads exactly like a freeze that covers all of it. A failure here is not a broken test: it is a change that would have broken
 * every client of this protocol. Either put the layout back, or give the new shape its own channel
 * name and leave this one alone. The recorded file is only ever replaced when
 * {@link Pandorical#PROTOCOL_VERSION} is raised, which is the version that refuses old clients
 * outright.
 */
public final class ProtocolFrozen implements FabricClientGameTest {

	private static final ComponentDef PANEL = new ComponentDef("bg", "panel", 1, 2, 3, 4,
		Map.of("border", "beveled"), List.of());
	private static final ComponentDef TEXT = new ComponentDef("line", "text", 5, 6, 7, 8,
		Map.of("text", "frozen"), List.of(PANEL));

	/**
	 * Channels this test does not yet hold, named so the gap can be counted.
	 *
	 * <p>Every one of these is a layout a released client already reads and nothing here would
	 * notice changing. They are listed rather than silently absent because a freeze that covers
	 * some of the protocol and reads as covering all of it is worse than no freeze: it is a green
	 * that gets spent. This list is meant to shrink, and a channel added from here on lands in the
	 * failure above rather than in here.
	 */
	private static final java.util.Set<String> NOT_YET_FROZEN = java.util.Set.of(
		"banner_decals", "block_marks", "block_tint_positions", "block_tints_config",
		"capture_view_request",
		"client_setting", "client_settings", "content_ready_config", "despawn_structure",
		"entity_renderers", "inventory_button", "inventory_buttons", "keepsake_store",
		"keepsakes", "keepsakes_ask", "key_release", "keybind_bindings",
		"map_relief_v2", "mount_policy", "open_settings", "pictures",
		"play_animation", "player_inv_registrations", "render_policy", "set_structure_visible",
		"set_structure_walkable", "set_vanilla_hud_elements", "skin_override", "spawn_structure",
		"sync_assets", "sync_assets_config",
		"update_structure_blocks", "update_structure_pose", "viewport");

	/** A post, six pixels through the middle of the block. */
	private static final float[] POST = {0.375F, 0F, 0.375F, 0.625F, 1F, 0.625F};

	/** Two states: a post that is solid, and the same post walked through. */
	private static justfatlard.pandorical.protocol.BlockShapeTable postShapes() {
		var post = new justfatlard.pandorical.protocol.BlockShapeTable.Shape(POST);
		return new justfatlard.pandorical.protocol.BlockShapeTable.Builder()
			.add(post, post)
			.add(post, justfatlard.pandorical.protocol.BlockShapeTable.Shape.EMPTY)
			.build();
	}

	/**
	 * Two blocks with the same shapes and runs of state ids, and one with none and ids out of
	 * order: what a later layout may pack, so the layouts before it are pinned on the same cases.
	 */
	private static final List<justfatlard.pandorical.protocol.SyncContentS2C.BlockEntry> CONTENT_BLOCKS = List.of(
		new justfatlard.pandorical.protocol.SyncContentS2C.BlockEntry("mymod:panel", "minecraft:white_wool",
			List.of("solid:b"), "mymod:block/panel", List.of(100, 101), postShapes(), new byte[] {0, 0},
			false, false, 1F, -1),
		new justfatlard.pandorical.protocol.SyncContentS2C.BlockEntry("mymod:red_panel", "minecraft:red_wool",
			List.of("solid:b"), "mymod:block/red_panel", List.of(102, 103), postShapes(), new byte[] {0, 0},
			false, false, 1F, -1),
		new justfatlard.pandorical.protocol.SyncContentS2C.BlockEntry("mymod:lamp", "minecraft:glowstone",
			List.of("lit:b"), "", List.of(9, 7), justfatlard.pandorical.protocol.BlockShapeTable.NONE, new byte[] {15, 0},
			true, true, -1F, 0));

	private static final justfatlard.pandorical.protocol.SyncContentS2C.ItemEntry CONTENT_ITEM =
		new justfatlard.pandorical.protocol.SyncContentS2C.ItemEntry("mymod:panel", "mymod:item/panel", 64, 0,
			false, "", "", "");

	/** One fixed value per frozen channel. Never edit these: new bytes here mean a changed layout. */
	private static Map<String, byte[]> samples() {
		Map<String, byte[]> out = new LinkedHashMap<>();
		out.put("hello_s2c", encode(HelloS2C.STREAM_CODEC, new HelloS2C(15, List.of("screens", "hud"))));
		out.put("hello_c2s", encode(HelloC2S.STREAM_CODEC, new HelloC2S(15, List.of("screens", "hud"))));
		out.put("requirement", encode(RequirementS2C.STREAM_CODEC, new RequirementS2C(15, 15, "15.0.0")));
		out.put("open_screen", encode(OpenScreenS2C.STREAM_CODEC, new OpenScreenS2C(
			"mymod:s1", "mymod:type", 176, 166, true, "Title", List.of(TEXT),
			Optional.empty(), Optional.empty())));
		out.put("update_screen", encode(UpdateScreenS2C.STREAM_CODEC, new UpdateScreenS2C(
			"mymod:s1", List.of(new ComponentUpdate("line", Map.of("text", "changed"))))));
		out.put("close_screen", encode(CloseScreenS2C.STREAM_CODEC, new CloseScreenS2C("mymod:s1")));
		out.put("show_hud", encode(ShowHudS2C.STREAM_CODEC, new ShowHudS2C(
			"mymod:h1", "top_left", 4, 5, List.of(TEXT))));
		out.put("update_hud", encode(UpdateHudS2C.STREAM_CODEC, new UpdateHudS2C(
			"mymod:h1", List.of(new ComponentUpdate("line", Map.of("text", "changed"))))));
		out.put("immersive_portals", encode(justfatlard.pandorical.protocol.ImmersivePortalsS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.ImmersivePortalsS2C(true)));
		out.put("portal_view", encode(justfatlard.pandorical.protocol.PortalViewS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.PortalViewS2C(
				new justfatlard.pandorical.protocol.PortalViewS2C.Sheet(new net.minecraft.core.BlockPos(1, 2, 3), true, 2, 3),
				new justfatlard.pandorical.protocol.PortalViewS2C.Sheet(new net.minecraft.core.BlockPos(-4, 64, 8), false, 2, 3),
				net.minecraft.core.Direction.EAST, 0x330808, "minecraft:plains",
				List.of(new justfatlard.pandorical.protocol.PortalViewS2C.Block(0, -1, 1, 5, 0xF8)))));
		out.put("hide_hud", encode(HideHudS2C.STREAM_CODEC, new HideHudS2C("mymod:h1")));
		out.put("screen_action", encode(ScreenActionC2S.STREAM_CODEC, new ScreenActionC2S(
			"mymod:s1", "ok", "click", Map.of("value", "1"))));
		out.put("content_ready", encode(ContentReadyC2S.STREAM_CODEC, new ContentReadyC2S()));
		out.put("assets_offer_config", encode(justfatlard.pandorical.protocol.AssetsOfferConfigS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.AssetsOfferConfigS2C("ab".repeat(32), 16)));
		out.put("assets_want_config", encode(justfatlard.pandorical.protocol.AssetsWantConfigC2S.STREAM_CODEC,
			new justfatlard.pandorical.protocol.AssetsWantConfigC2S(true)));
		out.put("use_structure", encode(UseStructureC2S.STREAM_CODEC, new UseStructureC2S("mymod:ship", 1, -2, 3)));
		out.put("stand_on_structure", encode(justfatlard.pandorical.protocol.StandOnStructureC2S.STREAM_CODEC,
			new justfatlard.pandorical.protocol.StandOnStructureC2S("mymod:ship", 1.5, 2, -3.5)));
		out.put("stands_on_structure", encode(justfatlard.pandorical.protocol.StandsOnStructureS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.StandsOnStructureS2C(7, "mymod:ship", 1.5, 2, -3.5)));
		out.put("set_structure_dry", encode(SetStructureDryS2C.STREAM_CODEC, new SetStructureDryS2C("mymod:ship",
			List.of(new StructureRelPos(1, -2, 3)))));
		out.put("block_marks_v2", encode(justfatlard.pandorical.protocol.BlockMarksV2S2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.BlockMarksV2S2C(net.minecraft.resources.Identifier.parse("mymod:d"), false,
				List.of(new justfatlard.pandorical.protocol.BlockMarksS2C.Entry(5L, "mymod:post", true)))));
		out.put("block_shapes", encode(justfatlard.pandorical.protocol.BlockShapesS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.BlockShapesS2C(net.minecraft.resources.Identifier.parse("mymod:d"), false,
				List.of(new justfatlard.pandorical.protocol.BlockShapesS2C.Entry(5L,
					List.of(new justfatlard.pandorical.protocol.BlockShapesS2C.Box(0F, 0F, 0F, 1F, 0.5F, 1F)))))));
		out.put("block_marks_v3", encode(justfatlard.pandorical.protocol.BlockMarksV3S2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.BlockMarksV3S2C(net.minecraft.resources.Identifier.parse("mymod:d"), 5L, false,
				List.of(new justfatlard.pandorical.protocol.BlockMarksS2C.Entry(5L, "mymod:post", true)))));
		out.put("block_shapes_v2", encode(justfatlard.pandorical.protocol.BlockShapesV2S2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.BlockShapesV2S2C(net.minecraft.resources.Identifier.parse("mymod:d"), 5L, false,
				List.of(new justfatlard.pandorical.protocol.BlockShapesS2C.Entry(5L,
					List.of(new justfatlard.pandorical.protocol.BlockShapesS2C.Box(0F, 0F, 0F, 1F, 0.5F, 1F)))))));
		var design = java.util.UUID.fromString("01234567-89ab-cdef-0123-456789abcdef");
		out.put("cell_designs", encode(justfatlard.pandorical.protocol.CellDesignsS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.CellDesignsS2C(List.of(new justfatlard.pandorical.protocol.CellDesignsS2C.Design(design, 2, 1,
				List.of(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()), new byte[] {1, 0, 0, 1})))));
		out.put("block_cells", encode(justfatlard.pandorical.protocol.BlockCellsS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.BlockCellsS2C(net.minecraft.resources.Identifier.parse("mymod:d"), 5L, false,
				List.of(new justfatlard.pandorical.protocol.BlockCellsS2C.Entry(5L,
					List.of(new justfatlard.pandorical.protocol.BlockCellsS2C.Stand(design, 0.5F, 3, 2)))))));
		out.put("play_animation_v2", encode(justfatlard.pandorical.protocol.PlayAnimationV2S2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.PlayAnimationV2S2C(7, "mymod:wave", true, 1500L)));
		out.put("display_spin", encode(justfatlard.pandorical.protocol.DisplaySpinS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.DisplaySpinS2C(7, 0.5F, 0.5F, 0.5F, 0F, 1F, 0F, 40F, 24, 1500L)));
		out.put("swing_styles", encode(justfatlard.pandorical.protocol.SwingStylesS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.SwingStylesS2C(List.of(
				new justfatlard.pandorical.protocol.SwingStylesS2C.Rule(0, net.minecraft.resources.Identifier.parse("mymod:heavy"), 0.3F, 0.15F, 0.3F, 110F),
				new justfatlard.pandorical.protocol.SwingStylesS2C.Rule(1, net.minecraft.resources.Identifier.parse("mymod:hammers"), 0.2F, 0.1F, 0.3F, 60F)))));
		out.put("entity_orientation", encode(justfatlard.pandorical.protocol.EntityOrientationS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.EntityOrientationS2C(7, true, 0F, 0F, 1F, 0F)));
		out.put("block_materials", encode(justfatlard.pandorical.protocol.BlockMaterialsS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.BlockMaterialsS2C(net.minecraft.resources.Identifier.parse("mymod:d"), false,
				List.of(new justfatlard.pandorical.protocol.BlockMaterialsS2C.Entry(5L,
					net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState().setValue(
						net.minecraft.world.level.block.RotatedPillarBlock.AXIS, net.minecraft.core.Direction.Axis.X))))));
		out.put("set_structure_scale", encode(justfatlard.pandorical.protocol.SetStructureScaleS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.SetStructureScaleS2C("mymod:ship", 0.5F)));
		out.put("set_structure_texture_span", encode(justfatlard.pandorical.protocol.SetStructureTextureSpanS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.SetStructureTextureSpanS2C("mymod:ship", 8)));
		out.put("structure_drawings", encode(justfatlard.pandorical.protocol.SetStructureDrawingsS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.SetStructureDrawingsS2C("mymod:ship", List.of(
				new justfatlard.pandorical.protocol.SetStructureDrawingsS2C.Entry(1, -2, 3, 2, 1,
					List.of(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()), new byte[] {1, 0, 0, 1}, 0.5F, 3)))));
		var words = new net.minecraft.nbt.CompoundTag();
		words.putString("side", "a");
		out.put("structure_signs", encode(justfatlard.pandorical.protocol.SetStructureSignsS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.SetStructureSignsS2C("mymod:ship", List.of(
				new justfatlard.pandorical.protocol.SetStructureSignsS2C.Entry(1, -2, 3, words)))));
		out.put("structure_drawings_v2", encode(justfatlard.pandorical.protocol.SetStructureDrawingsV2S2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.SetStructureDrawingsV2S2C("mymod:ship", List.of(
				new justfatlard.pandorical.protocol.SetStructureDrawingsV2S2C.Entry(
					new justfatlard.pandorical.protocol.SetStructureDrawingsS2C.Entry(1, -2, 3, 2, 1,
						List.of(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()), new byte[] {1, 0, 0, 1}, 0.5F, 3), 2)))));
		out.put("key_press", encode(KeyPressC2S.STREAM_CODEC, new KeyPressC2S(3)));
		out.put("keybind_rebind", encode(KeybindRebindS2C.STREAM_CODEC, new KeybindRebindS2C(3)));
		out.put("keybind_declarations", encode(KeybindDeclarationsS2C.STREAM_CODEC,
			new KeybindDeclarationsS2C(List.of(0, 1, 2))));
		out.put("chest_overlay", encode(ChestOverlayS2C.STREAM_CODEC, new ChestOverlayS2C(
			ChestOverlayS2C.OP_ADD, "minecraft:entity/chest/christmas", new long[] {1L, 2L})));
		out.put("entity_kinds", encode(justfatlard.pandorical.protocol.EntityKindsConfigS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.EntityKindsConfigS2C(List.of(
				new justfatlard.pandorical.protocol.EntityKindsConfigS2C.Entry("mymod:shark", "minecraft:dolphin",
					"", "mymod:textures/entity/shark.png", "mymod:textures/entity/shark_pup.png", 1.15F)))));
		out.put("block_sounds", encode(justfatlard.pandorical.protocol.BlockSoundsConfigS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.BlockSoundsConfigS2C(List.of(
				new justfatlard.pandorical.protocol.BlockSoundsConfigS2C.Entry("mymod:slab",
					List.of("minecraft:stone", "minecraft:wool"), List.of(0, 1, 1, 0))))));
		out.put("creative_placements", encode(justfatlard.pandorical.protocol.CreativePlacementsConfigS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.CreativePlacementsConfigS2C(List.of(
				new justfatlard.pandorical.protocol.CreativePlacementsConfigS2C.Entry("minecraft:redstone_blocks", "mymod:rail",
					"minecraft:activator_rail")))));
		out.put("entity_bodies", encode(justfatlard.pandorical.protocol.EntityBodiesConfigS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.EntityBodiesConfigS2C(List.of(
				new justfatlard.pandorical.protocol.EntityBodiesConfigS2C.Entry("mymod:shark", "ageable", List.of(0, 1, 8),
					0.9F, 0.6F, 0.3F, "WATER_CREATURE", 10, 3, false, "mymod:shark", "", 1F)))));
		out.put("entity_overlay", encode(EntityOverlayS2C.STREAM_CODEC, new EntityOverlayS2C(
			7, "mymod:textures/entity/glow.png")));
		out.put("entity_head_ring", encode(justfatlard.pandorical.protocol.EntityHeadRingS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.EntityHeadRingS2C(7, "mymod:textures/entity/circlet.png")));
		out.put("entity_model", encode(EntityModelS2C.STREAM_CODEC, new EntityModelS2C(7, "mymod:robot", "", 2F)));
		out.put("inhabit", encode(justfatlard.pandorical.protocol.InhabitS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.InhabitS2C(300)));
		out.put("entity_disguise", encode(justfatlard.pandorical.protocol.EntityDisguiseS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.EntityDisguiseS2C(7, "minecraft:pillager")));
		out.put("ambience_value", encode(justfatlard.pandorical.protocol.AmbienceValueS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.AmbienceValueS2C("mymod:corruption", 0.5F)));
		out.put("far_sound", encode(justfatlard.pandorical.protocol.FarSoundS2C.STREAM_CODEC, new justfatlard.pandorical.protocol.FarSoundS2C(
			net.minecraft.resources.Identifier.withDefaultNamespace("entity.generic.explode"), 100.5, 64.0, -20.25, 1.0F)));
		out.put("shaped_sound", encode(justfatlard.pandorical.protocol.ShapedSoundS2C.STREAM_CODEC, new justfatlard.pandorical.protocol.ShapedSoundS2C(
			new justfatlard.pandorical.api.ShapedSound(net.minecraft.resources.Identifier.withDefaultNamespace("block.amethyst_block.chime"),
				0.5F, 3.0F, 0.5F, 1.0F, 0.25F, 0.5F, 0.25F, 0.25F, 1.0F, 0.0F, -1.0F, 2.0F, 0.5F,
				List.of(new justfatlard.pandorical.api.ShapedSound.Layer(net.minecraft.resources.Identifier.withDefaultNamespace("block.note_block.bell"), 0.5F, 2.0F, 2))),
			100.5, 64.0, -20.25, 48.0F)));
		out.put("shaped_sound_to", encode(justfatlard.pandorical.protocol.ShapedSoundToS2C.STREAM_CODEC, new justfatlard.pandorical.protocol.ShapedSoundToS2C(
			new justfatlard.pandorical.protocol.ShapedSoundS2C(
				new justfatlard.pandorical.api.ShapedSound(net.minecraft.resources.Identifier.withDefaultNamespace("block.amethyst_block.chime"),
					0.5F, 3.0F, 0.5F, 1.0F, 0.25F, 0.5F, 0.25F, 0.25F, 1.0F, 0.0F, -1.0F, 2.0F, 0.5F,
					List.of(new justfatlard.pandorical.api.ShapedSound.Layer(net.minecraft.resources.Identifier.withDefaultNamespace("block.note_block.bell"), 0.5F, 2.0F, 2))),
				100.5, 64.0, -20.25, 48.0F))));
		out.put("hush_screen", encode(justfatlard.pandorical.protocol.HushScreenS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.HushScreenS2C("mymod:s1")));
		out.put("camera_hint", encode(CameraHintS2C.STREAM_CODEC, new CameraHintS2C(
			"perspective", Map.of("mode", "third_person_back"))));
		out.put("keybind_defaults", encode(KeybindDefaultsS2C.STREAM_CODEC,
			new KeybindDefaultsS2C(List.of(new KeybindDefaultsS2C.Entry(0, "mymod:k1", 65)))));
		out.put("action_menus", encode(ActionMenusS2C.STREAM_CODEC, new ActionMenusS2C(
			List.of(new ActionMenusS2C.Menu("mymod:m1", "Menu", "key.keyboard.j",
				List.of(new ActionMenusS2C.Button("minecraft:stone", "Home", "home", "")))))));
		out.put("add_to_menu", encode(AddToMenuS2C.STREAM_CODEC, new AddToMenuS2C("home")));
		out.put("client_mod_toggle", encode(ClientModToggleS2C.STREAM_CODEC,
			new ClientModToggleS2C("mymod.jar")));
		out.put("client_mod_files", encode(ClientModFilesC2S.STREAM_CODEC, new ClientModFilesC2S(
			List.of(new ClientModFilesC2S.Entry("mymod", "My Mod", "1.0", "mymod.jar", true)))));
		out.put("client_mod_about", encode(justfatlard.pandorical.protocol.ClientModAboutC2S.STREAM_CODEC,
			new justfatlard.pandorical.protocol.ClientModAboutC2S(List.of(new justfatlard.pandorical.protocol.ClientModAboutC2S.About(
				"mymod", "MIT", "Ann", "mymod:icon.png",
				List.of(new justfatlard.pandorical.protocol.ClientModAboutC2S.Link("Homepage", "https://x")), "Lib 1.0")))));
		out.put("open_link", encode(justfatlard.pandorical.protocol.OpenLinkS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.OpenLinkS2C("https://x")));
		out.put("mod_icon", encode(justfatlard.pandorical.protocol.ModIconS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.ModIconS2C("mymod", new byte[] {1, 2, 3})));
		out.put("open_mods_folder", encode(justfatlard.pandorical.protocol.OpenModsFolderS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.OpenModsFolderS2C()));
		out.put("client_configurable", encode(justfatlard.pandorical.protocol.ClientConfigurableC2S.STREAM_CODEC,
			new justfatlard.pandorical.protocol.ClientConfigurableC2S(List.of("mymod"))));
		out.put("open_mod_config", encode(justfatlard.pandorical.protocol.OpenModConfigS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.OpenModConfigS2C("mymod")));
		out.put("setting_previews", encode(SettingPreviewsC2S.STREAM_CODEC, new SettingPreviewsC2S(
			List.of(new SettingPreviewsC2S.Entry("mymod", "shape", "dot", "mymod:textures/dot.png")))));
		out.put("capture_request", encode(CaptureRequestS2C.STREAM_CODEC, new CaptureRequestS2C(3, 512)));
		out.put("capture_part", encode(CapturePartC2S.STREAM_CODEC, new CapturePartC2S(3, 0, 1, new byte[] {1, 2, 3})));
		out.put("sync_content", encode(justfatlard.pandorical.protocol.SyncContentS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.SyncContentS2C(CONTENT_BLOCKS, List.of(CONTENT_ITEM), 2,
				List.of("mymod:shark"), List.of("mymod:crate"), List.of("mymod:weaver"), List.of("mymod:loom"),
				List.of("mymod:press"), List.of("mymod:pressing"), true)));
		out.put("sync_content_config", encode(justfatlard.pandorical.protocol.SyncContentConfigS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.SyncContentConfigS2C(CONTENT_BLOCKS, List.of(CONTENT_ITEM), 0, 1, 2,
				List.of("mymod:shark"), List.of("mymod:crate"), List.of("mymod:weaver"), List.of("mymod:loom"),
				List.of("mymod:press"), List.of("mymod:pressing"), true)));
		out.put("sync_content_config_v2", encode(justfatlard.pandorical.protocol.SyncContentConfigV2S2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.SyncContentConfigV2S2C(
				new justfatlard.pandorical.protocol.SyncContentConfigS2C(CONTENT_BLOCKS, List.of(CONTENT_ITEM), 0, 1, 2,
					List.of("mymod:shark"), List.of("mymod:crate"), List.of("mymod:weaver"), List.of("mymod:loom"),
					List.of("mymod:press"), List.of("mymod:pressing"), true))));
		out.put("sync_content_v2", encode(justfatlard.pandorical.protocol.SyncContentV2S2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.SyncContentV2S2C(
				new justfatlard.pandorical.protocol.SyncContentConfigS2C(CONTENT_BLOCKS, List.of(CONTENT_ITEM), 0, 1, 2,
					List.of("mymod:shark"), List.of("mymod:crate"), List.of("mymod:weaver"), List.of("mymod:loom"),
					List.of("mymod:press"), List.of("mymod:pressing"), true))));
		out.put("client_settings_2", encode(justfatlard.pandorical.protocol.ClientSettings2C2S.STREAM_CODEC,
			new justfatlard.pandorical.protocol.ClientSettings2C2S(List.of(new justfatlard.pandorical.protocol.ClientSettingsC2S.Mod(
				"mymod", "My Mod", "1.0", "me", "A mod", List.of(), List.of(new justfatlard.pandorical.protocol.ClientSettingsC2S.Setting(
					"volume", "Volume", "", "decimal", Map.of(), 0, 0, 0, "0.5", Map.of("min", "0"))))))));
		out.put("client_setting_refused", encode(justfatlard.pandorical.protocol.ClientSettingRefusedC2S.STREAM_CODEC,
			new justfatlard.pandorical.protocol.ClientSettingRefusedC2S("mymod", "volume", "Too loud", "0.5")));
		out.put("not_understood", encode(NotUnderstoodC2S.STREAM_CODEC,
			new NotUnderstoodC2S("component_type", "mymod:not_invented_yet")));
		out.put("inventory_button_names", encode(justfatlard.pandorical.protocol.InventoryButtonNamesS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.InventoryButtonNamesS2C(List.of(
				new justfatlard.pandorical.protocol.InventoryButtonNamesS2C.Name("mymod", "sort", "Sort")))));
		net.minecraft.core.BlockPos grave = new net.minecraft.core.BlockPos(1, 64, -2);
		out.put("ragdoll", encode(justfatlard.pandorical.protocol.RagdollS2C.STREAM_CODEC.mapStream(net.minecraft.network.FriendlyByteBuf::new),
			new justfatlard.pandorical.protocol.RagdollS2C(7, new net.minecraft.world.phys.Vec3(0.25, 0.5, -0.25), Optional.of(grave),
				Optional.of(new justfatlard.pandorical.protocol.RagdollS2C.Rest(9, new net.minecraft.world.phys.Vec3(1.5, 64, -1.5), 90F)))));
		out.put("drawn_instead", encode(justfatlard.pandorical.protocol.DrawnInsteadS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.DrawnInsteadS2C(9, grave)));
		out.put("block_sky", encode(justfatlard.pandorical.protocol.BlockSkyConfigS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.BlockSkyConfigS2C(List.of("mymod:glass"))));
		out.put("map_tile", encode(justfatlard.pandorical.protocol.MapTileS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.MapTileS2C("s", "map", 2, -1, 3, new byte[] {1, 2, 3})));
		out.put("menu_buttons", encode(justfatlard.pandorical.protocol.MenuButtonsS2C.STREAM_CODEC,
			new justfatlard.pandorical.protocol.MenuButtonsS2C(4, List.of(
				new justfatlard.pandorical.protocol.MenuButtonsS2C.Button("mymod:map", "minecraft:map", "Map", 149, 14)))));
		out.put("menu_button", encode(justfatlard.pandorical.protocol.MenuButtonC2S.STREAM_CODEC,
			new justfatlard.pandorical.protocol.MenuButtonC2S(4, "mymod:map")));
		return out;
	}

	/**
	 * Every channel this mod defines, found rather than listed.
	 *
	 * <p>Walks the mod's own class files for the payload types and reads the channel name off
	 * each one. A list written by hand is a list that stops being true the first time somebody
	 * adds a payload and forgets this file, which is the one failure a freeze cannot afford.
	 */
	private static java.util.Set<String> allChannels() {
		java.util.Set<String> out = new java.util.TreeSet<>();
		var mod = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("pandorical");
		if (mod.isEmpty()) return out;
		for (java.nio.file.Path root : mod.get().getRootPaths()) {
			try (var files = java.nio.file.Files.walk(root)) {
				for (java.nio.file.Path file : files.toList()) {
					String name = file.getFileName() == null ? "" : file.getFileName().toString();
					// The house calls them all S2C or C2S, and loading only those keeps this from
					// running the static initialiser of every class in the mod.
					if (!name.endsWith("S2C.class") && !name.endsWith("C2S.class")) continue;
					String binary = root.relativize(file).toString()
						.replace(java.io.File.separatorChar, '.')
						.replace('/', '.');
					binary = binary.substring(0, binary.length() - ".class".length());
					channelOf(binary).ifPresent(out::add);
				}
			} catch (Exception e) {
				Pandorical.LOGGER.warn("could not walk {} for payload types", root, e);
			}
		}
		return out;
	}

	/** The channel name a payload class declares, if it is one. */
	private static Optional<String> channelOf(String binaryName) {
		try {
			Class<?> type = Class.forName(binaryName, false, ProtocolFrozen.class.getClassLoader());
			if (!CustomPacketPayload.class.isAssignableFrom(type)) return Optional.empty();
			Class<?> loaded = Class.forName(binaryName, true, ProtocolFrozen.class.getClassLoader());
			Object id = loaded.getField("TYPE").get(null);
			return Optional.of(((CustomPacketPayload.Type<?>) id).id().getPath());
		} catch (ReflectiveOperationException | RuntimeException e) {
			return Optional.empty();
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		Map<String, byte[]> now = samples();
		Map<String, String> recorded = readRecorded();

		List<String> wrong = new ArrayList<>();
		StringBuilder actual = new StringBuilder();
		for (Map.Entry<String, byte[]> entry : now.entrySet()) {
			String hex = hex(entry.getValue());
			actual.append(entry.getKey()).append(' ').append(hex).append('\n');
			String was = recorded.get(entry.getKey());
			if (was == null) {
				wrong.add(entry.getKey() + " is not recorded yet");
			} else if (!was.equals(hex)) {
				wrong.add(entry.getKey() + " changed shape:\n      was " + was + "\n      now " + hex);
			}
		}
		for (String gone : recorded.keySet()) {
			if (!now.containsKey(gone)) wrong.add(gone + " is recorded but no longer encoded here");
		}
		for (String channel : allChannels()) {
			if (!now.containsKey(channel) && !NOT_YET_FROZEN.contains(channel)) {
				wrong.add(channel + " is a channel with no sample: add one to samples(), or name it"
					+ " in NOT_YET_FROZEN with a reason, so the gap is a decision and not an oversight");
			}
		}

		if (!wrong.isEmpty()) {
			// Logged rather than written to a file: the game's working directory is wiped between runs.
			for (String line : actual.toString().split("\n")) {
				Pandorical.LOGGER.error("PROTOCOL-BYTES {}", line);
			}
			throw new AssertionError("The protocol this build speaks does not match what is recorded,"
				+ " and a layout already in players' hands changing shape"
				+ " disconnects every client running protocol v" + Pandorical.PROTOCOL_VERSION + ":\n  "
				+ String.join("\n  ", wrong)
				+ "\nGive the new shape its own channel name and leave the old one alone. What this build"
				+ " encodes is in the log, on the PROTOCOL-BYTES lines, ready to record if the change"
				+ " was meant and the protocol version moved with it.");
		}
	}

	static <T> byte[] encode(StreamCodec<ByteBuf, T> codec, T value) {
		ByteBuf buf = Unpooled.buffer();
		try {
			codec.encode(buf, value);
			byte[] bytes = new byte[buf.readableBytes()];
			buf.getBytes(buf.readerIndex(), bytes);
			return bytes;
		} finally {
			buf.release();
		}
	}

	private static Map<String, String> readRecorded() {
		Map<String, String> out = new LinkedHashMap<>();
		try (InputStream in = ProtocolFrozen.class.getResourceAsStream("/protocol/v" + Pandorical.PROTOCOL_VERSION + ".txt")) {
			if (in == null) return out;
			for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
				line = line.trim();
				if (line.isEmpty() || line.startsWith("#")) continue;
				int space = line.indexOf(' ');
				// A payload with no fields encodes to nothing, so its line is a name on its own.
				if (space < 0) out.put(line, "");
				else out.put(line.substring(0, space), line.substring(space + 1).trim());
			}
		} catch (IOException e) {
			throw new AssertionError("could not read the recorded protocol bytes", e);
		}
		return out;
	}

	private static String hex(byte[] bytes) {
		StringBuilder out = new StringBuilder(bytes.length * 2);
		for (byte b : bytes) out.append("%02x".formatted(b));
		return out.toString();
	}
}
