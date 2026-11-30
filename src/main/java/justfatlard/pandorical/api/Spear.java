package justfatlard.pandorical.api;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ToolMaterial;

/**
 * The numbers {@code Item.Properties#spear} takes after the material, in its order, with vanilla's
 * own seven as constants. Durations are in seconds and speeds in blocks per second.
 *
 * <p>Build the server's item with {@link #apply} and hand the same value to
 * {@link ItemRegistration#spear}, and the client's copy cannot swing differently.
 */
public record Spear(float attackDuration, float damageMultiplier, float delay,
        float dismountMaxDuration, float dismountMinSpeed,
        float knockbackMaxDuration, float knockbackMinSpeed,
        float damageMaxDuration, float damageMinRelativeSpeed) {

    public static final Spear WOOD = new Spear(0.65F, 0.7F, 0.75F, 5.0F, 14.0F, 10.0F, 5.1F, 15.0F, 4.6F);
    public static final Spear STONE = new Spear(0.75F, 0.82F, 0.7F, 4.5F, 13.0F, 9.0F, 5.1F, 13.75F, 4.6F);
    public static final Spear COPPER = new Spear(0.85F, 0.82F, 0.65F, 4.0F, 12.0F, 8.25F, 5.1F, 12.5F, 4.6F);
    public static final Spear IRON = new Spear(0.95F, 0.95F, 0.6F, 2.5F, 11.0F, 6.75F, 5.1F, 11.25F, 4.6F);
    public static final Spear GOLD = new Spear(0.95F, 0.7F, 0.7F, 3.5F, 13.0F, 8.5F, 5.1F, 13.75F, 4.6F);
    public static final Spear DIAMOND = new Spear(1.05F, 1.075F, 0.5F, 3.0F, 10.0F, 6.5F, 5.1F, 10.0F, 4.6F);
    public static final Spear NETHERITE = new Spear(1.15F, 1.2F, 0.4F, 2.5F, 9.0F, 5.5F, 5.1F, 8.75F, 4.6F);

    public Item.Properties apply(Item.Properties properties, ToolMaterial material) {
        return properties.spear(material, attackDuration, damageMultiplier, delay,
            dismountMaxDuration, dismountMinSpeed, knockbackMaxDuration, knockbackMinSpeed,
            damageMaxDuration, damageMinRelativeSpeed);
    }

    float[] numbers() {
        return new float[] { attackDuration, damageMultiplier, delay, dismountMaxDuration,
            dismountMinSpeed, knockbackMaxDuration, knockbackMinSpeed, damageMaxDuration,
            damageMinRelativeSpeed };
    }
}
