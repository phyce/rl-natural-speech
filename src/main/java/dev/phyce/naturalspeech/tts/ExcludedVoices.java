package dev.phyce.naturalspeech.tts;

import static dev.phyce.naturalspeech.configs.NaturalSpeechConfig.CONFIG_GROUP;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig.ConfigKeys;
import dev.phyce.naturalspeech.configs.VoiceConfig;
import dev.phyce.naturalspeech.configs.json.uservoiceconfigs.CharacterVoiceDatum;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.CheckForNull;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.config.ConfigManager;

/**
 * Voices that are skipped whenever a voice is picked at random: the voice IDs and whole voice packs
 * from the "Excluded random voices" setting, and with "Don't give assigned voices to others"
 * also every voice set for a player or NPC. Voices set explicitly for a character are not affected.
 */
@Slf4j
public class ExcludedVoices {
	private static final String SEPARATORS = "[,\\s]+";
	// "vctk:*" excludes every voice of the vctk voice pack
	private static final String WHOLE_PACK_SUFFIX = ":*";

	private final ConfigManager configManager;
	private final VoiceConfig voiceConfig;

	private String parsedText = "";
	private Set<VoiceID> excludedVoiceIDs = Set.of();
	private Set<String> excludedModels = Set.of();

	// Voices set for players and NPCs, rebuilt only when the saved voice config or your own voice changes
	@CheckForNull
	private Set<VoiceID> assignedVoiceIDs;
	@CheckForNull
	private String assignedFromVoiceConfig;
	@CheckForNull
	private String assignedFromPersonalVoice;

	public ExcludedVoices(ConfigManager configManager, VoiceConfig voiceConfig) {
		this.configManager = configManager;
		this.voiceConfig = voiceConfig;
	}

	/**
	 * Picks the voice for a character by the hash of its name, same as without exclusions.
	 * When that voice is excluded, the next voice in the pool that isn't excluded is used,
	 * so a character only changes voice when its own voice is excluded, not on every edit of the list.
	 * When the whole voice pack of that voice is excluded, the character hashes into the voices that are left,
	 * so the characters of an excluded pack spread over the other packs instead of all landing on one voice.
	 */
	@CheckForNull
	public synchronized VoiceID pick(@NonNull List<VoiceID> pool, int hashCode) {
		if (pool.isEmpty()) return null;

		refresh();
		List<VoiceID> candidates = pool;
		if (excludesModel(pool.get(Math.abs(hashCode) % pool.size()).getModelName())) {
			candidates = pool.stream()
				.filter(voiceID -> !excludesModel(voiceID.getModelName()))
				.collect(Collectors.toList());
			if (candidates.isEmpty()) return null;
		}

		Set<VoiceID> assigned = assignedVoices();
		int start = Math.abs(hashCode) % candidates.size();
		for (int i = 0; i < candidates.size(); i++) {
			VoiceID voiceID = candidates.get((start + i) % candidates.size());
			if (!excludes(voiceID) && !assigned.contains(voiceID)) return voiceID;
		}
		return null;
	}

	@CheckForNull
	public synchronized VoiceID pickRandom(@NonNull List<VoiceID> pool) {
		refresh();
		Set<VoiceID> assigned = assignedVoices();
		List<VoiceID> allowed = pool.stream()
			.filter(voiceID -> !excludes(voiceID) && !assigned.contains(voiceID))
			.collect(Collectors.toList());
		if (allowed.isEmpty()) return null;
		return allowed.get((int) (Math.random() * allowed.size()));
	}

	/**
	 * Whether the setting excludes this voice, by its ID or by its whole voice pack.
	 */
	public synchronized boolean isExcluded(@NonNull VoiceID voiceID) {
		refresh();
		return excludes(voiceID);
	}

	/**
	 * Whether this voice ID itself is in the setting, so {@link #allow} can take it out again.
	 */
	public synchronized boolean isListed(@NonNull VoiceID voiceID) {
		refresh();
		return excludedVoiceIDs.contains(voiceID);
	}

	/**
	 * Whether the setting excludes the whole voice pack (model) with "name:*".
	 */
	public synchronized boolean isModelExcluded(@CheckForNull String modelName) {
		refresh();
		return excludesModel(modelName);
	}

	private boolean excludes(VoiceID voiceID) {
		return excludedVoiceIDs.contains(voiceID) || excludesModel(voiceID.getModelName());
	}

	private boolean excludesModel(@CheckForNull String modelName) {
		return modelName != null && excludedModels.contains(modelName);
	}

	// exclude and allow aren't synchronized: writing the setting posts ConfigChanged, keep that outside the lock

	/**
	 * Adds the voice ID to the end of the setting.
	 */
	public void exclude(@NonNull VoiceID voiceID) {
		if (isListed(voiceID)) return;

		String text = currentText().strip();
		String idString = voiceID.toVoiceIDString();
		if (text.isEmpty()) {
			setText(idString);
		}
		else {
			setText(text + (text.endsWith(",") ? " " : separator(text)) + idString);
		}
		log.debug("Excluded {} from random voices", voiceID);
	}

	/**
	 * Takes the voice ID out of the setting. Whole voice packs in the setting stay excluded.
	 */
	public void allow(@NonNull VoiceID voiceID) {
		String text = currentText();
		List<String> kept = new ArrayList<>();
		for (String token : text.split(SEPARATORS)) {
			if (token.isEmpty() || voiceID.equals(parseVoiceID(token))) continue;
			kept.add(token);
		}
		setText(String.join(separator(text), kept));
		log.debug("Allowed {} in random voices again", voiceID);
	}

	private String currentText() {
		String text = configManager.getConfiguration(CONFIG_GROUP, ConfigKeys.EXCLUDED_VOICES);
		return text == null ? "" : text;
	}

	private void setText(String text) {
		configManager.setConfiguration(CONFIG_GROUP, ConfigKeys.EXCLUDED_VOICES, text);
	}

	// Keep the list one per line if that's how it was written, otherwise comma separated
	private static String separator(String text) {
		return text.contains("\n") && !text.contains(",") ? "\n" : ", ";
	}

	private void refresh() {
		String text = currentText();
		if (text.equals(parsedText)) return;

		Set<VoiceID> voiceIDs = new HashSet<>();
		Set<String> models = new HashSet<>();
		for (String token : text.split(SEPARATORS)) {
			if (token.isEmpty()) continue;

			if (token.endsWith(WHOLE_PACK_SUFFIX) && token.length() > WHOLE_PACK_SUFFIX.length()) {
				models.add(token.substring(0, token.length() - WHOLE_PACK_SUFFIX.length()));
				continue;
			}

			VoiceID voiceID = parseVoiceID(token);
			if (voiceID == null) {
				log.debug("Ignoring invalid excluded voice ID: {}", token);
				continue;
			}
			voiceIDs.add(voiceID);
		}
		excludedVoiceIDs = Set.copyOf(voiceIDs);
		excludedModels = Set.copyOf(models);
		parsedText = text;
		log.debug("Excluding {} voices and {} voice packs from random voice assignment",
			excludedVoiceIDs.size(), excludedModels.size());
	}

	@CheckForNull
	private static VoiceID parseVoiceID(String token) {
		if (token.endsWith(WHOLE_PACK_SUFFIX)) return null;
		return VoiceID.fromIDString(token);
	}

	/**
	 * With "Don't give assigned voices to others" on: every voice set for a player or NPC, and your own voice.
	 * The set is cached and only rebuilt when the saved voice config or the "your voice" setting changes,
	 * which every right-click, voice picker and Set Voices tab change does.
	 */
	private Set<VoiceID> assignedVoices() {
		String reserve = configManager.getConfiguration(CONFIG_GROUP, ConfigKeys.RESERVE_ASSIGNED_VOICES);
		if (!Boolean.parseBoolean(reserve)) return Set.of();

		String savedVoiceConfig = configManager.getConfiguration(CONFIG_GROUP, VoiceManager.VOICE_CONFIG_FILE);
		String personalVoice = configManager.getConfiguration(CONFIG_GROUP, ConfigKeys.PERSONAL_VOICE);
		if (assignedVoiceIDs != null
			&& Objects.equals(savedVoiceConfig, assignedFromVoiceConfig)
			&& Objects.equals(personalVoice, assignedFromPersonalVoice)) {
			return assignedVoiceIDs;
		}

		Set<VoiceID> voiceIDs = new HashSet<>();
		voiceConfig.listPlayerVoices().stream()
			// the system, dialog, Twitch and global NPC voices aren't a character's own voice
			.filter(datum -> !MagicUsernames.isMagicUsername(datum.getPlayerName()))
			.forEach(datum -> addVoices(voiceIDs, datum));
		voiceConfig.listNpcIdVoices().forEach(datum -> addVoices(voiceIDs, datum));
		voiceConfig.listNpcNameVoices().forEach(datum -> addVoices(voiceIDs, datum));
		if (personalVoice != null) {
			VoiceID ownVoice = VoiceID.fromIDString(personalVoice);
			if (ownVoice != null) voiceIDs.add(ownVoice);
		}

		assignedVoiceIDs = Set.copyOf(voiceIDs);
		assignedFromVoiceConfig = savedVoiceConfig;
		assignedFromPersonalVoice = personalVoice;
		log.debug("Keeping {} assigned voices out of random voice assignment", assignedVoiceIDs.size());
		return assignedVoiceIDs;
	}

	private static void addVoices(Set<VoiceID> voiceIDs, CharacterVoiceDatum datum) {
		for (VoiceID voiceID : datum.getVoiceIDs()) {
			if (voiceID != null) voiceIDs.add(voiceID);
		}
	}
}
