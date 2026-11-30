package justfatlard.pandorical.api;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ToolMaterial;

public class ItemRegistration {
    private String modelId = "";
    private String toolSpec = "";
    private int maxStackSize = 64;
    private boolean hasGlint = false;

    /**
     * Not acted on by the client: appearance comes from
     * {@code assets/<namespace>/items/<path>.json} in your jar.
     */
    public ItemRegistration model(String modelId) {
        this.modelId = modelId;
        return this;
    }

    public ItemRegistration maxStackSize(int maxStackSize) {
        this.maxStackSize = maxStackSize;
        return this;
    }

    /** Not acted on by the client; put the glint on the server-side item's components. */
    public ItemRegistration hasGlint(boolean hasGlint) {
        this.hasGlint = hasGlint;
        return this;
    }

    /**
     * Declare the item a tool, so the client mines with it as the server does. Without it the
     * client's stand-in has no tool component and digs at bare-hand speed.
     *
     * @param kind one of {@code axe}, {@code pickaxe}, {@code shovel}, {@code hoe}, {@code sword}
     */
    public ItemRegistration tool(String kind, ToolMaterial material,
            float attackDamage, float attackSpeed) {
        this.toolSpec = spec(kind, material, attackDamage, attackSpeed);
        return this;
    }

    /**
     * Declare the item a spear, with the same {@link Spear} its server item was built with.
     * Without it the client's stand-in has no reach, no stab and no charge, and jabs like a fist.
     * A client older than 15.41.0 leaves it plain.
     */
    public ItemRegistration spear(ToolMaterial material, Spear spear) {
        this.toolSpec = spec("spear", material, spear.numbers());
        return this;
    }

    private static String spec(String kind, ToolMaterial material, float... numbers) {
        var fields = new ArrayList<>(List.of(
            kind,
            material.incorrectBlocksForDrops().location().toString(),
            String.valueOf(material.durability()),
            String.valueOf(material.speed()),
            String.valueOf(material.attackDamageBonus()),
            String.valueOf(material.enchantmentValue()),
            material.repairItems().location().toString()));
        for (float n : numbers) fields.add(String.valueOf(n));
        return String.join("|", fields);
    }

    public String getToolSpec() { return toolSpec; }

    public String getModelId() { return modelId; }
    public int getMaxStackSize() { return maxStackSize; }
    public boolean hasGlint() { return hasGlint; }
}
