package justfatlard.pandorical.client.component;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Transformation;
import java.util.Map;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.protocol.ComponentDef;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.state.ItemDisplayEntityRenderState;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** See {@link ComponentType#ITEM_VIEW}. Drawn as an item display is, which stays sharp at any size. */
public class ItemViewComponent extends ItemIconComponent {
	/** A block turned to any side, seen from {@link #PITCH} above, is this many of its own widths across and high. */
	private static final float ACROSS = 1.42F, HIGH = 1.58F;
	private static final float YAW = 30, PITCH = 30;
	private static final float DEGREES_PER_PIXEL = 1.5F;
	private static final float DEGREES_PER_TICK = 0.8F;
	private static final int DRAG_AT = 3;

	private static final Display.RenderState STILL = new Display.RenderState(Display.GenericInterpolator.constant(Transformation.IDENTITY),
		Display.BillboardConstraints.FIXED, -1, Display.FloatInterpolator.constant(0), Display.FloatInterpolator.constant(0), -1);

	private float yaw = YAW, pitch = PITCH;
	private boolean turns = true;
	private boolean held, dragged;
	private int fromX, fromY;

	@Override
	public void init(ComponentDef def, ComponentContext context) {
		super.init(def, context);
		turns = parseBool(ComponentType.PROP_TURNS, true);
	}

	@Override
	public void updateProps(Map<String, String> changedProps) {
		super.updateProps(changedProps);
		if (changedProps.containsKey(ComponentType.PROP_TURNS)) turns = parseBool(ComponentType.PROP_TURNS, true);
	}

	@Override
	public void carryOverFrom(PandoricalComponent previous) {
		super.carryOverFrom(previous);
		ItemViewComponent old = (ItemViewComponent) previous;
		yaw = old.yaw;
		pitch = old.pitch;
		turns = old.turns;
	}

	@Override
	public void tick() {
		super.tick();
		if (turns && !held) yaw = (yaw + DEGREES_PER_TICK) % 360;
	}

	@Override
	public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		if (held) drag(mouseX, mouseY);
		if (stack.isEmpty() || context.minecraft().level == null) return;
		ItemDisplayEntityRenderState drawn = new ItemDisplayEntityRenderState();
		drawn.entityType = EntityTypes.ITEM_DISPLAY;
		drawn.lightCoords = LightCoordsUtil.FULL_BRIGHT;
		drawn.renderState = STILL;
		context.minecraft().getItemModelResolver().updateForTopItem(drawn.item, stack, ItemDisplayContext.NONE, context.minecraft().level, null, 0);
		float smooth = turns && !held ? context.minecraft().getDeltaTracker().getGameTimeDeltaPartialTick(false) * DEGREES_PER_TICK : 0;
		Quaternionf turned = new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(-pitch)).rotateY((float) Math.toRadians(yaw + smooth));
		graphics.nextStratum();
		graphics.entity(drawn, Math.min(width / ACROSS, height / HIGH), new Vector3f(), turned, null, x, y, x + width, y + height);
		graphics.nextStratum();
	}

	private void drag(int mouseX, int mouseY) {
		int across = mouseX - fromX, down = mouseY - fromY;
		if (!dragged && Math.abs(across) + Math.abs(down) < DRAG_AT) return;
		dragged = true;
		yaw = (yaw + across * DEGREES_PER_PIXEL) % 360;
		pitch = Math.clamp(pitch + down * DEGREES_PER_PIXEL, -90, 90);
		fromX = mouseX;
		fromY = mouseY;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button != InputConstants.MOUSE_BUTTON_LEFT || stack.isEmpty() || !isMouseOver(mouseX, mouseY)) return false;
		held = true;
		dragged = false;
		fromX = (int) mouseX;
		fromY = (int) mouseY;
		return true;
	}

	/** Left as it was dragged to; a press that dragged nothing stops it turning, or sets it off again. */
	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (!held || button != InputConstants.MOUSE_BUTTON_LEFT) return false;
		drag((int) mouseX, (int) mouseY);
		held = false;
		turns = !dragged && !turns;
		return true;
	}

	@Override
	public boolean isNavigable() {
		return !stack.isEmpty();
	}

	/** How far round and over it is turned, in degrees: for tests. */
	public float yaw() {
		return yaw;
	}

	public float pitch() {
		return pitch;
	}
}
