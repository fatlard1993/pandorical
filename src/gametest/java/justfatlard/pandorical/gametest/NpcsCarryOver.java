package justfatlard.pandorical.gametest;

import java.util.List;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.npc.Npc;
import justfatlard.pandorical.npc.Npcs;
import justfatlard.pandorical.npc.Skin;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.storage.TagValueInput;

/**
 * An NPC npcd saved before its NPCs were Pandorical's loads as one of Pandorical's, keeping its
 * handle, owner-less state, skin, name-shown flag and program, and holding what npcd kept that is
 * still npcd's (its clicks and errands) for npcd to take once, and then not again.
 */
public final class NpcsCarryOver implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> session.onServer(server -> {
			ServerLevel level = (ServerLevel) session.player().level();

			CompoundTag click = new CompoundTag();
			click.putBoolean("command", false);
			click.putString("text", "Mind the step.");
			ListTag clicks = new ListTag();
			clicks.add(click);

			CompoundTag npcd = new CompoundTag();
			npcd.putString("handle", "oldtimer");
			npcd.putString("skin", "player");
			npcd.putString("skin_value", "Notch");
			npcd.putBoolean("look_at_players", false);
			npcd.put("clicks", clicks);

			CompoundTag saved = new CompoundTag();
			saved.putString("id", Npcs.LEGACY_ID.toString());
			saved.put("npcd", npcd);

			Entity loaded = EntityType.create(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved),
				level, new EntitySpawnRequest(EntitySpawnReason.LOAD, true)).orElse(null);
			if (!(loaded instanceof Npc npc)) throw new AssertionError("an NPC npcd saved loaded as " + loaded);
			if (!npc.getHandle().equals("oldtimer")) throw new AssertionError("its handle came back as " + npc.getHandle());
			if (!(npc.getSkin() instanceof Skin.OfPlayer player) || !player.name().equals("Notch")) {
				throw new AssertionError("its skin came back as " + npc.getSkin());
			}
			if (npc.looksAtPlayers()) throw new AssertionError("it forgot it was told not to watch players");

			List<CompoundTag> taken = npc.takeLegacy("clicks");
			if (taken.size() != 1 || !taken.get(0).getStringOr("text", "").equals("Mind the step.")) {
				throw new AssertionError("its clicks were not kept for npcd: " + taken);
			}
			if (!npc.takeLegacy("clicks").isEmpty()) throw new AssertionError("its clicks were handed over twice");
			if (!npc.takeLegacy("errands").isEmpty()) throw new AssertionError("it had errands it was never given");

			if (!PandoricalApi.npcs().isValidHandle("oldtimer")) throw new AssertionError("a plain handle is refused");
			npc.discard();
		}));
	}
}
