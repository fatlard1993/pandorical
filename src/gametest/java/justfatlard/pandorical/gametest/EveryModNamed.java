package justfatlard.pandorical.gametest;

import justfatlard.pandorical.settings.ModCatalog;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;

import java.util.ArrayList;
import java.util.List;

/**
 * Every item and block of every mod in the game has a name in its language, every command a word
 * on what it is for, and no lang file, changelog or README joins with a dash.
 *
 * <p>Run alone it covers Pandorical; in mc-smoke's client with every mod in it, the whole suite. It
 * checks outside a session body, because that run is at smoke level, where bodies are skipped.
 */
public final class EveryModNamed implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical");
		int[] checked = {0};
		List<String> unnamed = context.computeOnClient(client -> {
			List<String> out = new ArrayList<>();
			for (var mod : FabricLoader.getInstance().getAllMods()) {
				String id = mod.getMetadata().getId();
				if (ModCatalog.isPlumbing(id)) continue;
				checked[0]++;
				out.addAll(Smoke.unnamed(id));
			}
			return out;
		});
		if (!unnamed.isEmpty()) {
			throw new AssertionError("No name in any lang file for " + String.join(", ", unnamed)
				+ ": the game shows the raw key wherever it names a thing without its stack, as Block Tip and the statistics screen do, and a world, biome or structure reads as its id");
		}
		List<String> lowercased = new ArrayList<>();
		for (var mod : FabricLoader.getInstance().getAllMods()) {
			String id = mod.getMetadata().getId();
			if (!ModCatalog.isPlumbing(id)) lowercased.addAll(Smoke.lowercased(id));
		}
		if (!lowercased.isEmpty()) {
			throw new AssertionError("Names not in Title Case: " + String.join(", ", lowercased)
				+ ": every name in the game capitalizes its words, as Owl Plushie");
		}
		List<String> dashed = new ArrayList<>();
		for (var mod : FabricLoader.getInstance().getAllMods()) {
			String id = mod.getMetadata().getId();
			if (!ModCatalog.isPlumbing(id)) for (String entry : Smoke.dashed(id)) dashed.add(id + " " + entry);
		}
		if (!dashed.isEmpty()) {
			throw new AssertionError("A lang file, changelog or README joins with a dash in " + String.join(", ", dashed)
				+ ": the suite's text uses a colon, a comma or a full stop");
		}
		List<String> undescribed = context.computeOnClient(client -> {
			List<String> out = new ArrayList<>();
			for (var mod : FabricLoader.getInstance().getAllMods()) {
				String id = mod.getMetadata().getId();
				if (ModCatalog.isPlumbing(id)) continue;
				for (String command : Smoke.undescribed(id)) out.add(id + " " + command);
			}
			return out;
		});
		if (!undescribed.isEmpty()) {
			throw new AssertionError("Nothing said of " + String.join(", ", undescribed)
				+ ": a mod's page in the mod menu lists each with no word of what it is for");
		}
		System.out.println("[pandorical test] PASSED EveryModNamed, " + checked[0] + " mods checked");
	}
}
