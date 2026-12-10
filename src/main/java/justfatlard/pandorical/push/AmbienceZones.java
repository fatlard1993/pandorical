package justfatlard.pandorical.push;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import justfatlard.pandorical.api.AmbienceMood;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Places a server's operators give an ambience of their own: a box in a dimension where chosen
 * strands play, others are muted, and nature hushes. A spawn town kept quiet at night, a haunted
 * build that creaks, a market that bustles: {@code /pandorical ambience zone}.
 *
 * <p>Players inside are sent {@code zone|play:<strand>}, {@code zone|mute:<strand>} and
 * {@code zone|hush} (a zone's mood adds its own), and {@code zone:<name>} for strands of a mod's own to read. Any mod may send
 * the same kinds under its own name before the bar, {@code mymod|play:<strand>}; a client takes
 * the strongest of each.
 */
public final class AmbienceZones {
    private AmbienceZones() {}

    private static final int EVERY = 20;
    private static final Map<UUID, Map<String, Float>> told = new HashMap<>();

    record Zone(String name, String dimension, BlockPos min, BlockPos max, float hush, List<String> play, List<String> mute, String mood) {
        static final Codec<Zone> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("name").forGetter(Zone::name),
            Codec.STRING.fieldOf("dimension").forGetter(Zone::dimension),
            BlockPos.CODEC.fieldOf("min").forGetter(Zone::min),
            BlockPos.CODEC.fieldOf("max").forGetter(Zone::max),
            Codec.FLOAT.optionalFieldOf("hush", 0.0F).forGetter(Zone::hush),
            Codec.STRING.listOf().optionalFieldOf("play", List.of()).forGetter(Zone::play),
            Codec.STRING.listOf().optionalFieldOf("mute", List.of()).forGetter(Zone::mute),
            Codec.STRING.optionalFieldOf("mood", "").forGetter(Zone::mood)
        ).apply(instance, Zone::new));

        boolean holds(ServerPlayer player) {
            BlockPos at = player.blockPosition();
            return player.level().dimension().identifier().toString().equals(dimension)
                && at.getX() >= min.getX() && at.getX() <= max.getX()
                && at.getY() >= min.getY() && at.getY() <= max.getY()
                && at.getZ() >= min.getZ() && at.getZ() <= max.getZ();
        }

        Zone with(float hush, List<String> play, List<String> mute) {
            return new Zone(name, dimension, min, max, hush, List.copyOf(play), List.copyOf(mute), mood);
        }

        Zone withMood(String mood) {
            return new Zone(name, dimension, min, max, hush, play, mute, mood);
        }
    }

    static final class Zones extends SavedData {
        static final Codec<Zones> CODEC = Zone.CODEC.listOf().xmap(Zones::new, zones -> zones.all);
        private static final SavedDataType<Zones> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("pandorical", "ambience_zones"), Zones::new, CODEC, DataFixTypes.LEVEL);

        private final List<Zone> all;

        Zones() {
            this(List.of());
        }

        Zones(List<Zone> zones) {
            this.all = new ArrayList<>(zones);
        }

        static Zones get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(TYPE);
        }

        Zone named(String name) {
            for (Zone zone : all) if (zone.name().equals(name)) return zone;
            return null;
        }

        void put(Zone zone) {
            all.removeIf(each -> each.name().equals(zone.name()));
            all.add(zone);
            setDirty();
        }

        boolean remove(String name) {
            boolean removed = all.removeIf(each -> each.name().equals(name));
            if (removed) setDirty();
            return removed;
        }
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % EVERY != 0) return;
            List<Zone> zones = Zones.get(server).all;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) tell(player, zones);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> told.remove(handler.getPlayer().getUUID()));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> told.clear());
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> commands(dispatcher));
        PandoricalApi.commandHelp().describe("/pandorical ambience zone add <name> <from> <to>",
            "Ops: a box in this dimension with an ambience of its own; then play, mute, hush or set a mood in it.");
    }

    private static void tell(ServerPlayer player, List<Zone> zones) {
        Map<String, Float> now = new HashMap<>();
        for (Zone zone : zones) {
            if (!zone.holds(player)) continue;
            now.put("zone:" + zone.name(), 1.0F);
            if (zone.hush() > 0.0F) now.merge("zone|hush", zone.hush(), Math::max);
            for (String strand : zone.play()) now.put("zone|play:" + strand, 1.0F);
            for (String strand : zone.mute()) now.put("zone|mute:" + strand, 1.0F);
            // The zone's mood first gives way to what the zone itself plays or mutes.
            AmbienceMood mood = AmbienceMoods.find(zone.mood());
            if (mood != null) mood.values("zone").forEach((name, value) -> {
                if (name.startsWith("zone|play:") && now.containsKey("zone|mute:" + name.substring(10))) return;
                if (name.startsWith("zone|mute:") && now.containsKey("zone|play:" + name.substring(10))) return;
                now.merge(name, value, Math::max);
            });
        }
        Map<String, Float> was = told.getOrDefault(player.getUUID(), Map.of());
        if (was.equals(now)) return;
        for (String name : was.keySet()) if (!now.containsKey(name)) PandoricalApi.setAmbience(player, name, 0.0F);
        now.forEach((name, value) -> {
            if (!value.equals(was.get(name))) PandoricalApi.setAmbience(player, name, value);
        });
        told.put(player.getUUID(), now);
    }

    private static void commands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("pandorical").then(Commands.literal("ambience").then(Commands.literal("zone")
            .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
            .then(Commands.literal("list").executes(AmbienceZones::list))
            .then(Commands.literal("add").then(Commands.argument("name", StringArgument.word())
                .then(Commands.argument("from", BlockPosArgument.blockPos()).then(Commands.argument("to", BlockPosArgument.blockPos())
                    .executes(AmbienceZones::add)))))
            .then(Commands.literal("remove").then(Commands.argument("name", StringArgument.word()).executes(context -> {
                boolean removed = Zones.get(context.getSource().getServer()).remove(StringArgument.getString(context, "name"));
                return say(context, removed ? "Zone removed." : "No zone by that name.");
            })))
            .then(Commands.literal("hush").then(Commands.argument("name", StringArgument.word())
                .then(Commands.argument("amount", FloatArgument.floatArg(0.0F, 1.0F)).executes(context ->
                    change(context, zone -> zone.with(FloatArgument.getFloat(context, "amount"), zone.play(), zone.mute()))))))
            .then(Commands.literal("play").then(Commands.argument("name", StringArgument.word())
                .then(Commands.argument("strand", IdentifierArgument.id()).executes(context -> change(context, zone -> {
                    String strand = IdentifierArgument.getId(context, "strand").toString();
                    List<String> play = new ArrayList<>(zone.play());
                    if (!play.contains(strand)) play.add(strand);
                    List<String> mute = new ArrayList<>(zone.mute());
                    mute.remove(strand);
                    return zone.with(zone.hush(), play, mute);
                })))))
            .then(Commands.literal("mute").then(Commands.argument("name", StringArgument.word())
                .then(Commands.argument("strand", IdentifierArgument.id()).executes(context -> change(context, zone -> {
                    String strand = IdentifierArgument.getId(context, "strand").toString();
                    List<String> mute = new ArrayList<>(zone.mute());
                    if (!mute.contains(strand)) mute.add(strand);
                    List<String> play = new ArrayList<>(zone.play());
                    play.remove(strand);
                    return zone.with(zone.hush(), play, mute);
                })))))
            .then(Commands.literal("mood").then(Commands.argument("name", StringArgument.word())
                .then(Commands.argument("mood", IdentifierArgument.id())
                    .suggests(SuggestionProviders.serverOnly((server, c, builder) -> SuggestionContext.suggest(
                        AmbienceMoods.all().keySet().stream().map(Identifier::toString), builder)))
                    .executes(context -> {
                        AmbienceMood mood = AmbienceMoods.find(IdentifierArgument.getId(context, "mood").toString());
                        if (mood == null) return say(context, "No mood by that name; there are " + AmbienceMoods.all().keySet() + ".");
                        return change(context, zone -> zone.withMood(mood.id().toString()));
                    }))))
            .then(Commands.literal("clear").then(Commands.argument("name", StringArgument.word()).executes(context ->
                change(context, zone -> zone.with(0.0F, List.of(), List.of()).withMood("")))))
        )));
    }

    private static int add(CommandContext<CommandSourceStack> context) {
        BlockPos a = BlockPosArgument.getBlockPos(context, "from"), b = BlockPosArgument.getBlockPos(context, "to");
        String name = StringArgument.getString(context, "name");
        Zones zones = Zones.get(context.getSource().getServer());
        Zone was = zones.named(name);
        zones.put(new Zone(name, context.getSource().getLevel().dimension().identifier().toString(),
            new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ())),
            new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ())),
            was == null ? 0.0F : was.hush(), was == null ? List.of() : was.play(), was == null ? List.of() : was.mute(),
            was == null ? "" : was.mood()));
        return say(context, "Zone " + name + " set. Now /pandorical ambience zone play, mute, hush or mood " + name + " ...");
    }

    private static int change(CommandContext<CommandSourceStack> context, java.util.function.UnaryOperator<Zone> how) {
        Zones zones = Zones.get(context.getSource().getServer());
        Zone zone = zones.named(StringArgument.getString(context, "name"));
        if (zone == null) return say(context, "No zone by that name; add it first.");
        Zone changed = how.apply(zone);
        zones.put(changed);
        return say(context, describe(changed));
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        List<Zone> all = Zones.get(context.getSource().getServer()).all;
        if (all.isEmpty()) return say(context, "No ambience zones.");
        for (Zone zone : all) say(context, describe(zone));
        return all.size();
    }

    private static String describe(Zone zone) {
        return zone.name() + " in " + zone.dimension() + " from " + zone.min().toShortString() + " to " + zone.max().toShortString()
            + (zone.mood().isEmpty() ? "" : ", sounding " + zone.mood())
            + (zone.hush() > 0 ? ", hushed " + Math.round(zone.hush() * 100) + "%" : "")
            + (zone.play().isEmpty() ? "" : ", playing " + String.join(" ", zone.play()))
            + (zone.mute().isEmpty() ? "" : ", muting " + String.join(" ", zone.mute()));
    }

    private static int say(CommandContext<CommandSourceStack> context, String words) {
        context.getSource().sendSuccess(() -> Component.literal(words), false);
        return 1;
    }
}
