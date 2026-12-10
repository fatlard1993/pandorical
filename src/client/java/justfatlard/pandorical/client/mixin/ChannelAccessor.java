package justfatlard.pandorical.client.mixin;

import com.mojang.blaze3d.audio.Channel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A channel's OpenAL source, for the echo and muffling. */
@Mixin(Channel.class)
public interface ChannelAccessor {
	@Accessor("source")
	int pandorical$source();
}
