package justfatlard.pandorical.client.mixin;

import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ModelPart.class)
public interface ModelPartChildrenAccessor {
	@Accessor("children")
	Map<String, ModelPart> pandorical$children();

	@Accessor("cubes")
	List<ModelPart.Cube> pandorical$cubes();
}
