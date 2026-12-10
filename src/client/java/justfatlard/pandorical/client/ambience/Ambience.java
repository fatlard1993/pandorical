package justfatlard.pandorical.client.ambience;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import justfatlard.pandorical.client.settings.ClientPrefs;
import justfatlard.pandorical.client.settings.ClientSettings;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Vanilla, but richer and more aware of where you are: the game's own sounds layered by place,
 * hour and weather, beneath what vanilla already plays. What plays is data, {@link Strands}; this
 * keeps the loops fading, rolls the calls, and keeps what moves between looks around: the gusts,
 * a storm coming on, the clearing after rain.
 *
 * <p>Off until the player turns it on. It plays as ambient sound, so vanilla's Ambient/Environment
 * slider governs it too.
 */
public final class Ambience {
    private Ambience() {}

    private static final String KEY = "ambience";
    private static final String VOLUME = "ambience_volume";
    private static final String READOUT = "ambience_readout";
    private static final int SURVEY_TICKS = 40;
    private static final int CALL_TICKS = 20;
    /** How long birds sing out after rain, in ticks. */
    private static final int AFTER_RAIN_TICKS = 1200;

    private static Boolean on, readout;
    private static Double volume;
    private static final Map<Strand.Family, Boolean> families = new EnumMap<>(Strand.Family.class);

    private static final RandomSource random = RandomSource.create();
    private static final Map<Identifier, Bed> beds = new HashMap<>();
    private static Surroundings surroundings = Surroundings.NOWHERE;
    private static int ticks;
    private static float lastRain, stormComing, afterRain, wettest;
    private static final float[] gustPhase = {random.nextFloat() * 6.3F, random.nextFloat() * 6.3F, random.nextFloat() * 6.3F};

    public static void register() {
        var group = ClientSettings.INSTANCE.group("pandorical", "Pandorical")
            .toggle(KEY, "Richer ambience",
                "Vanilla's own sounds layered by where you are, the hour and the weather: wind up high, birds in the woods, insects at night, drips underground",
                Ambience::on, Ambience::setOn)
            .defaultsTo(false)
            .section("Richer ambience", "What plays, and how loud; vanilla's Ambient/Environment slider applies on top", true)
            .decimal(VOLUME, "Volume", "", 0.0, 2.0, 0.05, Ambience::volume, Ambience::setVolume)
            .defaultsTo(1.0).enabledWhen(Ambience::on);
        for (Strand.Family family : Strand.Family.values()) {
            group.toggle(KEY + "_" + family.key, family.label, family.description,
                    () -> enabled(family), value -> setEnabled(family, value))
                .defaultsTo(true).enabledWhen(Ambience::on);
        }
        group.toggle(READOUT, "Show what's playing", "A list in the corner of the screen of where you are and each sound's share, for tuning",
                Ambience::readout, Ambience::setReadout)
            .defaultsTo(false).enabledWhen(Ambience::on);

        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new Strands());
        ClientTickEvents.END_CLIENT_TICK.register(Ambience::tick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("pandorical", "ambience_readout"), Ambience::drawReadout);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) ->
            dispatcher.register(ClientCommands.literal("ambience").executes(command -> {
                for (String line : report()) command.getSource().sendFeedback(Component.literal(line));
                return 1;
            })));
    }

    private static void tick(Minecraft client) {
        Player player = client.player;
        if (client.level == null || player == null || !on()) {
            silence();
            return;
        }
        if (client.isPaused()) return;
        ticks++;
        if (ticks % SURVEY_TICKS == 0 || surroundings == Surroundings.NOWHERE) {
            surroundings = Surroundings.survey(client.level, player, random, surroundings);
        }
        moveWeather(client.level.getRainLevel(1.0F));

        float master = (float) volume();
        boolean calling = ticks % CALL_TICKS == 0;
        Set<Identifier> present = new HashSet<>();
        for (Strand strand : Strands.all()) {
            present.add(strand.id());
            double amount = amountOf(strand);
            if (strand.kind() == Strand.Kind.BED) {
                float target = (float) Math.min(1.0, amount) * strand.volume() * master;
                Bed bed = beds.get(strand.id());
                // The game stops every sound on its own now and then, leaving a bed that thinks it plays.
                if (bed == null || bed.isStopped() || !client.getSoundManager().isActive(bed)) {
                    if (target < 0.001F) continue;
                    bed = new Bed(strand);
                    beds.put(strand.id(), bed);
                    client.getSoundManager().play(bed);
                }
                bed.target = target;
            } else if (calling && random.nextDouble() < amount / 60.0 * (CALL_TICKS / 20.0)) {
                call(client, player, strand, master);
            }
        }
        // A strand a reload took away fades out rather than stopping dead.
        beds.forEach((id, bed) -> {
            if (!present.contains(id)) bed.target = 0.0F;
        });
    }

    private static double amountOf(Strand strand) {
        if (!enabled(strand.family())) return 0.0;
        double amount = strand.amount().at(surroundings);
        return Double.isFinite(amount) ? Math.max(0.0, amount) : 0.0;
    }

    /**
     * The weather between looks around. Rain rising is a storm coming on; rain that was heavy and
     * has stopped leaves a while of after-rain. Gusts are three slow swells laid over each other.
     */
    private static void moveWeather(float rain) {
        stormComing = rain > lastRain + 0.0001F ? Math.min(1.0F, stormComing + 0.04F) : stormComing * 0.985F;
        wettest = rain > 0.0F ? Math.max(wettest, rain) : wettest;
        if (rain < 0.05F && lastRain >= 0.05F && wettest > 0.3F) {
            afterRain = 1.0F;
            wettest = 0.0F;
        } else {
            afterRain = Math.max(0.0F, afterRain - 1.0F / AFTER_RAIN_TICKS);
        }
        lastRain = rain;
        float gust = 0.5F
            + 0.30F * (float) Math.sin(ticks / 600.0 * Math.PI * 2 + gustPhase[0])
            + 0.15F * (float) Math.sin(ticks / 170.0 * Math.PI * 2 + gustPhase[1])
            + 0.10F * (float) Math.sin(ticks / 53.0 * Math.PI * 2 + gustPhase[2]);
        surroundings.set("gust", Math.clamp(gust + stormComing * 0.3F, 0.0F, 1.0F));
        surroundings.set("storm_coming", stormComing);
        surroundings.set("after_rain", afterRain);
    }

    /** From somewhere around the player, or from its bell; in a big cave, with an echo off the far wall. */
    private static void call(Minecraft client, Player player, Strand strand, float master) {
        Vec3 eye = player.getEyePosition();
        float loudness = strand.volume() * master * (0.7F + random.nextFloat() * 0.3F);
        if (strand.muffled()) loudness *= 1.0F - 0.65F * surroundings.get("indoors");
        Vec3 from;
        if (strand.from() == Strand.From.BELL) {
            BlockPos bell = surroundings.bell();
            if (bell == null) return;
            Vec3 toward = Vec3.atCenterOf(bell).subtract(eye);
            double distance = toward.length();
            from = distance < 1 ? eye : eye.add(toward.scale(Math.min(distance, 16) / distance));
            loudness *= 0.3F + 0.7F * surroundings.get("bell");
        } else {
            double angle = random.nextDouble() * Math.PI * 2;
            double distance = 6 + random.nextDouble() * 10;
            double rise = surroundings.get("underground") > 0.5F ? random.nextDouble() * 6 - 3 : random.nextDouble() * 8 - 1;
            from = eye.add(Math.cos(angle) * distance, rise, Math.sin(angle) * distance);
        }
        float pitch = strand.lowPitch() + random.nextFloat() * (strand.highPitch() - strand.lowPitch());
        play(client, strand.sound(), loudness, pitch, from, 0);

        float cavern = surroundings.get("cavern");
        if (cavern > 0.25F) {
            Vec3 opposite = eye.subtract(from.subtract(eye));
            play(client, strand.sound(), loudness * 0.35F * cavern, pitch, opposite, 3 + Math.round(cavern * 6));
        }
    }

    private static void play(Minecraft client, Identifier sound, float volume, float pitch, Vec3 at, int delay) {
        client.getSoundManager().play(new SimpleSoundInstance(sound, SoundSource.AMBIENT, volume, pitch,
            SoundInstance.createUnseededRandom(), false, delay, SoundInstance.Attenuation.NONE, at.x, at.y, at.z, false));
    }

    private static void silence() {
        for (Bed bed : beds.values()) bed.target = 0.0F;
        surroundings = Surroundings.NOWHERE;
    }

    /** What the last look around found; for tests and the readout. */
    public static Surroundings surroundings() {
        return surroundings;
    }

    /** The loops sounding now, by strand. */
    public static Set<String> beds() {
        Set<String> names = new java.util.TreeSet<>();
        beds.forEach((id, bed) -> {
            if (!bed.isStopped()) names.add(id.toString());
        });
        return names;
    }

    private static List<String> report() {
        List<String> lines = new ArrayList<>();
        if (!on()) {
            lines.add("Richer ambience is off; turn it on in the mods screen.");
            return lines;
        }
        Surroundings s = surroundings;
        lines.add(String.format(Locale.ROOT, "open %.2f  indoors %.2f  underground %.2f  cavern %.2f  %+.0f over sea",
            s.get("open"), s.get("indoors"), s.get("underground"), s.get("cavern"), s.get("altitude")));
        lines.add(String.format(Locale.ROOT, "daylight %.2f%s%s%s  rain %.2f  snow %.2f  thunder %.2f  gust %.2f%s%s",
            s.get("daylight"), s.is("dawn") ? " dawn" : "", s.is("dusk") ? " dusk" : "", s.is("full_moon") ? " full moon" : "",
            s.get("rain"), s.get("snow"), s.get("thunder"), s.get("gust"),
            s.get("storm_coming") > 0.05F ? String.format(Locale.ROOT, "  storm coming %.2f", s.get("storm_coming")) : "",
            s.get("after_rain") > 0.0F ? String.format(Locale.ROOT, "  after rain %.2f", s.get("after_rain")) : ""));
        boolean any = false;
        for (Strand strand : Strands.all()) {
            double amount = amountOf(strand);
            if (amount <= 0.0) continue;
            any = true;
            String name = strand.id().getNamespace().equals("pandorical") ? strand.id().getPath() : strand.id().toString();
            lines.add(strand.kind() == Strand.Kind.BED
                ? String.format(Locale.ROOT, "  %s  %.0f%%", name, Math.min(1.0, amount) * 100)
                : String.format(Locale.ROOT, "  %s  %.1f a minute", name, amount));
        }
        if (!any) lines.add("  nothing plays here");
        return lines;
    }

    private static void drawReadout(GuiGraphicsExtractor graphics) {
        Minecraft client = Minecraft.getInstance();
        if (!on() || !readout() || client.player == null || client.gui.screen() != null) return;
        int y = graphics.guiHeight() / 3;
        for (String line : report()) {
            graphics.text(client.font, line, 4, y, 0xFFE0E0E0, true);
            y += client.font.lineHeight + 1;
        }
    }

    public static boolean on() {
        if (on == null) on = ClientPrefs.getBoolean(KEY, false);
        return on;
    }

    private static void setOn(boolean value) {
        on = value;
        ClientPrefs.set(KEY, value);
    }

    private static boolean readout() {
        if (readout == null) readout = ClientPrefs.getBoolean(READOUT, false);
        return readout;
    }

    private static void setReadout(boolean value) {
        readout = value;
        ClientPrefs.set(READOUT, value);
    }

    private static double volume() {
        if (volume == null) {
            try {
                volume = Double.parseDouble(ClientPrefs.get(VOLUME, "1.0"));
            } catch (NumberFormatException e) {
                volume = 1.0;
            }
        }
        return volume;
    }

    private static void setVolume(double value) {
        volume = value;
        ClientPrefs.set(VOLUME, Double.toString(value));
    }

    private static boolean enabled(Strand.Family family) {
        return families.computeIfAbsent(family, f -> ClientPrefs.getBoolean(KEY + "_" + f.key, true));
    }

    private static void setEnabled(Strand.Family family, boolean value) {
        families.put(family, value);
        ClientPrefs.set(KEY + "_" + family.key, value);
    }

    /** A loop that follows the listener and eases toward the volume it is given, stopping once silent. */
    private static final class Bed extends AbstractTickableSoundInstance {
        float target;

        Bed(Strand strand) {
            super(SoundEvent.createVariableRangeEvent(strand.sound()), SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
            this.looping = true;
            this.relative = true;
            this.attenuation = Attenuation.NONE;
            this.pitch = strand.lowPitch();
            this.volume = 0.0F;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            float step = Math.max(0.002F, Math.abs(target - volume) * 0.05F);
            volume = volume < target ? Math.min(target, volume + step) : Math.max(target, volume - step);
            if (target <= 0.0F && volume <= 0.0F) stop();
        }
    }
}
