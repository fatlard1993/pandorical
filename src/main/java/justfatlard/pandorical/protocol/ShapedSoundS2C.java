package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import justfatlard.pandorical.api.ShapedSound;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * A sound the server has shaped, to play at a spot: {@link ShapedSound}'s fields in order, then
 * where, and how far off it can still be heard. Played in the records category, so the player's
 * Jukebox/Note Blocks volume governs it.
 */
public record ShapedSoundS2C(ShapedSound sound, double x, double y, double z, float reach) implements CustomPacketPayload {
    public static final Type<ShapedSoundS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "shaped_sound"));

    public static final StreamCodec<ByteBuf, ShapedSoundS2C> STREAM_CODEC = StreamCodec.of(ShapedSoundS2C::write, ShapedSoundS2C::read);

    private static void write(ByteBuf buf, ShapedSoundS2C payload) {
        ShapedSound s = payload.sound();
        Identifier.STREAM_CODEC.encode(buf, s.sound());
        buf.writeFloat(s.volume());
        buf.writeFloat(s.pitch());
        buf.writeFloat(s.treble());
        buf.writeFloat(s.bass());
        buf.writeFloat(s.start());
        buf.writeFloat(s.length());
        buf.writeFloat(s.attack());
        buf.writeFloat(s.release());
        buf.writeFloat(s.mx());
        buf.writeFloat(s.my());
        buf.writeFloat(s.mz());
        buf.writeFloat(s.orbit());
        buf.writeFloat(s.spin());
        ByteBufCodecs.VAR_INT.encode(buf, s.layers().size());
        for (ShapedSound.Layer layer : s.layers()) {
            Identifier.STREAM_CODEC.encode(buf, layer.sound());
            buf.writeFloat(layer.volume());
            buf.writeFloat(layer.pitch());
            ByteBufCodecs.VAR_INT.encode(buf, layer.delay());
        }
        buf.writeDouble(payload.x());
        buf.writeDouble(payload.y());
        buf.writeDouble(payload.z());
        buf.writeFloat(payload.reach());
    }

    private static ShapedSoundS2C read(ByteBuf buf) {
        Identifier sound = Identifier.STREAM_CODEC.decode(buf);
        float volume = buf.readFloat(), pitch = buf.readFloat(), treble = buf.readFloat(), bass = buf.readFloat();
        float start = buf.readFloat(), length = buf.readFloat(), attack = buf.readFloat(), release = buf.readFloat();
        float mx = buf.readFloat(), my = buf.readFloat(), mz = buf.readFloat(), orbit = buf.readFloat(), spin = buf.readFloat();
        int count = ByteBufCodecs.VAR_INT.decode(buf);
        if (count < 0 || count > ShapedSound.MAX_LAYERS) throw new IllegalArgumentException("a shaped sound with " + count + " layers");
        List<ShapedSound.Layer> layers = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            layers.add(new ShapedSound.Layer(Identifier.STREAM_CODEC.decode(buf), buf.readFloat(), buf.readFloat(),
                ByteBufCodecs.VAR_INT.decode(buf)));
        }
        ShapedSound shaped = new ShapedSound(sound, volume, pitch, treble, bass, start, length, attack, release,
            mx, my, mz, orbit, spin, layers);
        return new ShapedSoundS2C(shaped, buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
