package dev.phyce.naturalspeech.tts;

import static dev.phyce.naturalspeech.configs.NaturalSpeechConfig.CONFIG_GROUP;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig.ConfigKeys;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.CheckForNull;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.config.ConfigManager;

/**
 * Voices that are skipped whenever a voice is picked at random: the voice IDs and whole voice packs
 * from the "Excluded random voices" setting. Voices set explicitly for a character are not affected.
 */
@Slf4j
public class ExcludedVoices {
	private static final String SEPARATORS = "[,\\s]+";
	// "vctk:*" excludes every voice of the vctk voice pack
	private static final String WHOLE_PACK_SUFFIX = ":*";

	private final ConfigManager configManager;

	private String parsedText = "";
	private Set<VoiceID> excludedVoiceIDs = Set.of();
	private Set<String> excludedModels = Set.of();

	public ExcludedVoices(ConfigManager configManager) {
		this.configManager = configManager;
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

		int start = Math.abs(hashCode) % candidates.size();
		for (int i = 0; i < candidates.size(); i++) {
			VoiceID voiceID = candidates.get((start + i) % candidates.size());
			if (!excludes(voiceID)) return voiceID;
		}
		return null;
	}

	@CheckForNull
	public synchronized VoiceID pickRandom(@NonNull List<VoiceID> pool) {
		refresh();
		List<VoiceID> allowed = pool.stream()
			.filter(voiceID -> !excludes(voiceID))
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
}
