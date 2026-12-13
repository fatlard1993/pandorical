package justfatlard.pandorical.client.ambience;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import justfatlard.pandorical.client.settings.ClientPrefs;
import justfatlard.pandorical.client.api.ClientSettingsApi;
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
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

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
    private static final String WEIGHT = "ambience_weight";
    private static final String THUNDER = "ambience_thunder";
    private static final String ACOUSTICS = "ambience_acoustics";
    private static final String MUSIC = "ambience_music";
    private static final String WIND = "ambience_wind_visible";
    private static final String DOPPLER = "ambience_doppler";
    private static final String ARROWS = "ambience_arrows";
    private static final int SURVEY_TICKS = 40;
    private static final int CALL_TICKS = 20;
    /** How long birds sing out after rain, in ticks. */
    private static final int AFTER_RAIN_TICKS = 1200;

    private static Boolean on, readout, weight, thunder, acoustics, music, wind, doppler, arrows;
    private static Double volume;
    private static final Map<Strand.Family, Boolean> families = new EnumMap<>(Strand.Family.class);

    static final RandomSource random = RandomSource.create();
    private static final Map<Identifier, Bed> beds = new HashMap<>();
    private static Surroundings surroundings = Surroundings.NOWHERE;
    private static int ticks;
    private static float lastRain, stormComing, afterRain, wettest;
    /** Blocks walked between footsteps, near enough vanilla's own. */
    private static final float STRIDE = 1.7F;
    /** Others' footsteps are heard out to this far. */
    private static final double OTHERS_REACH = 24.0;
    /** How long the player drips after coming out of water or rain, in ticks. */
    private static final int DRIPPING_TICKS = 200;
    private static final Map<Identifier, Float> beats = new HashMap<>();
    private static final Map<Entity, Gait> gaits = new WeakHashMap<>();
    private static float dripping;
    private static boolean wet;
    private static final float[] gustPhase = {random.nextFloat() * 6.3F, random.nextFloat() * 6.3F, random.nextFloat() * 6.3F};

    /** On Pandorical's page, under the Sounds heading {@link justfatlard.pandorical.client.settings.PandoricalPage} has open: the switch, then what it plays. */
    public static void settings(ClientSettingsApi.Group group) {
        group.toggle(KEY, "Richer ambience",
                "Vanilla's own sounds layered by where you are, the hour and the weather: wind up high, birds in the woods, insects at night, drips underground",
                Ambience::on, Ambience::setOn)
            .defaultsTo(false)
            .decimal(VOLUME, "Ambience volume", "Vanilla's Ambient/Environment slider applies on top", 0.0, 2.0, 0.05, Ambience::volume, Ambience::setVolume)
            .defaultsTo(1.0).enabledWhen(Ambience::on);
        for (Strand.Family family : Strand.Family.values()) {
            group.toggle(KEY + "_" + family.key, family.label, family.description,
                    () -> enabled(family), value -> setEnabled(family, value))
                .defaultsTo(true).enabledWhen(Ambience::on);
        }
        group.toggle(WEIGHT, "Weight in your steps",
                "Your own footsteps land heavier sprinting and lower in tough armor; the one setting here that changes a vanilla sound",
                Ambience::weight, Ambience::setWeight)
            .defaultsTo(true).enabledWhen(Ambience::on);
        group.toggle(THUNDER, "Thunder from afar",
                "Thunder arrives late by the strike's distance, quieter and lower the further off it was; this changes a vanilla sound",
                Ambience::distantThunder, Ambience::setDistantThunder)
            .defaultsTo(true).enabledWhen(Ambience::on);
        group.toggle(MUSIC, "Music steps aside",
                "Vanilla's music fades back for a storm, the deep dark, a raid or a weeping portal, and comes back after",
                Ambience::musicAside, Ambience::setMusicAside)
            .defaultsTo(true).enabledWhen(Ambience::on);
        group.toggle(WIND, "Wind you can see",
                "Leaves blow off the trees in the gusts you hear",
                Ambience::windVisible, Ambience::setWindVisible)
            .defaultsTo(true).enabledWhen(Ambience::on);
        group.toggle(Discoveries.KEY, "Discovery chime",
                "The first time you step into a kind of structure in a world, a soft chime and its name; needs Pandorical on the server",
                Discoveries::on, Discoveries::setOn)
            .defaultsTo(true).enabledWhen(Ambience::on);
        if (!Acoustics.SOUND_PHYSICS) {
            group.toggle(ACOUSTICS, "Echo and muffling",
                    "Every sound in the world rings in the room you hear it from, caves long and halls short, and comes through walls and water muffled",
                    Ambience::acoustics, Ambience::setAcoustics)
                .defaultsTo(true).enabledWhen(Ambience::on);
        }
        group.toggle(DOPPLER, "Sounds bend as they pass",
                "A minecart, an arrow or a friend flying past rises in pitch coming and falls going, as sounds do",
                Ambience::doppler, Ambience::setDoppler)
            .defaultsTo(true).enabledWhen(Ambience::on);
        group.toggle(ARROWS, "Arrows whistle past",
                "An arrow, a trident or a fireball that passes close by whistles as it goes",
                Ambience::arrows, Ambience::setArrows)
            .defaultsTo(true).enabledWhen(Ambience::on);
        group.toggle(READOUT, "Show what's playing", "A list in the corner of the screen of where you are and each sound's share, for tuning",
                Ambience::readout, Ambience::setReadout)
            .defaultsTo(false).enabledWhen(Ambience::on);
    }

    public static void register() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new Strands());
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(justfatlard.pandorical.protocol.AmbienceValueS2C.TYPE,
            (payload, context) -> {
                if (Float.isNaN(payload.value()) || payload.value() == 0.0F) sent.remove(payload.name());
                else sent.put(payload.name(), payload.value());
                if (payload.name().contains("|")) rule();
            });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(justfatlard.pandorical.protocol.FarSoundS2C.TYPE,
            (payload, context) -> FarSounds.heard(payload));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(justfatlard.pandorical.protocol.ShapedSoundS2C.TYPE,
            (payload, context) -> ShapedSounds.heard(payload));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(justfatlard.pandorical.protocol.ShapedSoundToS2C.TYPE,
            (payload, context) -> ShapedSounds.heard(payload.sound(), true));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            sent.clear();
            rule();
        });
        ClientTickEvents.END_CLIENT_TICK.register(Ambience::tick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("pandorical", "ambience_readout"), Ambience::drawReadout);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) ->
            dispatcher.register(ClientCommands.literal("ambience").executes(command -> {
                for (String line : report()) command.getSource().sendFeedback(Component.literal(line));
                return 1;
            }).then(ClientCommands.literal("tune").executes(command -> {
                // The chat screen closes after the command; the tuning screen opens after it.
                tuneNext = true;
                return 1;
            }))));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (tuneNext && client.gui.screen() == null) {
                tuneNext = false;
                client.gui.setScreen(new AmbienceTuneScreen());
            }
        });
    }

    private static void tick(Minecraft client) {
        Player player = client.player;
        if (client.level == null || player == null || !on()) {
            silence();
            Doppler.on = false;
            return;
        }
        if (client.isPaused()) return;
        ticks++;
        voices = Math.min(VOICES, voices + VOICES_A_TICK);
        Doppler.on = doppler();
        if (ticks % SURVEY_TICKS == 0 || surroundings == Surroundings.NOWHERE) {
            surroundings = Surroundings.survey(client.level, player, random, surroundings);
            Acoustics.hear(surroundings);
        }
        moveWeather(client.level.getRainLevel(1.0F));
        moveBody(player);

        float master = (float) volume();
        boolean calling = ticks % CALL_TICKS == 0;
        Set<Identifier> present = new HashSet<>();
        for (Strand strand : Strands.all()) {
            present.add(strand.id());
            double amount = amountOf(strand);
            float own = master * (float) tune(strand);
            if (strand.kind() == Strand.Kind.BED) {
                float target = (float) Math.min(1.0, amount) * strand.volume() * own;
                Bed bed = beds.get(strand.id());
                // The game stops every sound on its own now and then, leaving a bed that thinks it plays.
                if (bed == null || bed.isStopped() || !client.getSoundManager().isActive(bed)) {
                    if (target < 0.001F) continue;
                    bed = new Bed(strand, strand.from() == Strand.From.PORTAL ? surroundings.portal()
                        : strand.from() == Strand.From.OUTSIDE ? outsideFrom(player) : source(strand));
                    if (strand.from().anchored() && source(strand) == null) continue;
                    beds.put(strand.id(), bed);
                    client.getSoundManager().play(bed);
                }
                bed.target = target;
                if (strand.from() == Strand.From.PORTAL && surroundings.portal() != null) bed.at(surroundings.portal());
                Vec3 anchored = source(strand);
                if (anchored != null) bed.at(anchored);
                if (strand.from() == Strand.From.OUTSIDE) bed.at(outsideFrom(player));
            } else if (strand.kind() == Strand.Kind.CALL) {
                if (calling && random.nextDouble() < amount / 60.0 * (CALL_TICKS / 20.0)) call(client, player, strand, own);
            } else if (strand.kind() == Strand.Kind.BEAT) {
                float phase = amount <= 0.0 ? 0.0F : beats.getOrDefault(strand.id(), 0.0F) + (float) (amount / 1200.0);
                if (phase >= 1.0F) {
                    phase -= 1.0F;
                    call(client, player, strand, own);
                }
                beats.put(strand.id(), phase);
            }
        }
        walk(client, player, master);
        if (arrows()) Flights.watch(client, player, master);
        if (windVisible()) WindYouSee.blow(client, surroundings, ticks);
        // A strand a reload took away fades out rather than stopping dead.
        beds.forEach((id, bed) -> {
            if (!present.contains(id)) bed.target = 0.0F;
        });
    }

    /** Where a strand that sounds from a block or a creature finds it now, if it is still about. */
    private static @Nullable Vec3 source(Strand strand) {
        if (strand.from() == Strand.From.NEAR) {
            BlockPos at = surroundings.nearest(strand.at());
            return at == null ? null : Vec3.atCenterOf(at);
        }
        if (strand.from() == Strand.From.ENTITY) {
            var creature = surroundings.creature(strand.at());
            return creature == null ? null : creature.getEyePosition();
        }
        if (strand.from() == Strand.From.PLACE) {
            BlockPos at = surroundings.placed(strand.at());
            return at == null ? null : Vec3.atCenterOf(at);
        }
        if (strand.from() == Strand.From.FRAMED) {
            var frame = surroundings.frame(strand.at());
            return frame == null ? null : frame.position();
        }
        return null;
    }

    /** Where a bed of what's outside stands: on the listener out in it, at the nearest way out when shut in. */
    private static Vec3 outsideFrom(Player player) {
        Vec3 opening = surroundings.opening();
        return opening != null ? opening : player.getEyePosition();
    }

    /** A strand's own loudness formula, from 0 to 1; 1 without one. */
    private static float loudness(Strand strand) {
        if (strand.loudness() == null) return 1.0F;
        double value = strand.loudness().at(surroundings);
        return Double.isFinite(value) ? (float) Math.clamp(value, 0.0, 1.0) : 0.0F;
    }

    /**
     * What the server says to play, mute and hush, from zones and mods, each sent as
     * {@code <source>|play:<strand>}, {@code <source>|mute:<strand>} or {@code <source>|hush}:
     * the strongest of each, gathered whenever one changes.
     */
    private static volatile Map<String, Float> played = Map.of(), muted = Map.of();
    private static volatile float ruledHush;

    private static void rule() {
        Map<String, Float> play = new HashMap<>(), mute = new HashMap<>();
        float hush = 0.0F;
        for (var entry : sent.entrySet()) {
            String name = entry.getKey();
            int bar = name.indexOf('|');
            if (bar < 0) continue;
            String what = name.substring(bar + 1);
            if (what.startsWith("play:")) play.merge(what.substring(5), entry.getValue(), Math::max);
            else if (what.startsWith("mute:")) mute.merge(what.substring(5), entry.getValue(), Math::max);
            else if (what.equals("hush")) hush = Math.max(hush, entry.getValue());
        }
        played = Map.copyOf(play);
        muted = Map.copyOf(mute);
        ruledHush = hush;
    }

    /** A bed a zone plays sounds full; a call or beat, this many a minute. */
    private static final double PLAYED_CALLS = 6.0;

    private static double amountOf(Strand strand) {
        if (!enabled(strand.family()) || tune(strand) <= 0.0) return 0.0;
        String id = strand.id().toString();
        if (muted.containsKey(id)) return 0.0;
        Float play = played.get(id);
        if (play != null) {
            // Played where it is, if it sounds from something there; a zone can't conjure the something.
            if (strand.from().anchored() && source(strand) == null) return 0.0;
            return Math.max(own(strand), play * (strand.kind() == Strand.Kind.BED ? 1.0 : PLAYED_CALLS));
        }
        return own(strand);
    }

    private static double own(Strand strand) {
        Surroundings asked = surroundings;
        if (strand.from() == Strand.From.PORTAL) {
            asked = surroundings.far();
            if (asked == null) return 0.0;
        }
        double amount = strand.amount().at(asked);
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
        float loudness = strand.volume() * master * loudness(strand) * (0.7F + random.nextFloat() * 0.3F);
        if (loudness <= 0.0F) return;
        if (strand.muffled()) loudness *= 1.0F - 0.65F * surroundings.get("indoors");
        float pitch = strand.lowPitch() + random.nextFloat() * (strand.highPitch() - strand.lowPitch());
        if (strand.from() == Strand.From.SELF) {
            // At the player's own hand, so it turns with them.
            playNear(client, strand, strand.sound(), loudness, pitch, 0.35, -0.4, -0.2);
            return;
        }
        Vec3 from;
        if (strand.from().anchored()) {
            // From the very block, creature or frame, so the sound is only ever where its source is.
            Vec3 at = source(strand);
            if (at == null) return;
            from = at;
            loudness *= 0.25F + 0.75F * switch (strand.from()) {
                case NEAR -> surroundings.near(strand.at());
                case ENTITY -> surroundings.entity(strand.at());
                case PLACE -> surroundings.place(strand.at());
                default -> surroundings.framed(strand.at());
            };
        } else if (strand.from() == Strand.From.PORTAL) {
            Vec3 portal = surroundings.portal();
            if (portal == null) return;
            from = portal.add(random.nextDouble() - 0.5, random.nextDouble() * 2 - 1, random.nextDouble() - 0.5);
        } else if (strand.from() == Strand.From.OUTSIDE && surroundings.opening() != null) {
            // Shut in, what's outside comes in by the nearest way out.
            from = surroundings.opening().add(random.nextDouble() - 0.5, random.nextDouble() - 0.5, random.nextDouble() - 0.5);
        } else if (strand.from() == Strand.From.BELL) {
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
        play(client, strand, loudness, pitch, from, 0);

        float cavern = surroundings.get("cavern");
        if (cavern > 0.25F && !Acoustics.active()) {
            Vec3 opposite = eye.subtract(from.subtract(eye));
            play(client, strand, loudness * 0.35F * cavern, pitch, opposite, 3 + Math.round(cavern * 6));
        }
    }

    /**
     * Health and dripping, which move every tick. Dripping starts on stepping out of water or
     * rain and runs out over ten seconds.
     */
    private static void moveBody(Player player) {
        surroundings.about(player, true);
        surroundings.set("health", player.getMaxHealth() > 0 ? player.getHealth() / player.getMaxHealth() : 1.0F);
        boolean nowWet = player.isInWaterOrRain();
        if (nowWet) dripping = 0.0F;
        else if (wet) dripping = 1.0F;
        else dripping = Math.max(0.0F, dripping - 1.0F / DRIPPING_TICKS);
        wet = nowWet;
        surroundings.set("dripping", dripping);
        surroundings.moving(player);
        surroundings.set("raid", raidOn(Minecraft.getInstance()) ? 1 : 0);
        surroundings.set("dreaming", sent("pandorical:dreaming"));
        // Ice with water under it, which booms and creaks across a frozen lake.
        BlockPos under = player.getOnPos();
        surroundings.set("thin_ice", player.level().getBlockState(under).is(net.minecraft.world.level.block.Blocks.ICE)
            && player.level().getFluidState(under.below()).is(net.minecraft.tags.FluidTags.WATER) ? 1 : 0);
        // Nature holds its breath near a shrieker, in an ancient city, or where a server mod hushes it.
        surroundings.set("hush", Math.clamp(Math.max(Math.max(Math.max(sent("pandorical:hush"), ruledHush), surroundings.near("minecraft:sculk_shrieker") * 1.5F),
            sent("structure:minecraft:ancient_city")), 0.0F, 1.0F));
        Discoveries.notice(Minecraft.getInstance());
        surroundings.set("air", player.getMaxAirSupply() > 0 ? Math.max(0, player.getAirSupply()) / (float) player.getMaxAirSupply() : 1.0F);
    }

    /**
     * The player's own footfalls come from vanilla's, exactly ({@link #stepped}); everyone else's
     * by the distance they walk on the ground, a step each stride. Jumps and landings are anyone
     * leaving the ground or coming back to it.
     */
    private static void walk(Minecraft client, Player player, float master) {
        boolean anyOthers = false;
        for (Strand strand : Strands.all()) {
            if (strand.kind().walking() && strand.who() == Strand.Who.OTHERS && enabled(strand.family())) anyOthers = true;
        }
        airborne(client, player, true, master);
        if (anyOthers) {
            for (Entity entity : client.level.entitiesForRendering()) {
                if (entity == player || !(entity instanceof LivingEntity walker) || !walker.isAlive()) continue;
                if (walker.distanceToSqr(player) > OTHERS_REACH * OTHERS_REACH) continue;
                if (stridden(walker)) walked(client, walker, false, Strand.Kind.STEP, 0.0F, master);
                airborne(client, walker, false, master);
            }
            surroundings.about(player, true);
        }
    }

    /** Vanilla played a footstep for the player: lay the step strands over it. */
    public static void stepped(Player player) {
        Minecraft client = Minecraft.getInstance();
        if (player != client.player || !on() || surroundings == Surroundings.NOWHERE) return;
        walked(client, player, true, Strand.Kind.STEP, 0.0F, (float) volume());
        surroundings.about(player, true);
    }

    /** The player swung to attack: at the air or a creature, not at a block they mean to break. */
    public static void swung() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || !on() || surroundings == Surroundings.NOWHERE) return;
        if (client.hitResult != null && client.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) return;
        walked(client, client.player, true, Strand.Kind.SWING, 0.0F, (float) volume());
        surroundings.about(client.player, true);
    }

    private static boolean stridden(LivingEntity walker) {
        if (!walker.onGround() || walker.isPassenger() || walker.isCrouching()) return false;
        Gait gait = gaits.computeIfAbsent(walker, w -> new Gait());
        gait.walked += (float) Math.hypot(walker.getX() - walker.xo, walker.getZ() - walker.zo);
        if (gait.walked < STRIDE) return false;
        gait.walked -= STRIDE;
        if (gait.walked > STRIDE) gait.walked = 0.0F;
        return true;
    }

    /** Leaving the ground is a jump when they rise; coming back after a few ticks is a landing, by the drop. */
    private static void airborne(Minecraft client, LivingEntity walker, boolean self, float master) {
        Gait gait = gaits.computeIfAbsent(walker, w -> new Gait());
        boolean grounded = walker.onGround() && !walker.isPassenger();
        if (gait.grounded && !grounded && walker.getDeltaMovement().y > 0.1 && !walker.isInWater()) {
            walked(client, walker, self, Strand.Kind.JUMP, 0.0F, master);
        }
        if (!grounded) {
            gait.airTicks++;
            gait.peak = gait.grounded ? (float) walker.getY() : Math.max(gait.peak, (float) walker.getY());
        } else if (!gait.grounded && gait.airTicks >= 4 && !walker.isInWater()) {
            walked(client, walker, self, Strand.Kind.LAND, Math.max(0.0F, gait.peak - (float) walker.getY()), master);
        }
        if (grounded) gait.airTicks = 0;
        gait.grounded = grounded;
    }

    private static void walked(Minecraft client, LivingEntity walker, boolean self, Strand.Kind kind, float fall, float master) {
        surroundings.about(walker, self);
        surroundings.set("fall", fall);
        Gait gait = gaits.computeIfAbsent(walker, w -> new Gait());
        if (kind == Strand.Kind.STEP) gait.left = !gait.left;
        for (Strand strand : Strands.all()) {
            if (strand.kind() != kind || (strand.who() == Strand.Who.SELF) != self) continue;
            double chance = amountOf(strand);
            if (chance <= 0.0 || random.nextDouble() >= chance) continue;
            float loudness = strand.volume() * master * (float) tune(strand) * loudness(strand) * (0.7F + random.nextFloat() * 0.3F);
            Identifier sound = strand.sound();
            if (strand.borrows()) {
                sound = switch (strand.borrowed()) {
                    case WORN -> wornSound(walker);
                    case BRUSHED -> brushedSound(walker);
                    case GROUND -> groundSound(walker, kind == Strand.Kind.LAND);
                };
                if (sound == null) continue;
                if (strand.borrowed() == Strand.Borrowed.WORN) loudness *= 0.4F + 0.6F * surroundings.get("armor");
            }
            float pitch = strand.lowPitch() + random.nextFloat() * (strand.highPitch() - strand.lowPitch());
            if (self) {
                // A step falls a little to one side, then the other, as two feet do.
                playNear(client, strand, sound, loudness, pitch, kind == Strand.Kind.STEP ? (gait.left ? -0.2 : 0.2) : 0.0, -1.2, 0.0);
            } else {
                voice(client, strand, sound, loudness, pitch, new Vec3(walker.getX(), walker.getY() + 0.3, walker.getZ()), false,
                    SoundInstance.Attenuation.LINEAR, 0);
            }
        }
        surroundings.set("fall", 0.0F);
    }

    private static @Nullable Identifier brushedSound(LivingEntity walker) {
        BlockState plant = Surroundings.brushed(walker);
        if (plant == null) return null;
        return plant.getSounds(walker.level()).hitSound().map(sound -> sound.value().location()).orElse(null);
    }

    private static @Nullable Identifier groundSound(LivingEntity walker, boolean landing) {
        BlockState ground = walker.level().getBlockState(walker.getOnPos());
        if (ground.isAir()) return null;
        BlockSoundSet sounds = ground.getSounds(walker.level());
        return (landing ? sounds.fallSound() : sounds.stepSound()).map(sound -> sound.value().location()).orElse(null);
    }

    /**
     * How much heavier the player's own footsteps fall: louder sprinting, lower and louder in
     * tough armor, by its toughness, so netherite is heaviest and a mod's armor weighs what it
     * says. Vanilla's step sound is played through this when the setting is on.
     */
    public static float stepVolume(Player player) {
        if (!weighted(player)) return 1.0F;
        return (player.isSprinting() ? 1.2F : 1.0F) * (1.0F + 0.3F * heaviness(player));
    }

    public static float stepPitch(Player player) {
        return weighted(player) ? 1.0F - 0.1F * heaviness(player) : 1.0F;
    }

    private static boolean weighted(Player player) {
        return player == Minecraft.getInstance().player && on() && weight();
    }

    private static float heaviness(Player player) {
        return Math.clamp((float) player.getAttributeValue(Attributes.ARMOR_TOUGHNESS) / 12.0F, 0.0F, 1.0F);
    }

    /** Distance walked toward the next stride, and whether the walker was on the ground and since when. */
    private static final class Gait {
        float walked, peak;
        int airTicks;
        boolean grounded = true, left;
    }

    /** One of the walker's armor pieces, at random, by the sound given it in {@code ambience_worn} or else its own equip sound. */
    private static @Nullable Identifier wornSound(LivingEntity walker) {
        List<Identifier> sounds = new ArrayList<>(4);
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            var piece = walker.getItemBySlot(slot);
            Identifier given = Strands.wornSound(piece);
            if (given != null) {
                sounds.add(given);
                continue;
            }
            Equippable equippable = piece.get(DataComponents.EQUIPPABLE);
            if (equippable != null) equippable.equipSound().ifPresent(sound -> sounds.add(sound.value().location()));
        }
        return sounds.isEmpty() ? null : sounds.get(random.nextInt(sounds.size()));
    }

    /** At the listener, offset in their own frame: x to the right, y up, z ahead is negative. */
    private static void playNear(Minecraft client, Strand strand, Identifier sound, float volume, float pitch, double x, double y, double z) {
        voice(client, strand, sound, volume, pitch, new Vec3(x, y, z), true, SoundInstance.Attenuation.NONE, 0);
    }

    private static void play(Minecraft client, Strand strand, float volume, float pitch, Vec3 at, int delay) {
        voice(client, strand, strand.sound(), volume, pitch, at, false, SoundInstance.Attenuation.NONE, delay);
    }

    /** How many voices may start in a burst, and how many more each tick allows: a layered pattern must not take every channel the game has. */
    private static final int VOICES = 40;
    private static final int VOICES_A_TICK = 2;
    private static int voices = VOICES;

    /**
     * Plays a strand's whole voice: every layer, at every step of its pattern, each shaped as the
     * strand says. A plain strand is one layer, once.
     */
    private static void voice(Minecraft client, Strand strand, Identifier sound, float volume, float pitch, Vec3 at, boolean relative,
                              SoundInstance.Attenuation attenuation, int delay) {
        voice(client, strand, sound, SoundSource.AMBIENT, volume, pitch, at, relative, attenuation, delay);
    }

    private static void voice(Minecraft client, Strand strand, Identifier sound, SoundSource category, float volume, float pitch, Vec3 at,
                              boolean relative, SoundInstance.Attenuation attenuation, int delay) {
        for (Strand.Step step : strand.pattern()) {
            for (Strand.Layer layer : strand.layers()) {
                if (voices <= 0) return;
                voices--;
                Identifier which = layer.sound() != null ? layer.sound() : sound;
                float start = layer.startLow() + random.nextFloat() * (layer.startHigh() - layer.startLow());
                AmbienceSound.Tone tone = layer.treble() < 1.0F || layer.bass() < 1.0F || start > 0.0F
                    ? new AmbienceSound.Tone(layer.treble(), layer.bass(), start) : AmbienceSound.Tone.PLAIN;
                int length = Math.round(layer.length() * 20), attack = Math.round(layer.attack() * 20), release = Math.round(layer.release() * 20);
                boolean moving = layer.mx() != 0 || layer.my() != 0 || layer.mz() != 0;
                AmbienceSound.Shape shape = length > 0 || attack > 0 || moving
                    ? new AmbienceSound.Shape(length, attack, release, layer.mx() / 20, layer.my() / 20, layer.mz() / 20) : AmbienceSound.Shape.PLAIN;
                var instance = new AmbienceSound.Voice(strand.subtitle(), which, category,
                    volume * step.volume() * layer.volume(), pitch * step.pitch() * layer.pitch(), 0, attenuation,
                    at.x + step.dx() + layer.dx(), at.y + step.dy() + layer.dy(), at.z + step.dz() + layer.dz(), relative, tone, shape);
                int late = delay + step.delay() + layer.delay();
                if (late > 0) client.getSoundManager().playDelayed(instance, late);
                else client.getSoundManager().play(instance);
            }
        }
    }

    /**
     * Plays a strand now, wherever its sounds would come from or, without one near, a few blocks
     * ahead: to hear it while tuning, whatever the place and hour. A bed plays for a few seconds.
     */
    static void audition(Strand strand) {
        Minecraft client = Minecraft.getInstance();
        Player player = client.player;
        if (player == null || strand.sound() == null) return;
        float loud = strand.volume() * (float) volume() * (float) Math.max(0.25, tune(strand));
        float pitch = strand.lowPitch() + random.nextFloat() * (strand.highPitch() - strand.lowPitch());
        Vec3 at = source(strand);
        if (at == null) at = player.getEyePosition().add(player.getLookAngle().scale(6));
        if (strand.kind() == Strand.Kind.BED) {
            Strand.Layer first = strand.layers().get(0);
            var tone = new AmbienceSound.Tone(first.treble(), first.bass(), 0.0F);
            client.getSoundManager().play(new AmbienceSound.Voice(strand.subtitle(), strand.sound(), SoundSource.AMBIENT, loud, pitch, 0,
                SoundInstance.Attenuation.NONE, 0, 0, 0, true, tone, new AmbienceSound.Shape(AUDITION_TICKS, 10, 30, 0, 0, 0)));
            return;
        }
        voices = VOICES;
        voice(client, strand, strand.sound(), loud, pitch, at, false, SoundInstance.Attenuation.NONE, 0);
    }

    private static final int AUDITION_TICKS = 80;

    /**
     * Plays a composed sound in place of the sound the game asked for by its id: at its place,
     * volume and pitch, in its category, falling off as it would. Played whether or not the
     * ambience is on: a composed sound is a mod's own, not a texture.
     */
    public static void compose(Strand composed, SoundInstance asked) {
        Minecraft client = Minecraft.getInstance();
        if (composed.sound() == null) return;
        float pitch = composed.lowPitch() + random.nextFloat() * (composed.highPitch() - composed.lowPitch());
        voice(client, composed, composed.sound(), asked.getSource(), Sounding.askedVolume(asked) * composed.volume(), Sounding.askedPitch(asked) * pitch,
            new Vec3(asked.getX(), asked.getY(), asked.getZ()), asked.isRelative(), asked.getAttenuation(), 0);
    }

    /** Plays a composed sound at the listener's ear, as the ambience's own: a structure's motif. */
    static void playComposed(Strand composed) {
        if (composed.sound() == null) return;
        voice(Minecraft.getInstance(), composed, composed.sound(), SoundSource.AMBIENT, composed.volume() * (float) volume(),
            composed.lowPitch(), Vec3.ZERO, true, SoundInstance.Attenuation.NONE, 0);
    }

    private static void silence() {
        for (Bed bed : beds.values()) bed.target = 0.0F;
        surroundings = Surroundings.NOWHERE;
        Acoustics.hear(surroundings);
    }

    /** How much of a strand, by id, sounds now: a bed's share, or a call's times a minute. For tests. */
    public static double amount(String strand) {
        for (Strand each : Strands.all()) if (each.id().toString().equals(strand)) return amountOf(each);
        return 0.0;
    }

    /** How many far-off sounds of this id the server has had this client hear; for tests. */
    public static int farHeard(Identifier sound) {
        return FarSounds.heard(sound);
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
        lines.add(String.format(Locale.ROOT, "soft %.2f  speed %.1f%s%s%s  music %.0f%%  /ambience tune to set each sound", s.get("soft"), s.get("speed"),
            s.get("riding") > 0 ? "  riding" : "", s.get("raid") > 0 ? "  raid" : "", s.get("dreaming") > 0 ? "  dreaming" : "", musicShare() * 100));
        if (s.far() != null) {
            Surroundings far = s.far();
            lines.add(String.format(Locale.ROOT, "portal %.2f  weeping %.2f  past it: %s", far.get("portal"), far.get("weeping"),
                far.is("nether") ? "the nether" : far.is("end") ? "the end" : "the overworld"));
        }
        boolean any = false;
        for (Strand strand : Strands.all()) {
            double amount = amountOf(strand);
            if (amount <= 0.0) continue;
            any = true;
            String name = strand.id().getNamespace().equals("pandorical") ? strand.id().getPath() : strand.id().toString();
            lines.add(switch (strand.kind()) {
                case BED -> String.format(Locale.ROOT, "  %s  %.0f%%", name, Math.min(1.0, amount) * 100);
                case STEP -> String.format(Locale.ROOT, "  %s  %.0f%% of steps", name, Math.min(1.0, amount) * 100);
                case JUMP, LAND, SWING -> String.format(Locale.ROOT, "  %s  %.0f%% of %ss", name, Math.min(1.0, amount) * 100,
                    strand.kind().name().toLowerCase(Locale.ROOT));
                default -> String.format(Locale.ROOT, "  %s  %.1f a minute", name, amount);
            });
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

    private static boolean tuneNext;

    /** Whether a raid's bar is showing: the raid is on, or just won or lost. */
    private static boolean raidOn(Minecraft client) {
        var overlay = (justfatlard.pandorical.client.mixin.BossHealthOverlayAccessor) client.gui.hud.getBossOverlay();
        for (var event : overlay.pandorical$events().values()) {
            if (event.getName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translatable
                && translatable.getKey().startsWith("event.minecraft.raid")) return true;
        }
        return false;
    }

    /** A strand's own volume, as the tuning screen set it: 1 as the strand has it, 0 silent, up to 2. */
    public static double tune(Strand strand) {
        return tunes.computeIfAbsent(strand.id(), id -> {
            try {
                return Double.parseDouble(ClientPrefs.get(tuneKey(id), "1.0"));
            } catch (NumberFormatException e) {
                return 1.0;
            }
        });
    }

    public static void setTune(Strand strand, double value) {
        double clamped = Math.clamp(value, 0.0, 2.0);
        tunes.put(strand.id(), clamped);
        ClientPrefs.set(tuneKey(strand.id()), Double.toString(clamped));
    }

    private static final Map<Identifier, Double> tunes = new HashMap<>();

    private static String tuneKey(Identifier id) {
        return "ambience_tune_" + id.getNamespace() + "_" + id.getPath().replace('/', '_');
    }

    /**
     * How much of its own volume vanilla's music keeps: less in a storm, in the deep dark, through
     * a raid or beside a weeping portal; vanilla's fade carries it there and back.
     */
    public static float musicShare() {
        if (!on() || !musicAside() || surroundings == Surroundings.NOWHERE) return 1.0F;
        Surroundings s = surroundings;
        float aside = Math.max(Math.max(s.get("thunder") * 0.5F, s.get("deep_dark") * 0.7F),
            Math.max(s.get("raid") * 0.6F, s.get("portal") * s.get("weeping") * 0.6F));
        return 1.0F - aside;
    }

    /** Numbers the server has sent for strands to read with {@code value("mod:name")}, until it leaves. */
    private static final java.util.Map<String, Float> sent = new java.util.concurrent.ConcurrentHashMap<>();

    /** Every name the server has sent a number for, for the structure discoveries. */
    static Set<String> sentNames() {
        return sent.keySet();
    }

    /** A number the server sent by this name; 0 until it sends one. */
    public static float sent(String name) {
        return sent.getOrDefault(name, 0.0F);
    }

    /** True when thunder should roll in from afar. */
    public static boolean distantThunder() {
        if (thunder == null) thunder = ClientPrefs.getBoolean(THUNDER, true);
        return on() && thunder;
    }

    private static void setDistantThunder(boolean value) {
        thunder = value;
        ClientPrefs.set(THUNDER, value);
    }

    private static boolean musicAside() {
        if (music == null) music = ClientPrefs.getBoolean(MUSIC, true);
        return music;
    }

    private static void setMusicAside(boolean value) {
        music = value;
        ClientPrefs.set(MUSIC, value);
    }

    private static boolean windVisible() {
        if (wind == null) wind = ClientPrefs.getBoolean(WIND, true);
        return wind;
    }

    private static void setWindVisible(boolean value) {
        wind = value;
        ClientPrefs.set(WIND, value);
    }

    /** The echo and muffling setting itself; {@link Acoustics#active} says whether they are in use. */
    static boolean acoustics() {
        if (acoustics == null) acoustics = ClientPrefs.getBoolean(ACOUSTICS, true);
        return acoustics;
    }

    private static void setAcoustics(boolean value) {
        acoustics = value;
        ClientPrefs.set(ACOUSTICS, value);
    }

    static boolean arrows() {
        if (arrows == null) arrows = ClientPrefs.getBoolean(ARROWS, true);
        return arrows;
    }

    private static void setArrows(boolean value) {
        arrows = value;
        ClientPrefs.set(ARROWS, value);
    }

    public static boolean doppler() {
        if (doppler == null) doppler = ClientPrefs.getBoolean(DOPPLER, true);
        return doppler;
    }

    private static void setDoppler(boolean value) {
        doppler = value;
        ClientPrefs.set(DOPPLER, value);
    }

    private static boolean weight() {
        if (weight == null) weight = ClientPrefs.getBoolean(WEIGHT, true);
        return weight;
    }

    private static void setWeight(boolean value) {
        weight = value;
        ClientPrefs.set(WEIGHT, value);
    }

    static double volume() {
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
    private static final class Bed extends AbstractTickableSoundInstance implements AmbienceSound {
        float target;
        private final @Nullable Component subtitle;
        private final AmbienceSound.@Nullable Tone tone;

        @Override
        public @Nullable Component subtitle() {
            return subtitle;
        }

        @Override
        public AmbienceSound.@Nullable Tone tone() {
            return tone;
        }

        /** A bed with somewhere to stand stays there, as a portal's does; one without follows the listener. */
        Bed(Strand strand, @Nullable Vec3 at) {
            super(SoundEvent.createVariableRangeEvent(strand.sound()), SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
            this.looping = true;
            this.relative = at == null;
            this.attenuation = Attenuation.NONE;
            this.pitch = strand.lowPitch();
            this.volume = 0.0F;
            this.subtitle = strand.subtitle();
            Strand.Layer first = strand.layers().get(0);
            this.tone = first.treble() < 1.0F || first.bass() < 1.0F ? new AmbienceSound.Tone(first.treble(), first.bass(), 0.0F) : null;
            if (at != null) at(at);
        }

        void at(Vec3 where) {
            this.x = where.x;
            this.y = where.y;
            this.z = where.z;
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
