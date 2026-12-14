package dev.phyce.naturalspeech.configs;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import dev.phyce.naturalspeech.configs.json.uservoiceconfigs.NPCIDVoiceConfigDatum;
import dev.phyce.naturalspeech.configs.json.uservoiceconfigs.NPCNameVoiceConfigDatum;
import dev.phyce.naturalspeech.configs.json.uservoiceconfigs.PlayerNameVoiceConfigDatum;
import dev.phyce.naturalspeech.configs.json.uservoiceconfigs.VoiceConfigDatum;
import dev.phyce.naturalspeech.tts.MagicUsernames;
import dev.phyce.naturalspeech.tts.VoiceID;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import javax.annotation.CheckForNull;
import lombok.Value;
import net.runelite.client.util.Text;
import net.runelite.http.api.RuneLiteAPI;

/**
 * Reads and writes the player and NPC voice lists for import and export.
 * <p>
 * Export writes the same JSON the plugin stores its voices in.
 * Import reads that JSON, or one voice per line:
 * <pre>
 * Hans=libritts:12              NPC name
 * npc:Hans=libritts:12          NPC name
 * player:Zezima=libritts:40     player name
 * npcid:3077=libritts:5         NPC id
 * Hans=libritts:12, vctk:3      voices after the first are fallbacks, used in order
 * # comment
 * </pre>
 */
public final class VoiceListText {

	public static final String PLAYER_PREFIX = "player:";
	public static final String NPC_PREFIX = "npc:";
	public static final String NPC_ID_PREFIX = "npcid:";

	private static final Gson PRETTY_GSON = RuneLiteAPI.GSON.newBuilder().setPrettyPrinting().create();

	private VoiceListText() {}

	@Value
	public static class ParseResult {
		VoiceConfigDatum voices;
		List<String> problems;

		public int count() {
			return VoiceListText.count(voices);
		}
	}

	public static int count(VoiceConfigDatum voices) {
		return voices.getPlayerNameVoiceConfigData().size()
			+ voices.getNpcNameVoiceConfigData().size()
			+ voices.getNpcIDVoiceConfigData().size();
	}

	/**
	 * Copies the given voice lists for export, sorted, leaving out entries that have no voice.
	 */
	public static VoiceConfigDatum exportDatum(List<PlayerNameVoiceConfigDatum> players,
											   List<NPCNameVoiceConfigDatum> npcNames,
											   List<NPCIDVoiceConfigDatum> npcIds) {
		VoiceConfigDatum export = new VoiceConfigDatum();

		players.stream()
			.sorted(Comparator.comparing(PlayerNameVoiceConfigDatum::getPlayerName))
			.forEach(datum -> {
				List<VoiceID> voices = presentVoices(datum.getVoiceIDs());
				if (voices.isEmpty()) return;

				PlayerNameVoiceConfigDatum copy = new PlayerNameVoiceConfigDatum(datum.getPlayerName());
				copy.getVoiceIDs().addAll(voices);
				export.getPlayerNameVoiceConfigData().add(copy);
			});

		npcNames.stream()
			.sorted(Comparator.comparing(NPCNameVoiceConfigDatum::getNpcName))
			.forEach(datum -> {
				List<VoiceID> voices = presentVoices(datum.getVoiceIDs());
				if (voices.isEmpty()) return;

				NPCNameVoiceConfigDatum copy = new NPCNameVoiceConfigDatum(datum.getNpcName());
				copy.getVoiceIDs().addAll(voices);
				export.getNpcNameVoiceConfigData().add(copy);
			});

		npcIds.stream()
			.sorted(Comparator.comparingInt(NPCIDVoiceConfigDatum::getNpcId))
			.forEach(datum -> {
				List<VoiceID> voices = presentVoices(datum.getVoiceIDs());
				if (voices.isEmpty()) return;

				NPCIDVoiceConfigDatum copy = new NPCIDVoiceConfigDatum(datum.getNpcId());
				copy.setNpcName(datum.getNpcName());
				copy.getVoiceIDs().addAll(voices);
				export.getNpcIDVoiceConfigData().add(copy);
			});

		return export;
	}

	public static String toJson(VoiceConfigDatum voices) {
		return PRETTY_GSON.toJson(voices);
	}

	/**
	 * Parses an export or name=voice lines. Never throws on bad input: entries that can't be read
	 * are left out and described in {@link ParseResult#getProblems()}.
	 */
	public static ParseResult parse(String text) {
		Entries entries = new Entries();
		List<String> problems = new ArrayList<>();

		if (text.strip().startsWith("{")) {
			parseJson(text.strip(), entries, problems);
		}
		else {
			parseLines(text, entries, problems);
		}

		return new ParseResult(entries.toDatum(), problems);
	}

	private static void parseLines(String text, Entries entries, List<String> problems) {
		String[] lines = text.split("\\R");
		for (int i = 0; i < lines.length; i++) {
			String line = lines[i].strip();
			if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;

			String problem = parseLine(line, entries);
			if (problem != null) problems.add("Line " + (i + 1) + ": " + problem);
		}
	}

	@CheckForNull
	private static String parseLine(String line, Entries entries) {
		int equals = line.indexOf('=');
		if (equals < 0) return "missing \"=\", expected name=voice, for example Hans=libritts:12";

		List<VoiceID> voices = new ArrayList<>();
		for (String part : line.substring(equals + 1).split(",")) {
			String idString = part.strip();
			if (idString.isEmpty()) continue;

			VoiceID voiceID = VoiceID.fromIDString(idString);
			if (voiceID == null) return "\"" + idString + "\" is not a voice ID, for example libritts:12";
			if (!voices.contains(voiceID)) voices.add(voiceID);
		}
		if (voices.isEmpty()) return "no voice after \"=\"";

		String key = line.substring(0, equals).strip();
		String lowerKey = key.toLowerCase();
		if (lowerKey.startsWith(PLAYER_PREFIX)) {
			return entries.addPlayer(key.substring(PLAYER_PREFIX.length()), voices);
		}
		if (lowerKey.startsWith(NPC_ID_PREFIX)) {
			return entries.addNpcId(key.substring(NPC_ID_PREFIX.length()).strip(), null, voices);
		}
		if (lowerKey.startsWith(NPC_PREFIX)) {
			return entries.addNpcName(key.substring(NPC_PREFIX.length()), voices);
		}
		return entries.addNpcName(key, voices);
	}

	private static void parseJson(String json, Entries entries, List<String> problems) {
		VoiceConfigDatum data;
		try {
			data = RuneLiteAPI.GSON.fromJson(json, VoiceConfigDatum.class);
		} catch (JsonParseException e) {
			problems.add("This is not a Natural Speech voice export (" + e.getMessage() + ")");
			return;
		}
		if (data == null) {
			problems.add("The export is empty");
			return;
		}

		// Gson fills fields as written, so any list, name or voice may be missing (null)
		List<PlayerNameVoiceConfigDatum> players = data.getPlayerNameVoiceConfigData();
		for (int i = 0; players != null && i < players.size(); i++) {
			PlayerNameVoiceConfigDatum datum = players.get(i);
			String problem;
			if (datum == null || datum.getPlayerName() == null) {
				problem = "no player name";
			}
			else {
				List<VoiceID> voices = validVoices(datum.getVoiceIDs());
				problem = voices == null || voices.isEmpty()
					? "no valid voice"
					: entries.addPlayer(datum.getPlayerName(), voices);
			}
			if (problem != null) problems.add("Player entry " + (i + 1) + ": " + problem);
		}

		List<NPCNameVoiceConfigDatum> npcNames = data.getNpcNameVoiceConfigData();
		for (int i = 0; npcNames != null && i < npcNames.size(); i++) {
			NPCNameVoiceConfigDatum datum = npcNames.get(i);
			String problem;
			if (datum == null || datum.getNpcName() == null) {
				problem = "no NPC name";
			}
			else {
				List<VoiceID> voices = validVoices(datum.getVoiceIDs());
				problem = voices == null || voices.isEmpty()
					? "no valid voice"
					: entries.addNpcName(datum.getNpcName(), voices);
			}
			if (problem != null) problems.add("NPC name entry " + (i + 1) + ": " + problem);
		}

		List<NPCIDVoiceConfigDatum> npcIds = data.getNpcIDVoiceConfigData();
		for (int i = 0; npcIds != null && i < npcIds.size(); i++) {
			NPCIDVoiceConfigDatum datum = npcIds.get(i);
			String problem;
			if (datum == null) {
				problem = "empty entry";
			}
			else {
				List<VoiceID> voices = validVoices(datum.getVoiceIDs());
				problem = voices == null || voices.isEmpty()
					? "no valid voice"
					: entries.addNpcId(Integer.toString(datum.getNpcId()), datum.getNpcName(), voices);
			}
			if (problem != null) problems.add("NPC id entry " + (i + 1) + ": " + problem);
		}
	}

	private static List<VoiceID> presentVoices(List<VoiceID> voiceIDs) {
		// a stored config can hold nulls for voices it couldn't read, the panel skips them too
		return voiceIDs.stream().filter(Objects::nonNull).collect(Collectors.toList());
	}

	/**
	 * @return the voices, checked the same way as typed voice IDs, or null if any of them is not valid.
	 */
	@CheckForNull
	private static List<VoiceID> validVoices(@CheckForNull List<VoiceID> voiceIDs) {
		if (voiceIDs == null) return null;

		List<VoiceID> voices = new ArrayList<>();
		for (VoiceID voiceID : voiceIDs) {
			if (voiceID == null || voiceID.getModelName() == null || voiceID.getId() == null) return null;

			VoiceID checked = VoiceID.fromIDString(voiceID.toVoiceIDString());
			if (checked == null) return null;
			if (!voices.contains(checked)) voices.add(checked);
		}
		return voices;
	}

	/**
	 * Imported entries by key. A later entry for the same player, NPC name or NPC id replaces an earlier one.
	 */
	private static final class Entries {
		private final Map<String, PlayerNameVoiceConfigDatum> players = new LinkedHashMap<>();
		private final Map<String, NPCNameVoiceConfigDatum> npcNames = new LinkedHashMap<>();
		private final Map<Integer, NPCIDVoiceConfigDatum> npcIds = new LinkedHashMap<>();

		@CheckForNull
		String addPlayer(String rawName, List<VoiceID> voices) {
			String name = Text.standardize(rawName);
			if (name.isEmpty()) return "no player name";
			if (MagicUsernames.isMagicUsername(name)) return "\"" + name + "\" is a reserved name";

			PlayerNameVoiceConfigDatum datum = new PlayerNameVoiceConfigDatum(name);
			datum.getVoiceIDs().addAll(voices);
			players.put(name, datum);
			return null;
		}

		@CheckForNull
		String addNpcName(String rawName, List<VoiceID> voices) {
			String name = Text.standardize(rawName);
			if (name.isEmpty()) return "no NPC name";

			NPCNameVoiceConfigDatum datum = new NPCNameVoiceConfigDatum(name);
			datum.getVoiceIDs().addAll(voices);
			npcNames.put(name, datum);
			return null;
		}

		@CheckForNull
		String addNpcId(String idText, @CheckForNull String npcName, List<VoiceID> voices) {
			int npcId;
			try {
				npcId = Integer.parseInt(idText);
			} catch (NumberFormatException e) {
				return "\"" + idText + "\" is not an NPC id";
			}
			if (npcId < 0) return "\"" + idText + "\" is not an NPC id";

			NPCIDVoiceConfigDatum datum = new NPCIDVoiceConfigDatum(npcId);
			if (npcName != null && !npcName.isBlank()) datum.setNpcName(Text.standardize(npcName));
			datum.getVoiceIDs().addAll(voices);
			npcIds.put(npcId, datum);
			return null;
		}

		VoiceConfigDatum toDatum() {
			VoiceConfigDatum datum = new VoiceConfigDatum();
			datum.getPlayerNameVoiceConfigData().addAll(players.values());
			datum.getNpcNameVoiceConfigData().addAll(npcNames.values());
			datum.getNpcIDVoiceConfigData().addAll(npcIds.values());
			return datum;
		}
	}
}
