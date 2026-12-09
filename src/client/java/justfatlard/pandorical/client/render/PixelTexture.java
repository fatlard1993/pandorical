package justfatlard.pandorical.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Pixels held on this side and drawn under an id: set them, then upload. The texture manager only
 * names a texture handed to it and never frees it, so closing this frees the GPU texture too.
 */
public final class PixelTexture implements AutoCloseable {
	private static final Map<Identifier, PixelTexture> LIVE = new HashMap<>();

	private final NativeImage pixels;
	private final TextureResources resources;
	private final Identifier id;

	/** A blank texture of this size. */
	public static PixelTexture blank(Identifier id, int width, int height) {
		return new PixelTexture(id, new NativeImage(width, height, true));
	}

	/** A texture that owns this image from now on: close the texture, never the image. */
	public static PixelTexture of(Identifier id, NativeImage image) {
		return new PixelTexture(id, image);
	}

	private PixelTexture(Identifier id, NativeImage image) {
		this.id = id;
		this.pixels = image;
		Supplier<String> label = id::toString;
		this.resources = TextureResources.from2dImage(label, image);
		release(id);
		Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(this.resources));
		LIVE.put(id, this);
	}

	/** Frees the texture drawn under this id, if this class made it. */
	public static void release(Identifier id) {
		PixelTexture live = LIVE.get(id);
		if (live != null) live.close();
	}

	public Identifier id() {
		return this.id;
	}

	public NativeImage pixels() {
		return this.pixels;
	}

	public void upload() {
		this.pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), this.resources.texture());
	}

	@Override
	public void close() {
		if (LIVE.get(this.id) != this) return;
		LIVE.remove(this.id);
		Minecraft.getInstance().getTextureManager().release(this.id);
		this.resources.close();
		this.pixels.close();
	}
}
